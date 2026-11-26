package com.example.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.domain.model.RideOffer
import java.util.concurrent.ConcurrentHashMap

/**
 * Posts high-importance heads-up popup notifications with B RIDES' dedicated custom alert tone,
 * vibration, Accept/Decline actions, and a 15-second auto-expiry timeout so online drivers get
 * alerted for all simultaneous nearby orders whether the app is open or minimized.
 *
 * Tracks each offer by its broadcast instance key so unaccepted rides re-alert cleanly on
 * subsequent 15-second broadcast rounds, and cancels immediately across all remaining drivers
 * once any driver accepts.
 */
object RideOfferNotificationHelper {

  private const val LEGACY_CHANNEL_RIDE_OFFER_ALERTS_V2 = "brides_ride_offers_alert_v2"
  const val CHANNEL_RIDE_OFFER_ALERTS = "brides_ride_offers_alert_v3"
  private const val GROUP_KEY_RIDE_OFFERS = "com.example.group.INCOMING_RIDE_OFFERS"

  const val EXTRA_RIDE_OFFER_ID = "extra_ride_offer_id"
  const val EXTRA_RIDE_OFFER_ACTION = "extra_ride_offer_action"
  const val ACTION_OPEN_OFFER = "OPEN"
  const val ACTION_ACCEPT_OFFER = "ACCEPT"
  const val ACTION_DECLINE_OFFER = "DECLINE"

  const val OFFER_WINDOW_SECONDS = 15L
  const val OFFER_WINDOW_MS = 15_000L

  // Maps rideId -> last alerted offerInstanceKey (allows re-alerting when rebroadcastRound/expiresAt refreshes)
  private val alertedOfferKeys = ConcurrentHashMap<String, String>()

  fun rideAlertSoundUri(context: Context): Uri =
    Uri.parse("${ContentResolver.SCHEME_ANDROID_RESOURCE}://${context.packageName}/${R.raw.ride_alert_tone}")

  fun ensureRideAlertChannel(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val manager = context.getSystemService(NotificationManager::class.java) ?: return
    // Remove previous phone-ringtone channel so Android uses the custom ride alert tone channel cleanly
    manager.deleteNotificationChannel(LEGACY_CHANNEL_RIDE_OFFER_ALERTS_V2)

    val soundUri = rideAlertSoundUri(context)
    val audioAttrs = AudioAttributes.Builder()
      .setUsage(AudioAttributes.USAGE_NOTIFICATION)
      .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
      .build()

    val channel = NotificationChannel(
      CHANNEL_RIDE_OFFER_ALERTS,
      "Incoming Ride Alerts",
      NotificationManager.IMPORTANCE_HIGH
    ).apply {
      description = "Urgent 15-second incoming ride requests with custom B RIDES alert tone and popup banner"
      enableVibration(true)
      vibrationPattern = longArrayOf(0L, 450L, 250L, 450L, 250L, 450L)
      setSound(soundUri, audioAttrs)
      lockscreenVisibility = Notification.VISIBILITY_PUBLIC
      setBypassDnd(false)
    }
    manager.createNotificationChannel(channel)
  }

  fun showIncomingRideOffer(
    context: Context,
    offer: RideOffer,
    remainingMs: Long = OFFER_WINDOW_MS
  ) {
    val rideKey = offer.effectiveRideId()
    if (rideKey.isBlank()) return
    val instanceKey = offer.offerInstanceKey()
    if (alertedOfferKeys[rideKey] == instanceKey) return
    alertedOfferKeys[rideKey] = instanceKey

    val fareText = AppTimeAndCurrency.formatInr(offer.estimatedFareInr)
    val distText = String.format("%.1f km", offer.estimatedDistanceKm)
    val roundSuffix = if (offer.broadcastRound > 1) " • Retry #${offer.broadcastRound}" else ""
    val title = "New Ride • $fareText (${offer.paymentMethod})$roundSuffix"
    val body = "Pickup: ${offer.pickupAddress}\nDrop: ${offer.dropAddress} • $distText (15s to accept)"

    showIncomingRideNotification(
      context = context,
      rideId = rideKey,
      title = title,
      body = body,
      timeoutMs = remainingMs.coerceIn(3_000L, OFFER_WINDOW_MS),
      instanceKey = instanceKey
    )
  }

  fun showIncomingRideNotification(
    context: Context,
    rideId: String,
    title: String,
    body: String,
    timeoutMs: Long = OFFER_WINDOW_MS,
    instanceKey: String? = null
  ) {
    if (rideId.isBlank()) return
    if (instanceKey != null) {
      alertedOfferKeys[rideId] = instanceKey
    }
    ensureRideAlertChannel(context)
    val notificationId = notificationIdFor(rideId)

    val openIntent = buildMainActivityIntent(context, rideId, ACTION_OPEN_OFFER)
    val openPendingIntent = PendingIntent.getActivity(
      context,
      notificationId,
      openIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val acceptPendingIntent = PendingIntent.getActivity(
      context,
      notificationId + 1,
      buildMainActivityIntent(context, rideId, ACTION_ACCEPT_OFFER),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val declinePendingIntent = PendingIntent.getActivity(
      context,
      notificationId + 2,
      buildMainActivityIntent(context, rideId, ACTION_DECLINE_OFFER),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val soundUri = rideAlertSoundUri(context)

    val notification = NotificationCompat.Builder(context, CHANNEL_RIDE_OFFER_ALERTS)
      .setSmallIcon(R.mipmap.ic_launcher)
      .setContentTitle(title)
      .setContentText(body)
      .setStyle(NotificationCompat.BigTextStyle().bigText(body))
      .setPriority(NotificationCompat.PRIORITY_MAX)
      .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
      .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
      .setGroup(GROUP_KEY_RIDE_OFFERS)
      .setSound(soundUri)
      .setVibrate(longArrayOf(0L, 450L, 250L, 450L, 250L, 450L))
      .setTimeoutAfter(timeoutMs.coerceIn(3_000L, OFFER_WINDOW_MS))
      .setAutoCancel(true)
      .setOnlyAlertOnce(false)
      .setContentIntent(openPendingIntent)
      .addAction(0, context.getString(R.string.accept_ride_cta), acceptPendingIntent)
      .addAction(0, context.getString(R.string.reject_ride_cta), declinePendingIntent)
      .build()

    val manager = context.getSystemService(NotificationManager::class.java)
    try {
      manager?.notify(notificationId, notification)
    } catch (_: SecurityException) {
      // POST_NOTIFICATIONS not granted yet on Android 13+
    }
  }

  fun cancelOfferNotification(context: Context, rideId: String) {
    if (rideId.isBlank()) return
    alertedOfferKeys.remove(rideId)
    val manager = context.getSystemService(NotificationManager::class.java)
    manager?.cancel(notificationIdFor(rideId))
  }

  fun cancelAllOfferNotifications(context: Context) {
    val manager = context.getSystemService(NotificationManager::class.java)
    val keys = alertedOfferKeys.keys.toList()
    alertedOfferKeys.clear()
    keys.forEach { rideId ->
      manager?.cancel(notificationIdFor(rideId))
    }
  }

  fun clearAlerted(rideId: String) {
    alertedOfferKeys.remove(rideId)
  }

  private fun buildMainActivityIntent(context: Context, rideId: String, action: String): Intent {
    return Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or
        Intent.FLAG_ACTIVITY_CLEAR_TOP or
        Intent.FLAG_ACTIVITY_NEW_TASK
      putExtra(EXTRA_RIDE_OFFER_ID, rideId)
      putExtra(EXTRA_RIDE_OFFER_ACTION, action)
    }
  }

  private fun notificationIdFor(rideId: String): Int =
    6000 + (rideId.hashCode() and 0x0FFF)
}
