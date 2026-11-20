package com.example.data.repository

import android.app.Activity
import android.content.Context
import android.util.Log
import com.example.core.FirebaseServices
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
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
        onResult(PhoneOtpResult.Failed(e.localizedMessage ?: "Failed to send OTP."))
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
      } finally {
        if (isFirebaseAvailable()) {
          FirebaseServices.auth().signOut()
        }
      }
    }
  }

  companion object {
    private const val TAG = "AuthRepository"
  }
}
