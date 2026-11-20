package com.example.data.repository

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.R
import com.example.core.FirebaseServices
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

sealed interface PhoneOtpResult {
  data class CodeSent(
    val verificationId: String,
    val resendToken: PhoneAuthProvider.ForceResendingToken
  ) : PhoneOtpResult

  data class AutoVerified(val user: FirebaseUser) : PhoneOtpResult
  data class Failed(val message: String) : PhoneOtpResult
}

sealed interface GoogleSignInOutcome {
  data class Success(val user: FirebaseUser) : GoogleSignInOutcome
  data object Cancelled : GoogleSignInOutcome
  data class Failed(val message: String) : GoogleSignInOutcome
}

class AuthRepository(private val context: Context) {

  private fun isFirebaseAvailable(): Boolean =
    FirebaseApp.getApps(context.applicationContext).isNotEmpty()

  fun authStateFlow(): Flow<FirebaseUser?> {
    if (!isFirebaseAvailable()) return flowOf(null)
    val auth = FirebaseServices.auth()
    return callbackFlow {
      val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        trySend(firebaseAuth.currentUser)
      }
      auth.addAuthStateListener(listener)
      awaitClose { auth.removeAuthStateListener(listener) }
    }
  }

  fun currentUser(): FirebaseUser? {
    if (!isFirebaseAvailable()) return null
    return FirebaseServices.auth().currentUser
  }

  /**
   * Interactive Google Sign-In via Jetpack Credential Manager (`GetSignInWithGoogleOption`).
   * Uses one credential option per `GetCredentialRequest` for Android 16 (API 36) reliability,
   * and provides an instant sign-in path that is unaffected by Phone Auth SMS rate limits.
   */
  suspend fun signInWithGoogle(activity: Activity): GoogleSignInOutcome {
    if (!isFirebaseAvailable()) {
      return GoogleSignInOutcome.Failed("Firebase project is not configured. Add app/google-services.json first.")
    }
    val clientId = try {
      context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
      return GoogleSignInOutcome.Failed(
        "Google Sign-In configuration missing: default_web_client_id not found in google-services.json."
      )
    }
    if (clientId.isBlank()) {
      return GoogleSignInOutcome.Failed("Google Sign-In Web Client ID is empty.")
    }

    val credentialManager = CredentialManager.create(activity)
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
      .addCredentialOption(signInOption)
      .build()

    return try {
      val credential = credentialManager.getCredential(activity, request).credential
      if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
        val idToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
        val authResult = FirebaseServices.auth()
          .signInWithCredential(GoogleAuthProvider.getCredential(idToken, null))
          .await()
        val user = authResult.user
          ?: return GoogleSignInOutcome.Failed("Google Sign-In completed without an active session.")
        GoogleSignInOutcome.Success(user)
      } else {
        GoogleSignInOutcome.Failed("Unexpected credential type returned by Google Sign-In.")
      }
    } catch (e: GetCredentialCancellationException) {
      Log.w(AUTH_LOG_TAG, "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
      GoogleSignInOutcome.Cancelled
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.e(AUTH_LOG_TAG, "Google Sign-In failed", e)
      GoogleSignInOutcome.Failed(
        e.localizedMessage ?: "Google Sign-In failed. Ensure Google Sign-In is enabled in Firebase Console."
      )
    }
  }

  fun sendPhoneOtp(
    activity: Activity,
    e164PhoneNumber: String,
    resendToken: PhoneAuthProvider.ForceResendingToken? = null,
    onResult: (PhoneOtpResult) -> Unit
  ) {
    if (!isFirebaseAvailable()) {
      onResult(PhoneOtpResult.Failed("Firebase project is not configured. Add app/google-services.json first."))
      return
    }
    val auth = FirebaseServices.auth()
    val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
      override fun onVerificationCompleted(credential: PhoneAuthCredential) {
        auth.signInWithCredential(credential)
          .addOnSuccessListener { result ->
            val user = result.user
            if (user != null) onResult(PhoneOtpResult.AutoVerified(user))
            else onResult(PhoneOtpResult.Failed("Verification completed without user session."))
          }
          .addOnFailureListener { e ->
            onResult(PhoneOtpResult.Failed(e.localizedMessage ?: "Auto-verification failed."))
          }
      }

      override fun onVerificationFailed(e: FirebaseException) {
        Log.e(TAG, "Phone OTP verification failed", e)
        val rawMessage = e.localizedMessage.orEmpty()
        val friendly = if (
          e is FirebaseTooManyRequestsException ||
          rawMessage.contains("unusual activity", ignoreCase = true) ||
          rawMessage.contains("blocked all requests", ignoreCase = true)
        ) {
          "Firebase temporarily rate-limited SMS OTP on this device due to repeated attempts. Tap 'Sign in with Google' below to sign in right away, or try SMS again later."
        } else {
          rawMessage.ifBlank { "Failed to send OTP." }
        }
        onResult(PhoneOtpResult.Failed(friendly))
      }

      override fun onCodeSent(
        verificationId: String,
        token: PhoneAuthProvider.ForceResendingToken
      ) {
        onResult(PhoneOtpResult.CodeSent(verificationId, token))
      }
    }

    val builder = PhoneAuthOptions.newBuilder(auth)
      .setPhoneNumber(e164PhoneNumber)
      .setTimeout(60L, TimeUnit.SECONDS)
      .setActivity(activity)
      .setCallbacks(callbacks)
    if (resendToken != null) {
      builder.setForceResendingToken(resendToken)
    }
    PhoneAuthProvider.verifyPhoneNumber(builder.build())
  }

  suspend fun verifyOtpCode(verificationId: String, smsCode: String): Result<FirebaseUser> {
    if (!isFirebaseAvailable()) {
      return Result.failure(IllegalStateException("Firebase project is not configured."))
    }
    return try {
      val credential = PhoneAuthProvider.getCredential(verificationId, smsCode.trim())
      val authResult = FirebaseServices.auth().signInWithCredential(credential).await()
      val user = authResult.user
        ?: return Result.failure(IllegalStateException("Authenticated session missing user."))
      Result.success(user)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.e(TAG, "OTP code verification failed", e)
      Result.failure(e)
    }
  }

  suspend fun signOut(onPreSignOutCleanup: suspend () -> Unit = {}) {
    withContext(NonCancellable) {
      try {
        onPreSignOutCleanup()
      } catch (e: Exception) {
        Log.w(TAG, "Pre-signout cleanup warning: ${e.message}")
      }
      try {
        CredentialManager.create(context.applicationContext)
          .clearCredentialState(ClearCredentialStateRequest())
      } catch (e: Exception) {
        Log.w(AUTH_LOG_TAG, "Failed to clear credential state: ${e.message}")
      } finally {
        if (isFirebaseAvailable()) {
          FirebaseServices.auth().signOut()
        }
      }
    }
  }

  companion object {
    private const val TAG = "AuthRepository"
    private const val AUTH_LOG_TAG = "Auth"
  }
}
