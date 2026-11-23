package com.example.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.domain.model.RideOffer
import java.util.Collections

/**
 * Posts high-importance heads-up popup notifications with alert sound, vibration,
 * Accept/Decline actions, and a 30-second auto-expiry timeout so online drivers get
 * alerted whether the app is open or minimized.
 */
object RideOfferNotificationHelper {

  const val CHANNEL_RIDE_OFFER_ALERTS = "brides_ride_offers_alert_v2"
  const val EXTRA_RIDE_OFFER_ID = "extra_ride_offer_id"
  const val EXTRA_RIDE_OFFER_ACTION = "extra_ride_offer_action"
  const val ACTION_OPEN_OFFER = "OPEN"
  const val ACTION_ACCEPT_OFFER = "ACCEPT"
  const val ACTION_DECLINE_OFFER = "DECLINE"

  const val OFFER_WINDOW_MS = 30_000L

  private val alertedOfferIds: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())

  fun ensureRideAlertChannel(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val manager = context.getSystemService(NotificationManager::class.java) ?: return
    val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
      ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

    val audioAttrs = AudioAttributes.Builder()
      .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
      .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
      .build()

    val channel = NotificationChannel(
      CHANNEL_RIDE_OFFER_ALERTS,
      "Incoming Ride Requests (Sound Alert)",
      NotificationManager.IMPORTANCE_HIGH
    ).apply {
      description = "Urgent 30-second incoming ride requests with alert sound and popup banner"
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
    val rideKey = offer.rideId.ifBlank { offer.id }
    if (rideKey.isBlank()) return
    if (!alertedOfferIds.add(rideKey)) return

    val fareText = AppTimeAndCurrency.formatInr(offer.estimatedFareInr)
    val distText = String.format("%.1f km", offer.estimatedDistanceKm)
    val title = "New Ride Request • $fareText (${offer.paymentMethod})"
    val body = "Pickup: ${offer.pickupAddress}\nDrop: ${offer.dropAddress} • $distText (30s to accept)"

    showIncomingRideNotification(
      context = context,
      rideId = rideKey,
      title = title,
      body = body,
      timeoutMs = remainingMs.coerceIn(5_000L, OFFER_WINDOW_MS)
    )
  }

  fun showIncomingRideNotification(
    context: Context,
    rideId: String,
    title: String,
    body: String,
    timeoutMs: Long = OFFER_WINDOW_MS
  ) {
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

    val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
      ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

    val notification = NotificationCompat.Builder(context, CHANNEL_RIDE_OFFER_ALERTS)
      .setSmallIcon(R.mipmap.ic_launcher)
      .setContentTitle(title)
      .setContentText(body)
      .setStyle(NotificationCompat.BigTextStyle().bigText(body))
      .setPriority(NotificationCompat.PRIORITY_MAX)
      .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
      .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
      .setSound(soundUri)
      .setVibrate(longArrayOf(0L, 450L, 250L, 450L, 250L, 450L))
      .setTimeoutAfter(timeoutMs.coerceIn(5_000L, OFFER_WINDOW_MS))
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
    alertedOfferIds.remove(rideId)
    val manager = context.getSystemService(NotificationManager::class.java)
    manager?.cancel(notificationIdFor(rideId))
  }

  fun clearAlerted(rideId: String) {
    alertedOfferIds.remove(rideId)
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
