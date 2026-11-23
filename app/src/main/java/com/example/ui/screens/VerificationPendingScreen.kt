package com.example.ui.screens

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.ApprovalStatus
import com.example.domain.model.DriverDocument
import com.example.domain.model.DriverProfile
import com.example.domain.model.KycDocType
import com.example.domain.model.KycVerificationStatus
import com.example.ui.components.LanguageToggleChip
import com.example.ui.components.StatusPill
import com.example.ui.components.vehicleCategoryLabel
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SeaBlueBright
import com.example.ui.theme.SeaBlueContainer
import com.example.ui.theme.SeaBlueDeep
import com.example.ui.theme.SeaBluePrimary
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SignalCrimsonContainer
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SignalEmeraldContainer

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VerificationPendingScreen(
  profile: DriverProfile,
  documents: List<DriverDocument>,
  localizedContext: Context,
  currentLanguage: String,
  onLanguageChanged: (String) -> Unit,
  onUploadOrUpdateDocuments: () -> Unit,
  onOpenDashboardPreview: () -> Unit,
  onLogout: () -> Unit
) {
  val approval = profile.approvalEnum()
  val isRejected = approval == ApprovalStatus.REJECTED
  val docMap = documents.associateBy { KycDocType.safeFrom(it.docType) }

  Scaffold(
    contentWindowInsets = WindowInsets.safeDrawing,
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = SeaBluePrimary,
          titleContentColor = PureWhite,
          actionIconContentColor = PureWhite
        ),
        title = { Text("B RIDES Driver", fontWeight = FontWeight.Bold) },
        actions = {
          LanguageToggleChip(currentLang = currentLanguage, onSelectLanguage = onLanguageChanged)
          IconButton(
            onClick = onLogout,
            modifier = Modifier.testTag("verification_logout_button")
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
        .padding(innerPadding),
      contentAlignment = Alignment.TopCenter
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 600.dp)
          .verticalScroll(rememberScrollState())
          .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
      ) {
        // Sea Blue & White Hero Verification Status Card
        Card(
          shape = RoundedCornerShape(24.dp),
          elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
          colors = CardDefaults.cardColors(containerColor = PureWhite),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("under_verification_card")
        ) {
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .background(
                  Brush.verticalGradient(
                    colors = if (isRejected) {
                      listOf(SignalCrimson, SignalCrimson.copy(alpha = 0.85f))
                    } else {
                      listOf(SeaBlueDeep, SeaBluePrimary, SeaBlueBright)
                    }
                  )
                )
                .padding(vertical = 28.dp, horizontal = 20.dp),
              contentAlignment = Alignment.Center
            ) {
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
              ) {
                Box(
                  modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(PureWhite.copy(alpha = 0.2f)),
                  contentAlignment = Alignment.Center
                ) {
                  Icon(
                    imageVector = if (isRejected) Icons.Default.ErrorOutline else Icons.Default.VerifiedUser,
                    contentDescription = null,
                    tint = PureWhite,
                    modifier = Modifier.size(40.dp)
                  )
                }

                Text(
                  text = if (isRejected) "Verification Action Needed"
                  else localizedContext.getString(R.string.under_verification_title),
                  style = MaterialTheme.typography.headlineSmall,
                  fontWeight = FontWeight.ExtraBold,
                  color = PureWhite,
                  textAlign = TextAlign.Center
                )

                Surface(
                  shape = RoundedCornerShape(50),
                  color = PureWhite
                ) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                  ) {
                    Icon(
                      imageVector = Icons.Default.Schedule,
                      contentDescription = null,
                      tint = if (isRejected) SignalCrimson else SeaBluePrimary,
                      modifier = Modifier.size(16.dp)
                    )
                    Text(
                      text = if (isRejected) "Please re-upload rejected documents"
                      else localizedContext.getString(R.string.under_verification_eta_badge),
                      style = MaterialTheme.typography.labelMedium,
                      fontWeight = FontWeight.Bold,
                      color = if (isRejected) SignalCrimson else SeaBlueDeep
                    )
                  }
                }
              }
            }

            Column(
              modifier = Modifier.padding(20.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
              horizontalAlignment = Alignment.CenterHorizontally
            ) {
              Text(
                text = if (isRejected) {
                  profile.approvalNote?.takeIf { it.isNotBlank() }
                    ?: localizedContext.getString(R.string.not_eligible_rejected)
                } else {
                  localizedContext.getString(R.string.under_verification_body)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
              )
              Text(
                text = "${profile.fullName} • ${vehicleCategoryLabel(profile.vehicleEnum(), localizedContext)} (${profile.vehicleRegistrationNumber})",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = SeaBluePrimary,
                textAlign = TextAlign.Center
              )
            }
          }
        }

        // Submitted Documents Checklist
        Card(
          colors = CardDefaults.cardColors(containerColor = PureWhite),
          elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
          modifier = Modifier.fillMaxWidth()
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            Text(
              text = "Submitted Documents",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              color = SeaBlueDeep
            )

            val items = listOf(
              KycDocType.IDENTITY to localizedContext.getString(R.string.doc_identity),
              KycDocType.DRIVING_LICENCE to localizedContext.getString(R.string.doc_driving_licence),
              KycDocType.VEHICLE_RC to localizedContext.getString(R.string.doc_vehicle_rc),
              KycDocType.INSURANCE to localizedContext.getString(R.string.doc_insurance),
              KycDocType.PUC to localizedContext.getString(R.string.doc_puc)
            )

            items.forEachIndexed { index, (docType, label) ->
              val doc = docMap[docType]
              if (doc != null || docType.requiredForAll && docType != KycDocType.INSURANCE) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = label,
                      style = MaterialTheme.typography.bodyMedium,
                      fontWeight = FontWeight.SemiBold
                    )
                    if (!doc?.rejectionReason.isNullOrBlank()) {
                      Text(
                        text = doc?.rejectionReason.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = SignalCrimson
                      )
                    }
                  }

                  val st = doc?.let { KycVerificationStatus.safeFrom(it.verificationStatus) }
                  when (st) {
                    KycVerificationStatus.APPROVED -> StatusPill(
                      text = localizedContext.getString(R.string.doc_status_approved),
                      containerColor = SignalEmeraldContainer,
                      contentColor = SignalEmerald,
                      icon = Icons.Default.CheckCircle
                    )
                    KycVerificationStatus.PENDING_REVIEW -> StatusPill(
                      text = localizedContext.getString(R.string.doc_status_pending),
                      containerColor = SeaBlueContainer,
                      contentColor = SeaBlueDeep,
                      icon = Icons.Default.HourglassTop
                    )
                    KycVerificationStatus.REJECTED -> StatusPill(
                      text = localizedContext.getString(R.string.doc_status_rejected),
                      containerColor = SignalCrimsonContainer,
                      contentColor = SignalCrimson,
                      icon = Icons.Default.ErrorOutline
                    )
                    null -> StatusPill(
                      text = localizedContext.getString(R.string.doc_status_missing),
                      containerColor = MaterialTheme.colorScheme.surfaceVariant,
                      contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                  }
                }
                if (index < items.lastIndex) {
                  HorizontalDivider(color = SeaBlueContainer)
                }
              }
            }
          }
        }

        val hasMissingOrRejected = isRejected ||
          listOf(KycDocType.IDENTITY, KycDocType.DRIVING_LICENCE, KycDocType.VEHICLE_RC).any { type ->
            val d = docMap[type]
            d == null || KycVerificationStatus.safeFrom(d.verificationStatus) == KycVerificationStatus.REJECTED
          }

        if (hasMissingOrRejected) {
          Button(
            onClick = onUploadOrUpdateDocuments,
            modifier = Modifier
              .fillMaxWidth()
              .height(52.dp)
              .testTag("reupload_documents_button")
          ) {
            Icon(Icons.Default.CloudUpload, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Upload / Re-upload Documents", fontWeight = FontWeight.Bold)
          }
        }

        OutlinedButton(
          onClick = onOpenDashboardPreview,
          modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .testTag("open_dashboard_while_verifying_button")
        ) {
          Text("View Subscription Plans & Dashboard", fontWeight = FontWeight.SemiBold)
        }
      }
    }
  }
}
