package com.example.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.AppTimeAndCurrency
import com.example.domain.model.CommissionConfig
import com.example.domain.model.DriverEarning
import com.example.domain.model.SubscriptionPayment
import com.example.domain.model.UiState
import com.example.ui.components.MetricCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.BrandCobalt
import com.example.ui.theme.SignalEmerald
import com.example.ui.viewmodel.EarningsSummary

@Composable
fun EarningsScreen(
  localizedContext: Context,
  summary: EarningsSummary,
  earningsState: UiState<List<DriverEarning>>,
  subscriptionPaymentsState: UiState<List<SubscriptionPayment>>,
  commissionConfig: CommissionConfig
) {
  var selectedPeriod by remember { mutableIntStateOf(0) } // 0=Daily, 1=Weekly, 2=Monthly
  var showSubscriptionHistory by remember { mutableStateOf(false) }

  val periodLabel = when (selectedPeriod) {
    0 -> localizedContext.getString(R.string.period_daily)
    1 -> localizedContext.getString(R.string.period_weekly)
    else -> localizedContext.getString(R.string.period_monthly)
  }
  val periodAmount = when (selectedPeriod) {
    0 -> summary.todayNetInr
    1 -> summary.weekNetInr
    else -> summary.monthNetInr
  }
  val periodCount = when (selectedPeriod) {
    0 -> summary.todayRideCount
    1 -> summary.weekRideCount
    else -> summary.monthRideCount
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    Text(
      text = localizedContext.getString(R.string.earnings_title),
      style = MaterialTheme.typography.headlineMedium,
      fontWeight = FontWeight.Bold
    )

    // Period Selector
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
      listOf(
        0 to localizedContext.getString(R.string.period_daily),
        1 to localizedContext.getString(R.string.period_weekly),
        2 to localizedContext.getString(R.string.period_monthly)
      ).forEachIndexed { idx, (key, label) ->
        SegmentedButton(
          selected = selectedPeriod == key,
          onClick = { selectedPeriod = key },
          shape = SegmentedButtonDefaults.itemShape(index = idx, count = 3),
          modifier = Modifier.testTag("earnings_period_$key")
        ) {
          Text(label)
        }
      }
    }

    // Period Summary
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
      MetricCard(
        title = "$periodLabel Earnings",
        value = AppTimeAndCurrency.formatInr(periodAmount),
        subtitle = "$periodCount completed rides",
        accentColor = SignalEmerald,
        modifier = Modifier.weight(1f)
      )
      MetricCard(
        title = localizedContext.getString(R.string.cash_rides),
        value = AppTimeAndCurrency.formatInr(summary.cashTotalInr),
        subtitle = "UPI: ${AppTimeAndCurrency.formatInr(summary.upiTotalInr)}",
        accentColor = BrandCobalt,
        modifier = Modifier.weight(1f)
      )
    }

    // Commission Config Status Banner
    Card(
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
      modifier = Modifier.fillMaxWidth()
    ) {
      Text(
        text = if (!commissionConfig.enabled) {
          localizedContext.getString(R.string.commission_disabled_note)
        } else {
          "Admin Commission Active: ${commissionConfig.ratePercent}% per ride. Subscription payments are tracked separately below."
        },
        style = MaterialTheme.typography.bodySmall,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(12.dp)
      )
    }

    // Separate Tab Switch: Ride Earnings vs Subscription Payments
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      FilterChip(
        selected = !showSubscriptionHistory,
        onClick = { showSubscriptionHistory = false },
        label = { Text(localizedContext.getString(R.string.ride_history_tab)) },
        modifier = Modifier.testTag("tab_ride_earnings")
      )
      FilterChip(
        selected = showSubscriptionHistory,
        onClick = { showSubscriptionHistory = true },
        label = { Text(localizedContext.getString(R.string.subscription_history_tab)) },
        modifier = Modifier.testTag("tab_subscription_payments")
      )
    }

    if (!showSubscriptionHistory) {
      when (earningsState) {
        is UiState.Loading -> Text("Loading ride transactions...")
        is UiState.Error -> Text(earningsState.message, color = MaterialTheme.colorScheme.error)
        is UiState.Success -> {
          if (earningsState.data.isEmpty()) {
            Text(
              text = "No completed ride earnings recorded yet.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          } else {
            earningsState.data.forEach { item ->
              Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
              ) {
                Row(
                  modifier = Modifier.padding(14.dp).fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = "Ride #${item.rideId.takeLast(8)}",
                      style = MaterialTheme.typography.titleMedium,
                      fontWeight = FontWeight.SemiBold
                    )
                    Text(
                      text = "${item.paymentMethod} • ${AppTimeAndCurrency.formatIstDateTime(item.rideCompletedAt)}",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (item.commissionInr > 0) {
                      Text(
                        text = "Gross ${AppTimeAndCurrency.formatInr(item.grossFareInr)} − Comm ${AppTimeAndCurrency.formatInr(item.commissionInr)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                      )
                    }
                  }
                  Text(
                    text = "+${AppTimeAndCurrency.formatInr(item.netDriverEarningInr)}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = SignalEmerald
                  )
                }
              }
            }
          }
        }
      }
    } else {
      when (subscriptionPaymentsState) {
        is UiState.Loading -> Text("Loading subscription payments...")
        is UiState.Error -> Text(subscriptionPaymentsState.message, color = MaterialTheme.colorScheme.error)
        is UiState.Success -> {
          if (subscriptionPaymentsState.data.isEmpty()) {
            Text(
              text = "No subscription payments recorded yet.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          } else {
            subscriptionPaymentsState.data.forEach { pay ->
              Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
              ) {
                Row(
                  modifier = Modifier.padding(14.dp).fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = "${pay.planType} Plan (${pay.vehicleCategory})",
                      style = MaterialTheme.typography.titleMedium,
                      fontWeight = FontWeight.SemiBold
                    )
                    Text(
                      text = "Order ${pay.gatewayOrderId} • ${AppTimeAndCurrency.formatIstDateTime(pay.createdAt)}",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                  }
                  Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                    Text(
                      text = AppTimeAndCurrency.formatInr(pay.amountInr),
                      style = MaterialTheme.typography.titleMedium,
                      fontWeight = FontWeight.Bold
                    )
                    StatusPill(
                      text = pay.status,
                      containerColor = MaterialTheme.colorScheme.surfaceVariant,
                      contentColor = MaterialTheme.colorScheme.onSurface
                    )
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}
