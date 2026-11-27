package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.TripOrigin
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.core.AppTimeAndCurrency
import com.example.core.DriverGpsPoint
import com.example.core.FirebaseConfigurationStatus
import com.example.core.LocationTracker
import com.example.domain.model.DriverEligibility
import com.example.domain.model.DriverNotification
import com.example.domain.model.DriverProfile
import com.example.domain.model.Ride
import com.example.domain.model.RideMessage
import com.example.domain.model.RideOffer
import com.example.domain.model.RideStatus
import com.example.domain.model.VehicleCategory
import com.example.domain.model.evaluateEligibility
import com.example.service.DriverLocationService
import com.example.ui.components.ApprovalStatusBadge
import com.example.ui.components.LiveVehicleMapCard
import com.example.ui.components.MaskedPhoneCallFallbackDialog
import com.example.ui.components.MetricCard
import com.example.ui.components.RideCustomerContactDialog
import com.example.ui.components.SubscriptionStatusBadge
import com.example.ui.components.vehicleCategoryLabel
import com.example.ui.theme.BrandAmber
import com.example.ui.theme.BrandAmberContainer
import com.example.ui.theme.BrandAmberDark
import com.example.ui.theme.BrandCobalt
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SeaBlueContainer
import com.example.ui.theme.SeaBlueDeep
import com.example.ui.theme.SeaBluePrimary
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SignalCrimsonContainer
import com.example.ui.theme.SignalEmerald
import com.example.ui.viewmodel.DriverActionFeedback
import com.example.ui.viewmodel.EarningsSummary

@Composable
fun HomeDashboardScreen(
  profile: DriverProfile,
  localizedContext: Context,
  currentGps: DriverGpsPoint?,
  activeTripTrail: List<DriverGpsPoint>,
  earningsSummary: EarningsSummary,
  activeOffers: List<RideOffer>,
  activeRide: Ride?,
  activeRideMessages: List<RideMessage>,
  notifications: List<DriverNotification>,
  nowEpochSeconds: Long,
  firebaseConfigStatus: FirebaseConfigurationStatus,
  feedback: DriverActionFeedback,
  onLocationPermissionResult: (Boolean) -> Unit,
  onToggleOnline: (Boolean) -> Unit,
  onAcceptOffer: (RideOffer) -> Unit,
  onRejectOffer: (RideOffer) -> Unit,
  onMarkArrived: (String) -> Unit,
  onStartTrip: (String, String) -> Unit,
  onCompleteTrip: (String, Double, Boolean) -> Unit,
  onCancelRide: (String, String) -> Unit,
  onSendRideMessage: (String, String) -> Unit,
  onMarkNotificationRead: (String) -> Unit,
  onNavigateToSubscription: () -> Unit,
  onNavigateToEarnings: () -> Unit
) {
  val hostContext = LocalContext.current
  val eligibility = remember(profile, nowEpochSeconds) { profile.evaluateEligibility() }

  var hasLocationPermission by remember {
    mutableStateOf(
      ContextCompat.checkSelfPermission(hostContext, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(hostContext, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    )
  }

  var hasNotificationPermission by remember {
    mutableStateOf(
      Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(hostContext, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    )
  }

  val permissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestMultiplePermissions()
  ) { grants ->
    val locGranted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
      grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
      ContextCompat.checkSelfPermission(hostContext, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
      ContextCompat.checkSelfPermission(hostContext, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    hasLocationPermission = locGranted
    onLocationPermissionResult(locGranted)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      hasNotificationPermission = grants[Manifest.permission.POST_NOTIFICATIONS] == true ||
        ContextCompat.checkSelfPermission(hostContext, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
  }

  LaunchedEffect(Unit) {
    onLocationPermissionResult(hasLocationPermission)
    val needed = buildList {
      if (!hasLocationPermission) {
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
      }
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission) {
        add(Manifest.permission.POST_NOTIFICATIONS)
      }
    }
    if (needed.isNotEmpty()) {
      permissionLauncher.launch(needed.toTypedArray())
    }
  }

  // Keep foreground location service synced with online shift or active ride
  LaunchedEffect(profile.online, activeRide?.id, hasLocationPermission) {
    if (hasLocationPermission && (profile.online || activeRide != null)) {
      DriverLocationService.start(hostContext)
    } else {
      DriverLocationService.stop(hostContext)
    }
  }

  var showNotificationsDialog by remember { mutableStateOf(false) }
  var showRideChatDialog by remember { mutableStateOf(false) }
  var showMaskedCallFallback by remember { mutableStateOf(false) }
  var startOtpTargetRideId by remember { mutableStateOf<String?>(null) }
  var completeTargetRide by remember { mutableStateOf<Ride?>(null) }
  var cancelTargetRideId by remember { mutableStateOf<String?>(null) }

  val unreadNotifications = notifications.count { !it.read }
  val activeOffer = activeOffers.firstOrNull()
  val isTripInProgress = activeRide?.statusEnum() == RideStatus.IN_PROGRESS

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    // Top Brand & Shift Header Card
    Card(
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
      modifier = Modifier.fillMaxWidth()
    ) {
      Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "B RIDES • ${profile.fullName.ifBlank { "Driver" }}",
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.Bold
            )
            Text(
              text = "${vehicleCategoryLabel(profile.vehicleEnum(), localizedContext)} • ${profile.vehicleRegistrationNumber}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }

          IconButton(
            onClick = { showNotificationsDialog = true },
            modifier = Modifier.testTag("notifications_button")
          ) {
            BadgedBox(
              badge = {
                if (unreadNotifications > 0) {
                  Badge { Text("$unreadNotifications") }
                }
              }
            ) {
              Icon(
                Icons.Default.Notifications,
                contentDescription = localizedContext.getString(R.string.notifications_title)
              )
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          ApprovalStatusBadge(eligibility.approvalStatus, localizedContext)
          SubscriptionStatusBadge(eligibility.subscriptionStatus, localizedContext)
        }

        HorizontalDivider()

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            Icon(
              imageVector = Icons.Default.PowerSettingsNew,
              contentDescription = null,
              tint = if (profile.online) SignalEmerald else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Column {
              Text(
                text = if (profile.online) localizedContext.getString(R.string.driver_online)
                else localizedContext.getString(R.string.driver_offline),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (profile.online) SignalEmerald else MaterialTheme.colorScheme.onSurface
              )
              Text(
                text = if (profile.online) "Receiving Vizag ride requests" else "Go online to receive rides",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          }

          Switch(
            checked = profile.online,
            onCheckedChange = { wantOnline -> onToggleOnline(wantOnline) },
            enabled = !feedback.isBusy && (profile.online || eligibility.canGoOnlineAndAcceptRides),
            colors = SwitchDefaults.colors(
              checkedThumbColor = Color.White,
              checkedTrackColor = SignalEmerald
            ),
            modifier = Modifier.testTag("online_toggle_switch")
          )
        }
      }
    }

    // Eligibility / Grace Warning Banner
    if (!eligibility.canGoOnlineAndAcceptRides) {
      Card(
        colors = CardDefaults.cardColors(containerColor = SignalCrimsonContainer),
        modifier = Modifier.fillMaxWidth().testTag("not_eligible_banner")
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.WarningAmber, contentDescription = null, tint = SignalCrimson)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = localizedContext.getString(R.string.not_eligible_title),
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              color = SignalCrimson
            )
          }
          val msg = when (eligibility.blockingReasonKey) {
            DriverEligibility.BlockingReason.APPROVAL_PENDING ->
              localizedContext.getString(R.string.not_eligible_pending)
            DriverEligibility.BlockingReason.APPROVAL_REJECTED ->
              localizedContext.getString(R.string.not_eligible_rejected)
            DriverEligibility.BlockingReason.ACCOUNT_SUSPENDED ->
              localizedContext.getString(R.string.not_eligible_suspended)
            DriverEligibility.BlockingReason.SUBSCRIPTION_REQUIRED_OR_EXPIRED ->
              localizedContext.getString(R.string.not_eligible_subscription)
            null -> ""
          }
          Text(msg, style = MaterialTheme.typography.bodySmall, color = Color(0xFF7F1D1D))

          if (eligibility.blockingReasonKey == DriverEligibility.BlockingReason.SUBSCRIPTION_REQUIRED_OR_EXPIRED) {
            Button(
              onClick = onNavigateToSubscription,
              colors = ButtonDefaults.buttonColors(containerColor = SeaBluePrimary),
              modifier = Modifier.testTag("banner_renew_plan_button")
            ) {
              Text("Renew Plan")
            }
          }
        }
      }
    } else if (eligibility.inGracePeriod) {
      Card(
        colors = CardDefaults.cardColors(containerColor = BrandAmberContainer),
        modifier = Modifier.fillMaxWidth()
      ) {
        Row(
          modifier = Modifier.padding(14.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            text = localizedContext.getString(R.string.grace_period_warning),
            style = MaterialTheme.typography.bodySmall,
            color = BrandAmberDark,
            modifier = Modifier.weight(1f)
          )
          TextButton(onClick = onNavigateToSubscription) { Text("Renew") }
        }
      }
    }

    // Location Permission Prompt
    if (!hasLocationPermission) {
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth()
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = localizedContext.getString(R.string.location_permission_needed),
            style = MaterialTheme.typography.bodySmall
          )
          Button(
            onClick = {
              permissionLauncher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
              )
            },
            modifier = Modifier.testTag("grant_location_button")
          ) {
            Text(localizedContext.getString(R.string.grant_location_cta))
          }
        }
      }
    }

    // Notification Permission Prompt for background / minimized ride alert popups (Android 13+)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission) {
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth()
      ) {
        Row(
          modifier = Modifier.padding(14.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          Icon(
            imageVector = Icons.Default.NotificationsActive,
            contentDescription = null,
            tint = SeaBluePrimary
          )
          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
              text = "Enable Ride Alert Popups",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              color = SeaBluePrimary
            )
            Text(
              text = "Allow notifications so 15-second ride alerts ring and pop up even when the app is minimized.",
              style = MaterialTheme.typography.bodySmall
            )
          }
          Button(
            onClick = {
              permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
            },
            modifier = Modifier.testTag("grant_notifications_button")
          ) {
            Text("Allow")
          }
        }
      }
    }

    // All Incoming Nearby Ride Requests (when online & no active ride — supports multiple simultaneous orders)
    AnimatedVisibility(visible = activeOffers.isNotEmpty() && activeRide == null) {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (activeOffers.size > 1) {
          Text(
            text = "${activeOffers.size} Nearby Ride Requests — Pick Any",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = SeaBluePrimary
          )
        }
        activeOffers.forEach { offer ->
          val secondsLeft = offer.expiresAt?.let { ts ->
            (ts.seconds - nowEpochSeconds).coerceIn(0L, 15L)
          } ?: 15L
          IncomingRideOfferCard(
            offer = offer,
            secondsLeft = secondsLeft,
            localizedContext = localizedContext,
            isBusy = feedback.isBusy,
            onAccept = { onAcceptOffer(offer) },
            onReject = { onRejectOffer(offer) }
          )
        }
      }
    }

    // When trip has started (IN_PROGRESS), surface the live moving vehicle map immediately at the top
    if (isTripInProgress) {
      LiveVehicleMapCard(
        profile = profile,
        localizedContext = localizedContext,
        currentGps = currentGps,
        liveTripTrail = activeTripTrail,
        activeRide = activeRide,
        activeOffer = activeOffer,
        hasLocationPermission = hasLocationPermission,
        firebaseConfigStatus = firebaseConfigStatus,
        onLaunchExternalNavigation = { lat, lng ->
          launchGoogleMapsNavigation(hostContext, lat, lng, profile.vehicleEnum())
        }
      )
    }

    // Active Ride Management Panel
    if (activeRide != null) {
      ActiveRideManagementCard(
        ride = activeRide,
        messageCount = activeRideMessages.size,
        driverVehicle = profile.vehicleEnum(),
        localizedContext = localizedContext,
        isBusy = feedback.isBusy,
        onCallCustomer = {
          val dialable = activeRide.dialableCustomerPhone()
          if (dialable != null) {
            launchCustomerCall(hostContext, dialable)
          } else {
            showMaskedCallFallback = true
          }
        },
        onOpenMessageChat = { showRideChatDialog = true },
        onSendQuickMessage = { msg -> onSendRideMessage(activeRide.id, msg) },
        onNavigateTo = { lat, lng ->
          launchGoogleMapsNavigation(hostContext, lat, lng, profile.vehicleEnum())
        },
        onMarkArrived = { onMarkArrived(activeRide.id) },
        onRequestStartOtp = { startOtpTargetRideId = activeRide.id },
        onRequestComplete = { completeTargetRide = activeRide },
        onRequestCancel = { cancelTargetRideId = activeRide.id }
      )
    }

    // Live Vizag Vehicle Map Card (when idle or en route to pickup)
    if (!isTripInProgress) {
      LiveVehicleMapCard(
        profile = profile,
        localizedContext = localizedContext,
        currentGps = currentGps,
        liveTripTrail = activeTripTrail,
        activeRide = activeRide,
        activeOffer = activeOffer,
        hasLocationPermission = hasLocationPermission,
        firebaseConfigStatus = firebaseConfigStatus,
        onLaunchExternalNavigation = { lat, lng ->
          launchGoogleMapsNavigation(hostContext, lat, lng, profile.vehicleEnum())
        }
      )
    }

    // Today's Metrics Row
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
      MetricCard(
        title = localizedContext.getString(R.string.today_rides),
        value = "${earningsSummary.todayRideCount}",
        subtitle = "Completed (IST)",
        accentColor = BrandCobalt,
        modifier = Modifier
          .weight(1f)
          .clickable(onClick = onNavigateToEarnings)
          .testTag("today_rides_metric")
      )
      MetricCard(
        title = localizedContext.getString(R.string.today_earnings),
        value = AppTimeAndCurrency.formatInr(earningsSummary.todayNetInr),
        subtitle = "0% Commission",
        accentColor = SignalEmerald,
        modifier = Modifier
          .weight(1f)
          .clickable(onClick = onNavigateToEarnings)
          .testTag("today_earnings_metric")
      )
    }

    // Vehicle & Subscription Quick Summary Card
    Card(
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      modifier = Modifier
        .fillMaxWidth()
        .clickable(onClick = onNavigateToSubscription)
    ) {
      Row(
        modifier = Modifier.padding(16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Current Plan: ${profile.subscriptionPlanType ?: "None"}",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
          )
          Text(
            text = "Grace until: ${AppTimeAndCurrency.formatIstDateTime(profile.subscriptionGraceUntil)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
        TextButton(onClick = onNavigateToSubscription) {
          Text("Manage")
        }
      }
    }
  }

  // Notifications Dialog
  if (showNotificationsDialog) {
    AlertDialog(
      onDismissRequest = { showNotificationsDialog = false },
      title = { Text(localizedContext.getString(R.string.notifications_title)) },
      text = {
        if (notifications.isEmpty()) {
          Text(localizedContext.getString(R.string.no_notifications))
        } else {
          LazyColumn(
            modifier = Modifier.heightIn(max = 360.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            items(notifications, key = { it.id }) { notif ->
              Card(
                colors = CardDefaults.cardColors(
                  containerColor = if (notif.read) MaterialTheme.colorScheme.surfaceVariant
                  else MaterialTheme.colorScheme.primaryContainer
                ),
                modifier = Modifier
                  .fillMaxWidth()
                  .clickable { onMarkNotificationRead(notif.id) }
              ) {
                Column(modifier = Modifier.padding(12.dp)) {
                  Text(notif.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                  Text(notif.body, style = MaterialTheme.typography.bodySmall)
                  Text(
                    AppTimeAndCurrency.formatIstDateTime(notif.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                  )
                }
              }
            }
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { showNotificationsDialog = false }) { Text("Close") }
      }
    )
  }

  // Start Trip OTP Dialog
  startOtpTargetRideId?.let { rideId ->
    var otpInput by remember { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { startOtpTargetRideId = null },
      title = { Text(localizedContext.getString(R.string.start_trip_cta)) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Ask the customer for their 4-digit ride start OTP to verify trip start with the backend.")
          OutlinedTextField(
            value = otpInput,
            onValueChange = { otpInput = it.filter { c -> c.isDigit() }.take(6) },
            label = { Text(localizedContext.getString(R.string.ride_otp_label)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("ride_start_otp_input")
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            onStartTrip(rideId, otpInput)
            startOtpTargetRideId = null
          },
          enabled = otpInput.length >= 4,
          modifier = Modifier.testTag("confirm_start_trip_button")
        ) { Text("Start Trip") }
      },
      dismissButton = {
        TextButton(onClick = { startOtpTargetRideId = null }) { Text("Cancel") }
      }
    )
  }

  // Complete Trip Dialog
  completeTargetRide?.let { ride ->
    var paymentCollected by remember { mutableStateOf(ride.paymentMethod == "CASH") }
    AlertDialog(
      onDismissRequest = { completeTargetRide = null },
      title = { Text(localizedContext.getString(R.string.complete_trip_cta)) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("Fare: ${AppTimeAndCurrency.formatInr(ride.estimatedFareInr)} (${ride.paymentMethod})")
          Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
              checked = paymentCollected,
              onCheckedChange = { paymentCollected = it }
            )
            Text("Customer payment collected (${ride.paymentMethod})")
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            onCompleteTrip(ride.id, ride.estimatedDistanceKm, paymentCollected)
            completeTargetRide = null
          },
          modifier = Modifier.testTag("confirm_complete_trip_button")
        ) { Text("Complete") }
      },
      dismissButton = {
        TextButton(onClick = { completeTargetRide = null }) { Text("Back") }
      }
    )
  }

  // Ride Chat & Quick Message Dialog
  if (showRideChatDialog && activeRide != null) {
    val dialable = activeRide.dialableCustomerPhone()
    RideCustomerContactDialog(
      ride = activeRide,
      messages = activeRideMessages,
      localizedContext = localizedContext,
      onSendMessage = { text -> onSendRideMessage(activeRide.id, text) },
      onCallCustomer = {
        if (dialable != null) {
          launchCustomerCall(hostContext, dialable)
        } else {
          showRideChatDialog = false
          showMaskedCallFallback = true
        }
      },
      onSendSms = dialable?.let { phone ->
        { body -> launchCustomerSms(hostContext, phone, body) }
      },
      onDismiss = { showRideChatDialog = false }
    )
  }

  // Fallback dialog when customer phone is privacy-masked
  if (showMaskedCallFallback && activeRide != null) {
    val isArrived = activeRide.statusEnum() == RideStatus.DRIVER_ARRIVED
    MaskedPhoneCallFallbackDialog(
      customerName = activeRide.customerName.ifBlank { "Customer" },
      maskedPhone = activeRide.customerMaskedPhone,
      isArrived = isArrived,
      onSendCallbackRequest = {
        val text = if (isArrived) {
          "I have reached your pickup location. Please call me or come out when ready."
        } else {
          "Hi! I accepted your ride. Please call me or reply here to confirm your pickup location."
        }
        onSendRideMessage(activeRide.id, text)
        showRideChatDialog = true
      },
      onOpenChat = { showRideChatDialog = true },
      onDismiss = { showMaskedCallFallback = false }
    )
  }

  // Cancel Ride Dialog
  cancelTargetRideId?.let { rideId ->
    var reason by remember { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { cancelTargetRideId = null },
      title = { Text(localizedContext.getString(R.string.cancel_ride_cta)) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Provide a cancellation reason (recorded in ride audit trail).")
          OutlinedTextField(
            value = reason,
            onValueChange = { reason = it },
            label = { Text("Cancellation Reason") },
            modifier = Modifier.fillMaxWidth().testTag("cancel_reason_input")
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            onCancelRide(rideId, reason)
            cancelTargetRideId = null
          },
          enabled = reason.trim().length >= 3,
          colors = ButtonDefaults.buttonColors(containerColor = SignalCrimson),
          modifier = Modifier.testTag("confirm_cancel_ride_button")
        ) { Text("Confirm Cancel") }
      },
      dismissButton = {
        TextButton(onClick = { cancelTargetRideId = null }) { Text("Keep Ride") }
      }
    )
  }
}

@Composable
private fun IncomingRideOfferCard(
  offer: RideOffer,
  secondsLeft: Long,
  localizedContext: Context,
  isBusy: Boolean,
  onAccept: () -> Unit,
  onReject: () -> Unit
) {
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
    modifier = Modifier.fillMaxWidth().testTag("incoming_ride_offer_card")
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = localizedContext.getString(R.string.incoming_ride_title),
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold
        )
        Surface(shape = RoundedCornerShape(50), color = SeaBluePrimary) {
          Text(
            text = localizedContext.getString(R.string.expires_in, secondsLeft),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = PureWhite,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
          )
        }
      }

      LinearProgressIndicator(
        progress = { (secondsLeft.toFloat() / 15f).coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth()
      )

      Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Default.TripOrigin, contentDescription = null, tint = SignalEmerald, modifier = Modifier.size(18.dp))
        Text("${localizedContext.getString(R.string.pickup_label)}: ${offer.pickupAddress}", style = MaterialTheme.typography.bodyMedium)
      }
      Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Default.LocationOn, contentDescription = null, tint = SignalCrimson, modifier = Modifier.size(18.dp))
        Text("${localizedContext.getString(R.string.drop_label)}: ${offer.dropAddress}", style = MaterialTheme.typography.bodyMedium)
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
          text = "${String.format("%.1f", offer.estimatedDistanceKm)} km • ${offer.estimatedDurationMin} min",
          style = MaterialTheme.typography.labelLarge
        )
        Text(
          text = "${AppTimeAndCurrency.formatInr(offer.estimatedFareInr)} (${offer.paymentMethod})",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = BrandCobalt
        )
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(
          onClick = onReject,
          enabled = !isBusy,
          modifier = Modifier.weight(1f).height(48.dp).testTag("reject_ride_button")
        ) {
          Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(localizedContext.getString(R.string.reject_ride_cta))
        }
        Button(
          onClick = onAccept,
          enabled = !isBusy && secondsLeft > 0,
          modifier = Modifier.weight(1.4f).height(48.dp).testTag("accept_ride_button")
        ) {
          Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(localizedContext.getString(R.string.accept_ride_cta))
        }
      }
    }
  }
}

@Composable
private fun ActiveRideManagementCard(
  ride: Ride,
  messageCount: Int,
  driverVehicle: VehicleCategory,
  localizedContext: Context,
  isBusy: Boolean,
  onCallCustomer: () -> Unit,
  onOpenMessageChat: () -> Unit,
  onSendQuickMessage: (String) -> Unit,
  onNavigateTo: (Double, Double) -> Unit,
  onMarkArrived: () -> Unit,
  onRequestStartOtp: () -> Unit,
  onRequestComplete: () -> Unit,
  onRequestCancel: () -> Unit
) {
  val status = ride.statusEnum()
  val isPickupStage = status == RideStatus.DRIVER_ASSIGNED || status == RideStatus.DRIVER_ARRIVED
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    elevation = CardDefaults.cardElevation(defaultElevation = 5.dp),
    modifier = Modifier.fillMaxWidth().testTag("active_ride_card")
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = localizedContext.getString(R.string.active_ride_title),
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold
        )
        Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primaryContainer) {
          Text(
            text = status.name.replace("_", " "),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
          )
        }
      }

      Text(
        text = "Customer: ${ride.customerName} (${ride.customerPhone?.takeIf { it.isNotBlank() } ?: ride.customerMaskedPhone})",
        style = MaterialTheme.typography.labelLarge
      )
      Text("${localizedContext.getString(R.string.pickup_label)}: ${ride.pickupAddress}", style = MaterialTheme.typography.bodyMedium)
      Text("${localizedContext.getString(R.string.drop_label)}: ${ride.dropAddress}", style = MaterialTheme.typography.bodyMedium)
      Text(
        text = "Est. Fare: ${AppTimeAndCurrency.formatInr(ride.estimatedFareInr)} • ${ride.paymentMethod} • ${String.format("%.1f", ride.estimatedDistanceKm)} km",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = BrandCobalt
      )

      // Call & Message Customer Section (highlighted after accepting & after reaching pickup)
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = SeaBlueContainer.copy(alpha = if (isPickupStage) 0.72f else 0.40f),
        modifier = Modifier.fillMaxWidth()
      ) {
        Column(
          modifier = Modifier.padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          if (isPickupStage) {
            Text(
              text = if (status == RideStatus.DRIVER_ARRIVED) {
                localizedContext.getString(R.string.arrived_inform_banner)
              } else {
                localizedContext.getString(R.string.confirm_location_banner)
              },
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.SemiBold,
              color = SeaBlueDeep
            )
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            Button(
              onClick = onCallCustomer,
              colors = ButtonDefaults.buttonColors(containerColor = SeaBluePrimary),
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("call_customer_button")
            ) {
              Icon(Icons.Default.Call, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = localizedContext.getString(R.string.call_customer_cta),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
              )
            }

            OutlinedButton(
              onClick = onOpenMessageChat,
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("message_customer_button")
            ) {
              Icon(Icons.AutoMirrored.Filled.Message, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = if (messageCount > 0) {
                  "${localizedContext.getString(R.string.message_customer_cta)} ($messageCount)"
                } else {
                  localizedContext.getString(R.string.message_customer_cta)
                },
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
              )
            }
          }

          // One-tap quick inform chips right on the card for fast driver use
          if (isPickupStage) {
            val quickCardChips = if (status == RideStatus.DRIVER_ARRIVED) {
              listOf(
                "I've arrived" to localizedContext.getString(R.string.quick_msg_arrived),
                "Waiting outside" to localizedContext.getString(R.string.quick_msg_waiting_outside),
                "Share OTP" to localizedContext.getString(R.string.quick_msg_share_otp)
              )
            } else {
              listOf(
                "Confirm pickup" to localizedContext.getString(R.string.quick_msg_confirm_pickup),
                "On the way" to localizedContext.getString(R.string.quick_msg_on_the_way),
                "Share landmark" to localizedContext.getString(R.string.quick_msg_share_landmark)
              )
            }
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
              quickCardChips.forEachIndexed { idx, (label, fullMsg) ->
                AssistChip(
                  onClick = { onSendQuickMessage(fullMsg) },
                  label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                  colors = AssistChipDefaults.assistChipColors(
                    containerColor = PureWhite,
                    labelColor = SeaBlueDeep
                  ),
                  modifier = Modifier.testTag("active_ride_quick_msg_$idx")
                )
              }
            }
          }
        }
      }

      Text(
        text = localizedContext.getString(R.string.active_ride_grace_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )

      // Navigation CTA
      OutlinedButton(
        onClick = {
          if (status == RideStatus.IN_PROGRESS) onNavigateTo(ride.dropLat, ride.dropLng)
          else onNavigateTo(ride.pickupLat, ride.pickupLng)
        },
        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("navigate_google_maps_button")
      ) {
        Icon(Icons.Default.Directions, contentDescription = null)
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          if (status == RideStatus.IN_PROGRESS) localizedContext.getString(R.string.navigate_drop_cta)
          else localizedContext.getString(R.string.navigate_pickup_cta)
        )
      }

      // Primary State Transition Action
      when (status) {
        RideStatus.DRIVER_ASSIGNED -> {
          Button(
            onClick = onMarkArrived,
            enabled = !isBusy,
            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("mark_arrived_button")
          ) { Text(localizedContext.getString(R.string.mark_arrived_cta)) }
        }
        RideStatus.DRIVER_ARRIVED -> {
          Button(
            onClick = onRequestStartOtp,
            enabled = !isBusy,
            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("start_trip_button")
          ) { Text(localizedContext.getString(R.string.start_trip_cta)) }
        }
        RideStatus.IN_PROGRESS -> {
          Button(
            onClick = onRequestComplete,
            enabled = !isBusy,
            colors = ButtonDefaults.buttonColors(containerColor = SignalEmerald),
            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("complete_trip_button")
          ) { Text(localizedContext.getString(R.string.complete_trip_cta)) }
        }
        else -> Unit
      }

      if (status == RideStatus.DRIVER_ASSIGNED || status == RideStatus.DRIVER_ARRIVED) {
        TextButton(
          onClick = onRequestCancel,
          enabled = !isBusy,
          colors = ButtonDefaults.textButtonColors(contentColor = SignalCrimson),
          modifier = Modifier.align(Alignment.End).testTag("cancel_active_ride_button")
        ) {
          Text(localizedContext.getString(R.string.cancel_ride_cta))
        }
      }

      if (ride.statusHistory.isNotEmpty()) {
        HorizontalDivider()
        Text("Trip Timeline", style = MaterialTheme.typography.labelLarge)
        ride.statusHistory.forEach { evt ->
          Text(
            text = "• ${evt.status.replace("_", " ")} — ${AppTimeAndCurrency.formatIstDateTime(evt.timestamp)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      }
    }
  }
}

private fun launchCustomerCall(context: Context, phoneNumber: String) {
  val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phoneNumber"))
  runCatching { context.startActivity(intent) }
}

private fun launchCustomerSms(context: Context, phoneNumber: String, body: String) {
  val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$phoneNumber")).apply {
    putExtra("sms_body", body)
  }
  runCatching { context.startActivity(intent) }
}

private fun launchGoogleMapsNavigation(
  context: Context,
  lat: Double,
  lng: Double,
  vehicleCategory: VehicleCategory
) {
  val mode = if (vehicleCategory == VehicleCategory.BIKE_TAXI) "l" else "d"
  val navUri = Uri.parse("google.navigation:q=$lat,$lng&mode=$mode")
  val mapIntent = Intent(Intent.ACTION_VIEW, navUri).apply {
    setPackage("com.google.android.apps.maps")
  }
  if (mapIntent.resolveActivity(context.packageManager) != null) {
    context.startActivity(mapIntent)
  } else {
    val webUri = Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$lat,$lng")
    context.startActivity(Intent(Intent.ACTION_VIEW, webUri))
  }
}
