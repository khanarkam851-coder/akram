package com.example.cloud

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.MutableContextWrapper
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.example.BuildConfig
import com.example.data.local.AppPreferencesStore
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import java.security.SecureRandom
import kotlin.coroutines.resume
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.suspendCancellableCoroutine

sealed class DriveAuthOutcome {
  data class Authorized(val session: AuthSession) : DriveAuthOutcome()
  data class NeedsConsent(val pendingIntent: PendingIntent) : DriveAuthOutcome()
  data object MissingWebClientId : DriveAuthOutcome()
  data class Error(val message: String) : DriveAuthOutcome()
}

class GoogleAuthManager(
  private val appContext: Context,
  private val tokenStore: SecureTokenStore,
  private val preferencesStore: AppPreferencesStore,
) {
  companion object {
    // Minimum required scope: access only files & folders created or opened by SnagPro
    const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
  }

  val sessionFlow: Flow<AuthSession> = tokenStore.sessionFlow

  suspend fun getEffectiveWebClientId(): String {
    val custom = preferencesStore.getCurrentSettings().customWebClientId.trim()
    if (custom.isNotBlank()) return custom
    return BuildConfig.GOOGLE_WEB_CLIENT_ID.trim()
  }

  suspend fun signInWithGoogle(activity: Activity): DriveAuthOutcome {
    val webClientId = getEffectiveWebClientId()
    if (webClientId.isBlank() || webClientId.startsWith("YOUR_")) {
      return DriveAuthOutcome.MissingWebClientId
    }

    val credentialManager = CredentialManager.create(appContext)
    val mutableContext = MutableContextWrapper(activity)
    val nonce = generateNonce()

    val signInResult =
      runCatching {
          val signInOption =
            GetSignInWithGoogleOption.Builder(webClientId)
              .setNonce(nonce)
              .build()
          val request = GetCredentialRequest.Builder().addCredentialOption(signInOption).build()
          credentialManager.getCredential(mutableContext, request)
        }
        .recoverCatching { err ->
          if (err is NoCredentialException) {
            val googleIdOption =
              GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(webClientId)
                .setNonce(nonce)
                .build()
            val request = GetCredentialRequest.Builder().addCredentialOption(googleIdOption).build()
            credentialManager.getCredential(mutableContext, request)
          } else {
            throw err
          }
        }

    val response =
      signInResult.getOrElse { err ->
        val msg =
          when (err) {
            is GetCredentialCancellationException -> "Google Sign-In was cancelled."
            is NoCredentialException ->
              "No Google account available on this device. Add a Google account in device Settings."
            else -> err.localizedMessage ?: "Google Sign-In failed."
          }
        return DriveAuthOutcome.Error(msg)
      }

    val cred = response.credential
    if (
      cred !is CustomCredential ||
        cred.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
    ) {
      return DriveAuthOutcome.Error("Unexpected credential returned from Google.")
    }

    val googleCred =
      runCatching { GoogleIdTokenCredential.createFrom(cred.data) }
        .getOrElse {
          return DriveAuthOutcome.Error("Failed to parse Google ID token.")
        }

    val session =
      AuthSession(
        email = googleCred.id,
        displayName = googleCred.displayName ?: googleCred.id,
        accessToken = "",
        obtainedAtMs = System.currentTimeMillis(),
        expiresAtMs = 0L,
      )
    tokenStore.saveSession(session)

    return requestDriveAuthorization(activity)
  }

  suspend fun requestDriveAuthorization(context: Context = appContext): DriveAuthOutcome {
    val currentSession = tokenStore.getSession()
    if (!currentSession.isSignedIn) {
      return DriveAuthOutcome.Error("Sign in with a Google account first.")
    }

    return suspendCancellableCoroutine { cont ->
      val authRequest =
        AuthorizationRequest.builder()
          .setRequestedScopes(listOf(Scope(DRIVE_FILE_SCOPE)))
          .build()

      Identity.getAuthorizationClient(context)
        .authorize(authRequest)
        .addOnSuccessListener { result ->
          if (result.hasResolution()) {
            val pi = result.pendingIntent
            if (pi != null) {
              cont.resume(DriveAuthOutcome.NeedsConsent(pi))
            } else {
              cont.resume(DriveAuthOutcome.Error("Authorization consent intent missing."))
            }
          } else {
            val token = result.accessToken
            if (token.isNullOrBlank()) {
              cont.resume(DriveAuthOutcome.Error("No OAuth access token returned."))
            } else {
              val now = System.currentTimeMillis()
              val updated =
                currentSession.copy(
                  accessToken = token,
                  obtainedAtMs = now,
                  expiresAtMs = now + 3500_000L,
                )
              cont.resume(DriveAuthOutcome.Authorized(updated))
            }
          }
        }
        .addOnFailureListener { e ->
          cont.resume(
            DriveAuthOutcome.Error(
              e.localizedMessage ?: "Failed to authorize Google Drive access."
            )
          )
        }
    }.also { outcome ->
      if (outcome is DriveAuthOutcome.Authorized) {
        tokenStore.saveSession(outcome.session)
      }
    }
  }

  suspend fun handleAuthorizationIntentResult(data: Intent?): DriveAuthOutcome {
    val currentSession = tokenStore.getSession()
    return runCatching {
        val result = Identity.getAuthorizationClient(appContext).getAuthorizationResultFromIntent(data)
        val token = result.accessToken
        if (token.isNullOrBlank()) {
          DriveAuthOutcome.Error("Drive permission was not granted.")
        } else {
          val now = System.currentTimeMillis()
          val updated =
            currentSession.copy(
              accessToken = token,
              obtainedAtMs = now,
              expiresAtMs = now + 3500_000L,
            )
          tokenStore.saveSession(updated)
          DriveAuthOutcome.Authorized(updated)
        }
      }
      .getOrElse { e ->
        DriveAuthOutcome.Error(e.localizedMessage ?: "Drive authorization failed.")
      }
  }

  suspend fun getValidAccessToken(forceRefresh: Boolean = false): String? {
    val session = tokenStore.getSession()
    if (!session.isSignedIn) return null
    if (!forceRefresh && session.hasUsableAccessToken()) {
      return session.accessToken
    }
    val refreshed = requestDriveAuthorization(appContext)
    return (refreshed as? DriveAuthOutcome.Authorized)?.session?.accessToken
  }

  suspend fun signOut() {
    runCatching {
      val cm = CredentialManager.create(appContext)
      cm.clearCredentialState(ClearCredentialStateRequest())
    }
    tokenStore.clear()
  }

  private fun generateNonce(): String {
    val bytes = ByteArray(24)
    SecureRandom().nextBytes(bytes)
    return android.util.Base64.encodeToString(
      bytes,
      android.util.Base64.NO_WRAP or android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING,
    )
  }
}
