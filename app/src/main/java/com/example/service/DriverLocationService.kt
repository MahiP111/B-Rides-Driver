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
import com.example.core.LocationTracker
import com.example.data.repository.DriverRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

class DriverLocationService : Service() {
  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var trackingJob: Job? = null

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
    return START_STICKY
  }

  private fun startTracking() {
    if (trackingJob?.isActive == true) return
    val tracker = LocationTracker(applicationContext)
    val driverRepo = DriverRepository(applicationContext)
    trackingJob = serviceScope.launch {
      tracker.observeLocationUpdates(intervalMs = 8000L)
        .catch { e -> Log.w(TAG, "Location tracking stopped: ${e.message}") }
        .collect { point ->
          driverRepo.updateDriverLocation(point.latitude, point.longitude, point.bearing)
        }
    }
  }

  private fun buildShiftNotification(): Notification {
    return NotificationCompat.Builder(this, BRidesDriverApp.CHANNEL_SHIFT_LOCATION)
      .setContentTitle(getString(R.string.app_name))
      .setContentText("Online in Visakhapatnam — Sharing live location for ride matching")
      .setSmallIcon(R.mipmap.ic_launcher)
      .setOngoing(true)
      .build()
  }

  override fun onDestroy() {
    trackingJob?.cancel()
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
