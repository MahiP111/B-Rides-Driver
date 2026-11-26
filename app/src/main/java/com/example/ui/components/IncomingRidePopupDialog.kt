package com.example.ui.components

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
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
 * Full-attention 15-second incoming ride popup overlay shown across all app tabs:
 * - Displays 1 order or ALL simultaneous nearby orders in a scrollable picker so the
 *   driver can choose whichever order they want to accept.
 * - Plays B RIDES' custom ride dispatch alert tone + vibration until accepted, declined,
 *   muted, or taken by another driver.
 * - After 15 seconds without acceptance, triggers [onOfferCycleTimeout] so any still-unassigned
 *   order automatically re-alerts nearby drivers on the next 15-second round.
 * - The instant another driver accepts an order first, Firestore removes it from [offers]
 *   and the card (or entire dialog) vanishes immediately.
 */
@Composable
fun IncomingRidePopupDialog(
  offers: List<RideOffer>,
  nowEpochSeconds: Long,
  localizedContext: Context,
  isBusy: Boolean,
  onAccept: (RideOffer) -> Unit,
  onReject: (RideOffer) -> Unit,
  onOfferCycleTimeout: (RideOffer) -> Unit
) {
  if (offers.isEmpty()) return

  val appContext = LocalContext.current.applicationContext
  val windowSec = RideOfferNotificationHelper.OFFER_WINDOW_SECONDS

  // Anchor a 15-second local countdown deadline per active offer cycle
  val deadlinesByRideId = remember { mutableStateMapOf<String, Pair<String, Long>>() }
  val timedOutKeys = remember { mutableStateMapOf<String, Boolean>() }

  val currentRideIds = remember(offers) { offers.map { it.effectiveRideId() }.toSet() }
  LaunchedEffect(currentRideIds) {
    // Prune offers that disappeared (accepted by another driver, cancelled, or cooled down)
    val stale = deadlinesByRideId.keys.filter { it !in currentRideIds }
    stale.forEach { rideId ->
      deadlinesByRideId.remove(rideId)
      timedOutKeys.remove(rideId)
    }
  }

  // Ensure every visible offer has an anchored 15-second deadline
  offers.forEach { offer ->
    val rideId = offer.effectiveRideId()
    val instanceKey = offer.offerInstanceKey()
    val existing = deadlinesByRideId[rideId]
    if (existing == null || existing.first != instanceKey) {
      val serverExpiry = offer.expiresAt?.seconds
      val targetDeadline = if (serverExpiry != null && serverExpiry > nowEpochSeconds) {
        minOf(serverExpiry, nowEpochSeconds + windowSec)
      } else {
        nowEpochSeconds + windowSec
      }
      deadlinesByRideId[rideId] = instanceKey to targetDeadline
      timedOutKeys.remove(rideId)
    }
  }

  var isMuted by remember { mutableStateOf(false) }
  val alertPlayer = remember { RideAlertPlayer(appContext) }

  // Restart alert sound when a brand-new order or rebroadcast round arrives (if not muted)
  val offerSetSignature = remember(offers) { offers.joinToString("|") { it.offerInstanceKey() } }
  LaunchedEffect(offerSetSignature, isMuted) {
    if (!isMuted && offers.isNotEmpty()) {
      alertPlayer.startAlert()
    }
  }

  DisposableEffect(Unit) {
    onDispose {
      alertPlayer.stopAlert()
    }
  }

  // Trigger 15-second cycle timeout individually for each unaccepted offer
  LaunchedEffect(nowEpochSeconds, offerSetSignature) {
    offers.forEach { offer ->
      val rideId = offer.effectiveRideId()
      val deadline = deadlinesByRideId[rideId]?.second ?: (nowEpochSeconds + windowSec)
      val remaining = deadline - nowEpochSeconds
      if (remaining <= 0L && timedOutKeys[rideId] != true) {
        timedOutKeys[rideId] = true
        RideOfferNotificationHelper.cancelOfferNotification(appContext, rideId)
        deadlinesByRideId.remove(rideId)
        onOfferCycleTimeout(offer)
      }
    }
  }

  val isMultiOrder = offers.size > 1
  val topOffer = offers.first()
  val topSecondsLeft = ((deadlinesByRideId[topOffer.effectiveRideId()]?.second ?: (nowEpochSeconds + windowSec)) - nowEpochSeconds)
    .coerceIn(0L, windowSec)

  Dialog(
    onDismissRequest = { /* Keep modal visible until accepted, declined, taken by another driver, or 15s cycle ends */ },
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
        .padding(horizontal = 16.dp)
        .testTag("incoming_ride_popup_dialog")
    ) {
      Column {
        // Sea Blue Header with order count, mute button, and 15s ring (for single order)
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .background(
              Brush.horizontalGradient(
                colors = listOf(SeaBlueDeep, SeaBluePrimary, SeaBlueBright)
              )
            )
            .padding(horizontal = 18.dp, vertical = 16.dp)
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
                  .size(42.dp)
                  .clip(CircleShape)
                  .background(PureWhite.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
              ) {
                Icon(
                  imageVector = Icons.Default.NotificationsActive,
                  contentDescription = null,
                  tint = PureWhite,
                  modifier = Modifier.size(22.dp)
                )
              }
              Column {
                Text(
                  text = if (isMultiOrder) {
                    "${offers.size} Nearby Ride Requests"
                  } else {
                    localizedContext.getString(R.string.incoming_ride_title)
                  },
                  style = MaterialTheme.typography.titleLarge,
                  fontWeight = FontWeight.Bold,
                  color = PureWhite
                )
                Text(
                  text = if (isMultiOrder) {
                    "Pick any ride you want • First to accept wins"
                  } else {
                    val roundLabel = if (topOffer.broadcastRound > 1) " • Re-alert #${topOffer.broadcastRound}" else ""
                    "15s to accept • First to accept wins$roundLabel"
                  },
                  style = MaterialTheme.typography.bodySmall,
                  color = PureWhite.copy(alpha = 0.90f)
                )
              }
            }

            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp)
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

              if (!isMultiOrder) {
                Box(
                  contentAlignment = Alignment.Center,
                  modifier = Modifier.size(50.dp)
                ) {
                  CircularProgressIndicator(
                    progress = { (topSecondsLeft.toFloat() / windowSec.toFloat()).coerceIn(0f, 1f) },
                    color = PureWhite,
                    trackColor = PureWhite.copy(alpha = 0.28f),
                    strokeWidth = 4.dp,
                    modifier = Modifier.size(50.dp)
                  )
                  Text(
                    text = "${topSecondsLeft}s",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = PureWhite
                  )
                }
              }
            }
          }
        }

        if (!isMultiOrder) {
          LinearProgressIndicator(
            progress = { (topSecondsLeft.toFloat() / windowSec.toFloat()).coerceIn(0f, 1f) },
            color = SeaBlueBright,
            trackColor = SeaBlueContainer,
            modifier = Modifier
              .fillMaxWidth()
              .height(5.dp)
          )

          SingleRideOfferBody(
            offer = topOffer,
            secondsLeft = topSecondsLeft,
            localizedContext = localizedContext,
            isBusy = isBusy,
            onAccept = {
              alertPlayer.stopAlert()
              RideOfferNotificationHelper.cancelAllOfferNotifications(appContext)
              onAccept(topOffer)
            },
            onReject = {
              RideOfferNotificationHelper.cancelOfferNotification(appContext, topOffer.effectiveRideId())
              if (offers.size <= 1) alertPlayer.stopAlert()
              onReject(topOffer)
            }
          )
        } else {
          // Multi-order picker: all nearby available orders listed so the driver can accept any one
          LazyColumn(
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(max = 500.dp)
              .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
          ) {
            items(offers, key = { it.effectiveRideId() }) { offer ->
              val rideId = offer.effectiveRideId()
              val secsLeft = ((deadlinesByRideId[rideId]?.second ?: (nowEpochSeconds + windowSec)) - nowEpochSeconds)
                .coerceIn(0L, windowSec)
              MultiRideOfferItemCard(
                offer = offer,
                secondsLeft = secsLeft,
                windowSec = windowSec,
                localizedContext = localizedContext,
                isBusy = isBusy,
                onAccept = {
                  alertPlayer.stopAlert()
                  RideOfferNotificationHelper.cancelAllOfferNotifications(appContext)
                  onAccept(offer)
                },
                onReject = {
                  RideOfferNotificationHelper.cancelOfferNotification(appContext, rideId)
                  onReject(offer)
                }
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun SingleRideOfferBody(
  offer: RideOffer,
  secondsLeft: Long,
  localizedContext: Context,
  isBusy: Boolean,
  onAccept: () -> Unit,
  onReject: () -> Unit
) {
  Column(
    modifier = Modifier.padding(20.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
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

    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      Icon(
        imageVector = Icons.Default.TripOrigin,
        contentDescription = null,
        tint = SignalEmerald,
        modifier = Modifier.padding(top = 2.dp).size(20.dp)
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

    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      Icon(
        imageVector = Icons.Default.LocationOn,
        contentDescription = null,
        tint = SignalCrimson,
        modifier = Modifier.padding(top = 2.dp).size(20.dp)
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

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
      OutlinedButton(
        onClick = onReject,
        enabled = !isBusy,
        modifier = Modifier.weight(1f).height(52.dp).testTag("popup_reject_ride_button")
      ) {
        Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(localizedContext.getString(R.string.reject_ride_cta), fontWeight = FontWeight.SemiBold)
      }

      Button(
        onClick = onAccept,
        enabled = !isBusy && secondsLeft > 0L,
        colors = ButtonDefaults.buttonColors(containerColor = SeaBluePrimary),
        modifier = Modifier.weight(1.4f).height(52.dp).testTag("popup_accept_ride_button")
      ) {
        Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(localizedContext.getString(R.string.accept_ride_cta), fontWeight = FontWeight.Bold)
      }
    }
  }
}

@Composable
private fun MultiRideOfferItemCard(
  offer: RideOffer,
  secondsLeft: Long,
  windowSec: Long,
  localizedContext: Context,
  isBusy: Boolean,
  onAccept: () -> Unit,
  onReject: () -> Unit
) {
  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = PureWhite),
    border = BorderStroke(1.2.dp, SeaBlueContainer),
    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("popup_multi_offer_card_${offer.effectiveRideId()}")
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Text(
            text = AppTimeAndCurrency.formatInr(offer.estimatedFareInr),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.ExtraBold,
            color = SeaBluePrimary
          )
          Surface(shape = RoundedCornerShape(50), color = SeaBlueContainer) {
            Text(
              text = "${offer.paymentMethod} • ${String.format("%.1f", offer.estimatedDistanceKm)} km",
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.SemiBold,
              color = SeaBlueDeep,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
            )
          }
        }

        Surface(shape = RoundedCornerShape(50), color = SeaBluePrimary) {
          Text(
            text = "${secondsLeft}s",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = PureWhite,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
          )
        }
      }

      LinearProgressIndicator(
        progress = { (secondsLeft.toFloat() / windowSec.toFloat()).coerceIn(0f, 1f) },
        color = SeaBlueBright,
        trackColor = SeaBlueContainer,
        modifier = Modifier.fillMaxWidth().height(4.dp)
      )

      Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(Icons.Default.TripOrigin, contentDescription = null, tint = SignalEmerald, modifier = Modifier.padding(top = 2.dp).size(16.dp))
        Text(
          text = offer.pickupAddress,
          style = MaterialTheme.typography.bodySmall,
          fontWeight = FontWeight.SemiBold,
          maxLines = 2
        )
      }

      Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(Icons.Default.LocationOn, contentDescription = null, tint = SignalCrimson, modifier = Modifier.padding(top = 2.dp).size(16.dp))
        Text(
          text = offer.dropAddress,
          style = MaterialTheme.typography.bodySmall,
          maxLines = 2
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        OutlinedButton(
          onClick = onReject,
          enabled = !isBusy,
          modifier = Modifier.weight(0.9f).height(44.dp).testTag("popup_reject_${offer.effectiveRideId()}")
        ) {
          Text(localizedContext.getString(R.string.reject_ride_cta), style = MaterialTheme.typography.labelLarge)
        }
        Button(
          onClick = onAccept,
          enabled = !isBusy && secondsLeft > 0L,
          colors = ButtonDefaults.buttonColors(containerColor = SeaBluePrimary),
          modifier = Modifier.weight(1.4f).height(44.dp).testTag("popup_accept_${offer.effectiveRideId()}")
        ) {
          Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(localizedContext.getString(R.string.accept_ride_cta), fontWeight = FontWeight.Bold)
        }
      }
    }
  }
}
