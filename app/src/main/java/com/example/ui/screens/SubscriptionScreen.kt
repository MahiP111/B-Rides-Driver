package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CardMembership
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Payment
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.AppTimeAndCurrency
import com.example.core.AppTimeAndCurrency.toInstantCompat
import com.example.domain.model.DevelopmentSubscriptionDefaults
import com.example.domain.model.DriverProfile
import com.example.domain.model.PaymentUpiConfig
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
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SignalCrimsonContainer
import com.example.ui.theme.SignalEmeraldContainer
import com.example.ui.viewmodel.DriverActionFeedback
import com.google.firebase.Timestamp
import java.time.Instant
import java.time.temporal.ChronoUnit

private enum class CheckoutPaymentTab { UPI_MANUAL, ONLINE_GATEWAY }

@Composable
fun SubscriptionScreen(
  profile: DriverProfile,
  localizedContext: Context,
  plans: List<SubscriptionPlan>,
  paymentsState: UiState<List<SubscriptionPayment>>,
  paymentUpiConfig: PaymentUpiConfig,
  feedback: DriverActionFeedback,
  onCreateOrder: (String) -> Unit,
  onSubmitManualUpiPayment: (plan: SubscriptionPlan, utrReference: String) -> Unit,
  onVerifyGatewayPayment: (paymentId: String, orderId: String, gatewayPaymentId: String, signature: String) -> Unit,
  onDismissPendingOrder: () -> Unit
) {
  val effectiveStatus = profile.effectiveSubscriptionStatus()
  val vehicleCategory = profile.vehicleEnum()
  val hostContext = LocalContext.current
  var selectedPlanForCheckout by remember { mutableStateOf<SubscriptionPlan?>(null) }

  val pendingPayment = (paymentsState as? UiState.Success)?.data
    ?.firstOrNull { it.status == "PENDING_VERIFICATION" }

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

    // Pending UPI Verification Notice
    if (pendingPayment != null) {
      Card(
        colors = CardDefaults.cardColors(containerColor = BrandAmberContainer),
        modifier = Modifier.fillMaxWidth().testTag("pending_subscription_payment_card")
      ) {
        Row(
          modifier = Modifier.padding(14.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.Top
        ) {
          Icon(Icons.Default.HourglassTop, contentDescription = null, tint = BrandAmberDark)
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
              text = "Payment Submitted — Pending Admin Verification",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              color = BrandAmberDark
            )
            Text(
              text = "${pendingPayment.planType} Plan • ${AppTimeAndCurrency.formatInr(pendingPayment.amountInr)} • UTR: ${pendingPayment.upiTransactionRef ?: pendingPayment.gatewayOrderId}",
              style = MaterialTheme.typography.bodySmall,
              color = Color(0xFF451A03)
            )
            Text(
              text = "Once verified by B RIDES admin, your subscription activates immediately with grace until 11:59 PM IST on expiry date.",
              style = MaterialTheme.typography.bodySmall,
              color = Color(0xFF451A03)
            )
          }
        }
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
          text = "Manual renewal only — no recurring auto-debit. Subscription payments are tracked separately from ride earnings and activate once verified.",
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
      val effectivePlan = adminPlan ?: if (planType == SubscriptionPlanType.DAILY) {
        DevelopmentSubscriptionDefaults.devDailyPlan(vehicleCategory)
      } else {
        null
      }
      PlanOptionCard(
        planType = planType,
        plan = effectivePlan,
        isAdminConfigured = adminPlan != null,
        localizedContext = localizedContext,
        isBusy = feedback.isBusy,
        onSelectPlan = { chosen -> selectedPlanForCheckout = chosen }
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
            PaymentHistoryRowCard(payment = payment)
          }
        }
      }
    }
  }

  // Subscription Checkout Dialog (UPI Manual UTR Submission + Online Gateway Option)
  selectedPlanForCheckout?.let { chosenPlan ->
    SubscriptionCheckoutDialog(
      profile = profile,
      plan = chosenPlan,
      paymentUpiConfig = paymentUpiConfig,
      isBusy = feedback.isBusy,
      hostContext = hostContext,
      onDismiss = { selectedPlanForCheckout = null },
      onSubmitUpiUtr = { utr ->
        onSubmitManualUpiPayment(chosenPlan, utr)
        selectedPlanForCheckout = null
      },
      onStartOnlineGateway = {
        onCreateOrder(chosenPlan.id)
        selectedPlanForCheckout = null
      }
    )
  }

  // Gateway Checkout Verification Dialog (when Cloud Function returns an online gateway order)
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
              "Enter the Payment Gateway callback payment ID & signature to verify on the backend.",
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
  plan: SubscriptionPlan?,
  isAdminConfigured: Boolean,
  localizedContext: Context,
  isBusy: Boolean,
  onSelectPlan: (SubscriptionPlan) -> Unit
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
        if (plan != null) {
          Text(
            text = AppTimeAndCurrency.formatInr(plan.priceInr),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = if (plan.developmentDefault) BrandAmberDark else BrandCobalt
          )
        } else {
          StatusPill(
            text = localizedContext.getString(R.string.admin_price_pending),
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      }

      if (plan != null) {
        Text(
          text = "Duration: ${plan.durationDays} day(s) • Grace until 11:59 PM IST on expiry date",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (plan.developmentDefault || !isAdminConfigured) {
          StatusPill(
            text = "Dev Default Price (Not Approved Production Price)",
            containerColor = BrandAmberContainer,
            contentColor = BrandAmberDark
          )
        }
        Button(
          onClick = { onSelectPlan(plan) },
          enabled = !isBusy,
          modifier = Modifier.fillMaxWidth().height(48.dp).testTag("renew_plan_${planType.name}")
        ) {
          if (isBusy) {
            CircularProgressIndicator(
              modifier = Modifier.size(20.dp),
              color = MaterialTheme.colorScheme.onPrimary,
              strokeWidth = 2.dp
            )
          } else {
            Icon(Icons.Default.Payment, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text(localizedContext.getString(R.string.renew_now_cta))
          }
        }
      } else {
        Text(
          text = "Weekly and Monthly plan pricing must be configured by B RIDES admin in Firestore `subscriptionPlans` (never auto-calculated).",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }
    }
  }
}

@Composable
private fun SubscriptionCheckoutDialog(
  profile: DriverProfile,
  plan: SubscriptionPlan,
  paymentUpiConfig: PaymentUpiConfig,
  isBusy: Boolean,
  hostContext: Context,
  onDismiss: () -> Unit,
  onSubmitUpiUtr: (String) -> Unit,
  onStartOnlineGateway: () -> Unit
) {
  var selectedTab by remember {
    mutableStateOf(
      if (paymentUpiConfig.gatewayEnabled) CheckoutPaymentTab.ONLINE_GATEWAY
      else CheckoutPaymentTab.UPI_MANUAL
    )
  }
  var utrInput by remember { mutableStateOf("") }
  var upiLaunchError by remember { mutableStateOf<String?>(null) }

  val now = remember { Instant.now() }
  val existingGrace = profile.subscriptionGraceUntil?.toInstantCompat()
  val startInstant = remember(existingGrace) {
    if (existingGrace != null && existingGrace.isAfter(now)) existingGrace else now
  }
  val expiryInstant = remember(startInstant, plan.durationDays) {
    startInstant.plus(plan.durationDays.coerceAtLeast(1L), ChronoUnit.DAYS)
  }
  val graceInstant = remember(expiryInstant) {
    AppTimeAndCurrency.computeGraceUntilIstMidnight(expiryInstant)
  }

  val cleanUtr = utrInput.trim()
  val isValidUtr = cleanUtr.length in 8..32 && cleanUtr.matches(Regex("^[A-Za-z0-9_\\-]+$"))

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Buy ${plan.planType} Plan") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        // Plan & Validity Summary
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
          modifier = Modifier.fillMaxWidth()
        ) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Text(
                text = "${plan.planType} • ${plan.durationDays} day(s)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
              )
              Text(
                text = AppTimeAndCurrency.formatInr(plan.priceInr),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = BrandCobalt
              )
            }
            Text(
              text = "Starts: ${AppTimeAndCurrency.formatIstDateTime(Timestamp(startInstant.epochSecond, 0))}",
              style = MaterialTheme.typography.bodySmall
            )
            Text(
              text = "Expires: ${AppTimeAndCurrency.formatIstDateTime(Timestamp(expiryInstant.epochSecond, 0))}",
              style = MaterialTheme.typography.bodySmall
            )
            Text(
              text = "Grace until: ${AppTimeAndCurrency.formatIstDateTime(Timestamp(graceInstant.epochSecond, 0))}",
              style = MaterialTheme.typography.bodySmall,
              fontWeight = FontWeight.SemiBold,
              color = BrandAmberDark
            )
          }
        }

        // Payment Method Selector
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          FilterChip(
            selected = selectedTab == CheckoutPaymentTab.UPI_MANUAL,
            onClick = { selectedTab = CheckoutPaymentTab.UPI_MANUAL },
            label = { Text("UPI & UTR") },
            modifier = Modifier.weight(1f).testTag("checkout_tab_upi")
          )
          FilterChip(
            selected = selectedTab == CheckoutPaymentTab.ONLINE_GATEWAY,
            onClick = { selectedTab = CheckoutPaymentTab.ONLINE_GATEWAY },
            label = { Text("Gateway") },
            modifier = Modifier.weight(1f).testTag("checkout_tab_gateway")
          )
        }

        if (selectedTab == CheckoutPaymentTab.UPI_MANUAL) {
          if (paymentUpiConfig.upiVpa.isNotBlank()) {
            Text(
              text = "Pay ${AppTimeAndCurrency.formatInr(plan.priceInr)} to ${paymentUpiConfig.merchantName} (${paymentUpiConfig.upiVpa}), then enter the UPI UTR reference below.",
              style = MaterialTheme.typography.bodySmall
            )
            OutlinedButton(
              onClick = {
                upiLaunchError = null
                val uri = Uri.Builder()
                  .scheme("upi")
                  .authority("pay")
                  .appendQueryParameter("pa", paymentUpiConfig.upiVpa)
                  .appendQueryParameter("pn", paymentUpiConfig.merchantName)
                  .appendQueryParameter("am", String.format(java.util.Locale.US, "%.2f", plan.priceInr))
                  .appendQueryParameter("cu", "INR")
                  .appendQueryParameter("tn", "BRIDES ${plan.planType} Driver Plan")
                  .build()
                val intent = Intent(Intent.ACTION_VIEW, uri)
                try {
                  hostContext.startActivity(Intent.createChooser(intent, "Pay via UPI"))
                } catch (_: Exception) {
                  upiLaunchError = "No UPI app found on this device. Pay manually to ${paymentUpiConfig.upiVpa} and enter your UTR below."
                }
              },
              modifier = Modifier.fillMaxWidth().height(48.dp).testTag("open_upi_app_button")
            ) {
              Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text("Open UPI App (GPay / PhonePe / Paytm)")
            }
            upiLaunchError?.let {
              Text(text = it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
          } else {
            Text(
              text = "Complete your UPI payment of ${AppTimeAndCurrency.formatInr(plan.priceInr)} to B RIDES Vizag Ops and enter the 12-digit UPI UTR / Transaction Reference below for verification.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }

          OutlinedTextField(
            value = utrInput,
            onValueChange = { utrInput = it.take(32) },
            label = { Text("UPI UTR / Transaction Reference") },
            placeholder = { Text("e.g. 432198765432") },
            supportingText = {
              Text(
                if (cleanUtr.isEmpty() || isValidUtr) "8–32 letters or digits from your UPI receipt"
                else "Must be 8–32 letters, numbers, hyphens, or underscores"
              )
            },
            isError = cleanUtr.isNotEmpty() && !isValidUtr,
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("upi_utr_input")
          )
        } else {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Default.AccountBalanceWallet, contentDescription = null, tint = BrandCobalt)
            Text(
              text = "Creates a server-signed order via Firebase Cloud Functions (`createSubscriptionOrder` in asia-south1) for automated Razorpay verification.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
        }
      }
    },
    confirmButton = {
      if (selectedTab == CheckoutPaymentTab.UPI_MANUAL) {
        Button(
          onClick = { onSubmitUpiUtr(cleanUtr) },
          enabled = !isBusy && isValidUtr,
          modifier = Modifier.testTag("submit_upi_utr_button")
        ) {
          Text("Submit for Verification")
        }
      } else {
        Button(
          onClick = onStartOnlineGateway,
          enabled = !isBusy,
          modifier = Modifier.testTag("create_gateway_order_button")
        ) {
          Text("Create Gateway Order")
        }
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss, modifier = Modifier.testTag("cancel_checkout_button")) {
        Text("Cancel")
      }
    }
  )
}

@Composable
private fun PaymentHistoryRowCard(payment: SubscriptionPayment) {
  val (pillBg, pillFg, pillLabel) = when (payment.status) {
    "VERIFIED_PAID" -> Triple(SignalEmeraldContainer, Color(0xFF065F46), "Verified & Paid")
    "PENDING_VERIFICATION" -> Triple(BrandAmberContainer, BrandAmberDark, "Pending Review")
    "FAILED", "REJECTED" -> Triple(SignalCrimsonContainer, SignalCrimson, payment.status)
    else -> Triple(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurface, payment.status)
  }

  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    modifier = Modifier.fillMaxWidth()
  ) {
    Row(
      modifier = Modifier.padding(14.dp).fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = "${payment.planType} • ${AppTimeAndCurrency.formatInr(payment.amountInr)}",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold
        )
        val refLabel = if (!payment.upiTransactionRef.isNullOrBlank()) {
          "UTR: ${payment.upiTransactionRef}"
        } else {
          "Order: ${payment.gatewayOrderId}"
        }
        Text(
          text = "$refLabel • ${AppTimeAndCurrency.formatIstDateTime(payment.createdAt)}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (!payment.rejectionReason.isNullOrBlank()) {
          Text(
            text = "Note: ${payment.rejectionReason}",
            style = MaterialTheme.typography.bodySmall,
            color = SignalCrimson
          )
        }
      }
      Spacer(modifier = Modifier.width(8.dp))
      StatusPill(
        text = pillLabel,
        containerColor = pillBg,
        contentColor = pillFg,
        icon = if (payment.status == "VERIFIED_PAID") Icons.Default.CheckCircle else null
      )
    }
  }
}
