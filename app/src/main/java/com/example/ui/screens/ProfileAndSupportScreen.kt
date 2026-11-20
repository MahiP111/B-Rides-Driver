package com.example.ui.screens

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import com.example.domain.model.DriverProfile
import com.example.domain.model.Ride
import com.example.domain.model.SupportCategory
import com.example.domain.model.UiState
import com.example.domain.model.VehicleCategory
import com.example.ui.components.ApprovalStatusBadge
import com.example.ui.components.LanguageToggleChip
import com.example.ui.components.vehicleCategoryLabel
import com.example.ui.theme.SignalCrimson
import com.example.ui.viewmodel.DriverActionFeedback

@Composable
fun ProfileAndSupportScreen(
  profile: DriverProfile,
  localizedContext: Context,
  currentLanguage: String,
  rideHistoryState: UiState<List<Ride>>,
  feedback: DriverActionFeedback,
  onLanguageChanged: (String) -> Unit,
  onSaveProfile: (
    fullName: String,
    address: String,
    vehicleCategory: VehicleCategory,
    vehicleReg: String,
    vehicleModel: String,
    dlNumber: String,
    dlExpiry: String,
    photoUri: Uri?
  ) -> Unit,
  onUpdateNotificationPrefs: (Boolean, Boolean, Boolean) -> Unit,
  onSubmitSupportTicket: (SupportCategory, String, String, String?) -> Unit,
  onNavigateToDocuments: () -> Unit,
  onNavigateToSubscription: () -> Unit,
  onLogout: () -> Unit
) {
  var isEditing by remember { mutableStateOf(false) }
  var fullName by remember(profile.fullName) { mutableStateOf(profile.fullName) }
  var address by remember(profile.address) { mutableStateOf(profile.address) }
  var vehicleCategory by remember(profile.vehicleCategory) { mutableStateOf(profile.vehicleEnum()) }
  var vehicleReg by remember(profile.vehicleRegistrationNumber) { mutableStateOf(profile.vehicleRegistrationNumber) }
  var vehicleModel by remember(profile.vehicleModel) { mutableStateOf(profile.vehicleModel) }
  var dlNumber by remember(profile.drivingLicenceNumber) { mutableStateOf(profile.drivingLicenceNumber) }
  var dlExpiry by remember(profile.drivingLicenceExpiry) { mutableStateOf(profile.drivingLicenceExpiry) }
  var newPhotoUri by remember { mutableStateOf<Uri?>(null) }

  var showSupportDialog by remember { mutableStateOf(false) }
  var showRideHistoryDialog by remember { mutableStateOf(false) }

  val photoPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia()
  ) { uri -> if (uri != null) newPhotoUri = uri }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Text(
        text = localizedContext.getString(R.string.profile_title),
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.weight(1f)
      )
      LanguageToggleChip(currentLang = currentLanguage, onSelectLanguage = onLanguageChanged)
    }

    // Driver Identity & Vehicle Card
    Card(
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
      modifier = Modifier.fillMaxWidth()
    ) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(profile.fullName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(profile.phoneNumber, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
          ApprovalStatusBadge(profile.approvalEnum(), localizedContext)
        }

        if (!isEditing) {
          Text("Address: ${profile.address}", style = MaterialTheme.typography.bodySmall)
          Text(
            "Vehicle: ${vehicleCategoryLabel(profile.vehicleEnum(), localizedContext)} • ${profile.vehicleModel} (${profile.vehicleRegistrationNumber})",
            style = MaterialTheme.typography.bodySmall
          )
          Text(
            "Licence: ${profile.drivingLicenceNumber} (Exp: ${profile.drivingLicenceExpiry})",
            style = MaterialTheme.typography.bodySmall
          )
          OutlinedButton(
            onClick = { isEditing = true },
            modifier = Modifier.testTag("edit_profile_button")
          ) {
            Icon(Icons.Default.Edit, contentDescription = null)
            Spacer(modifier = Modifier.width(6.dp))
            Text("Edit Permitted Details")
          }
        } else {
          OutlinedTextField(
            value = fullName,
            onValueChange = { fullName = it },
            label = { Text(localizedContext.getString(R.string.full_name_label)) },
            modifier = Modifier.fillMaxWidth()
          )
          OutlinedTextField(
            value = address,
            onValueChange = { address = it },
            label = { Text(localizedContext.getString(R.string.address_label)) },
            modifier = Modifier.fillMaxWidth()
          )
          OutlinedTextField(
            value = vehicleReg,
            onValueChange = { vehicleReg = it.uppercase() },
            label = { Text(localizedContext.getString(R.string.vehicle_reg_label)) },
            modifier = Modifier.fillMaxWidth()
          )
          OutlinedTextField(
            value = vehicleModel,
            onValueChange = { vehicleModel = it },
            label = { Text(localizedContext.getString(R.string.vehicle_model_label)) },
            modifier = Modifier.fillMaxWidth()
          )
          OutlinedTextField(
            value = dlNumber,
            onValueChange = { dlNumber = it.uppercase() },
            label = { Text(localizedContext.getString(R.string.dl_number_label)) },
            modifier = Modifier.fillMaxWidth()
          )
          OutlinedTextField(
            value = dlExpiry,
            onValueChange = { dlExpiry = it },
            label = { Text(localizedContext.getString(R.string.dl_expiry_label)) },
            modifier = Modifier.fillMaxWidth()
          )
          OutlinedButton(
            onClick = {
              photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
          ) {
            Text(if (newPhotoUri != null) "New Photo Selected" else "Change Profile Photo")
          }
          Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
              onClick = { isEditing = false },
              modifier = Modifier.weight(1f)
            ) { Text("Cancel") }
            Button(
              onClick = {
                onSaveProfile(
                  fullName, address, vehicleCategory, vehicleReg,
                  vehicleModel, dlNumber, dlExpiry, newPhotoUri
                )
                isEditing = false
              },
              enabled = !feedback.isBusy,
              modifier = Modifier.weight(1f).testTag("save_profile_button")
            ) { Text(localizedContext.getString(R.string.save_profile_cta)) }
          }
        }
      }
    }

    // Shortcuts to Ride History, Documents, Subscription History
    Card(
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      modifier = Modifier.fillMaxWidth()
    ) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Account Records", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
          OutlinedButton(
            onClick = { showRideHistoryDialog = true },
            modifier = Modifier.weight(1f).testTag("open_ride_history_button")
          ) {
            Icon(Icons.Default.History, contentDescription = null)
            Spacer(modifier = Modifier.width(6.dp))
            Text("Ride History")
          }
          OutlinedButton(
            onClick = onNavigateToDocuments,
            modifier = Modifier.weight(1f).testTag("profile_to_kyc_button")
          ) { Text("KYC Status") }
        }
        OutlinedButton(
          onClick = onNavigateToSubscription,
          modifier = Modifier.fillMaxWidth().testTag("profile_to_subscription_button")
        ) { Text("Subscription History & Plans") }
      }
    }

    // Notification Preferences
    Card(
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      modifier = Modifier.fillMaxWidth()
    ) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = localizedContext.getString(R.string.notification_prefs_title),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold
        )
        PreferenceSwitchRow(
          label = "Ride Request Alerts",
          checked = profile.notifyRideRequests,
          onCheckedChange = {
            onUpdateNotificationPrefs(it, profile.notifySubscriptionReminders, profile.notifyPromotions)
          }
        )
        PreferenceSwitchRow(
          label = "Subscription Renewal Reminders",
          checked = profile.notifySubscriptionReminders,
          onCheckedChange = {
            onUpdateNotificationPrefs(profile.notifyRideRequests, it, profile.notifyPromotions)
          }
        )
        PreferenceSwitchRow(
          label = "Vizag City Updates & Announcements",
          checked = profile.notifyPromotions,
          onCheckedChange = {
            onUpdateNotificationPrefs(profile.notifyRideRequests, profile.notifySubscriptionReminders, it)
          }
        )
      }
    }

    // Help & Support
    Card(
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      modifier = Modifier.fillMaxWidth()
    ) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = localizedContext.getString(R.string.support_title),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold
        )
        Text(
          text = "Visakhapatnam Driver Ops Desk • Mon–Sun 6:00 AM – 11:00 PM IST",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Button(
          onClick = { showSupportDialog = true },
          modifier = Modifier.fillMaxWidth().height(48.dp).testTag("report_issue_button")
        ) {
          Icon(Icons.Default.ReportProblem, contentDescription = null)
          Spacer(modifier = Modifier.width(8.dp))
          Text(localizedContext.getString(R.string.report_issue_cta))
        }
      }
    }

    HorizontalDivider()

    Button(
      onClick = onLogout,
      colors = ButtonDefaults.buttonColors(containerColor = SignalCrimson),
      modifier = Modifier.fillMaxWidth().height(50.dp).testTag("secure_logout_button")
    ) {
      Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
      Spacer(modifier = Modifier.width(8.dp))
      Text(localizedContext.getString(R.string.logout_cta))
    }
  }

  if (showSupportDialog) {
    var category by remember { mutableStateOf(SupportCategory.RIDE_ISSUE) }
    var subject by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var rideId by remember { mutableStateOf("") }

    AlertDialog(
      onDismissRequest = { showSupportDialog = false },
      title = { Text(localizedContext.getString(R.string.report_issue_cta)) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Category: ${category.name.replace("_", " ")}", style = MaterialTheme.typography.labelLarge)
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(SupportCategory.RIDE_ISSUE, SupportCategory.KYC_HELP, SupportCategory.PAYMENT_ISSUE).forEach { cat ->
              TextButton(onClick = { category = cat }) {
                Text(cat.name.substringBefore("_"))
              }
            }
          }
          OutlinedTextField(
            value = subject,
            onValueChange = { subject = it },
            label = { Text("Subject") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("support_subject_input")
          )
          OutlinedTextField(
            value = rideId,
            onValueChange = { rideId = it },
            label = { Text("Ride ID (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
          OutlinedTextField(
            value = description,
            onValueChange = { description = it },
            label = { Text("Describe the issue (min 10 chars)") },
            minLines = 3,
            modifier = Modifier.fillMaxWidth().testTag("support_description_input")
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            onSubmitSupportTicket(category, subject, description, rideId.takeIf { it.isNotBlank() })
            showSupportDialog = false
          },
          enabled = subject.trim().length >= 3 && description.trim().length >= 10,
          modifier = Modifier.testTag("submit_support_ticket_button")
        ) { Text("Submit") }
      },
      dismissButton = {
        TextButton(onClick = { showSupportDialog = false }) { Text("Cancel") }
      }
    )
  }

  if (showRideHistoryDialog) {
    AlertDialog(
      onDismissRequest = { showRideHistoryDialog = false },
      title = { Text("Ride History") },
      text = {
        Column(
          modifier = Modifier.verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          when (rideHistoryState) {
            is UiState.Loading -> Text("Loading rides...")
            is UiState.Error -> Text(rideHistoryState.message, color = MaterialTheme.colorScheme.error)
            is UiState.Success -> {
              if (rideHistoryState.data.isEmpty()) {
                Text("No rides completed or assigned yet.")
              } else {
                rideHistoryState.data.forEach { r ->
                  Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(modifier = Modifier.padding(10.dp).fillMaxWidth()) {
                      Text("${r.pickupAddress} → ${r.dropAddress}", style = MaterialTheme.typography.labelLarge)
                      Text(
                        "${r.status} • ${AppTimeAndCurrency.formatInr(r.finalFareInr ?: r.estimatedFareInr)} • ${AppTimeAndCurrency.formatIstDateTime(r.createdAt)}",
                        style = MaterialTheme.typography.bodySmall
                      )
                    }
                  }
                }
              }
            }
          }
        }
      },
      confirmButton = { TextButton(onClick = { showRideHistoryDialog = false }) { Text("Close") } }
    )
  }
}

@Composable
private fun PreferenceSwitchRow(
  label: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically
  ) {
    Text(text = label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    Switch(checked = checked, onCheckedChange = onCheckedChange)
  }
}
