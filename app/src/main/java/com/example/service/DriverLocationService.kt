package com.example.service

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.BRidesDriverApp
import com.example.R
import com.example.core.FirebaseServices
import com.example.core.LocationTracker
import com.example.core.RideOfferNotificationHelper
import com.example.data.repository.DriverRepository
import com.example.data.repository.RideRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.time.Instant

class DriverLocationService : Service() {
  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var trackingJob: Job? = null
  private var offerMonitorJob: Job? = null
  private var activeNotifiedOfferIds: Set<String> = emptySet()

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP) {
      stopSelf()
      return START_NOT_STICKY
    }

    val notification = buildShiftNotification()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      startForeground(
        NOTIFICATION_ID,
        notification,
        ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
      )
    } else {
      startForeground(NOTIFICATION_ID, notification)
    }

    startTracking()
    startRideOfferMonitor()
    return START_STICKY
  }

  private fun startTracking() {
    if (trackingJob?.isActive == true) return
    val tracker = LocationTracker(applicationContext)
    val driverRepo = DriverRepository(applicationContext)
    trackingJob = serviceScope.launch {
      tracker.observeLocationUpdates(
        intervalMs = 4000L,
        minIntervalMs = 2000L,
        minDistanceMeters = 4f
      )
        .catch { e -> Log.w(TAG, "Location tracking stopped: ${e.message}") }
        .collect { point ->
          driverRepo.updateDriverLocation(point.latitude, point.longitude, point.bearing)
        }
    }
  }

  /**
   * Monitors ALL incoming pending ride offers in real time while the driver is online & idle:
   * - Fires a 15-second heads-up sound notification for every nearby order (including simultaneous orders).
   * - Re-alerts cleanly when an unaccepted order is rebroadcast with a new round/expiry.
   * - Immediately cancels notifications for any order accepted by another driver, cancelled,
   *   or when this driver accepts an active ride.
   */
  private fun startRideOfferMonitor() {
    if (offerMonitorJob?.isActive == true) return
    val uid = try {
      FirebaseServices.auth().currentUser?.uid
    } catch (_: Exception) {
      null
    } ?: return

    val rideRepo = RideRepository(applicationContext)
    val driverRepo = DriverRepository(applicationContext)
    offerMonitorJob = serviceScope.launch {
      combine(
        driverRepo.observeDriverProfile(uid),
        rideRepo.observePendingRideOffers(uid)
      ) { profile, offers -> profile to offers }
        .catch { e -> Log.w(TAG, "Background ride offer monitor stopped: ${e.message}") }
        .collect { (profile, offers) ->
          val canReceiveOffers = profile != null && profile.online && profile.activeRideId.isNullOrBlank()
          if (!canReceiveOffers) {
            RideOfferNotificationHelper.cancelAllOfferNotifications(applicationContext)
            activeNotifiedOfferIds = emptySet()
            return@collect
          }

          val nowSec = Instant.now().epochSecond
          val validPending = offers.filter { offer ->
            offer.status == "PENDING" &&
              (offer.expiresAt == null || offer.expiresAt.seconds > nowSec)
          }

          val currentIds = validPending
            .map { it.effectiveRideId() }
            .filter { it.isNotBlank() }
            .toSet()

          // Immediately dismiss notifications for offers taken by another driver, cancelled, or expired
          (activeNotifiedOfferIds - currentIds).forEach { staleId ->
            RideOfferNotificationHelper.cancelOfferNotification(applicationContext, staleId)
          }

          // Pop heads-up custom alert sound notification for every new or rebroadcast nearby order
          validPending.forEach { offer ->
            val remainingMs = offer.expiresAt?.let { ts ->
              ((ts.seconds - nowSec) * 1000L).coerceIn(3_000L, RideOfferNotificationHelper.OFFER_WINDOW_MS)
            } ?: RideOfferNotificationHelper.OFFER_WINDOW_MS
            RideOfferNotificationHelper.showIncomingRideOffer(applicationContext, offer, remainingMs)
          }

          activeNotifiedOfferIds = currentIds
        }
    }
  }

  private fun buildShiftNotification(): Notification {
    return NotificationCompat.Builder(this, BRidesDriverApp.CHANNEL_SHIFT_LOCATION)
      .setContentTitle(getString(R.string.app_name))
      .setContentText("Online in Visakhapatnam — Listening for nearby ride requests")
      .setSmallIcon(R.mipmap.ic_launcher)
      .setOngoing(true)
      .build()
  }

  override fun onDestroy() {
    trackingJob?.cancel()
    offerMonitorJob?.cancel()
    RideOfferNotificationHelper.cancelAllOfferNotifications(applicationContext)
    activeNotifiedOfferIds = emptySet()
    serviceScope.cancel()
    super.onDestroy()
  }

  companion object {
    private const val TAG = "DriverLocationService"
    private const val NOTIFICATION_ID = 4001
    private const val ACTION_START = "com.example.action.START_SHIFT_LOCATION"
    private const val ACTION_STOP = "com.example.action.STOP_SHIFT_LOCATION"

    fun start(context: Context) {
      val intent = Intent(context, DriverLocationService::class.java).apply {
        action = ACTION_START
      }
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
      } else {
        context.startService(intent)
      }
    }

    fun stop(context: Context) {
      val intent = Intent(context, DriverLocationService::class.java).apply {
        action = ACTION_STOP
      }
      context.stopService(intent)
    }
  }
}
