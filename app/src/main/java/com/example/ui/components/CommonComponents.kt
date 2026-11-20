package com.example.ui.components

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.FirebaseConfigurationStatus
import com.example.domain.model.ApprovalStatus
import com.example.domain.model.SubscriptionStatus
import com.example.domain.model.VehicleCategory
import com.example.ui.theme.BrandAmber
import com.example.ui.theme.BrandAmberContainer
import com.example.ui.theme.BrandAmberDark
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SignalCrimsonContainer
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SignalEmeraldContainer

@Composable
fun LanguageToggleChip(
  currentLang: String,
  onSelectLanguage: (String) -> Unit,
  modifier: Modifier = Modifier
) {
  Surface(
    shape = RoundedCornerShape(50),
    color = MaterialTheme.colorScheme.surfaceVariant,
    modifier = modifier.testTag("language_toggle_chip")
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
    ) {
      Icon(
        imageVector = Icons.Default.Language,
        contentDescription = "Language",
        modifier = Modifier
          .padding(start = 6.dp, end = 4.dp)
          .size(18.dp),
        tint = MaterialTheme.colorScheme.primary
      )
      listOf("en" to "EN", "te" to "తెలుగు").forEach { (code, label) ->
        val selected = currentLang == code
        Box(
          modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
            .clickable { onSelectLanguage(code) }
            .minimumInteractiveComponentSize()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag("lang_option_$code"),
          contentAlignment = Alignment.Center
        ) {
          Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      }
    }
  }
}

@Composable
fun StatusPill(
  text: String,
  containerColor: Color,
  contentColor: Color,
  icon: ImageVector? = null,
  modifier: Modifier = Modifier
) {
  Surface(
    shape = RoundedCornerShape(50),
    color = containerColor,
    modifier = modifier
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
      if (icon != null) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = contentColor,
          modifier = Modifier.size(14.dp)
        )
      }
      Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = contentColor
      )
    }
  }
}

@Composable
fun ApprovalStatusBadge(status: ApprovalStatus, localizedContext: Context) {
  when (status) {
    ApprovalStatus.APPROVED -> StatusPill(
      text = localizedContext.getString(R.string.status_approved),
      containerColor = SignalEmeraldContainer,
      contentColor = Color(0xFF065F46),
      icon = Icons.Default.CheckCircle
    )
    ApprovalStatus.PENDING -> StatusPill(
      text = localizedContext.getString(R.string.status_pending),
      containerColor = BrandAmberContainer,
      contentColor = BrandAmberDark,
      icon = Icons.Default.WarningAmber
    )
    ApprovalStatus.REJECTED -> StatusPill(
      text = localizedContext.getString(R.string.status_rejected),
      containerColor = SignalCrimsonContainer,
      contentColor = SignalCrimson,
      icon = Icons.Default.ErrorOutline
    )
    ApprovalStatus.SUSPENDED -> StatusPill(
      text = localizedContext.getString(R.string.status_suspended),
      containerColor = SignalCrimsonContainer,
      contentColor = SignalCrimson,
      icon = Icons.Default.ErrorOutline
    )
  }
}

@Composable
fun SubscriptionStatusBadge(status: SubscriptionStatus, localizedContext: Context) {
  when (status) {
    SubscriptionStatus.ACTIVE -> StatusPill(
      text = localizedContext.getString(R.string.subscription_active),
      containerColor = SignalEmeraldContainer,
      contentColor = Color(0xFF065F46),
      icon = Icons.Default.CheckCircle
    )
    SubscriptionStatus.GRACE_PERIOD -> StatusPill(
      text = localizedContext.getString(R.string.subscription_grace),
      containerColor = BrandAmberContainer,
      contentColor = BrandAmberDark,
      icon = Icons.Default.WarningAmber
    )
    SubscriptionStatus.EXPIRED -> StatusPill(
      text = localizedContext.getString(R.string.subscription_expired),
      containerColor = SignalCrimsonContainer,
      contentColor = SignalCrimson,
      icon = Icons.Default.ErrorOutline
    )
    SubscriptionStatus.NONE -> StatusPill(
      text = localizedContext.getString(R.string.subscription_none),
      containerColor = MaterialTheme.colorScheme.surfaceVariant,
      contentColor = MaterialTheme.colorScheme.onSurfaceVariant
    )
  }
}

fun vehicleCategoryLabel(category: VehicleCategory, localizedContext: Context): String =
  when (category) {
    VehicleCategory.BIKE_TAXI -> localizedContext.getString(R.string.vehicle_bike_taxi)
    VehicleCategory.AUTO_RICKSHAW -> localizedContext.getString(R.string.vehicle_auto_rickshaw)
    VehicleCategory.CAR_TAXI -> localizedContext.getString(R.string.vehicle_car_taxi)
  }

@Composable
fun MetricCard(
  title: String,
  value: String,
  subtitle: String? = null,
  accentColor: Color = MaterialTheme.colorScheme.primary,
  modifier: Modifier = Modifier
) {
  Card(
    modifier = modifier,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
  ) {
    Column(modifier = Modifier.padding(14.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
          modifier = Modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(accentColor)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
          text = title,
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }
      Spacer(modifier = Modifier.height(6.dp))
      Text(
        text = value,
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface
      )
      if (!subtitle.isNullOrBlank()) {
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }
    }
  }
}

@Composable
fun FirebaseConfigChecklistDialog(
  status: FirebaseConfigurationStatus,
  onDismiss: () -> Unit
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Shared B RIDES Backend Setup") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Text(
          "This Driver App connects to the SAME Firebase project as the B RIDES Customer App. No separate project is created.",
          style = MaterialTheme.typography.bodyMedium
        )
        ChecklistRow(
          label = "1. app/google-services.json",
          isReady = status.isFirebaseInitialized,
          detail = if (status.isFirebaseInitialized) {
            "Connected to project: ${status.projectId}"
          } else {
            "Missing. Download google-services.json for package com.aistudio.brides.driver.vzqmkx from your Customer App Firebase project and place it in app/."
          }
        )
        ChecklistRow(
          label = "2. Google Maps API Key (MAPS_API_KEY)",
          isReady = status.isMapsApiKeyConfigured,
          detail = if (status.isMapsApiKeyConfigured) {
            "Configured via Secrets Gradle Plugin."
          } else {
            "Set MAPS_API_KEY in the AI Studio Secrets panel (Maps SDK for Android enabled)."
          }
        )
        ChecklistRow(
          label = "3. Firestore Database ID",
          isReady = true,
          detail = "Configured ID: ${status.firestoreDatabaseId} (override in strings.xml / firebase_applet_config.xml if using a named database)."
        )
        ChecklistRow(
          label = "4. Phone Auth, Storage, Functions & App Check",
          isReady = status.isFirebaseInitialized,
          detail = "Enable Phone Authentication (+91 SMS), deploy firestore.rules, storage.rules, and functions/src/index.ts to the shared project."
        )
      }
    },
    confirmButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.testTag("close_setup_dialog_button")
      ) {
        Text("Close")
      }
    }
  )
}

@Composable
private fun ChecklistRow(label: String, isReady: Boolean, detail: String) {
  Row(
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.Top
  ) {
    Icon(
      imageVector = if (isReady) Icons.Default.CheckCircle else Icons.Default.WarningAmber,
      contentDescription = null,
      tint = if (isReady) SignalEmerald else BrandAmber,
      modifier = Modifier
        .padding(top = 2.dp)
        .size(18.dp)
    )
    Column {
      Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
      Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
}
