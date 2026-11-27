package com.example.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.AppTimeAndCurrency
import com.example.core.AppTimeAndCurrency.toInstantCompat
import com.example.core.DriverGpsPoint
import com.example.core.LocationTracker
import com.example.core.UserPreferencesRepository
import com.example.data.repository.AuthRepository
import com.example.data.repository.CreatedSubscriptionOrder
import com.example.data.repository.DriverRepository
import com.example.data.repository.RideRepository
import com.example.data.repository.SubscriptionAndEarningsRepository
import com.example.domain.model.CommissionConfig
import com.example.domain.model.DriverDocument
import com.example.domain.model.DriverEarning
import com.example.domain.model.DriverEligibility
import com.example.domain.model.DriverNotification
import com.example.domain.model.DriverProfile
import com.example.domain.model.KycDocType
import com.example.domain.model.PaymentUpiConfig
import com.example.domain.model.Ride
import com.example.domain.model.RideMessage
import com.example.domain.model.RideOffer
import com.example.domain.model.RideStatus
import com.example.domain.model.SubscriptionPayment
import com.example.domain.model.SubscriptionPlan
import com.example.domain.model.SupportCategory
import com.example.domain.model.UiState
import com.example.domain.model.VehicleCategory
import com.example.domain.model.evaluateEligibility
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant

data class KycUploadDraft(
  val docType: KycDocType,
  val documentNumber: String,
  val expiryDate: String? = null,
  val fileUri: Uri
)

data class DriverActionFeedback(
  val isBusy: Boolean = false,
  val progressMessage: String? = null,
  val errorMessage: String? = null,
  val successMessage: String? = null,
  val pendingGatewayOrder: CreatedSubscriptionOrder? = null
)

data class EarningsSummary(
  val todayGrossInr: Double = 0.0,
  val todayNetInr: Double = 0.0,
  val todayRideCount: Int = 0,
  val weekNetInr: Double = 0.0,
  val weekRideCount: Int = 0,
  val monthNetInr: Double = 0.0,
  val monthRideCount: Int = 0,
  val cashTotalInr: Double = 0.0,
  val upiTotalInr: Double = 0.0
)

@OptIn(ExperimentalCoroutinesApi::class)
class DriverSessionViewModel(
  private val currentUserId: String,
  private val authRepository: AuthRepository,
  private val driverRepository: DriverRepository,
  private val rideRepository: RideRepository,
  private val subEarningsRepository: SubscriptionAndEarningsRepository,
  private val preferencesRepository: UserPreferencesRepository,
  private val locationTracker: LocationTracker
) : ViewModel() {

  private val _actionFeedback = MutableStateFlow(DriverActionFeedback())
  val actionFeedback: StateFlow<DriverActionFeedback> = _actionFeedback.asStateFlow()

  private val _currentGps = MutableStateFlow<DriverGpsPoint?>(null)
  val currentGps: StateFlow<DriverGpsPoint?> = _currentGps.asStateFlow()

  private val _activeTripTrail = MutableStateFlow<List<DriverGpsPoint>>(emptyList())
  val activeTripTrail: StateFlow<List<DriverGpsPoint>> = _activeTripTrail.asStateFlow()

  private val _hasLocationPermission = MutableStateFlow(false)
  private var lastFirestoreLocationSyncMs: Long = 0L
  private var activeTrailRideId: String? = null

  private val _rejectedOfferKeys = MutableStateFlow<Set<String>>(emptySet())
  val rejectedOfferKeys: StateFlow<Set<String>> = _rejectedOfferKeys.asStateFlow()

  // Brief inter-round cooldown (epoch seconds) after a 15s alert finishes unaccepted before re-showing
  private val _offerCooldownUntilSec = MutableStateFlow<Map<String, Long>>(emptyMap())
  val offerCooldownUntilSec: StateFlow<Map<String, Long>> = _offerCooldownUntilSec.asStateFlow()

  val profileState: StateFlow<UiState<DriverProfile?>> = driverRepository.observeDriverProfile(currentUserId)
    .map<DriverProfile?, UiState<DriverProfile?>> { UiState.Success(it) }
    .catch { err -> emit(unwrapStreamError(err, "Failed to load driver profile")) }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

  val kycDocuments: StateFlow<UiState<List<DriverDocument>>> = driverRepository.observeKycDocuments(currentUserId)
    .map<List<DriverDocument>, UiState<List<DriverDocument>>> { UiState.Success(it) }
    .catch { err -> emit(unwrapStreamError(err, "Failed to load KYC documents")) }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

  val pendingOffers: StateFlow<List<RideOffer>> = rideRepository.observePendingRideOffers(currentUserId)
    .catch { err: Throwable ->
      if (isPureCancellation(err)) throw err
      emit(emptyList())
    }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

  val activeRide: StateFlow<Ride?> = profileState
    .flatMapLatest { state ->
      val activeId = (state as? UiState.Success)?.data?.activeRideId
      if (activeId.isNullOrBlank()) flowOf(null)
      else rideRepository.observeRide(activeId)
    }
    .catch { err ->
      if (isPureCancellation(err)) throw err
      emit(null)
    }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

  val activeRideMessages: StateFlow<List<RideMessage>> = activeRide
    .flatMapLatest { ride ->
      val rideId = ride?.id
      if (rideId.isNullOrBlank()) flowOf(emptyList())
      else rideRepository.observeRideMessages(rideId)
    }
    .catch { err ->
      if (isPureCancellation(err)) throw err
      emit(emptyList())
    }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

  val rideHistory: StateFlow<UiState<List<Ride>>> = rideRepository.observeDriverRideHistory(currentUserId)
    .map<List<Ride>, UiState<List<Ride>>> { UiState.Success(it) }
    .catch { err -> emit(unwrapStreamError(err, "Failed to load ride history")) }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

  val earningsList: StateFlow<UiState<List<DriverEarning>>> = subEarningsRepository.observeDriverEarnings(currentUserId)
    .map<List<DriverEarning>, UiState<List<DriverEarning>>> { UiState.Success(it) }
    .catch { err -> emit(unwrapStreamError(err, "Failed to load earnings")) }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

  val earningsSummary: StateFlow<EarningsSummary> = earningsList
    .map { state ->
      val items = (state as? UiState.Success)?.data.orEmpty()
      val now = Instant.now()
      val todayItems = items.filter { AppTimeAndCurrency.isTodayInIst(it.rideCompletedAt, now) }
      val weekItems = items.filter { AppTimeAndCurrency.isThisWeekInIst(it.rideCompletedAt, now) }
      val monthItems = items.filter { AppTimeAndCurrency.isThisMonthInIst(it.rideCompletedAt, now) }
      EarningsSummary(
        todayGrossInr = todayItems.sumOf { it.grossFareInr },
        todayNetInr = todayItems.sumOf { it.netDriverEarningInr },
        todayRideCount = todayItems.size,
        weekNetInr = weekItems.sumOf { it.netDriverEarningInr },
        weekRideCount = weekItems.size,
        monthNetInr = monthItems.sumOf { it.netDriverEarningInr },
        monthRideCount = monthItems.size,
        cashTotalInr = items.filter { it.paymentMethod == "CASH" }.sumOf { it.netDriverEarningInr },
        upiTotalInr = items.filter { it.paymentMethod == "UPI" }.sumOf { it.netDriverEarningInr }
      )
    }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), EarningsSummary())

  val subscriptionPlans: StateFlow<List<SubscriptionPlan>> = profileState
    .flatMapLatest { state ->
      val category = (state as? UiState.Success)?.data?.vehicleEnum() ?: VehicleCategory.AUTO_RICKSHAW
      subEarningsRepository.observePlansForVehicle(category)
    }
    .catch { err ->
      if (isPureCancellation(err)) throw err
      emit(emptyList())
    }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

  val subscriptionPayments: StateFlow<UiState<List<SubscriptionPayment>>> =
    subEarningsRepository.observeSubscriptionPayments(currentUserId)
      .map<List<SubscriptionPayment>, UiState<List<SubscriptionPayment>>> { UiState.Success(it) }
      .catch { err -> emit(unwrapStreamError(err, "Failed to load subscription payments")) }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

  val commissionConfig: StateFlow<CommissionConfig> = subEarningsRepository.observeCommissionConfig()
    .catch { err ->
      if (isPureCancellation(err)) throw err
      emit(CommissionConfig(enabled = false, ratePercent = 0.0))
    }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), CommissionConfig())

  val paymentUpiConfig: StateFlow<PaymentUpiConfig> = subEarningsRepository.observePaymentUpiConfig()
    .catch { err ->
      if (isPureCancellation(err)) throw err
      emit(PaymentUpiConfig())
    }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), PaymentUpiConfig())

  val notifications: StateFlow<List<DriverNotification>> = driverRepository.observeNotifications(currentUserId)
    .catch { err ->
      if (isPureCancellation(err)) throw err
      emit(emptyList())
    }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

  // Real-time ticker in seconds for offer expiry countdowns & IST grace boundary updates
  val currentEpochSeconds: StateFlow<Long> = flow {
    while (true) {
      emit(Instant.now().epochSecond)
      delay(1000L)
    }
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), Instant.now().epochSecond)

  init {
    observeAdaptiveLiveLocation()
  }

  private fun observeAdaptiveLiveLocation() {
    viewModelScope.launch {
      combine(
        _hasLocationPermission,
        activeRide.map { ride -> ride?.id to ride?.statusEnum() }.distinctUntilChanged()
      ) { granted, (rideId, status) ->
        Triple(granted, rideId, status)
      }
        .distinctUntilChanged()
        .flatMapLatest { (granted, rideId, status) ->
          if (status != RideStatus.IN_PROGRESS || rideId != activeTrailRideId) {
            if (status == RideStatus.IN_PROGRESS) {
              activeTrailRideId = rideId
              val seed = _currentGps.value
              _activeTripTrail.value = if (seed != null) listOf(seed) else emptyList()
            } else {
              activeTrailRideId = null
              _activeTripTrail.value = emptyList()
            }
          }
          if (!granted) {
            flowOf<Pair<RideStatus?, DriverGpsPoint>>()
          } else {
            val (intervalMs, minIntervalMs, minDistanceMeters) = when (status) {
              RideStatus.IN_PROGRESS -> Triple(1500L, 1000L, 2f)
              RideStatus.DRIVER_ASSIGNED, RideStatus.DRIVER_ARRIVED -> Triple(3000L, 1500L, 4f)
              else -> Triple(6000L, 3000L, 8f)
            }
            locationTracker.observeLocationUpdates(
              intervalMs = intervalMs,
              minIntervalMs = minIntervalMs,
              minDistanceMeters = minDistanceMeters
            )
              .map { point -> status to point }
              .catch { /* Handled cleanly if GPS is temporarily disabled */ }
          }
        }
        .collect { (status, rawPoint) ->
          val prev = _currentGps.value
          val resolvedBearing = when {
            rawPoint.hasBearing && rawPoint.bearing > 0.0 -> rawPoint.bearing
            prev != null && LocationTracker.distanceMeters(
              prev.latitude,
              prev.longitude,
              rawPoint.latitude,
              rawPoint.longitude
            ) >= 2.5f -> LocationTracker.bearingDegrees(
              prev.latitude,
              prev.longitude,
              rawPoint.latitude,
              rawPoint.longitude
            ).toDouble()
            prev != null -> prev.bearing
            else -> rawPoint.bearing
          }

          val enrichedPoint = rawPoint.copy(
            bearing = resolvedBearing,
            hasBearing = rawPoint.hasBearing || resolvedBearing > 0.0
          )
          _currentGps.value = enrichedPoint

          if (status == RideStatus.IN_PROGRESS) {
            _activeTripTrail.update { current ->
              val last = current.lastOrNull()
              if (last == null || LocationTracker.distanceMeters(
                  last.latitude,
                  last.longitude,
                  enrichedPoint.latitude,
                  enrichedPoint.longitude
                ) >= 4f
              ) {
                (current + enrichedPoint).takeLast(350)
              } else {
                current
              }
            }
          }

          // Keep Firestore synced with live moving vehicle coordinates during active rides
          val nowMs = System.currentTimeMillis()
          val syncIntervalMs = if (status == RideStatus.IN_PROGRESS) 3000L else 6000L
          if (status != null && nowMs - lastFirestoreLocationSyncMs >= syncIntervalMs) {
            lastFirestoreLocationSyncMs = nowMs
            viewModelScope.launch {
              driverRepository.updateDriverLocation(
                enrichedPoint.latitude,
                enrichedPoint.longitude,
                enrichedPoint.bearing
              )
            }
          }
        }
    }
  }

  fun onLocationPermissionResult(granted: Boolean) {
    _hasLocationPermission.value = granted
  }

  fun evaluateEligibility(profile: DriverProfile): DriverEligibility = profile.evaluateEligibility()

  fun completeDriverRegistration(
    profileAlreadyExists: Boolean,
    fullName: String,
    phoneNumber: String,
    address: String,
    vehicleCategory: VehicleCategory,
    vehicleRegistrationNumber: String,
    vehicleModel: String,
    drivingLicenceNumber: String,
    drivingLicenceExpiry: String,
    languageCode: String,
    profilePhotoUri: Uri?,
    documents: List<KycUploadDraft>,
    onCompleted: () -> Unit = {}
  ) {
    viewModelScope.launch {
      _actionFeedback.update {
        it.copy(
          isBusy = true,
          progressMessage = if (profileAlreadyExists) "Preparing document uploads..." else "Saving driver profile...",
          errorMessage = null,
          successMessage = null
        )
      }

      if (!profileAlreadyExists) {
        val profileRes = driverRepository.createDriverProfile(
          fullName = fullName,
          phoneNumber = phoneNumber,
          address = address,
          vehicleCategory = vehicleCategory,
          vehicleRegistrationNumber = vehicleRegistrationNumber,
          vehicleModel = vehicleModel,
          drivingLicenceNumber = drivingLicenceNumber,
          drivingLicenceExpiry = drivingLicenceExpiry,
          preferredLanguage = languageCode,
          profilePhotoUri = profilePhotoUri
        )
        if (profileRes.isFailure) {
          _actionFeedback.update {
            it.copy(
              isBusy = false,
              progressMessage = null,
              errorMessage = profileRes.exceptionOrNull()?.localizedMessage ?: "Failed to save driver profile."
            )
          }
          return@launch
        }
      }

      val total = documents.size
      for ((idx, draft) in documents.withIndex()) {
        val label = when (draft.docType) {
          KycDocType.IDENTITY -> "Aadhaar Card"
          KycDocType.DRIVING_LICENCE -> "Driving Licence"
          KycDocType.VEHICLE_RC -> "Vehicle RC"
          KycDocType.INSURANCE -> "Vehicle Insurance"
          KycDocType.PUC -> "Vehicle Pollution (PUC)"
        }
        _actionFeedback.update {
          it.copy(progressMessage = "Uploading $label (${idx + 1}/$total)...")
        }
        val uploadRes = driverRepository.uploadKycDocument(
          docType = draft.docType,
          documentNumber = draft.documentNumber,
          expiryDate = draft.expiryDate,
          fileUri = draft.fileUri
        )
        if (uploadRes.isFailure) {
          _actionFeedback.update {
            it.copy(
              isBusy = false,
              progressMessage = null,
              errorMessage = "Failed to upload $label: ${uploadRes.exceptionOrNull()?.localizedMessage ?: "Please try again."}"
            )
          }
          return@launch
        }
      }

      _actionFeedback.update {
        it.copy(
          isBusy = false,
          progressMessage = null,
          successMessage = "Documents submitted! Your account is under verification (up to 24 hours)."
        )
      }
      onCompleted()
    }
  }

  /**
   * Called when a 15-second alert cycle ends without acceptance:
   * pauses the alert briefly (2s) and asks the backend to rebroadcast the ride to all
   * nearby drivers if no driver accepted it yet. If still PENDING after the breather,
   * the alert automatically appears again for another 15 seconds.
   */
  fun onOfferAlertCycleTimeout(offer: RideOffer) {
    val rideId = offer.effectiveRideId()
    if (rideId.isBlank()) return
    val cooldownUntil = Instant.now().epochSecond + 2L
    _offerCooldownUntilSec.update { it + (rideId to cooldownUntil) }
    viewModelScope.launch {
      // Best-effort backend rebroadcast; if already accepted by another driver, Firestore removes it automatically
      rideRepository.rebroadcastRideIfUnassigned(rideId)
    }
  }

  fun markOfferRejectedLocally(offer: RideOffer) {
    _rejectedOfferKeys.update { it + offer.offerInstanceKey() }
  }

  fun createProfile(
    fullName: String,
    phoneNumber: String,
    address: String,
    vehicleCategory: VehicleCategory,
    vehicleRegistrationNumber: String,
    vehicleModel: String,
    drivingLicenceNumber: String,
    drivingLicenceExpiry: String,
    languageCode: String,
    profilePhotoUri: Uri?
  ) {
    runAction("Profile submitted for admin KYC approval.") {
      driverRepository.createDriverProfile(
        fullName = fullName,
        phoneNumber = phoneNumber,
        address = address,
        vehicleCategory = vehicleCategory,
        vehicleRegistrationNumber = vehicleRegistrationNumber,
        vehicleModel = vehicleModel,
        drivingLicenceNumber = drivingLicenceNumber,
        drivingLicenceExpiry = drivingLicenceExpiry,
        preferredLanguage = languageCode,
        profilePhotoUri = profilePhotoUri
      )
    }
  }

  fun updateProfile(
    fullName: String,
    address: String,
    vehicleCategory: VehicleCategory,
    vehicleRegistrationNumber: String,
    vehicleModel: String,
    drivingLicenceNumber: String,
    drivingLicenceExpiry: String,
    profilePhotoUri: Uri?
  ) {
    runAction("Profile updated.") {
      driverRepository.updateDriverProfile(
        fullName = fullName,
        address = address,
        vehicleCategory = vehicleCategory,
        vehicleRegistrationNumber = vehicleRegistrationNumber,
        vehicleModel = vehicleModel,
        drivingLicenceNumber = drivingLicenceNumber,
        drivingLicenceExpiry = drivingLicenceExpiry,
        profilePhotoUri = profilePhotoUri
      )
    }
  }

  fun toggleOnline(targetOnline: Boolean, profile: DriverProfile) {
    if (targetOnline) {
      val eligibility = profile.evaluateEligibility()
      if (!eligibility.canGoOnlineAndAcceptRides) {
        _actionFeedback.update {
          it.copy(errorMessage = "You are not eligible to go online. Check approval or subscription status.")
        }
        return
      }
    }
    runAction(if (targetOnline) "You are now Online in Visakhapatnam." else "You are now Offline.") {
      driverRepository.setOnlineStatus(targetOnline)
    }
  }

  fun uploadKycDocument(
    docType: KycDocType,
    documentNumber: String,
    expiryDate: String?,
    fileUri: Uri
  ) {
    runAction("${docType.name} uploaded for verification.") {
      driverRepository.uploadKycDocument(docType, documentNumber, expiryDate, fileUri)
    }
  }

  suspend fun getDocumentPreviewUrl(storagePath: String): Result<Uri> =
    driverRepository.resolvePrivateDocumentDownloadUrl(storagePath)

  fun acceptRideOffer(rideId: String) {
    runAction("Ride accepted! Navigate to pickup.") {
      rideRepository.acceptRideOffer(rideId)
    }
  }

  fun rejectRideOffer(rideId: String) {
    runAction("Ride request declined.") {
      rideRepository.rejectRideOffer(rideId)
    }
  }

  fun markArrived(rideId: String, driverName: String = "Driver") {
    runAction("Marked arrived at pickup. You can call or message the customer now.") {
      val result = rideRepository.markArrived(rideId)
      if (result.isSuccess) {
        // Best-effort arrival message in ride chat so customer is informed right away
        rideRepository.sendRideMessage(
          rideId = rideId,
          senderName = driverName.ifBlank { "Driver" },
          text = "I have reached your pickup location. Please come out when ready."
        )
      }
      result
    }
  }

  fun sendRideMessage(rideId: String, senderName: String, text: String) {
    val clean = text.trim()
    if (clean.isBlank()) return
    viewModelScope.launch {
      rideRepository.sendRideMessage(rideId, senderName, clean)
        .onFailure { err ->
          _actionFeedback.update {
            it.copy(errorMessage = err.localizedMessage ?: "Failed to send message.")
          }
        }
    }
  }

  fun startTrip(rideId: String, otp: String) {
    if (otp.trim().length < 4) {
      _actionFeedback.update { it.copy(errorMessage = "Enter valid customer start OTP.") }
      return
    }
    runAction("Trip started! Navigate to drop location.") {
      rideRepository.startTrip(rideId, otp)
    }
  }

  fun completeTrip(rideId: String, actualDistanceKm: Double, paymentCollected: Boolean) {
    runAction("Trip completed and fare recorded.") {
      rideRepository.completeTrip(rideId, actualDistanceKm, paymentCollected)
    }
  }

  fun cancelActiveRide(rideId: String, reason: String) {
    if (reason.trim().length < 3) {
      _actionFeedback.update { it.copy(errorMessage = "Please provide a valid cancellation reason.") }
      return
    }
    runAction("Ride cancelled.") {
      rideRepository.cancelActiveRide(rideId, reason)
    }
  }

  fun createSubscriptionOrder(planId: String) {
    viewModelScope.launch {
      _actionFeedback.update { it.copy(isBusy = true, errorMessage = null, successMessage = null) }
      subEarningsRepository.createSubscriptionOrder(planId)
        .onSuccess { order ->
          _actionFeedback.update {
            it.copy(
              isBusy = false,
              pendingGatewayOrder = order
            )
          }
        }
        .onFailure { err ->
          _actionFeedback.update {
            it.copy(isBusy = false, errorMessage = err.localizedMessage ?: "Failed to create Razorpay order.")
          }
        }
    }
  }

  fun submitManualUpiPayment(plan: SubscriptionPlan, utrReference: String) {
    runAction("UPI payment submitted (UTR: ${utrReference.trim().uppercase()}). Pending admin verification.") {
      subEarningsRepository.submitManualUpiSubscriptionPayment(plan, utrReference).map { Unit }
    }
  }

  fun verifySubscriptionPayment(
    paymentId: String,
    gatewayOrderId: String,
    gatewayPaymentId: String,
    gatewaySignature: String
  ) {
    runAction("Razorpay payment verified and subscription activated!") {
      subEarningsRepository.verifySubscriptionPayment(
        paymentId, gatewayOrderId, gatewayPaymentId, gatewaySignature
      ).also { res ->
        if (res.isSuccess) {
          _actionFeedback.update { it.copy(pendingGatewayOrder = null) }
        }
      }
    }
  }

  fun onRazorpayCheckoutError(message: String) {
    _actionFeedback.update {
      it.copy(
        pendingGatewayOrder = null,
        errorMessage = message.ifBlank { "Razorpay payment failed. Please try again." }
      )
    }
  }

  fun clearPendingGatewayOrder() {
    _actionFeedback.update { it.copy(pendingGatewayOrder = null) }
  }

  fun markNotificationRead(notificationId: String) {
    viewModelScope.launch {
      driverRepository.markNotificationRead(currentUserId, notificationId)
    }
  }

  fun submitSupportTicket(
    category: SupportCategory,
    subject: String,
    description: String,
    rideId: String? = null
  ) {
    runAction("Support ticket submitted to B RIDES Vizag Ops.") {
      driverRepository.submitSupportTicket(category, subject, description, rideId)
    }
  }

  fun setLanguage(languageCode: String) {
    viewModelScope.launch {
      preferencesRepository.setLanguage(languageCode)
      driverRepository.updateLanguagePreference(languageCode)
    }
  }

  fun updateNotificationPreferences(
    rideRequests: Boolean,
    subscriptionReminders: Boolean,
    promotions: Boolean
  ) {
    viewModelScope.launch {
      preferencesRepository.setNotificationPreferences(rideRequests, subscriptionReminders, promotions)
      driverRepository.updateNotificationPreferences(rideRequests, subscriptionReminders, promotions)
    }
  }

  fun signOut(onSignedOut: () -> Unit = {}) {
    viewModelScope.launch {
      authRepository.signOut {
        try {
          driverRepository.setOnlineStatus(false)
        } catch (_: Exception) {
          // Best-effort offline update before clearing session
        }
      }
      onSignedOut()
    }
  }

  fun clearFeedback() {
    _actionFeedback.update { it.copy(errorMessage = null, successMessage = null) }
  }

  private fun runAction(successMessage: String, block: suspend () -> Result<Unit>) {
    viewModelScope.launch {
      _actionFeedback.update { it.copy(isBusy = true, errorMessage = null, successMessage = null) }
      block()
        .onSuccess {
          _actionFeedback.update { it.copy(isBusy = false, successMessage = successMessage) }
        }
        .onFailure { err ->
          _actionFeedback.update {
            it.copy(isBusy = false, errorMessage = err.localizedMessage ?: "Operation failed.")
          }
        }
    }
  }

  private fun isPureCancellation(error: Throwable): Boolean {
    val firestoreError = generateSequence(error) { it.cause }
      .filterIsInstance<FirebaseFirestoreException>()
      .firstOrNull()
    return firestoreError == null && error is CancellationException
  }

  private fun unwrapStreamError(error: Throwable, fallback: String): UiState.Error {
    val firestoreError = generateSequence(error) { it.cause }
      .filterIsInstance<FirebaseFirestoreException>()
      .firstOrNull()
    if (firestoreError == null && error is CancellationException) throw error
    val root = firestoreError ?: error
    return UiState.Error(root.message ?: fallback)
  }

  fun remainingOfferSeconds(offer: RideOffer, nowEpochSec: Long): Long {
    val exp = offer.expiresAt?.toInstantCompat()?.epochSecond ?: return 0L
    return (exp - nowEpochSec).coerceAtLeast(0L)
  }
}
