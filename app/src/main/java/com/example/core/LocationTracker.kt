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

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

data class DriverGpsPoint(
  val latitude: Double,
  val longitude: Double,
  val bearing: Double,
  val accuracyMeters: Float,
  val speedMps: Float = 0f,
  val hasBearing: Boolean = false,
  val timestampMs: Long = System.currentTimeMillis()
) {
  fun speedKmh(): Int = (speedMps * 3.6f).coerceAtLeast(0f).toInt()
}

class LocationTracker(context: Context) {
  private val fusedClient: FusedLocationProviderClient =
    LocationServices.getFusedLocationProviderClient(context.applicationContext)

  @SuppressLint("MissingPermission")
  fun observeLocationUpdates(
    intervalMs: Long = 5000L,
    minIntervalMs: Long = 2000L,
    minDistanceMeters: Float = 5f
  ): Flow<DriverGpsPoint> = callbackFlow {
    val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMs)
      .setMinUpdateIntervalMillis(minIntervalMs.coerceAtMost(intervalMs))
      .setMinUpdateDistanceMeters(minDistanceMeters)
      .build()

    fun Location.toGpsPoint(): DriverGpsPoint = DriverGpsPoint(
      latitude = latitude,
      longitude = longitude,
      bearing = if (hasBearing()) bearing.toDouble() else 0.0,
      accuracyMeters = accuracy,
      speedMps = if (hasSpeed()) speed.coerceAtLeast(0f) else 0f,
      hasBearing = hasBearing(),
      timestampMs = if (time > 0L) time else System.currentTimeMillis()
    )

    val callback = object : LocationCallback() {
      override fun onLocationResult(result: LocationResult) {
        val loc: Location = result.lastLocation ?: return
        trySend(loc.toGpsPoint())
      }
    }

    fusedClient.lastLocation.addOnSuccessListener { loc ->
      if (loc != null) {
        trySend(loc.toGpsPoint())
      }
    }

    fusedClient.requestLocationUpdates(request, callback, Looper.getMainLooper())
    awaitClose { fusedClient.removeLocationUpdates(callback) }
  }

  companion object {
    // Visakhapatnam (Vizag) default map camera center (Beach Road / RTC Complex corridor)
    const val VIZAG_DEFAULT_LAT = 17.7215
    const val VIZAG_DEFAULT_LNG = 83.3077

    fun distanceMeters(
      lat1: Double,
      lng1: Double,
      lat2: Double,
      lng2: Double
    ): Float {
      val results = FloatArray(1)
      Location.distanceBetween(lat1, lng1, lat2, lng2, results)
      return results[0].coerceAtLeast(0f)
    }

    fun bearingDegrees(
      fromLat: Double,
      fromLng: Double,
      toLat: Double,
      toLng: Double
    ): Float {
      val phi1 = Math.toRadians(fromLat)
      val phi2 = Math.toRadians(toLat)
      val deltaLambda = Math.toRadians(toLng - fromLng)
      val y = sin(deltaLambda) * cos(phi2)
      val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(deltaLambda)
      val theta = Math.toDegrees(atan2(y, x))
      return (((theta % 360.0) + 360.0) % 360.0).toFloat()
    }
  }
}
