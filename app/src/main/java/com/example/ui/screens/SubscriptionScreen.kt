package com.example.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CardMembership
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Payment
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.AppTimeAndCurrency
import com.example.domain.model.DevelopmentSubscriptionDefaults
import com.example.domain.model.DriverProfile
import com.example.domain.model.SubscriptionPayment
import com.example.domain.model.SubscriptionPlan
import com.example.domain.model.SubscriptionPlanType
import com.example.domain.model.SubscriptionStatus
import com.example.domain.model.UiState
import com.example.ui.components.StatusPill
import com.example.ui.components.SubscriptionStatusBadge
import com.example.ui.components.vehicleCategoryLabel
import com.example.ui.theme.BrandAmberContainer
import com.example.ui.theme.BrandAmberDark
import com.example.ui.theme.BrandCobalt
import com.example.ui.viewmodel.DriverActionFeedback

@Composable
fun SubscriptionScreen(
  profile: DriverProfile,
  localizedContext: Context,
  plans: List<SubscriptionPlan>,
  paymentsState: UiState<List<SubscriptionPayment>>,
  feedback: DriverActionFeedback,
  onCreateOrder: (String) -> Unit,
  onVerifyGatewayPayment: (paymentId: String, orderId: String, gatewayPaymentId: String, signature: String) -> Unit,
  onDismissPendingOrder: () -> Unit
) {
  val effectiveStatus = profile.effectiveSubscriptionStatus()
  val vehicleCategory = profile.vehicleEnum()

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    Text(
      text = localizedContext.getString(R.string.subscription_title),
      style = MaterialTheme.typography.headlineMedium,
      fontWeight = FontWeight.Bold
    )
    Text(
      text = localizedContext.getString(R.string.subscription_subtitle),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    // Current Subscription Status Card
    Card(
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
      modifier = Modifier.fillMaxWidth().testTag("current_subscription_card")
    ) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.CardMembership, contentDescription = null, tint = BrandCobalt)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = profile.subscriptionPlanType ?: "No Active Plan",
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.Bold
            )
          }
          SubscriptionStatusBadge(effectiveStatus, localizedContext)
        }

        Text(
          text = "Vehicle Category: ${vehicleCategoryLabel(vehicleCategory, localizedContext)}",
          style = MaterialTheme.typography.bodyMedium
        )
        Text(
          text = "Start Date: ${AppTimeAndCurrency.formatIstDateTime(profile.subscriptionStartAt)}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
          text = "Expiry Date: ${AppTimeAndCurrency.formatIstDateTime(profile.subscriptionExpiresAt)}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
          text = "Grace Ends (Midnight IST): ${AppTimeAndCurrency.formatIstDateTime(profile.subscriptionGraceUntil)}",
          style = MaterialTheme.typography.bodySmall,
          fontWeight = FontWeight.SemiBold,
          color = if (effectiveStatus == SubscriptionStatus.GRACE_PERIOD) BrandAmberDark
          else MaterialTheme.colorScheme.onSurfaceVariant
        )
      }
    }

    // Policy Transparency Banner
    Card(
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
      modifier = Modifier.fillMaxWidth()
    ) {
      Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(
          text = "Manual renewal only — no recurring auto-debit. Subscription activation happens only after backend payment gateway signature verification.",
          style = MaterialTheme.typography.bodySmall
        )
      }
    }

    // Available Plans (Daily / Weekly / Monthly)
    Text(
      text = "Available Plans (${vehicleCategoryLabel(vehicleCategory, localizedContext)})",
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.Bold
    )

    SubscriptionPlanType.entries.forEach { planType ->
      val adminPlan = plans.firstOrNull { SubscriptionPlanType.safeFrom(it.planType) == planType }
      PlanOptionCard(
        planType = planType,
        adminPlan = adminPlan,
        vehicleCategory = vehicleCategory,
        localizedContext = localizedContext,
        isBusy = feedback.isBusy,
        onPayAndActivate = { planId -> onCreateOrder(planId) }
      )
    }

    HorizontalDivider()

    // Separate Subscription Payment History
    Text(
      text = localizedContext.getString(R.string.subscription_history_tab),
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.Bold
    )

    when (paymentsState) {
      is UiState.Loading -> Text("Loading payment history...", style = MaterialTheme.typography.bodySmall)
      is UiState.Error -> Text(paymentsState.message, color = MaterialTheme.colorScheme.error)
      is UiState.Success -> {
        if (paymentsState.data.isEmpty()) {
          Text(
            text = "No subscription payments recorded yet.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        } else {
          paymentsState.data.forEach { payment ->
            Card(
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              modifier = Modifier.fillMaxWidth()
            ) {
              Row(
                modifier = Modifier.padding(14.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = "${payment.planType} • ${AppTimeAndCurrency.formatInr(payment.amountInr)}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                  )
                  Text(
                    text = "Order: ${payment.gatewayOrderId} • ${AppTimeAndCurrency.formatIstDateTime(payment.createdAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                  )
                }
                StatusPill(
                  text = payment.status,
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

  // Gateway Checkout Verification Dialog (server-verified signature; never client-side activation)
  feedback.pendingGatewayOrder?.let { order ->
    var gatewayPaymentId by remember { mutableStateOf("") }
    var gatewaySignature by remember { mutableStateOf("") }

    AlertDialog(
      onDismissRequest = onDismissPendingOrder,
      title = { Text("Complete Gateway Verification") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "Order ${order.gatewayOrderId} created for ${AppTimeAndCurrency.formatInr(order.amountInr)}. " +
              "Enter the Payment Gateway callback payment ID & HMAC signature returned by your Razorpay/Cashfree SDK checkout to verify on the backend.",
            style = MaterialTheme.typography.bodySmall
          )
          OutlinedTextField(
            value = gatewayPaymentId,
            onValueChange = { gatewayPaymentId = it },
            label = { Text("Gateway Payment ID (e.g. pay_...)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("gateway_payment_id_input")
          )
          OutlinedTextField(
            value = gatewaySignature,
            onValueChange = { gatewaySignature = it },
            label = { Text("Gateway Signature") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("gateway_signature_input")
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            onVerifyGatewayPayment(
              order.paymentId,
              order.gatewayOrderId,
              gatewayPaymentId.trim(),
              gatewaySignature.trim()
            )
          },
          enabled = !feedback.isBusy && gatewayPaymentId.isNotBlank() && gatewaySignature.isNotBlank(),
          modifier = Modifier.testTag("verify_subscription_payment_button")
        ) {
          Text("Verify with Backend")
        }
      },
      dismissButton = {
        TextButton(onClick = onDismissPendingOrder) { Text("Close") }
      }
    )
  }
}

@Composable
private fun PlanOptionCard(
  planType: SubscriptionPlanType,
  adminPlan: SubscriptionPlan?,
  vehicleCategory: com.example.domain.model.VehicleCategory,
  localizedContext: Context,
  isBusy: Boolean,
  onPayAndActivate: (String) -> Unit
) {
  val title = when (planType) {
    SubscriptionPlanType.DAILY -> localizedContext.getString(R.string.plan_daily)
    SubscriptionPlanType.WEEKLY -> localizedContext.getString(R.string.plan_weekly)
    SubscriptionPlanType.MONTHLY -> localizedContext.getString(R.string.plan_monthly)
  }

  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    modifier = Modifier.fillMaxWidth().testTag("plan_card_${planType.name}")
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (adminPlan != null) {
          Text(
            text = AppTimeAndCurrency.formatInr(adminPlan.priceInr),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = BrandCobalt
          )
        } else if (planType == SubscriptionPlanType.DAILY) {
          val devPrice = DevelopmentSubscriptionDefaults.dailyDefaultPriceInr(vehicleCategory)
          Text(
            text = "${AppTimeAndCurrency.formatInr(devPrice)} / day",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = BrandAmberDark
          )
        } else {
          StatusPill(
            text = localizedContext.getString(R.string.admin_price_pending),
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      }

      if (adminPlan != null) {
        Text(
          text = "Duration: ${adminPlan.durationDays} day(s) • Grace until 11:59 PM IST on expiry date",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (adminPlan.developmentDefault) {
          StatusPill(
            text = "Dev Default Price (Not Approved Production Price)",
            containerColor = BrandAmberContainer,
            contentColor = BrandAmberDark
          )
        }
        Button(
          onClick = { onPayAndActivate(adminPlan.id) },
          enabled = !isBusy,
          modifier = Modifier.fillMaxWidth().height(48.dp).testTag("renew_plan_${planType.name}")
        ) {
          Icon(Icons.Default.Payment, contentDescription = null)
          Spacer(modifier = Modifier.width(8.dp))
          Text(localizedContext.getString(R.string.renew_now_cta))
        }
      } else if (planType == SubscriptionPlanType.DAILY) {
        Text(
          text = "Development default reference (${AppTimeAndCurrency.formatInr(DevelopmentSubscriptionDefaults.dailyDefaultPriceInr(vehicleCategory))}/day) — awaiting admin plan record in Firestore `subscriptionPlans` to accept payments.",
          style = MaterialTheme.typography.bodySmall,
          color = BrandAmberDark
        )
      } else {
        Text(
          text = "Weekly and Monthly plan pricing must be configured by B RIDES admin in `subscriptionPlans` (never auto-calculated).",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }
    }
  }
}
