package com.example.preferences

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Cryptographic helper for the local app privacy PIN lock.
 * Stores only a per-user random salt + iterative SHA-256 digest (never plaintext PIN).
 */
object PinSecurityManager {
  private const val SALT_BYTES = 16
  private const val HASH_ITERATIONS = 10_000
  private val secureRandom = SecureRandom()

  fun isValidPinFormat(pin: String): Boolean {
    return pin.length in 4..6 && pin.all { it in '0'..'9' }
  }

  fun generateSaltHex(): String {
    val bytes = ByteArray(SALT_BYTES)
    secureRandom.nextBytes(bytes)
    return bytes.toHexString()
  }

  fun hashPin(pin: String, saltHex: String): String {
    val md = MessageDigest.getInstance("SHA-256")
    var digest = md.digest("$saltHex:$pin:ReaderLifePinV1".toByteArray(Charsets.UTF_8))
    repeat(HASH_ITERATIONS) {
      md.reset()
      md.update(saltHex.toByteArray(Charsets.UTF_8))
      digest = md.digest(digest)
    }
    return digest.toHexString()
  }

  fun verifyPin(candidatePin: String, saltHex: String, expectedHashHex: String): Boolean {
    if (saltHex.isBlank() || expectedHashHex.isBlank() || !isValidPinFormat(candidatePin)) {
      return false
    }
    val actual = hashPin(candidatePin, saltHex).toByteArray(Charsets.UTF_8)
    val expected = expectedHashHex.toByteArray(Charsets.UTF_8)
    return MessageDigest.isEqual(actual, expected)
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
