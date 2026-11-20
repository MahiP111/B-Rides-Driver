package com.example.ui.screens

import android.app.Activity
import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.FirebaseConfigurationStatus
import com.example.ui.components.FirebaseConfigChecklistDialog
import com.example.ui.components.LanguageToggleChip
import com.example.ui.theme.BrandAmber
import com.example.ui.theme.BrandAmberContainer
import com.example.ui.theme.BrandAmberDark
import com.example.ui.theme.BrandCobalt
import com.example.ui.viewmodel.AuthViewModel

@Composable
fun AuthScreen(
  viewModel: AuthViewModel,
  localizedContext: Context,
  currentLanguage: String,
  onLanguageChanged: (String) -> Unit,
  firebaseConfigStatus: FirebaseConfigurationStatus
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val hostContext = LocalContext.current
  val activity = hostContext as? Activity
  var showSetupGuide by remember { mutableStateOf(false) }

  if (showSetupGuide) {
    FirebaseConfigChecklistDialog(
      status = firebaseConfigStatus,
      onDismiss = { showSetupGuide = false }
    )
  }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background)
      .windowInsetsPadding(WindowInsets.safeDrawing)
      .imePadding(),
    contentAlignment = Alignment.TopCenter
  ) {
    Column(
      modifier = Modifier
        .widthIn(max = 560.dp)
        .fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
      // Hero Banner with Visakhapatnam artwork & language selector
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(230.dp)
      ) {
        Image(
          painter = painterResource(id = R.drawable.img_vizag_hero),
          contentDescription = "B RIDES Visakhapatnam Driver Hero Banner",
          modifier = Modifier.fillMaxSize(),
          contentScale = ContentScale.Crop
        )
        Box(
          modifier = Modifier
            .fillMaxSize()
            .background(
              Brush.verticalGradient(
                colors = listOf(
                  Color.Black.copy(alpha = 0.25f),
                  BrandCobalt.copy(alpha = 0.88f)
                )
              )
            )
        )

        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Surface(
            shape = RoundedCornerShape(50),
            color = BrandAmber
          ) {
            Text(
              text = "B RIDES • VIZAG",
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.Bold,
              color = Color(0xFF1F1300),
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
          }

          LanguageToggleChip(
            currentLang = currentLanguage,
            onSelectLanguage = onLanguageChanged
          )
        }

        Column(
          modifier = Modifier
            .align(Alignment.BottomStart)
            .padding(16.dp)
        ) {
          Text(
            text = localizedContext.getString(R.string.auth_welcome_title),
            style = MaterialTheme.typography.headlineMedium,
            color = Color.White,
            fontWeight = FontWeight.Bold
          )
          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text = localizedContext.getString(R.string.city_region),
            style = MaterialTheme.typography.labelLarge,
            color = Color.White.copy(alpha = 0.9f)
          )
        }
      }

      Column(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
      ) {
        if (!firebaseConfigStatus.isFirebaseInitialized || !firebaseConfigStatus.isMapsApiKeyConfigured) {
          Card(
            colors = CardDefaults.cardColors(containerColor = BrandAmberContainer),
            modifier = Modifier.fillMaxWidth()
          ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.WarningAmber, contentDescription = null, tint = BrandAmberDark)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                  text = localizedContext.getString(R.string.firebase_not_configured_title),
                  style = MaterialTheme.typography.titleMedium,
                  color = BrandAmberDark
                )
              }
              Text(
                text = localizedContext.getString(R.string.firebase_not_configured_body),
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF451A03)
              )
              TextButton(
                onClick = { showSetupGuide = true },
                modifier = Modifier.testTag("open_setup_checklist_button")
              ) {
                Text(localizedContext.getString(R.string.view_setup_guide))
              }
            }
          }
        }

        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
          modifier = Modifier.fillMaxWidth()
        ) {
          Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
          ) {
            Text(
              text = localizedContext.getString(R.string.auth_welcome_subtitle),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (uiState.verificationId == null) {
              OutlinedTextField(
                value = uiState.phoneDigits,
                onValueChange = viewModel::onPhoneChanged,
                label = { Text(localizedContext.getString(R.string.phone_number_label)) },
                placeholder = { Text(localizedContext.getString(R.string.phone_number_hint)) },
                prefix = { Text("+91 ", fontWeight = FontWeight.SemiBold) },
                leadingIcon = { Icon(Icons.Default.PhoneAndroid, contentDescription = null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("phone_number_input")
              )

              Button(
                onClick = {
                  if (activity != null) viewModel.sendOtp(activity, isResend = false)
                },
                enabled = !uiState.isLoading && !uiState.isGoogleSigningIn && uiState.phoneDigits.length == 10 && firebaseConfigStatus.isFirebaseInitialized,
                modifier = Modifier
                  .fillMaxWidth()
                  .height(52.dp)
                  .testTag("send_otp_button")
              ) {
                if (uiState.isLoading) {
                  CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 2.dp
                  )
                } else {
                  Icon(Icons.Default.Sms, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(modifier = Modifier.width(8.dp))
                  Text(localizedContext.getString(R.string.send_otp_cta))
                }
              }
            } else {
              Text(
                text = localizedContext.getString(R.string.otp_sent_message, uiState.e164Phone),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
              )

              OutlinedTextField(
                value = uiState.otpCode,
                onValueChange = viewModel::onOtpChanged,
                label = { Text(localizedContext.getString(R.string.otp_label)) },
                leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("otp_code_input")
              )

              Button(
                onClick = { viewModel.verifyOtp() },
                enabled = !uiState.isLoading && uiState.otpCode.length == 6,
                modifier = Modifier
                  .fillMaxWidth()
                  .height(52.dp)
                  .testTag("verify_otp_button")
              ) {
                if (uiState.isLoading) {
                  CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 2.dp
                  )
                } else {
                  Text(localizedContext.getString(R.string.verify_otp_cta))
                }
              }

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
              ) {
                OutlinedButton(
                  onClick = { viewModel.resetToPhoneEntry() },
                  modifier = Modifier.testTag("change_phone_button")
                ) {
                  Text(localizedContext.getString(R.string.change_phone_cta))
                }
                TextButton(
                  onClick = {
                    if (activity != null) viewModel.sendOtp(activity, isResend = true)
                  },
                  enabled = !uiState.isLoading && uiState.resendCooldownSeconds == 0,
                  modifier = Modifier.testTag("resend_otp_button")
                ) {
                  Text(
                    if (uiState.resendCooldownSeconds > 0) {
                      "${localizedContext.getString(R.string.resend_otp_cta)} (${uiState.resendCooldownSeconds}s)"
                    } else {
                      localizedContext.getString(R.string.resend_otp_cta)
                    }
                  )
                }
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
              HorizontalDivider(modifier = Modifier.weight(1f))
              Text(
                text = localizedContext.getString(R.string.or_divider_label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
              HorizontalDivider(modifier = Modifier.weight(1f))
            }

            OutlinedButton(
              onClick = {
                if (activity != null) viewModel.signInWithGoogle(activity)
              },
              enabled = !uiState.isLoading && !uiState.isGoogleSigningIn && firebaseConfigStatus.isFirebaseInitialized,
              modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("google_sign_in_button")
            ) {
              if (uiState.isGoogleSigningIn) {
                CircularProgressIndicator(
                  modifier = Modifier.size(20.dp),
                  strokeWidth = 2.dp
                )
              } else {
                Icon(Icons.Default.AccountCircle, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                  text = localizedContext.getString(R.string.sign_in_with_google_cta),
                  fontWeight = FontWeight.SemiBold
                )
              }
            }

            if (!uiState.errorMessage.isNullOrBlank()) {
              Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
              ) {
                Text(
                  text = uiState.errorMessage!!,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onErrorContainer,
                  modifier = Modifier.padding(12.dp)
                )
              }
            }
          }
        }
      }
    }
  }
}
