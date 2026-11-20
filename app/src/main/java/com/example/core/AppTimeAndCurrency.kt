package com.example.core

import com.google.firebase.Timestamp
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.time.DayOfWeek
import java.util.Locale

object AppTimeAndCurrency {
  val ASIA_KOLKATA: ZoneId = ZoneId.of("Asia/Kolkata")
  private val IN_LOCALE = Locale.Builder().setLanguage("en").setRegion("IN").build()
  private val INR_FORMATTER: NumberFormat = NumberFormat.getCurrencyInstance(IN_LOCALE).apply {
    maximumFractionDigits = 2
    minimumFractionDigits = 0
  }
  private val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH)
  private val DATE_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("dd MMM, hh:mm a", Locale.ENGLISH)

  fun formatInr(amount: Double): String = INR_FORMATTER.format(amount)

  fun formatIstDate(timestamp: Timestamp?): String {
    if (timestamp == null) return "--"
    val zdt = timestamp.toInstantCompat().atZone(ASIA_KOLKATA)
    return DATE_FORMATTER.format(zdt)
  }

  fun formatIstDateTime(timestamp: Timestamp?): String {
    if (timestamp == null) return "--"
    val zdt = timestamp.toInstantCompat().atZone(ASIA_KOLKATA)
    return DATE_TIME_FORMATTER.format(zdt) + " IST"
  }

  fun Timestamp.toInstantCompat(): Instant = Instant.ofEpochSecond(seconds, nanoseconds.toLong())

  /**
   * Computes midnight (23:59:59.999) in Asia/Kolkata on the expiry calendar date.
   * Driver subscription grace period continues until midnight IST on the expiry date.
   */
  fun computeGraceUntilIstMidnight(expiryInstant: Instant): Instant {
    val expiryIstDate: LocalDate = expiryInstant.atZone(ASIA_KOLKATA).toLocalDate()
    return ZonedDateTime.of(expiryIstDate, LocalTime.of(23, 59, 59, 999_000_000), ASIA_KOLKATA).toInstant()
  }

  fun isWithinGraceOrActive(
    expiresAt: Instant?,
    graceUntil: Instant?,
    now: Instant = Instant.now()
  ): Boolean {
    val effectiveGrace = graceUntil ?: expiresAt?.let { computeGraceUntilIstMidnight(it) } ?: return false
    return !now.isAfter(effectiveGrace)
  }

  fun isInGracePeriod(
    expiresAt: Instant?,
    graceUntil: Instant?,
    now: Instant = Instant.now()
  ): Boolean {
    if (expiresAt == null) return false
    val effectiveGrace = graceUntil ?: computeGraceUntilIstMidnight(expiresAt)
    return now.isAfter(expiresAt) && !now.isAfter(effectiveGrace)
  }

  fun isTodayInIst(timestamp: Timestamp?, now: Instant = Instant.now()): Boolean {
    val instant = timestamp?.toInstantCompat() ?: return false
    val today = now.atZone(ASIA_KOLKATA).toLocalDate()
    return instant.atZone(ASIA_KOLKATA).toLocalDate() == today
  }

  fun isThisWeekInIst(timestamp: Timestamp?, now: Instant = Instant.now()): Boolean {
    val instant = timestamp?.toInstantCompat() ?: return false
    val today = now.atZone(ASIA_KOLKATA).toLocalDate()
    val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val date = instant.atZone(ASIA_KOLKATA).toLocalDate()
    return !date.isBefore(monday) && !date.isAfter(today)
  }

  fun isThisMonthInIst(timestamp: Timestamp?, now: Instant = Instant.now()): Boolean {
    val instant = timestamp?.toInstantCompat() ?: return false
    val nowZdt = now.atZone(ASIA_KOLKATA)
    val itemZdt = instant.atZone(ASIA_KOLKATA)
    return itemZdt.year == nowZdt.year && itemZdt.month == nowZdt.month
  }
}
