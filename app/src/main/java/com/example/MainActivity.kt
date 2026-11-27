package com.example

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CardMembership
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.core.FirebaseServices
import com.example.core.LocalDriverPreferences
import com.example.core.LocationTracker
import com.example.core.RideOfferNotificationHelper
import com.example.core.UserPreferencesRepository
import com.example.core.rememberLocalizedContext
import com.example.data.repository.AuthRepository
import com.example.data.repository.DriverRepository
import com.example.data.repository.RideRepository
import com.example.data.repository.SubscriptionAndEarningsRepository
import com.example.domain.model.ApprovalStatus
import com.example.domain.model.DriverProfile
import com.example.domain.model.KycDocType
import com.example.domain.model.UiState
import com.example.ui.components.IncomingRidePopupDialog
import com.example.ui.navigation.RouteEarnings
import com.example.ui.navigation.RouteHome
import com.example.ui.navigation.RouteProfile
import com.example.ui.navigation.RouteSubscription
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.DriverOnboardingScreen
import com.example.ui.screens.EarningsScreen
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.ProfileAndSupportScreen
import com.example.ui.screens.SubscriptionScreen
import com.example.ui.screens.VerificationPendingScreen
import com.example.ui.theme.BRidesDriverTheme
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SeaBlueContainer
import com.example.ui.theme.SeaBluePrimary
import com.example.ui.viewmodel.AuthViewModel
import com.example.ui.viewmodel.DriverSessionViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class PendingRideNotificationAction(
  val rideId: String,
  val action: String,
  val nonce: Long = System.currentTimeMillis()
)

class MainActivity : ComponentActivity() {

  private val _pendingRideAction = MutableStateFlow<PendingRideNotificationAction?>(null)
  private val pendingRideAction: StateFlow<PendingRideNotificationAction?> = _pendingRideAction.asStateFlow()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    extractRideOfferIntent(intent)
    enableEdgeToEdge()
    setContent {
      BRidesDriverTheme {
        BRidesDriverRoot(
          pendingRideActionFlow = pendingRideAction,
          onConsumeRideAction = { _pendingRideAction.value = null }
        )
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    extractRideOfferIntent(intent)
  }

  private fun extractRideOfferIntent(intent: Intent?) {
    val rideId = intent?.getStringExtra(RideOfferNotificationHelper.EXTRA_RIDE_OFFER_ID)
    if (!rideId.isNullOrBlank()) {
      val action = intent.getStringExtra(RideOfferNotificationHelper.EXTRA_RIDE_OFFER_ACTION)
        ?: RideOfferNotificationHelper.ACTION_OPEN_OFFER
      _pendingRideAction.value = PendingRideNotificationAction(rideId = rideId, action = action)
      // Clear extras so configuration changes do not replay the action
      intent.removeExtra(RideOfferNotificationHelper.EXTRA_RIDE_OFFER_ID)
      intent.removeExtra(RideOfferNotificationHelper.EXTRA_RIDE_OFFER_ACTION)
    }
  }
}

@Composable
fun BRidesDriverRoot(
  pendingRideActionFlow: StateFlow<PendingRideNotificationAction?> = MutableStateFlow(null),
  onConsumeRideAction: () -> Unit = {}
) {
  val context = LocalContext.current
  val appContext = context.applicationContext
  val scope = rememberCoroutineScope()

  val prefsRepo = remember(appContext) { UserPreferencesRepository(appContext) }
  val prefs by prefsRepo.preferences.collectAsStateWithLifecycle(initialValue = LocalDriverPreferences())
  val localizedContext = rememberLocalizedContext(prefs.languageCode)

  val authRepo = remember(appContext) { AuthRepository(appContext) }
  val currentUser by authRepo.authStateFlow().collectAsStateWithLifecycle(initialValue = authRepo.currentUser())
  val firebaseConfigStatus = remember(appContext) { FirebaseServices.checkConfiguration(appContext) }
  val pendingRideAction by pendingRideActionFlow.collectAsStateWithLifecycle()

  val user = currentUser
  if (user == null) {
    val authViewModel: AuthViewModel = viewModel(
      factory = viewModelFactory {
        initializer { AuthViewModel(AuthRepository(this[APPLICATION_KEY]!!.applicationContext)) }
      }
    )
    AuthScreen(
      viewModel = authViewModel,
      localizedContext = localizedContext,
      currentLanguage = prefs.languageCode,
      onLanguageChanged = { lang -> scope.launch { prefsRepo.setLanguage(lang) } },
      firebaseConfigStatus = firebaseConfigStatus
    )
  } else {
    key(user.uid) {
      val sessionViewModel: DriverSessionViewModel = viewModel(
        key = user.uid,
        factory = viewModelFactory {
          initializer {
            val app = checkNotNull(this[APPLICATION_KEY])
            DriverSessionViewModel(
              currentUserId = user.uid,
              authRepository = AuthRepository(app),
              driverRepository = DriverRepository(app),
              rideRepository = RideRepository(app),
              subEarningsRepository = SubscriptionAndEarningsRepository(app),
              preferencesRepository = UserPreferencesRepository(app),
              locationTracker = LocationTracker(app)
            )
          }
        }
      )

      AuthenticatedDriverShell(
        phoneNumber = user.phoneNumber ?: "",
        displayName = user.displayName ?: "",
        viewModel = sessionViewModel,
        localizedContext = localizedContext,
        currentLanguage = prefs.languageCode,
        firebaseConfigStatus = firebaseConfigStatus,
        pendingRideAction = pendingRideAction,
        onConsumeRideAction = onConsumeRideAction
      )
    }
  }
}

private data class NavItemSpec<T : Any>(
  val route: T,
  val labelRes: Int,
  val icon: ImageVector,
  val testTag: String
)

@Composable
private fun AuthenticatedDriverShell(
  phoneNumber: String,
  displayName: String,
  viewModel: DriverSessionViewModel,
  localizedContext: Context,
  currentLanguage: String,
  firebaseConfigStatus: com.example.core.FirebaseConfigurationStatus,
  pendingRideAction: PendingRideNotificationAction?,
  onConsumeRideAction: () -> Unit
) {
  val profileState by viewModel.profileState.collectAsStateWithLifecycle()
  val kycDocsState by viewModel.kycDocuments.collectAsStateWithLifecycle()
  val feedback by viewModel.actionFeedback.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }

  var showDashboardPreview by remember { mutableStateOf(false) }
  var showDocsUploadOnly by remember { mutableStateOf(false) }

  LaunchedEffect(feedback.errorMessage, feedback.successMessage) {
    val msg = feedback.errorMessage ?: feedback.successMessage
    if (!msg.isNullOrBlank()) {
      snackbarHostState.showSnackbar(msg)
      viewModel.clearFeedback()
    }
  }

  when (val state = profileState) {
    is UiState.Loading -> {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = SeaBluePrimary)
      }
    }
    is UiState.Error -> {
      Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(
          text = state.message,
          color = MaterialTheme.colorScheme.error,
          style = MaterialTheme.typography.bodyLarge
        )
      }
    }
    is UiState.Success -> {
      val profile = state.data
      val existingDocs = (kycDocsState as? UiState.Success)?.data.orEmpty()
      val uploadedTypes = remember(existingDocs) {
        existingDocs.map { KycDocType.safeFrom(it.docType) }.toSet()
      }
      val hasAllRequiredDocs = KycDocType.IDENTITY in uploadedTypes &&
        KycDocType.DRIVING_LICENCE in uploadedTypes &&
        KycDocType.VEHICLE_RC in uploadedTypes

      if (profile == null) {
        DriverOnboardingScreen(
          phoneNumber = phoneNumber,
          initialDisplayName = displayName,
          existingProfile = null,
          existingDocuments = emptyList(),
          startAtDocumentsStep = false,
          localizedContext = localizedContext,
          currentLanguage = currentLanguage,
          onLanguageChanged = viewModel::setLanguage,
          feedback = feedback,
          onCompleteRegistration = { profileAlreadyExists, fullName, resolvedPhone, addr, cat, reg, model, dl, exp, photo, docs ->
            viewModel.completeDriverRegistration(
              profileAlreadyExists = profileAlreadyExists,
              fullName = fullName,
              phoneNumber = resolvedPhone,
              address = addr,
              vehicleCategory = cat,
              vehicleRegistrationNumber = reg,
              vehicleModel = model,
              drivingLicenceNumber = dl,
              drivingLicenceExpiry = exp,
              languageCode = currentLanguage,
              profilePhotoUri = photo,
              documents = docs
            )
          },
          onLogout = { viewModel.signOut() }
        )
      } else {
        val approval = profile.approvalEnum()
        val isPendingOrRejected = approval == ApprovalStatus.PENDING || approval == ApprovalStatus.REJECTED

        if (showDocsUploadOnly) {
          DriverOnboardingScreen(
            phoneNumber = profile.phoneNumber.ifBlank { phoneNumber },
            initialDisplayName = profile.fullName.ifBlank { displayName },
            existingProfile = profile,
            existingDocuments = existingDocs,
            startAtDocumentsStep = true,
            localizedContext = localizedContext,
            currentLanguage = currentLanguage,
            onLanguageChanged = viewModel::setLanguage,
            feedback = feedback,
            onCompleteRegistration = { _, fullName, resolvedPhone, addr, cat, reg, model, dl, exp, photo, docs ->
              viewModel.completeDriverRegistration(
                profileAlreadyExists = true,
                fullName = fullName,
                phoneNumber = resolvedPhone,
                address = addr,
                vehicleCategory = cat,
                vehicleRegistrationNumber = reg,
                vehicleModel = model,
                drivingLicenceNumber = dl,
                drivingLicenceExpiry = exp,
                languageCode = currentLanguage,
                profilePhotoUri = photo,
                documents = docs,
                onCompleted = { showDocsUploadOnly = false }
              )
            },
            onBackFromDocumentsOnly = { showDocsUploadOnly = false },
            onLogout = { viewModel.signOut() }
          )
        } else if (isPendingOrRejected && !showDashboardPreview) {
          if (kycDocsState is UiState.Success && !hasAllRequiredDocs && approval == ApprovalStatus.PENDING) {
            // Driver profile exists but required documents are not yet uploaded -> open Documents Uploading step directly
            DriverOnboardingScreen(
              phoneNumber = profile.phoneNumber.ifBlank { phoneNumber },
              initialDisplayName = profile.fullName.ifBlank { displayName },
              existingProfile = profile,
              existingDocuments = existingDocs,
              startAtDocumentsStep = true,
              localizedContext = localizedContext,
              currentLanguage = currentLanguage,
              onLanguageChanged = viewModel::setLanguage,
              feedback = feedback,
              onCompleteRegistration = { _, fullName, resolvedPhone, addr, cat, reg, model, dl, exp, photo, docs ->
                viewModel.completeDriverRegistration(
                  profileAlreadyExists = true,
                  fullName = fullName,
                  phoneNumber = resolvedPhone,
                  address = addr,
                  vehicleCategory = cat,
                  vehicleRegistrationNumber = reg,
                  vehicleModel = model,
                  drivingLicenceNumber = dl,
                  drivingLicenceExpiry = exp,
                  languageCode = currentLanguage,
                  profilePhotoUri = photo,
                  documents = docs
                )
              },
              onLogout = { viewModel.signOut() }
            )
          } else {
            // Show Under Verification (takes up to 24 hrs) screen
            VerificationPendingScreen(
              profile = profile,
              documents = existingDocs,
              localizedContext = localizedContext,
              currentLanguage = currentLanguage,
              onLanguageChanged = viewModel::setLanguage,
              onUploadOrUpdateDocuments = { showDocsUploadOnly = true },
              onOpenDashboardPreview = { showDashboardPreview = true },
              onLogout = { viewModel.signOut() }
            )
          }
        } else {
          DriverMainWorkspace(
            profile = profile,
            viewModel = viewModel,
            localizedContext = localizedContext,
            currentLanguage = currentLanguage,
            firebaseConfigStatus = firebaseConfigStatus,
            snackbarHostState = snackbarHostState,
            pendingRideAction = pendingRideAction,
            onConsumeRideAction = onConsumeRideAction
          )
        }
      }
    }
  }
}

@Composable
private fun DriverMainWorkspace(
  profile: DriverProfile,
  viewModel: DriverSessionViewModel,
  localizedContext: Context,
  currentLanguage: String,
  firebaseConfigStatus: com.example.core.FirebaseConfigurationStatus,
  snackbarHostState: SnackbarHostState,
  pendingRideAction: PendingRideNotificationAction?,
  onConsumeRideAction: () -> Unit
) {
  val appContext = LocalContext.current.applicationContext
  val navController = rememberNavController()
  val backStackEntry by navController.currentBackStackEntryAsState()
  val currentDest = backStackEntry?.destination

  val pendingOffers by viewModel.pendingOffers.collectAsStateWithLifecycle()
  val rejectedOfferKeys by viewModel.rejectedOfferKeys.collectAsStateWithLifecycle()
  val offerCooldownUntilSec by viewModel.offerCooldownUntilSec.collectAsStateWithLifecycle()
  val activeRide by viewModel.activeRide.collectAsStateWithLifecycle()
  val activeRideMessages by viewModel.activeRideMessages.collectAsStateWithLifecycle()
  val rideHistory by viewModel.rideHistory.collectAsStateWithLifecycle()
  val earningsList by viewModel.earningsList.collectAsStateWithLifecycle()
  val earningsSummary by viewModel.earningsSummary.collectAsStateWithLifecycle()
  val subscriptionPlans by viewModel.subscriptionPlans.collectAsStateWithLifecycle()
  val subscriptionPayments by viewModel.subscriptionPayments.collectAsStateWithLifecycle()
  val commissionConfig by viewModel.commissionConfig.collectAsStateWithLifecycle()
  val paymentUpiConfig by viewModel.paymentUpiConfig.collectAsStateWithLifecycle()
  val notifications by viewModel.notifications.collectAsStateWithLifecycle()
  val currentGps by viewModel.currentGps.collectAsStateWithLifecycle()
  val activeTripTrail by viewModel.activeTripTrail.collectAsStateWithLifecycle()
  val nowEpochSeconds by viewModel.currentEpochSeconds.collectAsStateWithLifecycle()
  val feedback by viewModel.actionFeedback.collectAsStateWithLifecycle()

  // Documents tab removed completely — clean 4-tab Sea Blue & White navigation
  val navItems = remember {
    listOf(
      NavItemSpec(RouteHome, R.string.nav_home, Icons.Default.Home, "nav_home"),
      NavItemSpec(RouteEarnings, R.string.nav_earnings, Icons.Default.AccountBalanceWallet, "nav_earnings"),
      NavItemSpec(RouteSubscription, R.string.nav_subscription, Icons.Default.CardMembership, "nav_subscription"),
      NavItemSpec(RouteProfile, R.string.nav_profile, Icons.Default.Person, "nav_profile")
    )
  }

  fun navigateSingleTop(route: Any) {
    navController.navigate(route) {
      popUpTo(navController.graph.startDestinationId) { saveState = true }
      launchSingleTop = true
      restoreState = true
    }
  }

  // Clear all incoming ride notifications as soon as this driver gets an active ride or goes offline
  LaunchedEffect(activeRide?.id, profile.online) {
    if (activeRide != null || !profile.online) {
      RideOfferNotificationHelper.cancelAllOfferNotifications(appContext)
    }
  }

  // Handle direct Accept / Decline / Open taps from heads-up incoming ride notifications
  LaunchedEffect(pendingRideAction) {
    val actionEvent = pendingRideAction ?: return@LaunchedEffect
    RideOfferNotificationHelper.cancelOfferNotification(appContext, actionEvent.rideId)
    navigateSingleTop(RouteHome)
    when (actionEvent.action) {
      RideOfferNotificationHelper.ACTION_ACCEPT_OFFER -> {
        RideOfferNotificationHelper.cancelAllOfferNotifications(appContext)
        viewModel.acceptRideOffer(actionEvent.rideId)
      }
      RideOfferNotificationHelper.ACTION_DECLINE_OFFER -> {
        pendingOffers.firstOrNull { it.effectiveRideId() == actionEvent.rideId }?.let {
          viewModel.markOfferRejectedLocally(it)
        }
        viewModel.rejectRideOffer(actionEvent.rideId)
      }
      else -> Unit
    }
    onConsumeRideAction()
  }

  // All simultaneously available nearby orders when driver is Online & idle.
  // Excludes offers explicitly declined in this round or in the brief 2s inter-round breather.
  // Note: if an unaccepted offer's 15s window just expired, its status stays PENDING until
  // another driver accepts or customer cancels; after the 2s breather it triggers rebroadcast
  // and re-alerts nearby drivers automatically.
  val activePopupOffers = if (profile.online && activeRide == null) {
    pendingOffers.filter { offer ->
      val rideId = offer.effectiveRideId()
      val cooldownUntil = offerCooldownUntilSec[rideId] ?: 0L
      offer.status == "PENDING" &&
        offer.offerInstanceKey() !in rejectedOfferKeys &&
        nowEpochSeconds >= cooldownUntil
    }
  } else {
    emptyList()
  }

  if (activePopupOffers.isNotEmpty()) {
    IncomingRidePopupDialog(
      offers = activePopupOffers,
      nowEpochSeconds = nowEpochSeconds,
      localizedContext = localizedContext,
      isBusy = feedback.isBusy,
      onAccept = { offer ->
        RideOfferNotificationHelper.cancelAllOfferNotifications(appContext)
        viewModel.acceptRideOffer(offer.effectiveRideId())
        navigateSingleTop(RouteHome)
      },
      onReject = { offer ->
        RideOfferNotificationHelper.cancelOfferNotification(appContext, offer.effectiveRideId())
        viewModel.markOfferRejectedLocally(offer)
        viewModel.rejectRideOffer(offer.effectiveRideId())
      },
      onOfferCycleTimeout = { offer ->
        viewModel.onOfferAlertCycleTimeout(offer)
      }
    )
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useRail = maxWidth >= 680.dp

    Scaffold(
      contentWindowInsets = WindowInsets.safeDrawing,
      snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
      bottomBar = {
        if (!useRail) {
          NavigationBar(containerColor = PureWhite) {
            navItems.forEach { item ->
              val selected = currentDest?.hasRoute(item.route::class) == true
              NavigationBarItem(
                selected = selected,
                onClick = { navigateSingleTop(item.route) },
                icon = { Icon(item.icon, contentDescription = localizedContext.getString(item.labelRes)) },
                label = { Text(localizedContext.getString(item.labelRes), maxLines = 1) },
                colors = NavigationBarItemDefaults.colors(
                  selectedIconColor = SeaBluePrimary,
                  selectedTextColor = SeaBluePrimary,
                  indicatorColor = SeaBlueContainer,
                  unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                  unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                ),
                modifier = Modifier.testTag(item.testTag)
              )
            }
          }
        }
      }
    ) { innerPadding ->
      Row(
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding)
      ) {
        if (useRail) {
          NavigationRail(containerColor = PureWhite) {
            navItems.forEach { item ->
              val selected = currentDest?.hasRoute(item.route::class) == true
              NavigationRailItem(
                selected = selected,
                onClick = { navigateSingleTop(item.route) },
                icon = { Icon(item.icon, contentDescription = localizedContext.getString(item.labelRes)) },
                label = { Text(localizedContext.getString(item.labelRes)) },
                colors = NavigationRailItemDefaults.colors(
                  selectedIconColor = SeaBluePrimary,
                  selectedTextColor = SeaBluePrimary,
                  indicatorColor = SeaBlueContainer,
                  unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                  unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                ),
                modifier = Modifier.testTag(item.testTag)
              )
            }
          }
        }

        Box(
          modifier = Modifier.weight(1f).fillMaxSize(),
          contentAlignment = Alignment.TopCenter
        ) {
          NavHost(
            navController = navController,
            startDestination = RouteHome,
            modifier = Modifier.widthIn(max = 840.dp).fillMaxSize()
          ) {
            composable<RouteHome> {
              HomeDashboardScreen(
                profile = profile,
                localizedContext = localizedContext,
                currentGps = currentGps,
                activeTripTrail = activeTripTrail,
                earningsSummary = earningsSummary,
                activeOffers = activePopupOffers,
                activeRide = activeRide,
                activeRideMessages = activeRideMessages,
                notifications = notifications,
                nowEpochSeconds = nowEpochSeconds,
                firebaseConfigStatus = firebaseConfigStatus,
                feedback = feedback,
                onLocationPermissionResult = viewModel::onLocationPermissionResult,
                onToggleOnline = { wantOnline -> viewModel.toggleOnline(wantOnline, profile) },
                onAcceptOffer = { offer ->
                  RideOfferNotificationHelper.cancelAllOfferNotifications(appContext)
                  viewModel.acceptRideOffer(offer.effectiveRideId())
                },
                onRejectOffer = { offer ->
                  RideOfferNotificationHelper.cancelOfferNotification(appContext, offer.effectiveRideId())
                  viewModel.markOfferRejectedLocally(offer)
                  viewModel.rejectRideOffer(offer.effectiveRideId())
                },
                onMarkArrived = { rideId -> viewModel.markArrived(rideId, profile.fullName) },
                onStartTrip = viewModel::startTrip,
                onCompleteTrip = viewModel::completeTrip,
                onCancelRide = viewModel::cancelActiveRide,
                onSendRideMessage = { rideId, text -> viewModel.sendRideMessage(rideId, profile.fullName, text) },
                onMarkNotificationRead = viewModel::markNotificationRead,
                onNavigateToSubscription = { navigateSingleTop(RouteSubscription) },
                onNavigateToEarnings = { navigateSingleTop(RouteEarnings) }
              )
            }

            composable<RouteEarnings> {
              EarningsScreen(
                localizedContext = localizedContext,
                summary = earningsSummary,
                earningsState = earningsList,
                subscriptionPaymentsState = subscriptionPayments,
                commissionConfig = commissionConfig
              )
            }

            composable<RouteSubscription> {
              SubscriptionScreen(
                profile = profile,
                localizedContext = localizedContext,
                plans = subscriptionPlans,
                paymentsState = subscriptionPayments,
                paymentUpiConfig = paymentUpiConfig,
                feedback = feedback,
                onCreateOrder = viewModel::createSubscriptionOrder,
                onSubmitManualUpiPayment = viewModel::submitManualUpiPayment,
                onVerifyGatewayPayment = viewModel::verifySubscriptionPayment,
                onGatewayCheckoutError = viewModel::onRazorpayCheckoutError,
                onDismissPendingOrder = viewModel::clearPendingGatewayOrder
              )
            }

            composable<RouteProfile> {
              ProfileAndSupportScreen(
                profile = profile,
                localizedContext = localizedContext,
                currentLanguage = currentLanguage,
                rideHistoryState = rideHistory,
                feedback = feedback,
                onLanguageChanged = viewModel::setLanguage,
                onSaveProfile = viewModel::updateProfile,
                onUpdateNotificationPrefs = viewModel::updateNotificationPreferences,
                onSubmitSupportTicket = viewModel::submitSupportTicket,
                onNavigateToSubscription = { navigateSingleTop(RouteSubscription) },
                onLogout = { viewModel.signOut() }
              )
            }
          }
        }
      }
    }
  }
}
