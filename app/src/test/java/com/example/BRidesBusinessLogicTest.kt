package com.example

import com.example.core.AppTimeAndCurrency
import com.example.domain.model.ApprovalStatus
import com.example.domain.model.DevelopmentSubscriptionDefaults
import com.example.domain.model.DriverEligibility
import com.example.domain.model.DriverProfile
import com.example.domain.model.SubscriptionStatus
import com.example.domain.model.VehicleCategory
import com.example.domain.model.evaluateEligibility
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

class BRidesBusinessLogicTest {

  @Test
  fun `grace period continues until midnight Asia Kolkata on expiry date`() {
    val ist = ZoneId.of("Asia/Kolkata")
    val expiryIst = ZonedDateTime.of(2026, 11, 17, 14, 30, 0, 0, ist).toInstant()
    val graceUntil = AppTimeAndCurrency.computeGraceUntilIstMidnight(expiryIst)

    val beforeMidnightIst = ZonedDateTime.of(2026, 11, 17, 23, 59, 0, 0, ist).toInstant()
    val afterMidnightIst = ZonedDateTime.of(2026, 11, 18, 0, 0, 5, 0, ist).toInstant()

    assertTrue(AppTimeAndCurrency.isInGracePeriod(expiryIst, graceUntil, beforeMidnightIst))
    assertTrue(AppTimeAndCurrency.isWithinGraceOrActive(expiryIst, graceUntil, beforeMidnightIst))
    assertFalse(AppTimeAndCurrency.isWithinGraceOrActive(expiryIst, graceUntil, afterMidnightIst))
  }

  @Test
  fun `only approved drivers with active or grace subscription can go online`() {
    val ist = ZoneId.of("Asia/Kolkata")
    val futureExpiry = ZonedDateTime.of(2026, 11, 20, 12, 0, 0, 0, ist).toInstant()
    val futureGrace = AppTimeAndCurrency.computeGraceUntilIstMidnight(futureExpiry)
    val now = ZonedDateTime.of(2026, 11, 17, 10, 0, 0, 0, ist).toInstant()

    val pendingDriver = DriverProfile(
      driverId = "d1",
      approvalStatus = ApprovalStatus.PENDING.name,
      subscriptionStatus = SubscriptionStatus.ACTIVE.name,
      subscriptionExpiresAt = Timestamp(futureExpiry.epochSecond, 0),
      subscriptionGraceUntil = Timestamp(futureGrace.epochSecond, 0)
    )
    val pendingEval = pendingDriver.evaluateEligibility(now)
    assertFalse(pendingEval.canGoOnlineAndAcceptRides)
    assertEquals(DriverEligibility.BlockingReason.APPROVAL_PENDING, pendingEval.blockingReasonKey)

    val expiredDriver = pendingDriver.copy(
      approvalStatus = ApprovalStatus.APPROVED.name,
      subscriptionStatus = SubscriptionStatus.NONE.name,
      subscriptionExpiresAt = null,
      subscriptionGraceUntil = null
    )
    val expiredEval = expiredDriver.evaluateEligibility(now)
    assertFalse(expiredEval.canGoOnlineAndAcceptRides)
    assertEquals(DriverEligibility.BlockingReason.SUBSCRIPTION_REQUIRED_OR_EXPIRED, expiredEval.blockingReasonKey)

    val approvedDriver = pendingDriver.copy(approvalStatus = ApprovalStatus.APPROVED.name)
    val approvedEval = approvedDriver.evaluateEligibility(now)
    assertTrue(approvedEval.canGoOnlineAndAcceptRides)
    assertEquals(null, approvedEval.blockingReasonKey)
  }

  @Test
  fun `development daily defaults match Vizag vehicle tiers`() {
    assertEquals(18.0, DevelopmentSubscriptionDefaults.dailyDefaultPriceInr(VehicleCategory.BIKE_TAXI), 0.001)
    assertEquals(27.0, DevelopmentSubscriptionDefaults.dailyDefaultPriceInr(VehicleCategory.AUTO_RICKSHAW), 0.001)
    assertEquals(45.0, DevelopmentSubscriptionDefaults.dailyDefaultPriceInr(VehicleCategory.CAR_TAXI), 0.001)
  }

  @Test
  fun `inr currency formatting outputs rupee symbol`() {
    val formatted = AppTimeAndCurrency.formatInr(1250.0)
    assertTrue(formatted.contains("₹"))
    assertTrue(formatted.contains("1,250"))
  }

  @Test
  fun `ist day boundary checks work accurately`() {
    val ist = ZoneId.of("Asia/Kolkata")
    val now = ZonedDateTime.of(2026, 11, 17, 0, 30, 0, 0, ist).toInstant() // 00:30 AM IST Nov 17
    val previousDayLate = ZonedDateTime.of(2026, 11, 16, 23, 55, 0, 0, ist).toInstant()
    val sameDayMorning = ZonedDateTime.of(2026, 11, 17, 0, 10, 0, 0, ist).toInstant()

    assertFalse(AppTimeAndCurrency.isTodayInIst(Timestamp(previousDayLate.epochSecond, 0), now))
    assertTrue(AppTimeAndCurrency.isTodayInIst(Timestamp(sameDayMorning.epochSecond, 0), now))
  }
}
