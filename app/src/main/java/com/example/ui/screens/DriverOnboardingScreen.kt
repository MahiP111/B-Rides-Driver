package com.example.ui.screens

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.ElectricRickshaw
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.rememberAsyncImagePainter
import com.example.R
import com.example.domain.model.VehicleCategory
import com.example.ui.components.LanguageToggleChip
import com.example.ui.components.vehicleCategoryLabel
import com.example.ui.viewmodel.DriverActionFeedback

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DriverOnboardingScreen(
  phoneNumber: String,
  initialDisplayName: String = "",
  localizedContext: Context,
  currentLanguage: String,
  onLanguageChanged: (String) -> Unit,
  feedback: DriverActionFeedback,
  onSubmitProfile: (
    fullName: String,
    phoneNumber: String,
    address: String,
    vehicleCategory: VehicleCategory,
    vehicleReg: String,
    vehicleModel: String,
    dlNumber: String,
    dlExpiry: String,
    photoUri: Uri?
  ) -> Unit,
  onLogout: () -> Unit
) {
  var fullName by remember(initialDisplayName) { mutableStateOf(initialDisplayName) }
  var manualPhoneDigits by remember { mutableStateOf("") }
  var address by remember { mutableStateOf("") }
  var selectedCategory by remember { mutableStateOf(VehicleCategory.AUTO_RICKSHAW) }
  var vehicleReg by remember { mutableStateOf("") }
  var vehicleModel by remember { mutableStateOf("") }
  var dlNumber by remember { mutableStateOf("") }
  var dlExpiry by remember { mutableStateOf("") }
  var photoUri by remember { mutableStateOf<Uri?>(null) }
  var validationError by remember { mutableStateOf<String?>(null) }

  val photoPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia()
  ) { uri -> if (uri != null) photoUri = uri }

  Scaffold(
    contentWindowInsets = WindowInsets.safeDrawing,
    topBar = {
      TopAppBar(
        title = { Text(localizedContext.getString(R.string.onboarding_title)) },
        actions = {
          LanguageToggleChip(currentLang = currentLanguage, onSelectLanguage = onLanguageChanged)
          IconButton(
            onClick = onLogout,
            modifier = Modifier.testTag("onboarding_logout_button")
          ) {
            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = localizedContext.getString(R.string.logout_cta))
          }
        }
      )
    }
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .imePadding(),
      contentAlignment = Alignment.TopCenter
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 600.dp)
          .verticalScroll(rememberScrollState())
          .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
      ) {
        Text(
          text = localizedContext.getString(R.string.onboarding_subtitle),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // Profile Photo Picker (Zero-permission Android Photo Picker)
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
          Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier
              .size(72.dp)
              .clip(CircleShape)
              .clickable {
                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
              }
              .testTag("pick_profile_photo_button")
          ) {
            if (photoUri != null) {
              Image(
                painter = rememberAsyncImagePainter(photoUri),
                contentDescription = "Driver Profile Photo",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
              )
            } else {
              Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Default.AddAPhoto, contentDescription = "Add Profile Photo", tint = MaterialTheme.colorScheme.primary)
              }
            }
          }
          Column {
            Text(
              text = if (phoneNumber.isNotBlank()) "Verified Mobile: $phoneNumber" else "Signed in with Google",
              style = MaterialTheme.typography.labelLarge
            )
            Text(
              text = "Tap avatar to select a driver profile photo",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
        }

        if (phoneNumber.isBlank()) {
          OutlinedTextField(
            value = manualPhoneDigits,
            onValueChange = { manualPhoneDigits = it.filter { ch -> ch.isDigit() }.take(10); validationError = null },
            label = { Text(localizedContext.getString(R.string.phone_number_label)) },
            placeholder = { Text(localizedContext.getString(R.string.phone_number_hint)) },
            prefix = { Text("+91 ", fontWeight = FontWeight.SemiBold) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            modifier = Modifier.fillMaxWidth().testTag("onboarding_phone_input")
          )
        }

        OutlinedTextField(
          value = fullName,
          onValueChange = { fullName = it; validationError = null },
          label = { Text(localizedContext.getString(R.string.full_name_label)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("onboarding_fullname_input")
        )

        OutlinedTextField(
          value = address,
          onValueChange = { address = it; validationError = null },
          label = { Text(localizedContext.getString(R.string.address_label)) },
          minLines = 2,
          modifier = Modifier.fillMaxWidth().testTag("onboarding_address_input")
        )

        Text(
          text = localizedContext.getString(R.string.vehicle_category_label),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          listOf(
            VehicleCategory.BIKE_TAXI to Icons.Default.TwoWheeler,
            VehicleCategory.AUTO_RICKSHAW to Icons.Default.ElectricRickshaw,
            VehicleCategory.CAR_TAXI to Icons.Default.DirectionsCar
          ).forEach { (cat, icon) ->
            val selected = selectedCategory == cat
            Card(
              modifier = Modifier
                .weight(1f)
                .clickable { selectedCategory = cat }
                .testTag("vehicle_cat_${cat.name}"),
              colors = CardDefaults.cardColors(
                containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
              ),
              border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
              Column(
                modifier = Modifier.padding(12.dp).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
              ) {
                Icon(
                  imageVector = icon,
                  contentDescription = null,
                  tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                  text = vehicleCategoryLabel(cat, localizedContext),
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                )
              }
            }
          }
        }

        OutlinedTextField(
          value = vehicleReg,
          onValueChange = { vehicleReg = it.uppercase(); validationError = null },
          label = { Text(localizedContext.getString(R.string.vehicle_reg_label)) },
          placeholder = { Text(localizedContext.getString(R.string.vehicle_reg_hint)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("onboarding_vehicle_reg_input")
        )

        OutlinedTextField(
          value = vehicleModel,
          onValueChange = { vehicleModel = it; validationError = null },
          label = { Text(localizedContext.getString(R.string.vehicle_model_label)) },
          placeholder = { Text(localizedContext.getString(R.string.vehicle_model_hint)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("onboarding_vehicle_model_input")
        )

        OutlinedTextField(
          value = dlNumber,
          onValueChange = { dlNumber = it.uppercase(); validationError = null },
          label = { Text(localizedContext.getString(R.string.dl_number_label)) },
          placeholder = { Text(localizedContext.getString(R.string.dl_number_hint)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("onboarding_dl_number_input")
        )

        OutlinedTextField(
          value = dlExpiry,
          onValueChange = { dlExpiry = it; validationError = null },
          label = { Text(localizedContext.getString(R.string.dl_expiry_label)) },
          placeholder = { Text("2032-12-31") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("onboarding_dl_expiry_input")
        )

        val errToShow = validationError ?: feedback.errorMessage
        if (!errToShow.isNullOrBlank()) {
          Surface(
            color = MaterialTheme.colorScheme.errorContainer,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth()
          ) {
            Text(
              text = errToShow,
              color = MaterialTheme.colorScheme.onErrorContainer,
              style = MaterialTheme.typography.bodySmall,
              modifier = Modifier.padding(12.dp)
            )
          }
        }

        Button(
          onClick = {
            val dateRegex = Regex("""^\d{4}-\d{2}-\d{2}$""")
            val resolvedPhone = if (phoneNumber.isNotBlank()) phoneNumber else "+91$manualPhoneDigits"
            when {
              phoneNumber.isBlank() && manualPhoneDigits.length != 10 ->
                validationError = "Enter a valid 10-digit Indian mobile number."
              fullName.trim().length < 2 -> validationError = "Enter your full legal name."
              address.trim().length < 5 -> validationError = "Enter your Visakhapatnam residential address."
              vehicleReg.trim().length < 4 -> validationError = "Enter a valid vehicle registration number."
              vehicleModel.trim().length < 2 -> validationError = "Enter your vehicle make & model."
              dlNumber.trim().length < 5 -> validationError = "Enter a valid driving licence number."
              !dateRegex.matches(dlExpiry.trim()) -> validationError = "Licence expiry must be YYYY-MM-DD."
              else -> onSubmitProfile(
                fullName,
                resolvedPhone,
                address,
                selectedCategory,
                vehicleReg,
                vehicleModel,
                dlNumber,
                dlExpiry,
                photoUri
              )
            }
          },
          enabled = !feedback.isBusy,
          modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .testTag("submit_registration_button")
        ) {
          if (feedback.isBusy) {
            CircularProgressIndicator(modifier = Modifier.size(22.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
          } else {
            Text(localizedContext.getString(R.string.submit_registration_cta))
          }
        }
      }
    }
  }
}
