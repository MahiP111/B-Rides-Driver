package com.example.ui.screens

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.ElectricRickshaw
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.rememberAsyncImagePainter
import com.example.R
import com.example.domain.model.DriverDocument
import com.example.domain.model.DriverProfile
import com.example.domain.model.KycDocType
import com.example.domain.model.KycVerificationStatus
import com.example.domain.model.VehicleCategory
import com.example.ui.components.LanguageToggleChip
import com.example.ui.components.StatusPill
import com.example.ui.components.vehicleCategoryLabel
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SeaBlueContainer
import com.example.ui.theme.SeaBlueDeep
import com.example.ui.theme.SeaBluePrimary
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SignalCrimsonContainer
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SignalEmeraldContainer
import com.example.ui.viewmodel.DriverActionFeedback
import com.example.ui.viewmodel.KycUploadDraft

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DriverOnboardingScreen(
  phoneNumber: String,
  initialDisplayName: String = "",
  existingProfile: DriverProfile? = null,
  existingDocuments: List<DriverDocument> = emptyList(),
  startAtDocumentsStep: Boolean = false,
  localizedContext: Context,
  currentLanguage: String,
  onLanguageChanged: (String) -> Unit,
  feedback: DriverActionFeedback,
  onCompleteRegistration: (
    profileAlreadyExists: Boolean,
    fullName: String,
    phoneNumber: String,
    address: String,
    vehicleCategory: VehicleCategory,
    vehicleReg: String,
    vehicleModel: String,
    dlNumber: String,
    dlExpiry: String,
    photoUri: Uri?,
    documents: List<KycUploadDraft>
  ) -> Unit,
  onBackFromDocumentsOnly: (() -> Unit)? = null,
  onLogout: () -> Unit
) {
  val hostContext = LocalContext.current
  val existingDocMap = remember(existingDocuments) {
    existingDocuments.associateBy { KycDocType.safeFrom(it.docType) }
  }

  // Step 0 = Details & Vehicle Selection, Step 1 = KYC & Vehicle Details, Step 2 = Documents Uploading Page
  var currentStep by remember(startAtDocumentsStep) {
    mutableIntStateOf(if (startAtDocumentsStep) 2 else 0)
  }

  // Step 1 fields
  var fullName by remember(existingProfile, initialDisplayName) {
    mutableStateOf(existingProfile?.fullName?.ifBlank { initialDisplayName } ?: initialDisplayName)
  }
  var manualPhoneDigits by remember { mutableStateOf("") }
  var address by remember(existingProfile) { mutableStateOf(existingProfile?.address.orEmpty()) }
  var selectedCategory by remember(existingProfile) {
    mutableStateOf(existingProfile?.vehicleEnum() ?: VehicleCategory.AUTO_RICKSHAW)
  }
  var photoUri by remember { mutableStateOf<Uri?>(null) }

  // Step 2 fields (Aadhaar, Driving Licence, Vehicle RC, Insurance Optional, Pollution/PUC Optional)
  var aadhaarNumber by remember(existingDocMap) {
    mutableStateOf(existingDocMap[KycDocType.IDENTITY]?.documentNumber.orEmpty())
  }
  var dlNumber by remember(existingProfile, existingDocMap) {
    mutableStateOf(
      existingProfile?.drivingLicenceNumber?.ifBlank {
        existingDocMap[KycDocType.DRIVING_LICENCE]?.documentNumber.orEmpty()
      } ?: existingDocMap[KycDocType.DRIVING_LICENCE]?.documentNumber.orEmpty()
    )
  }
  var dlExpiry by remember(existingProfile, existingDocMap) {
    mutableStateOf(
      existingProfile?.drivingLicenceExpiry?.ifBlank {
        existingDocMap[KycDocType.DRIVING_LICENCE]?.expiryDate.orEmpty()
      } ?: existingDocMap[KycDocType.DRIVING_LICENCE]?.expiryDate.orEmpty()
    )
  }
  var vehicleReg by remember(existingProfile) {
    mutableStateOf(existingProfile?.vehicleRegistrationNumber.orEmpty())
  }
  var vehicleModel by remember(existingProfile) {
    mutableStateOf(existingProfile?.vehicleModel.orEmpty())
  }
  var insuranceNumber by remember(existingDocMap) {
    mutableStateOf(existingDocMap[KycDocType.INSURANCE]?.documentNumber.orEmpty())
  }
  var insuranceExpiry by remember(existingDocMap) {
    mutableStateOf(existingDocMap[KycDocType.INSURANCE]?.expiryDate.orEmpty())
  }
  var pucNumber by remember(existingDocMap) {
    mutableStateOf(existingDocMap[KycDocType.PUC]?.documentNumber.orEmpty())
  }
  var pucExpiry by remember(existingDocMap) {
    mutableStateOf(existingDocMap[KycDocType.PUC]?.expiryDate.orEmpty())
  }

  // Step 3 selected URIs per KycDocType
  val selectedDocUris = remember { mutableStateMapOf<KycDocType, Uri>() }
  var pendingPickerDocType by remember { mutableStateOf<KycDocType?>(null) }
  var validationError by remember { mutableStateOf<String?>(null) }

  val profilePhotoPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia()
  ) { uri -> if (uri != null) photoUri = uri }

  val docImagePicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia()
  ) { uri ->
    val target = pendingPickerDocType
    if (uri != null && target != null) {
      selectedDocUris[target] = uri
      validationError = null
    }
    pendingPickerDocType = null
  }

  val docFilePicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri ->
    val target = pendingPickerDocType
    if (uri != null && target != null) {
      selectedDocUris[target] = uri
      validationError = null
    }
    pendingPickerDocType = null
  }

  BackHandler(enabled = currentStep > 0 && !startAtDocumentsStep) {
    validationError = null
    currentStep -= 1
  }
  BackHandler(enabled = startAtDocumentsStep && onBackFromDocumentsOnly != null) {
    onBackFromDocumentsOnly?.invoke()
  }

  val effectivePhone = existingProfile?.phoneNumber?.ifBlank { phoneNumber } ?: phoneNumber

  Scaffold(
    contentWindowInsets = WindowInsets.safeDrawing,
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = SeaBluePrimary,
          titleContentColor = PureWhite,
          navigationIconContentColor = PureWhite,
          actionIconContentColor = PureWhite
        ),
        navigationIcon = {
          if (currentStep > 0 && !startAtDocumentsStep) {
            IconButton(
              onClick = {
                validationError = null
                currentStep -= 1
              },
              modifier = Modifier.testTag("onboarding_back_button")
            ) {
              Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
          } else if (startAtDocumentsStep && onBackFromDocumentsOnly != null) {
            IconButton(
              onClick = onBackFromDocumentsOnly,
              modifier = Modifier.testTag("onboarding_back_button")
            ) {
              Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
          }
        },
        title = {
          Text(
            text = if (startAtDocumentsStep) localizedContext.getString(R.string.kyc_title)
            else localizedContext.getString(R.string.onboarding_title),
            fontWeight = FontWeight.Bold
          )
        },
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
          .widthIn(max = 620.dp)
          .verticalScroll(rememberScrollState())
          .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
      ) {
        // 3-Step Registration Progress Header
        if (!startAtDocumentsStep) {
          RegistrationStepHeader(currentStep = currentStep, localizedContext = localizedContext)
        }

        when (currentStep) {
          0 -> {
            // STEP 1: Personal Details + Vehicle Selection
            Card(
              colors = CardDefaults.cardColors(containerColor = PureWhite),
              elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
              modifier = Modifier.fillMaxWidth()
            ) {
              Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
              ) {
                Text(
                  text = "Driver Details & Vehicle Selection",
                  style = MaterialTheme.typography.titleLarge,
                  fontWeight = FontWeight.Bold,
                  color = SeaBlueDeep
                )
                Text(
                  text = localizedContext.getString(R.string.onboarding_subtitle),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Profile Photo Picker (Zero-permission Android Photo Picker)
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                  Surface(
                    shape = CircleShape,
                    color = SeaBlueContainer,
                    border = BorderStroke(2.dp, SeaBluePrimary),
                    modifier = Modifier
                      .size(72.dp)
                      .clip(CircleShape)
                      .clickable {
                        profilePhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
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
                        Icon(Icons.Default.AddAPhoto, contentDescription = "Add Profile Photo", tint = SeaBluePrimary)
                      }
                    }
                  }
                  Column {
                    Text(
                      text = if (effectivePhone.isNotBlank()) "Verified Mobile: $effectivePhone" else "Add Your Mobile Number",
                      style = MaterialTheme.typography.labelLarge,
                      fontWeight = FontWeight.SemiBold,
                      color = SeaBlueDeep
                    )
                    Text(
                      text = "Tap circle to add a clear profile photo (optional)",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                  }
                }

                if (effectivePhone.isBlank()) {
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
                  fontWeight = FontWeight.Bold,
                  color = SeaBlueDeep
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
                        containerColor = if (selected) SeaBluePrimary else PureWhite
                      ),
                      border = BorderStroke(
                        width = if (selected) 2.dp else 1.dp,
                        color = if (selected) SeaBlueDeep else MaterialTheme.colorScheme.outline
                      )
                    ) {
                      Column(
                        modifier = Modifier.padding(vertical = 14.dp, horizontal = 8.dp).fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                      ) {
                        Icon(
                          imageVector = icon,
                          contentDescription = null,
                          tint = if (selected) PureWhite else SeaBluePrimary,
                          modifier = Modifier.size(28.dp)
                        )
                        Text(
                          text = vehicleCategoryLabel(cat, localizedContext),
                          style = MaterialTheme.typography.labelMedium,
                          fontWeight = FontWeight.Bold,
                          color = if (selected) PureWhite else SeaBlueDeep
                        )
                      }
                    }
                  }
                }
              }
            }

            ErrorBannerIfPresent(validationError ?: feedback.errorMessage)

            Button(
              onClick = {
                when {
                  effectivePhone.isBlank() && manualPhoneDigits.length != 10 ->
                    validationError = "Enter a valid 10-digit Indian mobile number."
                  fullName.trim().length < 2 -> validationError = "Enter your full legal name."
                  address.trim().length < 5 -> validationError = "Enter your Visakhapatnam residential address."
                  else -> {
                    validationError = null
                    currentStep = 1
                  }
                }
              },
              modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("onboarding_next_step_1")
            ) {
              Text("Continue to KYC & Vehicle Details", fontWeight = FontWeight.Bold)
              Spacer(modifier = Modifier.width(8.dp))
              Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
            }
          }

          1 -> {
            // STEP 2: Aadhaar, Driving Licence, Vehicle RC, Insurance (Optional), Pollution/PUC (Optional)
            Card(
              colors = CardDefaults.cardColors(containerColor = PureWhite),
              elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
              modifier = Modifier.fillMaxWidth()
            ) {
              Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
              ) {
                Text(
                  text = "Aadhaar, Driving Licence & Vehicle RC",
                  style = MaterialTheme.typography.titleLarge,
                  fontWeight = FontWeight.Bold,
                  color = SeaBlueDeep
                )
                Text(
                  text = "Enter accurate numbers matching your official documents.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Aadhaar
                OutlinedTextField(
                  value = aadhaarNumber,
                  onValueChange = { aadhaarNumber = it.filter { ch -> ch.isDigit() }.take(12); validationError = null },
                  label = { Text(localizedContext.getString(R.string.aadhaar_number_label)) },
                  placeholder = { Text(localizedContext.getString(R.string.aadhaar_number_hint)) },
                  keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth().testTag("onboarding_aadhaar_input")
                )

                HorizontalDivider(color = SeaBlueContainer)

                // Driving Licence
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

                HorizontalDivider(color = SeaBlueContainer)

                // Vehicle RC Details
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
              }
            }

            // Optional Details Card (Vehicle Insurance & Pollution/PUC)
            Card(
              colors = CardDefaults.cardColors(containerColor = PureWhite),
              elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
              modifier = Modifier.fillMaxWidth()
            ) {
              Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                  modifier = Modifier.fillMaxWidth()
                ) {
                  Text(
                    text = "Vehicle Insurance & Pollution",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = SeaBlueDeep
                  )
                  StatusPill(
                    text = "Optional",
                    containerColor = SeaBlueContainer,
                    contentColor = SeaBlueDeep
                  )
                }

                OutlinedTextField(
                  value = insuranceNumber,
                  onValueChange = { insuranceNumber = it.uppercase(); validationError = null },
                  label = { Text(localizedContext.getString(R.string.insurance_number_label)) },
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth().testTag("onboarding_insurance_input")
                )
                OutlinedTextField(
                  value = insuranceExpiry,
                  onValueChange = { insuranceExpiry = it; validationError = null },
                  label = { Text(localizedContext.getString(R.string.insurance_expiry_label)) },
                  placeholder = { Text("2028-06-30") },
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth()
                )

                HorizontalDivider(color = SeaBlueContainer)

                OutlinedTextField(
                  value = pucNumber,
                  onValueChange = { pucNumber = it.uppercase(); validationError = null },
                  label = { Text(localizedContext.getString(R.string.puc_number_label)) },
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth().testTag("onboarding_puc_input")
                )
                OutlinedTextField(
                  value = pucExpiry,
                  onValueChange = { pucExpiry = it; validationError = null },
                  label = { Text(localizedContext.getString(R.string.puc_expiry_label)) },
                  placeholder = { Text("2027-06-30") },
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth()
                )
              }
            }

            ErrorBannerIfPresent(validationError ?: feedback.errorMessage)

            Button(
              onClick = {
                val dateRegex = Regex("""^\d{4}-\d{2}-\d{2}$""")
                when {
                  aadhaarNumber.trim().length != 12 ->
                    validationError = "Enter a valid 12-digit Aadhaar number."
                  dlNumber.trim().length < 5 ->
                    validationError = "Enter a valid Driving Licence number."
                  !dateRegex.matches(dlExpiry.trim()) ->
                    validationError = "Driving Licence expiry must follow YYYY-MM-DD."
                  vehicleReg.trim().length < 4 ->
                    validationError = "Enter a valid Vehicle RC registration number."
                  vehicleModel.trim().length < 2 ->
                    validationError = "Enter your vehicle make & model."
                  insuranceExpiry.isNotBlank() && !dateRegex.matches(insuranceExpiry.trim()) ->
                    validationError = "Insurance expiry must follow YYYY-MM-DD (or leave blank)."
                  pucExpiry.isNotBlank() && !dateRegex.matches(pucExpiry.trim()) ->
                    validationError = "PUC expiry must follow YYYY-MM-DD (or leave blank)."
                  else -> {
                    validationError = null
                    currentStep = 2
                  }
                }
              },
              modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("onboarding_next_step_2")
            ) {
              Text("Continue to Upload Documents", fontWeight = FontWeight.Bold)
              Spacer(modifier = Modifier.width(8.dp))
              Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
            }
          }

          else -> {
            // STEP 3: Documents Uploading Page
            Card(
              colors = CardDefaults.cardColors(containerColor = SeaBlueContainer),
              modifier = Modifier.fillMaxWidth()
            ) {
              Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                  text = localizedContext.getString(R.string.kyc_title),
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.Bold,
                  color = SeaBlueDeep
                )
                Text(
                  text = "Upload clear photos or PDFs of Aadhaar, Driving Licence, and Vehicle RC. Insurance & Pollution (PUC) are optional.",
                  style = MaterialTheme.typography.bodySmall,
                  color = SeaBlueDeep
                )
              }
            }

            if (startAtDocumentsStep) {
              // Ensure Aadhaar number is available when jumping directly to Step 3 for an existing profile
              val existingAadhaar = existingDocMap[KycDocType.IDENTITY]
              if (existingAadhaar == null || KycVerificationStatus.safeFrom(existingAadhaar.verificationStatus) == KycVerificationStatus.REJECTED) {
                OutlinedTextField(
                  value = aadhaarNumber,
                  onValueChange = { aadhaarNumber = it.filter { ch -> ch.isDigit() }.take(12); validationError = null },
                  label = { Text(localizedContext.getString(R.string.aadhaar_number_label)) },
                  placeholder = { Text(localizedContext.getString(R.string.aadhaar_number_hint)) },
                  keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth().testTag("step3_aadhaar_input")
                )
              }
            }

            val docSlots = listOf(
              Triple(KycDocType.IDENTITY, localizedContext.getString(R.string.doc_identity), true),
              Triple(KycDocType.DRIVING_LICENCE, localizedContext.getString(R.string.doc_driving_licence), true),
              Triple(KycDocType.VEHICLE_RC, localizedContext.getString(R.string.doc_vehicle_rc), true),
              Triple(KycDocType.INSURANCE, localizedContext.getString(R.string.doc_insurance), false),
              Triple(KycDocType.PUC, localizedContext.getString(R.string.doc_puc), false)
            )

            docSlots.forEach { (docType, title, isRequired) ->
              val selectedUri = selectedDocUris[docType]
              val existingDoc = existingDocMap[docType]
              val selectedFileLabel = selectedUri?.let { resolveDisplayName(hostContext, it) }

              DocumentUploadSlotCard(
                docType = docType,
                title = title,
                isRequired = isRequired,
                selectedFileName = selectedFileLabel,
                existingDoc = existingDoc,
                onPickImage = {
                  pendingPickerDocType = docType
                  docImagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onPickFile = {
                  pendingPickerDocType = docType
                  docFilePicker.launch(arrayOf("image/*", "application/pdf"))
                }
              )
            }

            if (!feedback.progressMessage.isNullOrBlank()) {
              Surface(
                color = SeaBlueContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
              ) {
                Column(
                  modifier = Modifier.padding(14.dp),
                  verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                  Text(
                    text = feedback.progressMessage,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = SeaBlueDeep
                  )
                  LinearProgressIndicator(
                    color = SeaBluePrimary,
                    trackColor = PureWhite,
                    modifier = Modifier.fillMaxWidth()
                  )
                }
              }
            }

            ErrorBannerIfPresent(validationError ?: feedback.errorMessage)

            Button(
              onClick = {
                val requiredTypes = listOf(KycDocType.IDENTITY, KycDocType.DRIVING_LICENCE, KycDocType.VEHICLE_RC)
                val missingRequired = requiredTypes.filter { type ->
                  val alreadyUploadedValid = existingDocMap[type]?.let {
                    KycVerificationStatus.safeFrom(it.verificationStatus) != KycVerificationStatus.REJECTED
                  } == true
                  !alreadyUploadedValid && selectedDocUris[type] == null
                }

                val resolvedAadhaar = aadhaarNumber.trim().ifBlank {
                  existingDocMap[KycDocType.IDENTITY]?.documentNumber.orEmpty()
                }
                val resolvedDl = dlNumber.trim().ifBlank {
                  existingProfile?.drivingLicenceNumber.orEmpty()
                }
                val resolvedDlExp = dlExpiry.trim().ifBlank {
                  existingProfile?.drivingLicenceExpiry.orEmpty()
                }
                val resolvedRc = vehicleReg.trim().ifBlank {
                  existingProfile?.vehicleRegistrationNumber.orEmpty()
                }

                if (missingRequired.isNotEmpty()) {
                  val names = missingRequired.joinToString(", ") {
                    when (it) {
                      KycDocType.IDENTITY -> "Aadhaar Card"
                      KycDocType.DRIVING_LICENCE -> "Driving Licence"
                      KycDocType.VEHICLE_RC -> "Vehicle RC"
                      else -> it.name
                    }
                  }
                  validationError = "Please select files for required documents: $names."
                  return@Button
                }

                if (selectedDocUris[KycDocType.IDENTITY] != null && resolvedAadhaar.length < 3) {
                  validationError = "Enter your 12-digit Aadhaar number before uploading Aadhaar Card."
                  return@Button
                }

                val drafts = buildList {
                  selectedDocUris[KycDocType.IDENTITY]?.let { uri ->
                    add(KycUploadDraft(KycDocType.IDENTITY, resolvedAadhaar.ifBlank { "AADHAAR_DOC" }, null, uri))
                  }
                  selectedDocUris[KycDocType.DRIVING_LICENCE]?.let { uri ->
                    add(
                      KycUploadDraft(
                        KycDocType.DRIVING_LICENCE,
                        resolvedDl.ifBlank { "DRIVING_LICENCE" },
                        resolvedDlExp.takeIf { it.isNotBlank() },
                        uri
                      )
                    )
                  }
                  selectedDocUris[KycDocType.VEHICLE_RC]?.let { uri ->
                    add(KycUploadDraft(KycDocType.VEHICLE_RC, resolvedRc.ifBlank { "VEHICLE_RC" }, null, uri))
                  }
                  selectedDocUris[KycDocType.INSURANCE]?.let { uri ->
                    add(
                      KycUploadDraft(
                        KycDocType.INSURANCE,
                        insuranceNumber.trim().ifBlank { "INSURANCE_POLICY" },
                        insuranceExpiry.trim().takeIf { it.isNotBlank() },
                        uri
                      )
                    )
                  }
                  selectedDocUris[KycDocType.PUC]?.let { uri ->
                    add(
                      KycUploadDraft(
                        KycDocType.PUC,
                        pucNumber.trim().ifBlank { "PUC_CERTIFICATE" },
                        pucExpiry.trim().takeIf { it.isNotBlank() },
                        uri
                      )
                    )
                  }
                }

                if (drafts.isEmpty() && existingProfile != null) {
                  validationError = "Select at least one document to upload."
                  return@Button
                }

                val resolvedPhone = if (effectivePhone.isNotBlank()) effectivePhone else "+91$manualPhoneDigits"
                validationError = null
                onCompleteRegistration(
                  existingProfile != null,
                  fullName,
                  resolvedPhone,
                  address,
                  selectedCategory,
                  resolvedRc,
                  vehicleModel.ifBlank { existingProfile?.vehicleModel.orEmpty() },
                  resolvedDl,
                  resolvedDlExp,
                  photoUri,
                  drafts
                )
              },
              enabled = !feedback.isBusy,
              modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("submit_registration_button")
            ) {
              if (feedback.isBusy) {
                CircularProgressIndicator(
                  modifier = Modifier.size(22.dp),
                  color = PureWhite,
                  strokeWidth = 2.dp
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text("Uploading...", fontWeight = FontWeight.Bold)
              } else {
                Icon(Icons.Default.CloudUpload, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(localizedContext.getString(R.string.submit_registration_cta), fontWeight = FontWeight.Bold)
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun RegistrationStepHeader(
  currentStep: Int,
  localizedContext: Context
) {
  val steps = listOf(
    localizedContext.getString(R.string.onboarding_step_details),
    localizedContext.getString(R.string.onboarding_step_kyc_info),
    localizedContext.getString(R.string.onboarding_step_uploads)
  )
  Card(
    colors = CardDefaults.cardColors(containerColor = PureWhite),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    modifier = Modifier.fillMaxWidth()
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        steps.forEachIndexed { idx, label ->
          val active = idx == currentStep
          val done = idx < currentStep
          Surface(
            shape = RoundedCornerShape(50),
            color = when {
              active -> SeaBluePrimary
              done -> SeaBlueContainer
              else -> MaterialTheme.colorScheme.surfaceVariant
            }
          ) {
            Text(
              text = label,
              style = MaterialTheme.typography.labelSmall,
              fontWeight = if (active || done) FontWeight.Bold else FontWeight.Medium,
              color = when {
                active -> PureWhite
                done -> SeaBlueDeep
                else -> MaterialTheme.colorScheme.onSurfaceVariant
              },
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            )
          }
        }
      }
      LinearProgressIndicator(
        progress = { (currentStep + 1) / 3f },
        color = SeaBluePrimary,
        trackColor = SeaBlueContainer,
        modifier = Modifier
          .fillMaxWidth()
          .height(6.dp)
          .clip(RoundedCornerShape(50))
      )
    }
  }
}

@Composable
private fun DocumentUploadSlotCard(
  docType: KycDocType,
  title: String,
  isRequired: Boolean,
  selectedFileName: String?,
  existingDoc: DriverDocument?,
  onPickImage: () -> Unit,
  onPickFile: () -> Unit
) {
  val existingStatus = existingDoc?.let { KycVerificationStatus.safeFrom(it.verificationStatus) }
  val isSelected = selectedFileName != null

  Card(
    colors = CardDefaults.cardColors(containerColor = PureWhite),
    border = BorderStroke(
      width = if (isSelected) 2.dp else 1.dp,
      color = if (isSelected) SeaBluePrimary else MaterialTheme.colorScheme.outline
    ),
    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("upload_slot_${docType.name}")
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = SeaBlueDeep
          )
          Text(
            text = if (isRequired) "Required for verification" else "Optional",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }

        when {
          isSelected -> StatusPill(
            text = "Ready",
            containerColor = SignalEmeraldContainer,
            contentColor = SignalEmerald,
            icon = Icons.Default.CheckCircle
          )
          existingStatus == KycVerificationStatus.APPROVED -> StatusPill(
            text = "Verified",
            containerColor = SignalEmeraldContainer,
            contentColor = SignalEmerald,
            icon = Icons.Default.CheckCircle
          )
          existingStatus == KycVerificationStatus.PENDING_REVIEW -> StatusPill(
            text = "Uploaded",
            containerColor = SeaBlueContainer,
            contentColor = SeaBlueDeep
          )
          existingStatus == KycVerificationStatus.REJECTED -> StatusPill(
            text = "Re-upload Needed",
            containerColor = SignalCrimsonContainer,
            contentColor = SignalCrimson
          )
          else -> StatusPill(
            text = if (isRequired) "Required" else "Optional",
            containerColor = SeaBlueContainer,
            contentColor = SeaBlueDeep
          )
        }
      }

      if (existingStatus == KycVerificationStatus.REJECTED && !existingDoc?.rejectionReason.isNullOrBlank()) {
        Text(
          text = "Admin Note: ${existingDoc?.rejectionReason}",
          style = MaterialTheme.typography.bodySmall,
          color = SignalCrimson
        )
      }

      if (selectedFileName != null) {
        Surface(
          color = SeaBlueContainer,
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier.fillMaxWidth()
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Icon(Icons.Default.Description, contentDescription = null, tint = SeaBluePrimary, modifier = Modifier.size(18.dp))
            Text(
              text = selectedFileName,
              style = MaterialTheme.typography.bodySmall,
              fontWeight = FontWeight.SemiBold,
              color = SeaBlueDeep,
              maxLines = 1
            )
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        OutlinedButton(
          onClick = onPickImage,
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag("pick_photo_${docType.name}")
        ) {
          Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(if (isSelected) "Change Photo" else "Photo")
        }
        OutlinedButton(
          onClick = onPickFile,
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag("pick_pdf_${docType.name}")
        ) {
          Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("PDF / File")
        }
      }
    }
  }
}

@Composable
private fun ErrorBannerIfPresent(message: String?) {
  if (!message.isNullOrBlank()) {
    Surface(
      color = MaterialTheme.colorScheme.errorContainer,
      shape = MaterialTheme.shapes.small,
      modifier = Modifier.fillMaxWidth()
    ) {
      Text(
        text = message,
        color = MaterialTheme.colorScheme.onErrorContainer,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(12.dp)
      )
    }
  }
}

private fun resolveDisplayName(context: Context, uri: Uri): String {
  try {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
      if (cursor.moveToFirst()) {
        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (idx >= 0 && !cursor.isNull(idx)) {
          val name = cursor.getString(idx)
          if (!name.isNullOrBlank()) return name
        }
      }
    }
  } catch (_: Exception) {
  }
  return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "Selected document" } ?: "Selected document"
}
