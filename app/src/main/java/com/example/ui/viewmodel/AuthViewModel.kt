package com.example.ui.viewmodel

import android.app.Activity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.repository.AuthRepository
import com.example.data.repository.GoogleSignInOutcome
import com.example.data.repository.PhoneOtpResult
import com.google.firebase.auth.PhoneAuthProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AuthUiState(
  val phoneDigits: String = "",
  val otpCode: String = "",
  val verificationId: String? = null,
  val resendToken: PhoneAuthProvider.ForceResendingToken? = null,
  val resendCooldownSeconds: Int = 0,
  val isLoading: Boolean = false,
  val isGoogleSigningIn: Boolean = false,
  val errorMessage: String? = null,
  val infoMessage: String? = null
) {
  val e164Phone: String
    get() = "+91${phoneDigits.filter { it.isDigit() }}"
}

class AuthViewModel(
  private val authRepository: AuthRepository
) : ViewModel() {

  private val _uiState = MutableStateFlow(AuthUiState())
  val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()
  private var cooldownJob: Job? = null

  fun onPhoneChanged(input: String) {
    val digitsOnly = input.filter { it.isDigit() }.take(10)
    _uiState.update { it.copy(phoneDigits = digitsOnly, errorMessage = null) }
  }

  fun onOtpChanged(input: String) {
    val digitsOnly = input.filter { it.isDigit() }.take(6)
    _uiState.update { it.copy(otpCode = digitsOnly, errorMessage = null) }
  }

  fun signInWithGoogle(activity: Activity) {
    if (_uiState.value.isLoading || _uiState.value.isGoogleSigningIn) return
    _uiState.update { it.copy(isGoogleSigningIn = true, errorMessage = null, infoMessage = null) }
    viewModelScope.launch {
      when (val outcome = authRepository.signInWithGoogle(activity)) {
        is GoogleSignInOutcome.Success -> {
          _uiState.update { it.copy(isGoogleSigningIn = false, errorMessage = null) }
        }
        is GoogleSignInOutcome.Cancelled -> {
          _uiState.update { it.copy(isGoogleSigningIn = false) }
        }
        is GoogleSignInOutcome.Failed -> {
          _uiState.update { it.copy(isGoogleSigningIn = false, errorMessage = outcome.message) }
        }
      }
    }
  }

  fun sendOtp(activity: Activity, isResend: Boolean = false) {
    val state = _uiState.value
    if (isResend && state.resendCooldownSeconds > 0) return
    if (state.phoneDigits.length != 10) {
      _uiState.update { it.copy(errorMessage = "Enter a valid 10-digit Indian mobile number.") }
      return
    }
    _uiState.update { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }

    authRepository.sendPhoneOtp(
      activity = activity,
      e164PhoneNumber = state.e164Phone,
      resendToken = if (isResend) state.resendToken else null
    ) { result ->
      when (result) {
        is PhoneOtpResult.CodeSent -> {
          _uiState.update {
            it.copy(
              isLoading = false,
              verificationId = result.verificationId,
              resendToken = result.resendToken,
              infoMessage = "OTP sent to ${state.e164Phone}"
            )
          }
          startResendCooldown()
        }
        is PhoneOtpResult.AutoVerified -> {
          cooldownJob?.cancel()
          _uiState.update {
            it.copy(isLoading = false, resendCooldownSeconds = 0, infoMessage = null, errorMessage = null)
          }
        }
        is PhoneOtpResult.Failed -> {
          _uiState.update { it.copy(isLoading = false, errorMessage = result.message) }
        }
      }
    }
  }

  private fun startResendCooldown() {
    cooldownJob?.cancel()
    cooldownJob = viewModelScope.launch {
      for (sec in 60 downTo 1) {
        _uiState.update { it.copy(resendCooldownSeconds = sec) }
        delay(1000L)
      }
      _uiState.update { it.copy(resendCooldownSeconds = 0) }
    }
  }

  fun verifyOtp() {
    val state = _uiState.value
    val vid = state.verificationId
    if (vid.isNullOrBlank()) {
      _uiState.update { it.copy(errorMessage = "Request an OTP first.") }
      return
    }
    if (state.otpCode.length != 6) {
      _uiState.update { it.copy(errorMessage = "Enter the 6-digit OTP received via SMS.") }
      return
    }

    _uiState.update { it.copy(isLoading = true, errorMessage = null) }
    viewModelScope.launch {
      val res = authRepository.verifyOtpCode(vid, state.otpCode)
      res.onSuccess {
        cooldownJob?.cancel()
        _uiState.update { it.copy(isLoading = false, resendCooldownSeconds = 0) }
      }.onFailure { err ->
        _uiState.update {
          it.copy(
            isLoading = false,
            errorMessage = err.localizedMessage ?: "Invalid or expired OTP."
          )
        }
      }
    }
  }

  fun resetToPhoneEntry() {
    cooldownJob?.cancel()
    _uiState.update {
      it.copy(
        otpCode = "",
        verificationId = null,
        resendCooldownSeconds = 0,
        errorMessage = null,
        infoMessage = null
      )
    }
  }

  fun clearError() {
    _uiState.update { it.copy(errorMessage = null) }
  }
}
