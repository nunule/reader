package com.example.preferences

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import java.security.InvalidKeyException
import java.security.KeyStore
import java.security.Security
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * Manages the Android Keystore AES-256-GCM key bound to Class 3 (BIOMETRIC_STRONG) authentication
 * for [android.hardware.biometrics.BiometricPrompt.CryptoObject].
 */
object BiometricCryptoHelper {
  private const val ANDROID_KEYSTORE = "AndroidKeyStore"
  private const val BIOMETRIC_KEY_ALIAS = "readerlife_biometric_aes_key"
  private const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"
  private val VERIFICATION_PAYLOAD = "ReaderLifeBiometricUnlockV1".toByteArray(Charsets.UTF_8)

  sealed class CipherResult {
    data class Ready(val cipher: Cipher) : CipherResult()
    data object KeyInvalidated : CipherResult()
    data object Unavailable : CipherResult()
  }

  private fun isAndroidKeyStoreAvailable(): Boolean {
    return Security.getProvider(ANDROID_KEYSTORE) != null
  }

  /**
   * Prepares an AES-GCM encryption [Cipher] backed by a user-authenticated Android Keystore key.
   * If biometric enrollment changed and permanently invalidated the key, returns [CipherResult.KeyInvalidated]
   * without recreating the key; the key must only be recreated after the user unlocks with their PIN.
   */
  fun createEncryptionCipher(): CipherResult {
    if (!isAndroidKeyStoreAvailable()) {
      return CipherResult.Unavailable
    }
    return try {
      val key = getOrCreateBiometricKey() ?: return CipherResult.Unavailable
      val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
      cipher.init(Cipher.ENCRYPT_MODE, key)
      CipherResult.Ready(cipher)
    } catch (_: KeyPermanentlyInvalidatedException) {
      CipherResult.KeyInvalidated
    } catch (_: InvalidKeyException) {
      CipherResult.KeyInvalidated
    } catch (_: Exception) {
      CipherResult.Unavailable
    }
  }

  /**
   * Executes a cryptographic operation with the authenticated [Cipher] returned from
   * [android.hardware.biometrics.BiometricPrompt.AuthenticationResult.getCryptoObject].
   */
  fun verifyAuthenticatedCipher(cipher: Cipher?): Boolean {
    if (cipher == null) return false
    return try {
      val output = cipher.doFinal(VERIFICATION_PAYLOAD)
      output != null && output.isNotEmpty()
    } catch (_: Exception) {
      false
    }
  }

  /**
   * Deletes the existing biometric Keystore key so a fresh key will be generated on the next
   * biometric prompt. Call this only after the user has verified their PIN.
   */
  fun resetBiometricKey() {
    if (!isAndroidKeyStoreAvailable()) return
    try {
      val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
      if (keyStore.containsAlias(BIOMETRIC_KEY_ALIAS)) {
        keyStore.deleteEntry(BIOMETRIC_KEY_ALIAS)
      }
    } catch (_: Exception) {
      // Ignore cleanup errors on devices without hardware keystore support
    }
  }

  private fun getOrCreateBiometricKey(): SecretKey? {
    val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    val existing = keyStore.getKey(BIOMETRIC_KEY_ALIAS, null) as? SecretKey
    if (existing != null) return existing

    val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
    val builder = KeyGenParameterSpec.Builder(
      BIOMETRIC_KEY_ALIAS,
      KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
    )
      .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
      .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
      .setKeySize(256)
      .setUserAuthenticationRequired(true)
      .setInvalidatedByBiometricEnrollment(true)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
    } else {
      @Suppress("DEPRECATION")
      builder.setUserAuthenticationValidityDurationSeconds(-1)
    }

    keyGenerator.init(builder.build())
    return keyGenerator.generateKey()
  }
}
