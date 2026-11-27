package com.example.domain.model

import androidx.annotation.Keep
import com.example.core.AppTimeAndCurrency
import com.example.core.AppTimeAndCurrency.toInstantCompat
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.time.Instant

sealed interface UiState<out T> {
  data object Loading : UiState<Nothing>
  data class Success<T>(val data: T) : UiState<T>
  data class Error(val message: String) : UiState<Nothing>
}

enum class VehicleCategory {
  BIKE_TAXI,
  AUTO_RICKSHAW,
  CAR_TAXI;

  companion object {
    fun safeFrom(raw: String?): VehicleCategory =
      entries.firstOrNull { it.name == raw } ?: BIKE_TAXI
  }
}

enum class ApprovalStatus {
  PENDING,
  APPROVED,
  REJECTED,
  SUSPENDED;

  companion object {
    fun safeFrom(raw: String?): ApprovalStatus =
      entries.firstOrNull { it.name == raw } ?: PENDING
  }
}

enum class SubscriptionPlanType {
  DAILY,
  WEEKLY,
  MONTHLY;

  companion object {
    fun safeFrom(raw: String?): SubscriptionPlanType? =
      entries.firstOrNull { it.name == raw }
  }
}

enum class SubscriptionStatus {
  NONE,
  ACTIVE,
  GRACE_PERIOD,
  EXPIRED;

  companion object {
    fun safeFrom(raw: String?): SubscriptionStatus =
      entries.firstOrNull { it.name == raw } ?: NONE
  }
}

enum class KycDocType(val requiredForAll: Boolean) {
  DRIVING_LICENCE(true),
  VEHICLE_RC(true),
  INSURANCE(true),
  PUC(false),
  IDENTITY(true);

  companion object {
    fun safeFrom(raw: String?): KycDocType =
      entries.firstOrNull { it.name == raw } ?: DRIVING_LICENCE
  }
}

enum class KycVerificationStatus {
  PENDING_REVIEW,
  APPROVED,
  REJECTED;

  companion object {
    fun safeFrom(raw: String?): KycVerificationStatus =
      entries.firstOrNull { it.name == raw } ?: PENDING_REVIEW
  }
}

enum class RideStatus {
  SEARCHING,
  DRIVER_ASSIGNED,
  DRIVER_ARRIVED,
  IN_PROGRESS,
  COMPLETED,
  CANCELLED_BY_CUSTOMER,
  CANCELLED_BY_DRIVER,
  EXPIRED;

  companion object {
    fun safeFrom(raw: String?): RideStatus =
      entries.firstOrNull { it.name == raw } ?: SEARCHING
  }
}

enum class PaymentMethod {
  CASH,
  UPI;

  companion object {
    fun safeFrom(raw: String?): PaymentMethod =
      entries.firstOrNull { it.name == raw } ?: CASH
  }
}

enum class SupportCategory {
  RIDE_ISSUE,
  PAYMENT_ISSUE,
  KYC_HELP,
  SUBSCRIPTION_HELP,
  SAFETY
}

@Keep
@IgnoreExtraProperties
data class DriverProfile(
  @DocumentId val id: String = "",
  val driverId: String = "",
  val phoneNumber: String = "",
  val fullName: String = "",
  val address: String = "",
  val profilePhotoPath: String? = null,
  val vehicleCategory: String = VehicleCategory.AUTO_RICKSHAW.name,
  val vehicleRegistrationNumber: String = "",
  val vehicleModel: String = "",
  val drivingLicenceNumber: String = "",
  val drivingLicenceExpiry: String = "",
  val approvalStatus: String = ApprovalStatus.PENDING.name,
  val approvalNote: String? = null,
  val online: Boolean = false,
  val activeRideId: String? = null,
  val currentLat: Double? = null,
  val currentLng: Double? = null,
  val currentHeading: Double? = null,
  val locationUpdatedAt: Timestamp? = null,
  val subscriptionPlanType: String? = null,
  val subscriptionStatus: String = SubscriptionStatus.NONE.name,
  val subscriptionStartAt: Timestamp? = null,
  val subscriptionExpiresAt: Timestamp? = null,
  val subscriptionGraceUntil: Timestamp? = null,
  val fcmToken: String? = null,
  val preferredLanguage: String = "en",
  val notifyRideRequests: Boolean = true,
  val notifySubscriptionReminders: Boolean = true,
  val notifyPromotions: Boolean = false,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null
) {
  fun approvalEnum(): ApprovalStatus = ApprovalStatus.safeFrom(approvalStatus)
  fun vehicleEnum(): VehicleCategory = VehicleCategory.safeFrom(vehicleCategory)
  fun effectiveSubscriptionStatus(now: Instant = Instant.now()): SubscriptionStatus {
    val raw = SubscriptionStatus.safeFrom(subscriptionStatus)
    if (raw == SubscriptionStatus.NONE) return SubscriptionStatus.NONE
    val expires = subscriptionExpiresAt?.toInstantCompat()
    val grace = subscriptionGraceUntil?.toInstantCompat()
    return when {
      expires == null && grace == null -> raw
      AppTimeAndCurrency.isInGracePeriod(expires, grace, now) -> SubscriptionStatus.GRACE_PERIOD
      AppTimeAndCurrency.isWithinGraceOrActive(expires, grace, now) -> SubscriptionStatus.ACTIVE
      else -> SubscriptionStatus.EXPIRED
    }
  }
}

data class DriverEligibility(
  val canGoOnlineAndAcceptRides: Boolean,
  val approvalStatus: ApprovalStatus,
  val subscriptionStatus: SubscriptionStatus,
  val inGracePeriod: Boolean,
  val blockingReasonKey: BlockingReason?
) {
  enum class BlockingReason {
    APPROVAL_PENDING,
    APPROVAL_REJECTED,
    ACCOUNT_SUSPENDED,
    SUBSCRIPTION_REQUIRED_OR_EXPIRED
  }
}

fun DriverProfile.evaluateEligibility(now: Instant = Instant.now()): DriverEligibility {
  val approval = approvalEnum()
  val sub = effectiveSubscriptionStatus(now)
  val inGrace = sub == SubscriptionStatus.GRACE_PERIOD
  val subEligible = sub == SubscriptionStatus.ACTIVE || sub == SubscriptionStatus.GRACE_PERIOD

  val reason = when {
    approval == ApprovalStatus.PENDING -> DriverEligibility.BlockingReason.APPROVAL_PENDING
    approval == ApprovalStatus.REJECTED -> DriverEligibility.BlockingReason.APPROVAL_REJECTED
    approval == ApprovalStatus.SUSPENDED -> DriverEligibility.BlockingReason.ACCOUNT_SUSPENDED
    !subEligible -> DriverEligibility.BlockingReason.SUBSCRIPTION_REQUIRED_OR_EXPIRED
    else -> null
  }
  return DriverEligibility(
    canGoOnlineAndAcceptRides = reason == null,
    approvalStatus = approval,
    subscriptionStatus = sub,
    inGracePeriod = inGrace,
    blockingReasonKey = reason
  )
}

@Keep
@IgnoreExtraProperties
data class DriverDocument(
  @DocumentId val id: String = "",
  val driverId: String = "",
  val docType: String = KycDocType.DRIVING_LICENCE.name,
  val documentNumber: String = "",
  val expiryDate: String? = null,
  val storagePath: String = "",
  val fileName: String = "",
  val mimeType: String = "image/jpeg",
  val verificationStatus: String = KycVerificationStatus.PENDING_REVIEW.name,
  val rejectionReason: String? = null,
  @ServerTimestamp val uploadedAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RideOffer(
  @DocumentId val id: String = "",
  val rideId: String = "",
  val driverId: String = "",
  val vehicleCategory: String = VehicleCategory.AUTO_RICKSHAW.name,
  val pickupAddress: String = "",
  val pickupLat: Double = 0.0,
  val pickupLng: Double = 0.0,
  val dropAddress: String = "",
  val dropLat: Double = 0.0,
  val dropLng: Double = 0.0,
  val estimatedDistanceKm: Double = 0.0,
  val estimatedDurationMin: Long = 0L,
  val estimatedFareInr: Double = 0.0,
  val paymentMethod: String = PaymentMethod.CASH.name,
  val status: String = "PENDING",
  val broadcastRound: Int = 1,
  val expiresAt: Timestamp? = null,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null
) {
  fun effectiveRideId(): String = rideId.ifBlank { id }
  fun offerInstanceKey(): String = "${effectiveRideId()}_r${broadcastRound}_${expiresAt?.seconds ?: 0L}"
}

@Keep
@IgnoreExtraProperties
data class RideStatusEvent(
  val status: String = "",
  val timestamp: Timestamp? = null,
  val actorRole: String = "",
  val actorId: String = ""
)

@Keep
@IgnoreExtraProperties
data class RideMessage(
  @DocumentId val id: String = "",
  val rideId: String = "",
  val senderId: String = "",
  val senderRole: String = "DRIVER",
  val senderName: String = "",
  val text: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Ride(
  @DocumentId val id: String = "",
  val customerId: String = "",
  val driverId: String? = null,
  val customerName: String = "",
  val customerMaskedPhone: String = "",
  val customerPhone: String? = null,
  val vehicleCategory: String = VehicleCategory.AUTO_RICKSHAW.name,
  val pickupAddress: String = "",
  val pickupLat: Double = 0.0,
  val pickupLng: Double = 0.0,
  val dropAddress: String = "",
  val dropLat: Double = 0.0,
  val dropLng: Double = 0.0,
  val estimatedDistanceKm: Double = 0.0,
  val actualDistanceKm: Double? = null,
  val estimatedFareInr: Double = 0.0,
  val finalFareInr: Double? = null,
  val paymentMethod: String = PaymentMethod.CASH.name,
  val paymentCollected: Boolean = false,
  val status: String = RideStatus.SEARCHING.name,
  val cancellationReason: String? = null,
  val statusHistory: List<RideStatusEvent> = emptyList(),
  val assignedAt: Timestamp? = null,
  val arrivedAt: Timestamp? = null,
  val startedAt: Timestamp? = null,
  val completedAt: Timestamp? = null,
  val cancelledAt: Timestamp? = null,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null
) {
  fun statusEnum(): RideStatus = RideStatus.safeFrom(status)

  /**
   * Returns a clean dialable phone number if present (prefers [customerPhone],
   * or falls back to [customerMaskedPhone] only when it contains unmasked digits).
   */
  fun dialableCustomerPhone(): String? {
    val candidates = listOfNotNull(customerPhone, customerMaskedPhone)
    for (raw in candidates) {
      val trimmed = raw.trim()
      if (trimmed.isBlank()) continue
      if (trimmed.contains('*') || trimmed.contains('x', ignoreCase = true)) continue
      val cleaned = trimmed.filter { it.isDigit() || it == '+' }
      val digitCount = cleaned.count { it.isDigit() }
      if (digitCount in 10..15) return cleaned
    }
    return null
  }
}

@Keep
@IgnoreExtraProperties
data class SubscriptionPlan(
  @DocumentId val id: String = "",
  val planType: String = SubscriptionPlanType.DAILY.name,
  val vehicleCategory: String = VehicleCategory.AUTO_RICKSHAW.name,
  val title: String = "",
  val durationDays: Long = 1L,
  val priceInr: Double = 0.0,
  val developmentDefault: Boolean = false,
  val active: Boolean = false,
  val currency: String = "INR",
  val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SubscriptionPayment(
  @DocumentId val id: String = "",
  val driverId: String = "",
  val planId: String = "",
  val planType: String = SubscriptionPlanType.DAILY.name,
  val vehicleCategory: String = VehicleCategory.AUTO_RICKSHAW.name,
  val amountInr: Double = 0.0,
  val currency: String = "INR",
  val paymentMode: String = "GATEWAY",
  val gatewayOrderId: String = "",
  val gatewayPaymentId: String? = null,
  val upiTransactionRef: String? = null,
  val rejectionReason: String? = null,
  val idempotencyKey: String = "",
  val status: String = "CREATED",
  val periodStartAt: Timestamp? = null,
  val periodExpiresAt: Timestamp? = null,
  val graceUntil: Timestamp? = null,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PaymentUpiConfig(
  val upiVpa: String = "",
  val merchantName: String = "B RIDES Visakhapatnam",
  val gatewayEnabled: Boolean = false
)

@Keep
@IgnoreExtraProperties
data class DriverEarning(
  @DocumentId val id: String = "",
  val driverId: String = "",
  val rideId: String = "",
  val grossFareInr: Double = 0.0,
  val commissionInr: Double = 0.0,
  val netDriverEarningInr: Double = 0.0,
  val paymentMethod: String = PaymentMethod.CASH.name,
  val rideCompletedAt: Timestamp? = null,
  @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CommissionConfig(
  val enabled: Boolean = false,
  val ratePercent: Double = 0.0
)

@Keep
@IgnoreExtraProperties
data class DriverNotification(
  @DocumentId val id: String = "",
  val driverId: String = "",
  val title: String = "",
  val body: String = "",
  val category: String = "SYSTEM",
  val read: Boolean = false,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SupportTicket(
  @DocumentId val id: String = "",
  val driverId: String = "",
  val category: String = SupportCategory.RIDE_ISSUE.name,
  val rideId: String? = null,
  val subject: String = "",
  val description: String = "",
  val status: String = "OPEN",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null
)

/**
 * Development-only daily defaults specified by platform requirements.
 * NOT approved production pricing. Weekly and monthly prices are never calculated client-side;
 * they must be configured by admins in Firestore `subscriptionPlans`.
 */
object DevelopmentSubscriptionDefaults {
  fun dailyDefaultPriceInr(category: VehicleCategory): Double = when (category) {
    VehicleCategory.BIKE_TAXI -> 18.0
    VehicleCategory.AUTO_RICKSHAW -> 27.0
    VehicleCategory.CAR_TAXI -> 45.0
  }

  fun devDailyPlanId(category: VehicleCategory): String = "DEV_DAILY_${category.name}"

  fun devDailyPlan(category: VehicleCategory): SubscriptionPlan = SubscriptionPlan(
    id = devDailyPlanId(category),
    planType = SubscriptionPlanType.DAILY.name,
    vehicleCategory = category.name,
    title = "Daily Plan (Dev Default)",
    durationDays = 1L,
    priceInr = dailyDefaultPriceInr(category),
    developmentDefault = true,
    active = true,
    currency = "INR"
  )
}
