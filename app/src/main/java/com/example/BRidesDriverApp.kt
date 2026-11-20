package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory

class BRidesDriverApp : Application() {

  override fun onCreate() {
    super.onCreate()
    createNotificationChannels()
    initializeFirebaseAppCheckIfConfigured()
  }

  private fun initializeFirebaseAppCheckIfConfigured() {
    // Only initialize App Check if google-services.json is present and FirebaseApp initialized.
    if (FirebaseApp.getApps(this).isEmpty()) {
      Log.w(TAG, "FirebaseApp not initialized yet. Add app/google-services.json from the shared B RIDES project.")
      return
    }
    try {
      val appCheck = FirebaseAppCheck.getInstance()
      if (BuildConfig.DEBUG) {
        appCheck.installAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance())
      } else {
        appCheck.installAppCheckProviderFactory(PlayIntegrityAppCheckProviderFactory.getInstance())
      }
    } catch (e: Exception) {
      Log.w(TAG, "App Check setup skipped or deferred: ${e.message}")
    }
  }

  private fun createNotificationChannels() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = getSystemService(NotificationManager::class.java) ?: return
      val rideChannel = NotificationChannel(
        getString(R.string.default_notification_channel_id),
        "Ride Requests & Active Trips",
        NotificationManager.IMPORTANCE_HIGH
      ).apply {
        description = "Urgent incoming B RIDES trip requests and ride status updates"
        enableVibration(true)
      }
      val shiftChannel = NotificationChannel(
        CHANNEL_SHIFT_LOCATION,
        "Online Shift & Live GPS",
        NotificationManager.IMPORTANCE_LOW
      ).apply {
        description = "Foreground GPS indicator while online or on an active trip"
      }
      val alertsChannel = NotificationChannel(
        CHANNEL_ACCOUNT_ALERTS,
        "KYC & Subscription Alerts",
        NotificationManager.IMPORTANCE_DEFAULT
      ).apply {
        description = "Approval updates and subscription renewal reminders"
      }
      manager.createNotificationChannels(listOf(rideChannel, shiftChannel, alertsChannel))
    }
  }

  companion object {
    private const val TAG = "BRidesDriverApp"
    const val CHANNEL_SHIFT_LOCATION = "brides_shift_location"
    const val CHANNEL_ACCOUNT_ALERTS = "brides_account_alerts"
  }
}
