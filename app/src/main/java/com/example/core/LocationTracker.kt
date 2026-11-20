package com.example.core

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.os.Looper
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

data class DriverGpsPoint(
  val latitude: Double,
  val longitude: Double,
  val bearing: Double,
  val accuracyMeters: Float
)

class LocationTracker(context: Context) {
  private val fusedClient: FusedLocationProviderClient =
    LocationServices.getFusedLocationProviderClient(context.applicationContext)

  @SuppressLint("MissingPermission")
  fun observeLocationUpdates(intervalMs: Long = 5000L): Flow<DriverGpsPoint> = callbackFlow {
    val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMs)
      .setMinUpdateIntervalMillis(3000L)
      .setMinUpdateDistanceMeters(8f)
      .build()

    val callback = object : LocationCallback() {
      override fun onLocationResult(result: LocationResult) {
        val loc: Location = result.lastLocation ?: return
        trySend(
          DriverGpsPoint(
            latitude = loc.latitude,
            longitude = loc.longitude,
            bearing = loc.bearing.toDouble(),
            accuracyMeters = loc.accuracy
          )
        )
      }
    }

    fusedClient.lastLocation.addOnSuccessListener { loc ->
      if (loc != null) {
        trySend(
          DriverGpsPoint(
            latitude = loc.latitude,
            longitude = loc.longitude,
            bearing = loc.bearing.toDouble(),
            accuracyMeters = loc.accuracy
          )
        )
      }
    }

    fusedClient.requestLocationUpdates(request, callback, Looper.getMainLooper())
    awaitClose { fusedClient.removeLocationUpdates(callback) }
  }

  companion object {
    // Visakhapatnam (Vizag) default map camera center (Beach Road / RTC Complex corridor)
    const val VIZAG_DEFAULT_LAT = 17.7215
    const val VIZAG_DEFAULT_LNG = 83.3077
  }
}
