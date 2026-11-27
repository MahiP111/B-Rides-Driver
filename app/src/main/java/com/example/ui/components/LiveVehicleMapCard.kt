package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.DriverGpsPoint
import com.example.core.FirebaseConfigurationStatus
import com.example.core.LocationTracker
import com.example.domain.model.DriverProfile
import com.example.domain.model.Ride
import com.example.domain.model.RideOffer
import com.example.domain.model.RideStatus
import com.example.domain.model.VehicleCategory
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SeaBlueBright
import com.example.ui.theme.SeaBlueContainer
import com.example.ui.theme.SeaBlueDeep
import com.example.ui.theme.SeaBluePrimary
import com.example.ui.theme.SignalEmerald
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.CameraMoveStartedReason
import com.google.maps.android.compose.Circle
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Interactive live vehicle tracking map card for the driver home screen.
 *
 * When a ride starts (`RideStatus.IN_PROGRESS`):
 * - Expands to a prominent live navigation view (`390.dp`).
 * - Smoothly animates and rotates a custom Sea Blue & White directional vehicle icon
 *   (Bike / Auto / Car) along real-time FusedLocation GPS updates.
 * - Renders the live traveled path trail + remaining route to drop.
 * - Auto-follows the moving vehicle with tilted navigation perspective (`tilt = 45°`, heading-up)
 *   and offers a one-tap "Follow Vehicle" re-center button whenever the driver manually pans.
 * - Displays a floating live telemetry HUD (pulsing LIVE badge, live speed, remaining distance, ETA).
 */
@Composable
fun LiveVehicleMapCard(
  profile: DriverProfile,
  localizedContext: Context,
  currentGps: DriverGpsPoint?,
  liveTripTrail: List<DriverGpsPoint>,
  activeRide: Ride?,
  activeOffer: RideOffer?,
  hasLocationPermission: Boolean,
  firebaseConfigStatus: FirebaseConfigurationStatus,
  onLaunchExternalNavigation: (Double, Double) -> Unit,
  modifier: Modifier = Modifier
) {
  val rideStatus = activeRide?.statusEnum()
  val isInProgress = rideStatus == RideStatus.IN_PROGRESS
  val vehicleCategory = profile.vehicleEnum()
  val density = LocalDensity.current.density

  val targetLatLng = remember(currentGps, profile.currentLat, profile.currentLng) {
    when {
      currentGps != null -> LatLng(currentGps.latitude, currentGps.longitude)
      profile.currentLat != null && profile.currentLng != null -> LatLng(profile.currentLat, profile.currentLng)
      else -> LatLng(LocationTracker.VIZAG_DEFAULT_LAT, LocationTracker.VIZAG_DEFAULT_LNG)
    }
  }

  val targetBearing = remember(currentGps, activeRide, targetLatLng) {
    when {
      currentGps != null && (currentGps.hasBearing || currentGps.bearing > 0.0) ->
        ((currentGps.bearing.toFloat() % 360f) + 360f) % 360f
      isInProgress && activeRide != null ->
        LocationTracker.bearingDegrees(
          targetLatLng.latitude,
          targetLatLng.longitude,
          activeRide.dropLat,
          activeRide.dropLng
        )
      else -> 0f
    }
  }

  // Smooth double-precision coordinate gliding + shortest-arc bearing rotation
  val animatedBearing = remember { Animatable(targetBearing) }
  var prevTargetLat by remember { mutableStateOf(targetLatLng.latitude) }
  var prevTargetLng by remember { mutableStateOf(targetLatLng.longitude) }
  var currTargetLat by remember { mutableStateOf(targetLatLng.latitude) }
  var currTargetLng by remember { mutableStateOf(targetLatLng.longitude) }
  val glideProgress = remember { Animatable(1f) }

  LaunchedEffect(targetLatLng) {
    val startLat = prevTargetLat + (currTargetLat - prevTargetLat) * glideProgress.value.toDouble()
    val startLng = prevTargetLng + (currTargetLng - prevTargetLng) * glideProgress.value.toDouble()
    val jumpMeters = LocationTracker.distanceMeters(startLat, startLng, targetLatLng.latitude, targetLatLng.longitude)

    prevTargetLat = startLat
    prevTargetLng = startLng
    currTargetLat = targetLatLng.latitude
    currTargetLng = targetLatLng.longitude

    if (jumpMeters > 800f || jumpMeters < 0.25f) {
      glideProgress.snapTo(1f)
    } else {
      glideProgress.snapTo(0f)
      launch {
        glideProgress.animateTo(
          targetValue = 1f,
          animationSpec = tween(durationMillis = if (isInProgress) 950 else 750, easing = LinearEasing)
        )
      }
    }
  }

  LaunchedEffect(targetBearing) {
    val current = animatedBearing.value
    val delta = shortestAngleDelta(current, targetBearing)
    if (kotlin.math.abs(delta) > 1.5f) {
      animatedBearing.animateTo(
        targetValue = current + delta,
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing)
      )
    }
  }

  val smoothDriverLatLng = LatLng(
    prevTargetLat + (currTargetLat - prevTargetLat) * glideProgress.value.toDouble(),
    prevTargetLng + (currTargetLng - prevTargetLng) * glideProgress.value.toDouble()
  )
  val normalizedBearing = ((animatedBearing.value % 360f) + 360f) % 360f

  val driverMarkerState = remember { MarkerState(position = targetLatLng) }
  LaunchedEffect(smoothDriverLatLng) {
    driverMarkerState.position = smoothDriverLatLng
  }

  val targetRidePickup = activeRide?.let { LatLng(it.pickupLat, it.pickupLng) }
    ?: activeOffer?.let { LatLng(it.pickupLat, it.pickupLng) }
  val targetRideDrop = activeRide?.let { LatLng(it.dropLat, it.dropLng) }
    ?: activeOffer?.let { LatLng(it.dropLat, it.dropLng) }

  val pickupMarkerState = remember { MarkerState(position = targetRidePickup ?: targetLatLng) }
  LaunchedEffect(targetRidePickup) {
    if (targetRidePickup != null) {
      pickupMarkerState.position = targetRidePickup
    }
  }

  val dropMarkerState = remember { MarkerState(position = targetRideDrop ?: targetLatLng) }
  LaunchedEffect(targetRideDrop) {
    if (targetRideDrop != null) {
      dropMarkerState.position = targetRideDrop
    }
  }

  var followVehicle by remember(activeRide?.id, isInProgress) { mutableStateOf(true) }

  val cameraPositionState = rememberCameraPositionState {
    position = CameraPosition.Builder()
      .target(targetLatLng)
      .zoom(if (isInProgress) 16.8f else 14.2f)
      .tilt(if (isInProgress) 45f else 0f)
      .bearing(if (isInProgress) targetBearing else 0f)
      .build()
  }

  // Pause auto-follow when the driver manually drags or zooms the map
  LaunchedEffect(cameraPositionState.isMoving, cameraPositionState.cameraMoveStartedReason) {
    if (cameraPositionState.isMoving &&
      cameraPositionState.cameraMoveStartedReason == CameraMoveStartedReason.GESTURE
    ) {
      followVehicle = false
    }
  }

  // Auto-follow live moving vehicle camera
  LaunchedEffect(targetLatLng, targetBearing, isInProgress, followVehicle) {
    if (!followVehicle) return@LaunchedEffect
    val cameraPosition = if (isInProgress) {
      CameraPosition.Builder()
        .target(targetLatLng)
        .zoom(16.8f)
        .tilt(45f)
        .bearing(targetBearing)
        .build()
    } else {
      CameraPosition.Builder()
        .target(targetLatLng)
        .zoom(14.5f)
        .tilt(0f)
        .bearing(0f)
        .build()
    }
    cameraPositionState.animate(
      update = CameraUpdateFactory.newCameraPosition(cameraPosition),
      durationMs = if (isInProgress) 850 else 650
    )
  }

  val mapHeight by animateDpAsState(
    targetValue = if (isInProgress) 390.dp else 270.dp,
    animationSpec = tween(durationMillis = 320),
    label = "live_map_height"
  )

  val speedKmh = currentGps?.speedKmh() ?: 0
  val remainingMetersToDrop = remember(smoothDriverLatLng, activeRide) {
    if (activeRide != null) {
      LocationTracker.distanceMeters(
        smoothDriverLatLng.latitude,
        smoothDriverLatLng.longitude,
        activeRide.dropLat,
        activeRide.dropLng
      )
    } else {
      0f
    }
  }
  val remainingKm = (remainingMetersToDrop / 1000f).coerceAtLeast(0f)
  val effectiveSpeedKmh = if (speedKmh >= 8) speedKmh.toFloat() else 22f
  val etaMinutes = if (remainingKm <= 0.05f) 1 else ceil((remainingKm / effectiveSpeedKmh) * 60f).roundToInt().coerceAtLeast(1)

  val traveledTrailLatLngs = remember(liveTripTrail, smoothDriverLatLng, isInProgress) {
    if (!isInProgress) {
      emptyList()
    } else {
      val pts = liveTripTrail.map { LatLng(it.latitude, it.longitude) }.toMutableList()
      pts.add(smoothDriverLatLng)
      pts
    }
  }

  val vehicleBitmap = remember(vehicleCategory, isInProgress, density) {
    createDirectionalVehicleMarkerBitmap(
      category = vehicleCategory,
      isInProgress = isInProgress,
      density = density
    )
  }

  Card(
    shape = RoundedCornerShape(20.dp),
    elevation = CardDefaults.cardElevation(defaultElevation = if (isInProgress) 6.dp else 3.dp),
    modifier = modifier
      .fillMaxWidth()
      .height(mapHeight)
      .testTag("live_vehicle_map_card")
  ) {
    Box(modifier = Modifier.fillMaxSize()) {
      GoogleMap(
        modifier = Modifier.fillMaxSize(),
        cameraPositionState = cameraPositionState,
        properties = MapProperties(
          // Hide default blue dot while in-progress so our custom rotating directional vehicle marker shines cleanly
          isMyLocationEnabled = hasLocationPermission && !isInProgress,
          isTrafficEnabled = true
        ),
        uiSettings = MapUiSettings(
          myLocationButtonEnabled = hasLocationPermission && !isInProgress,
          zoomControlsEnabled = !isInProgress,
          compassEnabled = true,
          rotationGesturesEnabled = true,
          tiltGesturesEnabled = true
        )
      ) {
        val vehicleIcon = remember(vehicleBitmap) {
          runCatching { BitmapDescriptorFactory.fromBitmap(vehicleBitmap) }.getOrNull()
        }

        // Subtle live GPS accuracy / radar ring beneath moving vehicle during active trip
        if (isInProgress) {
          Circle(
            center = smoothDriverLatLng,
            radius = (currentGps?.accuracyMeters?.coerceIn(14f, 45f) ?: 22f).toDouble(),
            fillColor = SeaBlueBright.copy(alpha = 0.16f),
            strokeColor = SeaBluePrimary.copy(alpha = 0.55f),
            strokeWidth = 2.5f
          )
        }

        // Custom smooth-gliding, heading-rotated directional vehicle marker
        Marker(
          state = driverMarkerState,
          title = "${vehicleCategoryLabel(vehicleCategory, localizedContext)} (${profile.vehicleRegistrationNumber})",
          snippet = if (isInProgress) {
            localizedContext.getString(R.string.live_tracking_subtitle)
          } else {
            "Visakhapatnam"
          },
          icon = vehicleIcon ?: BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_AZURE),
          rotation = normalizedBearing,
          flat = true,
          anchor = Offset(0.5f, 0.5f),
          zIndex = 3f
        )

        if (targetRidePickup != null) {
          Marker(
            state = pickupMarkerState,
            title = localizedContext.getString(R.string.pickup_label),
            snippet = activeRide?.pickupAddress ?: activeOffer?.pickupAddress,
            icon = BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_GREEN),
            alpha = if (isInProgress) 0.65f else 1f,
            zIndex = 1f
          )
        }

        if (targetRideDrop != null) {
          Marker(
            state = dropMarkerState,
            title = localizedContext.getString(R.string.drop_label),
            snippet = activeRide?.dropAddress ?: activeOffer?.dropAddress,
            icon = BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_ORANGE),
            zIndex = 2f
          )
        }

        if (isInProgress && targetRideDrop != null) {
          // Green traveled live path trail
          if (traveledTrailLatLngs.size >= 2) {
            Polyline(
              points = traveledTrailLatLngs,
              color = SignalEmerald,
              width = 11f,
              zIndex = 1f
            )
          }
          // Sea Blue active remaining path to Drop
          Polyline(
            points = listOf(smoothDriverLatLng, targetRideDrop),
            color = SeaBluePrimary,
            width = 12f,
            zIndex = 2f
          )
        } else if (targetRidePickup != null && targetRideDrop != null) {
          Polyline(
            points = listOf(smoothDriverLatLng, targetRidePickup, targetRideDrop),
            color = SeaBluePrimary,
            width = 10f
          )
        }
      }

      // Floating Live Trip Telemetry HUD at top of map when ride is IN_PROGRESS
      if (isInProgress && activeRide != null) {
        LiveTripTelemetryOverlay(
          localizedContext = localizedContext,
          vehicleReg = profile.vehicleRegistrationNumber,
          dropAddress = activeRide.dropAddress,
          speedKmh = speedKmh,
          remainingKm = remainingKm,
          etaMinutes = etaMinutes,
          modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .padding(10.dp)
        )
      }

      // Floating "Follow Vehicle" re-center pill + Turn-by-Turn Nav button during active ride
      Row(
        modifier = Modifier
          .align(Alignment.BottomCenter)
          .fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        AnimatedVisibility(
          visible = !followVehicle,
          enter = fadeIn(),
          exit = fadeOut()
        ) {
          Button(
            onClick = { followVehicle = true },
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.buttonColors(
              containerColor = SeaBluePrimary,
              contentColor = PureWhite
            ),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            modifier = Modifier
              .height(48.dp)
              .testTag("follow_vehicle_button")
          ) {
            Icon(
              imageVector = Icons.Default.MyLocation,
              contentDescription = null,
              modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = localizedContext.getString(R.string.follow_vehicle_cta),
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.Bold
            )
          }
        }

        if (followVehicle) {
          Spacer(modifier = Modifier.width(1.dp))
        }

        if (isInProgress && activeRide != null) {
          FilledTonalButton(
            onClick = { onLaunchExternalNavigation(activeRide.dropLat, activeRide.dropLng) },
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.filledTonalButtonColors(
              containerColor = PureWhite.copy(alpha = 0.95f),
              contentColor = SeaBlueDeep
            ),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            modifier = Modifier
              .height(48.dp)
              .testTag("map_google_nav_button")
          ) {
            Icon(
              imageVector = Icons.Default.Directions,
              contentDescription = null,
              tint = SeaBluePrimary,
              modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = "Google Maps",
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.Bold
            )
          }
        }
      }

      if (!firebaseConfigStatus.isMapsApiKeyConfigured) {
        Surface(
          color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(12.dp)
        ) {
          Text(
            text = "Set MAPS_API_KEY in AI Studio Secrets to render live Google Maps tiles.",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(10.dp)
          )
        }
      }
    }
  }
}

@Composable
private fun LiveTripTelemetryOverlay(
  localizedContext: Context,
  vehicleReg: String,
  dropAddress: String,
  speedKmh: Int,
  remainingKm: Float,
  etaMinutes: Int,
  modifier: Modifier = Modifier
) {
  val pulseTransition = rememberInfiniteTransition(label = "live_dot_pulse")
  val dotAlpha by pulseTransition.animateFloat(
    initialValue = 1f,
    targetValue = 0.25f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 850, easing = LinearEasing),
      repeatMode = RepeatMode.Reverse
    ),
    label = "live_dot_alpha"
  )

  Surface(
    shape = RoundedCornerShape(16.dp),
    color = PureWhite.copy(alpha = 0.95f),
    shadowElevation = 5.dp,
    modifier = modifier.testTag("live_trip_hud")
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          Surface(
            shape = RoundedCornerShape(50),
            color = SignalEmerald.copy(alpha = 0.14f)
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
              Box(
                modifier = Modifier
                  .size(8.dp)
                  .alpha(dotAlpha)
                  .clip(CircleShape)
                  .background(SignalEmerald)
              )
              Text(
                text = localizedContext.getString(R.string.live_trip_badge),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.ExtraBold,
                color = SignalEmerald
              )
            }
          }
          if (vehicleReg.isNotBlank()) {
            Text(
              text = vehicleReg,
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.Bold,
              color = SeaBlueDeep
            )
          }
        }

        Text(
          text = dropAddress,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f).padding(start = 10.dp)
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        TelemetryChip(
          icon = Icons.Default.Speed,
          value = localizedContext.getString(R.string.live_speed_value, speedKmh),
          modifier = Modifier.weight(1f)
        )
        TelemetryChip(
          icon = Icons.Default.Navigation,
          value = localizedContext.getString(R.string.live_remaining_km, remainingKm),
          modifier = Modifier.weight(1f)
        )
        TelemetryChip(
          icon = Icons.Default.Schedule,
          value = localizedContext.getString(R.string.live_eta_min, etaMinutes),
          modifier = Modifier.weight(0.9f)
        )
      }
    }
  }
}

@Composable
private fun TelemetryChip(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  value: String,
  modifier: Modifier = Modifier
) {
  Surface(
    shape = RoundedCornerShape(10.dp),
    color = SeaBlueContainer,
    modifier = modifier
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = SeaBluePrimary,
        modifier = Modifier.size(14.dp)
      )
      Spacer(modifier = Modifier.width(4.dp))
      Text(
        text = value,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = SeaBlueDeep,
        maxLines = 1
      )
    }
  }
}

private fun shortestAngleDelta(fromDeg: Float, toDeg: Float): Float {
  var diff = ((toDeg - fromDeg) % 360f + 540f) % 360f - 180f
  if (diff < -180f) diff += 360f
  return diff
}

/**
 * Draws a crisp, directional top-down Sea Blue & White vehicle marker puck with a forward
 * heading chevron pointing North (0°) so Google Maps' `Marker(rotation = bearing, flat = true)`
 * aligns smoothly with the driver's real travel direction.
 */
internal fun createDirectionalVehicleMarkerBitmap(
  category: VehicleCategory,
  isInProgress: Boolean,
  density: Float
): Bitmap {
  val sizePx = (56f * density).roundToInt().coerceIn(96, 224)
  val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
  val canvas = Canvas(bitmap)
  val cx = sizePx / 2f
  val cy = sizePx * 0.54f
  val coreRadius = sizePx * 0.30f

  val paint = Paint(Paint.ANTI_ALIAS_FLAG)

  // Outer translucent Sea Blue / Emerald glow ring
  paint.style = Paint.Style.FILL
  paint.color = if (isInProgress) {
    SignalEmerald.copy(alpha = 0.24f).toArgb()
  } else {
    SeaBluePrimary.copy(alpha = 0.20f).toArgb()
  }
  canvas.drawCircle(cx, cy, coreRadius * 1.38f, paint)

  // Forward directional pointer triangle at 12 o'clock (heading indicator)
  val pointerPath = Path().apply {
    moveTo(cx, sizePx * 0.04f)
    lineTo(cx - coreRadius * 0.44f, cy - coreRadius * 0.78f)
    lineTo(cx + coreRadius * 0.44f, cy - coreRadius * 0.78f)
    close()
  }
  paint.color = if (isInProgress) SignalEmerald.toArgb() else SeaBlueDeep.toArgb()
  canvas.drawPath(pointerPath, paint)

  // Crisp white rim
  paint.color = PureWhite.toArgb()
  canvas.drawCircle(cx, cy, coreRadius * 1.08f, paint)

  // Signature Sea Blue core puck
  paint.color = SeaBluePrimary.toArgb()
  canvas.drawCircle(cx, cy, coreRadius * 0.92f, paint)

  // Minimalist top-down vehicle silhouette in Pure White
  paint.color = PureWhite.toArgb()
  when (category) {
    VehicleCategory.BIKE_TAXI -> {
      // Top-down motorcycle / scooter silhouette
      val body = RectF(
        cx - coreRadius * 0.16f,
        cy - coreRadius * 0.52f,
        cx + coreRadius * 0.16f,
        cy + coreRadius * 0.50f
      )
      canvas.drawRoundRect(body, coreRadius * 0.14f, coreRadius * 0.14f, paint)
      // Handlebars
      val bars = RectF(
        cx - coreRadius * 0.48f,
        cy - coreRadius * 0.34f,
        cx + coreRadius * 0.48f,
        cy - coreRadius * 0.20f
      )
      canvas.drawRoundRect(bars, coreRadius * 0.07f, coreRadius * 0.07f, paint)
    }

    VehicleCategory.AUTO_RICKSHAW -> {
      // Top-down auto-rickshaw silhouette (tapered front nose + wider passenger cabin)
      val autoPath = Path().apply {
        moveTo(cx, cy - coreRadius * 0.56f)
        lineTo(cx + coreRadius * 0.36f, cy - coreRadius * 0.18f)
        lineTo(cx + coreRadius * 0.38f, cy + coreRadius * 0.48f)
        lineTo(cx - coreRadius * 0.38f, cy + coreRadius * 0.48f)
        lineTo(cx - coreRadius * 0.36f, cy - coreRadius * 0.18f)
        close()
      }
      canvas.drawPath(autoPath, paint)
      // Windshield slit in Sea Blue Deep
      paint.color = SeaBlueDeep.toArgb()
      val windshield = RectF(
        cx - coreRadius * 0.22f,
        cy - coreRadius * 0.24f,
        cx + coreRadius * 0.22f,
        cy - coreRadius * 0.08f
      )
      canvas.drawRoundRect(windshield, coreRadius * 0.06f, coreRadius * 0.06f, paint)
    }

    VehicleCategory.CAR_TAXI -> {
      // Top-down sedan silhouette
      val carBody = RectF(
        cx - coreRadius * 0.32f,
        cy - coreRadius * 0.54f,
        cx + coreRadius * 0.32f,
        cy + coreRadius * 0.54f
      )
      canvas.drawRoundRect(carBody, coreRadius * 0.16f, coreRadius * 0.16f, paint)
      // Front & rear windshields in Sea Blue Deep
      paint.color = SeaBlueDeep.toArgb()
      val frontGlass = RectF(
        cx - coreRadius * 0.24f,
        cy - coreRadius * 0.30f,
        cx + coreRadius * 0.24f,
        cy - coreRadius * 0.10f
      )
      canvas.drawRoundRect(frontGlass, coreRadius * 0.06f, coreRadius * 0.06f, paint)
      val rearGlass = RectF(
        cx - coreRadius * 0.22f,
        cy + coreRadius * 0.16f,
        cx + coreRadius * 0.22f,
        cy + coreRadius * 0.32f
      )
      canvas.drawRoundRect(rearGlass, coreRadius * 0.05f, coreRadius * 0.05f, paint)
    }
  }

  return bitmap
}
