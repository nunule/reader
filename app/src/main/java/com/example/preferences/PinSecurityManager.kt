package com.example.preferences

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import java.security.InvalidKeyException
import java.security.KeyStore
import java.security.MessageDigest
import java.security.NoSuchAlgorithmException
import java.security.SecureRandom
import java.security.Security
import java.security.UnrecoverableKeyException
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Thrown when the device-bound Keystore HMAC key used to pepper v2 PIN hashes is missing or
 * permanently invalidated (e.g. after device wipe or restore).
 */
class PinKeystoreInvalidatedException(message: String, cause: Throwable? = null) :
  Exception(message, cause)

/**
 * Provides a device-bound HMAC pepper for PIN key derivation.
 * Defaults to [AndroidKeyStorePinPepperProvider] on Android devices and can be replaced with
 * a deterministic provider in JVM unit tests.
 */
interface PinPepperProvider {
  @Throws(PinKeystoreInvalidatedException::class)
  fun computePepper(input: ByteArray, createIfMissing: Boolean): ByteArray

  fun resetKey() {}
}

/**
 * Default [PinPepperProvider] backed by a non-exportable `HmacSHA256` secret in `AndroidKeyStore`.
 * When `AndroidKeyStore` is not registered (e.g. JVM/Robolectric unit tests), falls back to a
 * deterministic JVM HMAC key so unit tests execute without requiring hardware keystore support.
 */
object AndroidKeyStorePinPepperProvider : PinPepperProvider {
  private const val ANDROID_KEYSTORE = "AndroidKeyStore"
  private const val PIN_HMAC_KEY_ALIAS = "readerlife_pin_hmac_v2"
  private const val HMAC_ALGORITHM = "HmacSHA256"
  private val JVM_FALLBACK_KEY = SecretKeySpec(
    "ReaderLifeJvmUnitTestPepperKeyV2".toByteArray(Charsets.UTF_8),
    HMAC_ALGORITHM
  )

  private fun isAndroidKeyStoreAvailable(): Boolean {
    return Security.getProvider(ANDROID_KEYSTORE) != null
  }

  override fun computePepper(input: ByteArray, createIfMissing: Boolean): ByteArray {
    if (!isAndroidKeyStoreAvailable()) {
      val mac = Mac.getInstance(HMAC_ALGORITHM)
      mac.init(JVM_FALLBACK_KEY)
      return mac.doFinal(input)
    }

    return try {
      val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
      val existingKey = keyStore.getKey(PIN_HMAC_KEY_ALIAS, null) as? SecretKey
      val secretKey = existingKey ?: if (createIfMissing) {
        generateKeystoreHmacKey()
      } else {
        throw PinKeystoreInvalidatedException("AndroidKeyStore PIN HMAC key is missing")
      }
      val mac = Mac.getInstance(HMAC_ALGORITHM)
      mac.init(secretKey)
      mac.doFinal(input)
    } catch (e: PinKeystoreInvalidatedException) {
      throw e
    } catch (e: KeyPermanentlyInvalidatedException) {
      throw PinKeystoreInvalidatedException("AndroidKeyStore PIN HMAC key was invalidated", e)
    } catch (e: UnrecoverableKeyException) {
      throw PinKeystoreInvalidatedException("AndroidKeyStore PIN HMAC key is unrecoverable", e)
    } catch (e: InvalidKeyException) {
      throw PinKeystoreInvalidatedException("AndroidKeyStore PIN HMAC key is invalid", e)
    } catch (e: Exception) {
      throw PinKeystoreInvalidatedException("AndroidKeyStore PIN HMAC operation failed", e)
    }
  }

  override fun resetKey() {
    if (!isAndroidKeyStoreAvailable()) return
    try {
      val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
      if (keyStore.containsAlias(PIN_HMAC_KEY_ALIAS)) {
        keyStore.deleteEntry(PIN_HMAC_KEY_ALIAS)
      }
    } catch (_: Exception) {
      // Ignore cleanup failures
    }
  }

  private fun generateKeystoreHmacKey(): SecretKey {
    val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, ANDROID_KEYSTORE)
    val spec = KeyGenParameterSpec.Builder(
      PIN_HMAC_KEY_ALIAS,
      KeyProperties.PURPOSE_SIGN
    )
      .setDigests(KeyProperties.DIGEST_SHA256)
      .build()
    keyGenerator.init(spec)
    return keyGenerator.generateKey()
  }
}

enum class PinVerificationStatus {
  MATCH_V2,
  MATCH_LEGACY_V1,
  MISMATCH,
  KEYSTORE_INVALIDATED
}

/**
 * Cryptographic helper for the local app privacy PIN lock.
 *
 * v2 format: `v2:pbkdf2_hmac_sha256:600000:<64-char-hex>` (or `pbkdf2_hmac_sha1` on API 24-25 if
 * `PBKDF2WithHmacSHA256` is unavailable). Derives a 32-byte key using PBKDF2 with >= 600,000
 * iterations and a device-bound Android Keystore HMAC-SHA256 pepper.
 *
 * Legacy v1 hashes (unprefixed hex from 10,000-round SHA-256) are still verified once so callers
 * can transparently upgrade them to v2.
 */
object PinSecurityManager {
  const val CURRENT_HASH_VERSION = 2
  const val LEGACY_HASH_VERSION = 1
  const val V2_PBKDF2_ITERATIONS = 600_000

  private const val SALT_BYTES = 16
  private const val LEGACY_V1_ITERATIONS = 10_000
  private const val DERIVED_KEY_BITS = 256
  private const val V2_PREFIX = "v2:"
  private const val ALGO_PBKDF2_SHA256 = "pbkdf2_hmac_sha256"
  private const val ALGO_PBKDF2_SHA1 = "pbkdf2_hmac_sha1"
  private const val JCA_PBKDF2_SHA256 = "PBKDF2WithHmacSHA256"
  private const val JCA_PBKDF2_SHA1 = "PBKDF2WithHmacSHA1"

  private val secureRandom = SecureRandom()

  @Volatile
  var pepperProvider: PinPepperProvider = AndroidKeyStorePinPepperProvider

  fun isValidPinFormat(pin: String): Boolean {
    return pin.length in 4..6 && pin.all { it in '0'..'9' }
  }

  fun generateSaltHex(): String {
    val bytes = ByteArray(SALT_BYTES)
    secureRandom.nextBytes(bytes)
    return bytes.toHexString()
  }

  fun isV2Hash(storedHash: String): Boolean {
    return storedHash.startsWith(V2_PREFIX)
  }

  fun hashPin(pin: String, saltHex: String): String {
    val pepperedInput = buildPepperedSecret(pin, saltHex, createKeyIfMissing = true)
    val saltBytes = saltHex.toByteArray(Charsets.UTF_8)
    return try {
      val (algoTag, derivedBytes) = try {
        ALGO_PBKDF2_SHA256 to derivePbkdf2(pepperedInput, saltBytes, V2_PBKDF2_ITERATIONS, JCA_PBKDF2_SHA256)
      } catch (_: NoSuchAlgorithmException) {
        // Fallback for API 24-25 devices that lack PBKDF2WithHmacSHA256 in JCA
        ALGO_PBKDF2_SHA1 to derivePbkdf2(pepperedInput, saltBytes, V2_PBKDF2_ITERATIONS, JCA_PBKDF2_SHA1)
      }
      "v2:$algoTag:$V2_PBKDF2_ITERATIONS:${derivedBytes.toHexString()}"
    } finally {
      pepperedInput.fill('\u0000')
    }
  }

  /**
   * Legacy v1 iterative SHA-256 hash retained strictly for backward-compatible verification and
   * migration of pre-upgrade PINs. Never use for new PINs.
   */
  internal fun hashPinLegacyV1(pin: String, saltHex: String): String {
    val md = MessageDigest.getInstance("SHA-256")
    var digest = md.digest("$saltHex:$pin:ReaderLifePinV1".toByteArray(Charsets.UTF_8))
    repeat(LEGACY_V1_ITERATIONS) {
      md.reset()
      md.update(saltHex.toByteArray(Charsets.UTF_8))
      digest = md.digest(digest)
    }
    return digest.toHexString()
  }

  fun verifyPin(candidatePin: String, saltHex: String, expectedHashHex: String): Boolean {
    return when (verifyPinDetailed(candidatePin, saltHex, expectedHashHex)) {
      PinVerificationStatus.MATCH_V2, PinVerificationStatus.MATCH_LEGACY_V1 -> true
      PinVerificationStatus.MISMATCH, PinVerificationStatus.KEYSTORE_INVALIDATED -> false
    }
  }

  fun verifyPinDetailed(
    candidatePin: String,
    saltHex: String,
    storedHash: String
  ): PinVerificationStatus {
    if (saltHex.isBlank() || storedHash.isBlank() || !isValidPinFormat(candidatePin)) {
      return PinVerificationStatus.MISMATCH
    }

    if (!isV2Hash(storedHash)) {
      val actual = hashPinLegacyV1(candidatePin, saltHex).toByteArray(Charsets.UTF_8)
      val expected = storedHash.toByteArray(Charsets.UTF_8)
      return if (MessageDigest.isEqual(actual, expected)) {
        PinVerificationStatus.MATCH_LEGACY_V1
      } else {
        PinVerificationStatus.MISMATCH
      }
    }

    val parts = storedHash.split(":")
    if (parts.size != 4 || parts[0] != "v2") {
      return PinVerificationStatus.MISMATCH
    }
    val algoTag = parts[1]
    val iterations = parts[2].toIntOrNull() ?: return PinVerificationStatus.MISMATCH
    val expectedHex = parts[3]
    if (iterations < V2_PBKDF2_ITERATIONS || expectedHex.isBlank()) {
      return PinVerificationStatus.MISMATCH
    }
    val jcaAlgorithm = when (algoTag) {
      ALGO_PBKDF2_SHA256 -> JCA_PBKDF2_SHA256
      ALGO_PBKDF2_SHA1 -> JCA_PBKDF2_SHA1
      else -> return PinVerificationStatus.MISMATCH
    }

    val pepperedInput = try {
      buildPepperedSecret(candidatePin, saltHex, createKeyIfMissing = false)
    } catch (_: PinKeystoreInvalidatedException) {
      return PinVerificationStatus.KEYSTORE_INVALIDATED
    }

    val derivedBytes = try {
      derivePbkdf2(pepperedInput, saltHex.toByteArray(Charsets.UTF_8), iterations, jcaAlgorithm)
    } catch (_: Exception) {
      return PinVerificationStatus.MISMATCH
    } finally {
      pepperedInput.fill('\u0000')
    }

    val actual = derivedBytes.toHexString().toByteArray(Charsets.UTF_8)
    val expected = expectedHex.toByteArray(Charsets.UTF_8)
    return if (MessageDigest.isEqual(actual, expected)) {
      PinVerificationStatus.MATCH_V2
    } else {
      PinVerificationStatus.MISMATCH
    }
  }

  fun resetPinPepperKey() {
    pepperProvider.resetKey()
  }

  private fun buildPepperedSecret(
    pin: String,
    saltHex: String,
    createKeyIfMissing: Boolean
  ): CharArray {
    val hmacInput = "$saltHex:$pin:ReaderLifePinV2".toByteArray(Charsets.UTF_8)
    val pepperBytes = pepperProvider.computePepper(hmacInput, createIfMissing = createKeyIfMissing)
    return pepperBytes.toHexString().toCharArray()
  }

  private fun derivePbkdf2(
    password: CharArray,
    salt: ByteArray,
    iterations: Int,
    jcaAlgorithm: String
  ): ByteArray {
    val spec = PBEKeySpec(password, salt, iterations, DERIVED_KEY_BITS)
    return try {
      SecretKeyFactory.getInstance(jcaAlgorithm).generateSecret(spec).encoded
    } finally {
      spec.clearPassword()
    }
  }

  private fun ByteArray.toHexString(): String {
    val sb = StringBuilder(size * 2)
    for (b in this) {
      val v = b.toInt() and 0xFF
      sb.append(HEX_CHARS[v ushr 4])
      sb.append(HEX_CHARS[v and 0x0F])
    }
    return sb.toString()
  }

  private const val HEX_CHARS = "0123456789abcdef"
}
