package com.example.service

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.example.BRidesDriverApp
import com.example.MainActivity
import com.example.R
import com.example.core.RideOfferNotificationHelper
import com.example.data.repository.DriverRepository
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class BRidesMessagingService : FirebaseMessagingService() {

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  override fun onNewToken(token: String) {
    super.onNewToken(token)
    val repo = DriverRepository(applicationContext)
    scope.launch {
      repo.syncFcmToken(token)
    }
  }

  override fun onMessageReceived(message: RemoteMessage) {
    super.onMessageReceived(message)
    val category = (message.data["category"] ?: "RIDE").uppercase()
    val rideId = message.data["rideId"].orEmpty()

    // Instant dismissal across all remaining drivers when the first driver accepts or customer cancels
    if (category == "RIDE_CANCELLED" || category == "RIDE_TAKEN" || category == "RIDE_EXPIRED") {
      if (rideId.isNotBlank()) {
        RideOfferNotificationHelper.cancelOfferNotification(applicationContext, rideId)
      }
      return
    }

    val title = message.notification?.title ?: message.data["title"] ?: getString(R.string.incoming_ride_title)
    val body = message.notification?.body ?: message.data["body"] ?: "New update on B RIDES Driver"

    if (category == "RIDE" || rideId.isNotBlank()) {
      val effectiveRideId = rideId.ifBlank { "ride_${System.currentTimeMillis()}" }
      val round = message.data["broadcastRound"] ?: "1"
      val expiresSec = message.data["expiresAtSec"] ?: System.currentTimeMillis().toString()
      RideOfferNotificationHelper.showIncomingRideNotification(
        context = applicationContext,
        rideId = effectiveRideId,
        title = title,
        body = body,
        timeoutMs = RideOfferNotificationHelper.OFFER_WINDOW_MS,
        instanceKey = "${effectiveRideId}_r${round}_${expiresSec}"
      )
      return
    }

    val intent = Intent(this, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val pendingIntent = PendingIntent.getActivity(
      this,
      0,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val notification = NotificationCompat.Builder(this, BRidesDriverApp.CHANNEL_ACCOUNT_ALERTS)
      .setSmallIcon(R.mipmap.ic_launcher)
      .setContentTitle(title)
      .setContentText(body)
      .setPriority(NotificationCompat.PRIORITY_HIGH)
      .setAutoCancel(true)
      .setContentIntent(pendingIntent)
      .build()

    val manager = getSystemService(NotificationManager::class.java)
    try {
      manager?.notify(System.currentTimeMillis().toInt(), notification)
    } catch (_: SecurityException) {
    }
  }
}
