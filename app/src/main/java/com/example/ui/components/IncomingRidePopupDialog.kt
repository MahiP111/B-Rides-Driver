package com.example.ui.components

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.TripOrigin
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.core.AppTimeAndCurrency
import com.example.core.RideAlertPlayer
import com.example.core.RideOfferNotificationHelper
import com.example.domain.model.RideOffer
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SeaBlueBright
import com.example.ui.theme.SeaBlueContainer
import com.example.ui.theme.SeaBlueDeep
import com.example.ui.theme.SeaBluePrimary
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SignalEmerald

/**
 * Full-attention 30-second incoming ride popup overlay shown across all app tabs
 * with looping alert ringtone + vibration, countdown bar, and Accept/Decline actions.
 */
@Composable
fun IncomingRidePopupDialog(
  offer: RideOffer,
  nowEpochSeconds: Long,
  localizedContext: Context,
  isBusy: Boolean,
  onAccept: (String) -> Unit,
  onReject: (String) -> Unit,
  onExpired: (String) -> Unit
) {
  val appContext = LocalContext.current.applicationContext
  val rideKey = offer.rideId.ifBlank { offer.id }

  // Anchor a strict 30-second accept window from first receipt (or server expiresAt if sooner)
  val deadlineEpochSeconds = remember(rideKey) {
    val thirtySecWindow = nowEpochSeconds + 30L
    val serverExpiry = offer.expiresAt?.seconds
    if (serverExpiry != null && serverExpiry > nowEpochSeconds) {
      minOf(serverExpiry, thirtySecWindow)
    } else {
      thirtySecWindow
    }
  }

  val secondsLeft = (deadlineEpochSeconds - nowEpochSeconds).coerceIn(0L, 30L)
  var isMuted by remember(rideKey) { mutableStateOf(false) }
  var expiryTriggered by remember(rideKey) { mutableStateOf(false) }

  val alertPlayer = remember(rideKey) { RideAlertPlayer(appContext) }

  DisposableEffect(rideKey) {
    alertPlayer.startAlert()
    onDispose {
      alertPlayer.stopAlert()
    }
  }

  LaunchedEffect(secondsLeft) {
    if (secondsLeft <= 0L && !expiryTriggered) {
      expiryTriggered = true
      alertPlayer.stopAlert()
      RideOfferNotificationHelper.cancelOfferNotification(appContext, rideKey)
      onExpired(rideKey)
    }
  }

  Dialog(
    onDismissRequest = { /* Keep modal visible until accepted, declined, or 30s expires */ },
    properties = DialogProperties(
      dismissOnBackPress = false,
      dismissOnClickOutside = false,
      usePlatformDefaultWidth = false
    )
  ) {
    Surface(
      shape = RoundedCornerShape(24.dp),
      color = PureWhite,
      tonalElevation = 8.dp,
      shadowElevation = 14.dp,
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 18.dp)
        .testTag("incoming_ride_popup_dialog")
    ) {
      Column {
        // Sea Blue Header with 30-second countdown ring & mute button
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .background(
              Brush.horizontalGradient(
                colors = listOf(SeaBlueDeep, SeaBluePrimary, SeaBlueBright)
              )
            )
            .padding(horizontal = 20.dp, vertical = 18.dp)
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
              modifier = Modifier.weight(1f)
            ) {
              Box(
                modifier = Modifier
                  .size(44.dp)
                  .clip(CircleShape)
                  .background(PureWhite.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
              ) {
                Icon(
                  imageVector = Icons.Default.NotificationsActive,
                  contentDescription = null,
                  tint = PureWhite,
                  modifier = Modifier.size(24.dp)
                )
              }
              Column {
                Text(
                  text = localizedContext.getString(R.string.incoming_ride_title),
                  style = MaterialTheme.typography.titleLarge,
                  fontWeight = FontWeight.Bold,
                  color = PureWhite
                )
                Text(
                  text = "Accept within 30 seconds",
                  style = MaterialTheme.typography.bodySmall,
                  color = PureWhite.copy(alpha = 0.88f)
                )
              }
            }

            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              IconButton(
                onClick = {
                  isMuted = !isMuted
                  alertPlayer.setMuted(isMuted)
                },
                modifier = Modifier.testTag("ride_popup_mute_button")
              ) {
                Icon(
                  imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                  contentDescription = if (isMuted) "Unmute alert sound" else "Mute alert sound",
                  tint = PureWhite
                )
              }

              Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(54.dp)
              ) {
                CircularProgressIndicator(
                  progress = { (secondsLeft.toFloat() / 30f).coerceIn(0f, 1f) },
                  color = PureWhite,
                  trackColor = PureWhite.copy(alpha = 0.28f),
                  strokeWidth = 4.dp,
                  modifier = Modifier.size(54.dp)
                )
                Text(
                  text = "${secondsLeft}s",
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.ExtraBold,
                  color = PureWhite
                )
              }
            }
          }
        }

        LinearProgressIndicator(
          progress = { (secondsLeft.toFloat() / 30f).coerceIn(0f, 1f) },
          color = SeaBlueBright,
          trackColor = SeaBlueContainer,
          modifier = Modifier
            .fillMaxWidth()
            .height(5.dp)
        )

        Column(
          modifier = Modifier.padding(20.dp),
          verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
          // Fare & Trip Metrics Highlight Card
          Surface(
            shape = RoundedCornerShape(16.dp),
            color = SeaBlueContainer,
            modifier = Modifier.fillMaxWidth()
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Column {
                Text(
                  text = localizedContext.getString(R.string.est_fare),
                  style = MaterialTheme.typography.labelMedium,
                  color = SeaBlueDeep
                )
                Text(
                  text = AppTimeAndCurrency.formatInr(offer.estimatedFareInr),
                  style = MaterialTheme.typography.headlineMedium,
                  fontWeight = FontWeight.ExtraBold,
                  color = SeaBluePrimary
                )
              }

              Column(horizontalAlignment = Alignment.End) {
                Surface(shape = RoundedCornerShape(50), color = PureWhite) {
                  Text(
                    text = offer.paymentMethod,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = SeaBlueDeep,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                  )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                  text = "${String.format("%.1f", offer.estimatedDistanceKm)} km • ${offer.estimatedDurationMin} min",
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.SemiBold,
                  color = SeaBlueDeep
                )
              }
            }
          }

          // Pickup & Drop Addresses
          Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            Icon(
              imageVector = Icons.Default.TripOrigin,
              contentDescription = null,
              tint = SignalEmerald,
              modifier = Modifier
                .padding(top = 2.dp)
                .size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = localizedContext.getString(R.string.pickup_label),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
              Text(
                text = offer.pickupAddress,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
              )
            }
          }

          HorizontalDivider(color = SeaBlueContainer)

          Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            Icon(
              imageVector = Icons.Default.LocationOn,
              contentDescription = null,
              tint = SignalCrimson,
              modifier = Modifier
                .padding(top = 2.dp)
                .size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = localizedContext.getString(R.string.drop_label),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
              Text(
                text = offer.dropAddress,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
              )
            }
          }

          Spacer(modifier = Modifier.height(4.dp))

          // Action Buttons
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
          ) {
            OutlinedButton(
              onClick = {
                alertPlayer.stopAlert()
                RideOfferNotificationHelper.cancelOfferNotification(appContext, rideKey)
                onReject(rideKey)
              },
              enabled = !isBusy,
              modifier = Modifier
                .weight(1f)
                .height(54.dp)
                .testTag("popup_reject_ride_button")
            ) {
              Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text(localizedContext.getString(R.string.reject_ride_cta), fontWeight = FontWeight.SemiBold)
            }

            Button(
              onClick = {
                alertPlayer.stopAlert()
                RideOfferNotificationHelper.cancelOfferNotification(appContext, rideKey)
                onAccept(rideKey)
              },
              enabled = !isBusy && secondsLeft > 0L,
              colors = ButtonDefaults.buttonColors(containerColor = SeaBluePrimary),
              modifier = Modifier
                .weight(1.4f)
                .height(54.dp)
                .testTag("popup_accept_ride_button")
            ) {
              Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(20.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = localizedContext.getString(R.string.accept_ride_cta),
                fontWeight = FontWeight.Bold
              )
            }
          }
        }
      }
    }
  }
}
