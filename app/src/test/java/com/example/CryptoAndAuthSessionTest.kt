package com.example

import com.example.cloud.AuthSession
import com.example.cloud.InMemoryAesGcmCryptoEngine
import javax.crypto.AEADBadTagException
import javax.crypto.KeyGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CryptoAndAuthSessionTest {

  @Test
  fun inMemoryAesGcmCryptoEngine_encryptsAndDecryptsAndRejectsTampering() {
    val keyGen = KeyGenerator.getInstance("AES").apply { init(256) }
    val engine = InMemoryAesGcmCryptoEngine(keyGen.generateKey())
    val plaintext = """{"email":"akram@example.com","accessToken":"ya29.secret"}""".toByteArray()

    val cipher = engine.encrypt(plaintext)
    assertFalse(plaintext.contentEquals(cipher))
    assertEquals(String(plaintext), String(engine.decrypt(cipher)))

    // Flip last byte to verify GCM authentication tag rejects tampering
    val tampered = cipher.copyOf()
    tampered[tampered.lastIndex] = (tampered[tampered.lastIndex].toInt() xor 0xFF).toByte()
    var tagFailed = false
    try {
      engine.decrypt(tampered)
    } catch (_: AEADBadTagException) {
      tagFailed = true
    }
    assertTrue(tagFailed)
  }

  @Test
  fun authSession_validatesSignInAndExpirySafetyWindow() {
    val empty = AuthSession()
    assertFalse(empty.isSignedIn)
    assertFalse(empty.hasUsableAccessToken(1000L))

    val valid =
      AuthSession(
        email = "akram@example.com",
        accessToken = "ya29.valid",
        obtainedAtMs = 10_000L,
        expiresAtMs = 200_000L,
      )
    assertTrue(valid.isSignedIn)
    assertTrue(valid.hasUsableAccessToken(100_000L))
    // Within 60s expiry buffer (200_000 - 60_000 = 140_000) -> treated as needing refresh
    assertFalse(valid.hasUsableAccessToken(150_000L))
  }
}
