package com.example.cloud

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.secureAuthDataStore: DataStore<Preferences> by
  preferencesDataStore(name = "snagpro_secure_auth")

@JsonClass(generateAdapter = true)
data class AuthSession(
  val email: String = "",
  val displayName: String = "",
  val accessToken: String = "",
  val obtainedAtMs: Long = 0L,
  val expiresAtMs: Long = 0L,
) {
  val isSignedIn: Boolean
    get() = email.isNotBlank()

  fun hasUsableAccessToken(nowMs: Long = System.currentTimeMillis()): Boolean =
    accessToken.isNotBlank() && nowMs < (expiresAtMs - 60_000L)
}

interface CryptoEngine {
  fun encrypt(plaintext: ByteArray): ByteArray
  fun decrypt(ciphertext: ByteArray): ByteArray
}

class AndroidKeystoreCryptoEngine(
  private val keyAlias: String = "snagpro_oauth_aes_key_v1",
) : CryptoEngine {

  private fun getOrCreateKey(): SecretKey {
    val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    val existing = ks.getKey(keyAlias, null) as? SecretKey
    if (existing != null) return existing

    val keyGen =
      KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
    val spec =
      KeyGenParameterSpec.Builder(
          keyAlias,
          KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .build()
    keyGen.init(spec)
    return keyGen.generateKey()
  }

  override fun encrypt(plaintext: ByteArray): ByteArray {
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
    val iv = cipher.iv
    val encrypted = cipher.doFinal(plaintext)
    return ByteBuffer.allocate(4 + iv.size + encrypted.size)
      .putInt(iv.size)
      .put(iv)
      .put(encrypted)
      .array()
  }

  override fun decrypt(ciphertext: ByteArray): ByteArray {
    val buf = ByteBuffer.wrap(ciphertext)
    val ivLen = buf.int
    require(ivLen in 12..32) { "Invalid IV length" }
    val iv = ByteArray(ivLen)
    buf.get(iv)
    val encrypted = ByteArray(buf.remaining())
    buf.get(encrypted)
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
    return cipher.doFinal(encrypted)
  }
}

class InMemoryAesGcmCryptoEngine(private val key: SecretKey) : CryptoEngine {
  override fun encrypt(plaintext: ByteArray): ByteArray {
    val iv = ByteArray(12).apply { SecureRandom().nextBytes(this) }
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
    val encrypted = cipher.doFinal(plaintext)
    return ByteBuffer.allocate(4 + iv.size + encrypted.size)
      .putInt(iv.size)
      .put(iv)
      .put(encrypted)
      .array()
  }

  override fun decrypt(ciphertext: ByteArray): ByteArray {
    val buf = ByteBuffer.wrap(ciphertext)
    val ivLen = buf.int
    val iv = ByteArray(ivLen)
    buf.get(iv)
    val encrypted = ByteArray(buf.remaining())
    buf.get(encrypted)
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
    return cipher.doFinal(encrypted)
  }
}

class SecureTokenStore(
  private val context: Context,
  private val crypto: CryptoEngine = AndroidKeystoreCryptoEngine(),
) {
  private val moshi = Moshi.Builder().build()
  private val adapter = moshi.adapter(AuthSession::class.java)
  private val payloadKey = stringPreferencesKey("encrypted_auth_session")

  val sessionFlow: Flow<AuthSession> =
    context.secureAuthDataStore.data.map { prefs ->
      val encoded = prefs[payloadKey] ?: return@map AuthSession()
      runCatching {
          val cipherBytes = Base64.decode(encoded, Base64.NO_WRAP)
          val json = String(crypto.decrypt(cipherBytes), Charsets.UTF_8)
          adapter.fromJson(json) ?: AuthSession()
        }
        .getOrElse { AuthSession() }
    }

  suspend fun getSession(): AuthSession = sessionFlow.first()

  suspend fun saveSession(session: AuthSession) {
    val json = adapter.toJson(session)
    val cipherBytes = crypto.encrypt(json.toByteArray(Charsets.UTF_8))
    val encoded = Base64.encodeToString(cipherBytes, Base64.NO_WRAP)
    context.secureAuthDataStore.edit { it[payloadKey] = encoded }
  }

  suspend fun updateAccessToken(accessToken: String, expiresInSeconds: Long = 3500L) {
    val current = getSession()
    val now = System.currentTimeMillis()
    saveSession(
      current.copy(
        accessToken = accessToken,
        obtainedAtMs = now,
        expiresAtMs = now + expiresInSeconds * 1000L,
      )
    )
  }

  suspend fun clear() {
    context.secureAuthDataStore.edit { it.remove(payloadKey) }
  }
}
