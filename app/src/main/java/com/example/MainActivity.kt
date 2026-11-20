package com.example

import android.content.Context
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
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CardMembership
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.example.core.UserPreferencesRepository
import com.example.core.rememberLocalizedContext
import com.example.data.repository.AuthRepository
import com.example.data.repository.DriverRepository
import com.example.data.repository.RideRepository
import com.example.data.repository.SubscriptionAndEarningsRepository
import com.example.domain.model.DriverProfile
import com.example.domain.model.UiState
import com.example.ui.navigation.RouteDocuments
import com.example.ui.navigation.RouteEarnings
import com.example.ui.navigation.RouteHome
import com.example.ui.navigation.RouteProfile
import com.example.ui.navigation.RouteSubscription
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.DriverOnboardingScreen
import com.example.ui.screens.EarningsScreen
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.KycDocumentsScreen
import com.example.ui.screens.ProfileAndSupportScreen
import com.example.ui.screens.SubscriptionScreen
import com.example.ui.theme.BRidesDriverTheme
import com.example.ui.viewmodel.AuthViewModel
import com.example.ui.viewmodel.DriverSessionViewModel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      BRidesDriverTheme {
        BRidesDriverRoot()
      }
    }
  }
}

@Composable
fun BRidesDriverRoot() {
  val context = LocalContext.current
  val appContext = context.applicationContext
  val scope = rememberCoroutineScope()

  val prefsRepo = remember(appContext) { UserPreferencesRepository(appContext) }
  val prefs by prefsRepo.preferences.collectAsStateWithLifecycle(initialValue = LocalDriverPreferences())
  val localizedContext = rememberLocalizedContext(prefs.languageCode)

  val authRepo = remember(appContext) { AuthRepository(appContext) }
  val currentUser by authRepo.authStateFlow().collectAsStateWithLifecycle(initialValue = authRepo.currentUser())
  val firebaseConfigStatus = remember(appContext) { FirebaseServices.checkConfiguration(appContext) }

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
        firebaseConfigStatus = firebaseConfigStatus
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
  firebaseConfigStatus: com.example.core.FirebaseConfigurationStatus
) {
  val profileState by viewModel.profileState.collectAsStateWithLifecycle()
  val feedback by viewModel.actionFeedback.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }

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
        CircularProgressIndicator()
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
      if (profile == null) {
        DriverOnboardingScreen(
          phoneNumber = phoneNumber,
          initialDisplayName = displayName,
          localizedContext = localizedContext,
          currentLanguage = currentLanguage,
          onLanguageChanged = viewModel::setLanguage,
          feedback = feedback,
          onSubmitProfile = { fullName, resolvedPhone, addr, cat, reg, model, dl, exp, photo ->
            viewModel.createProfile(
              fullName = fullName,
              phoneNumber = resolvedPhone,
              address = addr,
              vehicleCategory = cat,
              vehicleRegistrationNumber = reg,
              vehicleModel = model,
              drivingLicenceNumber = dl,
              drivingLicenceExpiry = exp,
              languageCode = currentLanguage,
              profilePhotoUri = photo
            )
          },
          onLogout = { viewModel.signOut() }
        )
      } else {
        DriverMainWorkspace(
          profile = profile,
          viewModel = viewModel,
          localizedContext = localizedContext,
          currentLanguage = currentLanguage,
          firebaseConfigStatus = firebaseConfigStatus,
          snackbarHostState = snackbarHostState
        )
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
  snackbarHostState: SnackbarHostState
) {
  val navController = rememberNavController()
  val backStackEntry by navController.currentBackStackEntryAsState()
  val currentDest = backStackEntry?.destination

  val kycDocs by viewModel.kycDocuments.collectAsStateWithLifecycle()
  val pendingOffers by viewModel.pendingOffers.collectAsStateWithLifecycle()
  val activeRide by viewModel.activeRide.collectAsStateWithLifecycle()
  val rideHistory by viewModel.rideHistory.collectAsStateWithLifecycle()
  val earningsList by viewModel.earningsList.collectAsStateWithLifecycle()
  val earningsSummary by viewModel.earningsSummary.collectAsStateWithLifecycle()
  val subscriptionPlans by viewModel.subscriptionPlans.collectAsStateWithLifecycle()
  val subscriptionPayments by viewModel.subscriptionPayments.collectAsStateWithLifecycle()
  val commissionConfig by viewModel.commissionConfig.collectAsStateWithLifecycle()
  val paymentUpiConfig by viewModel.paymentUpiConfig.collectAsStateWithLifecycle()
  val notifications by viewModel.notifications.collectAsStateWithLifecycle()
  val currentGps by viewModel.currentGps.collectAsStateWithLifecycle()
  val nowEpochSeconds by viewModel.currentEpochSeconds.collectAsStateWithLifecycle()
  val feedback by viewModel.actionFeedback.collectAsStateWithLifecycle()

  val navItems = remember {
    listOf(
      NavItemSpec(RouteHome, R.string.nav_home, Icons.Default.Home, "nav_home"),
      NavItemSpec(RouteEarnings, R.string.nav_earnings, Icons.Default.AccountBalanceWallet, "nav_earnings"),
      NavItemSpec(RouteSubscription, R.string.nav_subscription, Icons.Default.CardMembership, "nav_subscription"),
      NavItemSpec(RouteDocuments, R.string.nav_kyc, Icons.Default.Badge, "nav_kyc"),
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

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useRail = maxWidth >= 680.dp

    Scaffold(
      contentWindowInsets = WindowInsets.safeDrawing,
      snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
      bottomBar = {
        if (!useRail) {
          NavigationBar {
            navItems.forEach { item ->
              val selected = currentDest?.hasRoute(item.route::class) == true
              NavigationBarItem(
                selected = selected,
                onClick = { navigateSingleTop(item.route) },
                icon = { Icon(item.icon, contentDescription = localizedContext.getString(item.labelRes)) },
                label = { Text(localizedContext.getString(item.labelRes), maxLines = 1) },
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
          NavigationRail {
            navItems.forEach { item ->
              val selected = currentDest?.hasRoute(item.route::class) == true
              NavigationRailItem(
                selected = selected,
                onClick = { navigateSingleTop(item.route) },
                icon = { Icon(item.icon, contentDescription = localizedContext.getString(item.labelRes)) },
                label = { Text(localizedContext.getString(item.labelRes)) },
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
                earningsSummary = earningsSummary,
                pendingOffers = pendingOffers,
                activeRide = activeRide,
                notifications = notifications,
                nowEpochSeconds = nowEpochSeconds,
                firebaseConfigStatus = firebaseConfigStatus,
                feedback = feedback,
                onLocationPermissionResult = viewModel::onLocationPermissionResult,
                onToggleOnline = { wantOnline -> viewModel.toggleOnline(wantOnline, profile) },
                onAcceptOffer = viewModel::acceptRideOffer,
                onRejectOffer = viewModel::rejectRideOffer,
                onMarkArrived = viewModel::markArrived,
                onStartTrip = viewModel::startTrip,
                onCompleteTrip = viewModel::completeTrip,
                onCancelRide = viewModel::cancelActiveRide,
                onMarkNotificationRead = viewModel::markNotificationRead,
                onNavigateToSubscription = { navigateSingleTop(RouteSubscription) },
                onNavigateToDocuments = { navigateSingleTop(RouteDocuments) },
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

            composable<RouteDocuments> {
              KycDocumentsScreen(
                localizedContext = localizedContext,
                documentsState = kycDocs,
                feedback = feedback,
                onUploadDocument = viewModel::uploadKycDocument,
                onResolvePreviewUrl = viewModel::getDocumentPreviewUrl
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
                onNavigateToDocuments = { navigateSingleTop(RouteDocuments) },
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
