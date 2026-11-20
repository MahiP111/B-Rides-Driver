package com.example.ui.screens

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.rememberAsyncImagePainter
import com.example.R
import com.example.core.AppTimeAndCurrency
import com.example.domain.model.DriverDocument
import com.example.domain.model.KycDocType
import com.example.domain.model.KycVerificationStatus
import com.example.domain.model.UiState
import com.example.ui.components.StatusPill
import com.example.ui.theme.BrandAmberContainer
import com.example.ui.theme.BrandAmberDark
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SignalCrimsonContainer
import com.example.ui.theme.SignalEmeraldContainer
import com.example.ui.viewmodel.DriverActionFeedback
import kotlinx.coroutines.launch

@Composable
fun KycDocumentsScreen(
  localizedContext: Context,
  documentsState: UiState<List<DriverDocument>>,
  feedback: DriverActionFeedback,
  onUploadDocument: (KycDocType, String, String?, Uri) -> Unit,
  onResolvePreviewUrl: suspend (String) -> Result<Uri>
) {
  val scope = rememberCoroutineScope()
  var uploadTargetType by remember { mutableStateOf<KycDocType?>(null) }
  var previewDocAndUrl by remember { mutableStateOf<Pair<DriverDocument, Uri>?>(null) }
  var previewError by remember { mutableStateOf<String?>(null) }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    Text(
      text = localizedContext.getString(R.string.kyc_title),
      style = MaterialTheme.typography.headlineMedium,
      fontWeight = FontWeight.Bold
    )
    Text(
      text = localizedContext.getString(R.string.kyc_subtitle),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    when (documentsState) {
      is UiState.Loading -> {
        CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
      }
      is UiState.Error -> {
        Text(
          text = documentsState.message,
          color = MaterialTheme.colorScheme.error,
          style = MaterialTheme.typography.bodyMedium
        )
      }
      is UiState.Success -> {
        val docsMap = documentsState.data.associateBy { KycDocType.safeFrom(it.docType) }
        KycDocType.entries.forEach { docType ->
          val doc = docsMap[docType]
          KycDocumentCard(
            docType = docType,
            document = doc,
            localizedContext = localizedContext,
            onUploadClick = { uploadTargetType = docType },
            onPreviewClick = { existingDoc ->
              scope.launch {
                onResolvePreviewUrl(existingDoc.storagePath)
                  .onSuccess { uri -> previewDocAndUrl = existingDoc to uri }
                  .onFailure { err -> previewError = err.localizedMessage ?: "Failed to load preview" }
              }
            }
          )
        }
      }
    }
  }

  uploadTargetType?.let { target ->
    KycUploadDialog(
      docType = target,
      localizedContext = localizedContext,
      isBusy = feedback.isBusy,
      onDismiss = { uploadTargetType = null },
      onSubmit = { docNumber, expiry, uri ->
        onUploadDocument(target, docNumber, expiry, uri)
        uploadTargetType = null
      }
    )
  }

  previewDocAndUrl?.let { (doc, uri) ->
    AlertDialog(
      onDismissRequest = { previewDocAndUrl = null },
      title = { Text(docTypeLabel(KycDocType.safeFrom(doc.docType), localizedContext)) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Doc #: ${doc.documentNumber}", style = MaterialTheme.typography.labelLarge)
          if (doc.mimeType.startsWith("image/")) {
            Image(
              painter = rememberAsyncImagePainter(uri),
              contentDescription = doc.fileName,
              modifier = Modifier.fillMaxWidth().height(240.dp),
              contentScale = ContentScale.Fit
            )
          } else {
            Text("PDF File: ${doc.fileName}", style = MaterialTheme.typography.bodyMedium)
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { previewDocAndUrl = null }) { Text("Close") }
      }
    )
  }

  previewError?.let { msg ->
    AlertDialog(
      onDismissRequest = { previewError = null },
      title = { Text("Preview Unavailable") },
      text = { Text(msg) },
      confirmButton = { TextButton(onClick = { previewError = null }) { Text("OK") } }
    )
  }
}

@Composable
private fun KycDocumentCard(
  docType: KycDocType,
  document: DriverDocument?,
  localizedContext: Context,
  onUploadClick: () -> Unit,
  onPreviewClick: (DriverDocument) -> Unit
) {
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    modifier = Modifier.fillMaxWidth().testTag("kyc_card_${docType.name}")
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
          Icon(Icons.Default.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = docTypeLabel(docType, localizedContext),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
          )
        }

        if (document == null) {
          StatusPill(
            text = localizedContext.getString(R.string.doc_status_missing),
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
          )
        } else {
          when (KycVerificationStatus.safeFrom(document.verificationStatus)) {
            KycVerificationStatus.APPROVED -> StatusPill(
              text = localizedContext.getString(R.string.doc_status_approved),
              containerColor = SignalEmeraldContainer,
              contentColor = Color(0xFF065F46)
            )
            KycVerificationStatus.PENDING_REVIEW -> StatusPill(
              text = localizedContext.getString(R.string.doc_status_pending),
              containerColor = BrandAmberContainer,
              contentColor = BrandAmberDark
            )
            KycVerificationStatus.REJECTED -> StatusPill(
              text = localizedContext.getString(R.string.doc_status_rejected),
              containerColor = SignalCrimsonContainer,
              contentColor = SignalCrimson
            )
          }
        }
      }

      if (document != null) {
        Text(
          text = "Number: ${document.documentNumber} • Uploaded ${AppTimeAndCurrency.formatIstDate(document.uploadedAt)}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (!document.rejectionReason.isNullOrBlank()) {
          Text(
            text = "Admin Note: ${document.rejectionReason}",
            style = MaterialTheme.typography.bodySmall,
            color = SignalCrimson
          )
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(
          onClick = onUploadClick,
          modifier = Modifier.weight(1f).testTag("upload_kyc_${docType.name}")
        ) {
          Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(localizedContext.getString(R.string.upload_document_cta))
        }
        if (document != null) {
          OutlinedButton(
            onClick = { onPreviewClick(document) },
            modifier = Modifier.testTag("preview_kyc_${docType.name}")
          ) {
            Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Preview")
          }
        }
      }
    }
  }
}

@Composable
private fun KycUploadDialog(
  docType: KycDocType,
  localizedContext: Context,
  isBusy: Boolean,
  onDismiss: () -> Unit,
  onSubmit: (String, String?, Uri) -> Unit
) {
  var docNumber by remember { mutableStateOf("") }
  var expiryDate by remember { mutableStateOf("") }
  var selectedUri by remember { mutableStateOf<Uri?>(null) }

  // Zero-permission Photo Picker + PDF OpenDocument
  val photoPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia()
  ) { uri -> if (uri != null) selectedUri = uri }

  val pdfPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri -> if (uri != null) selectedUri = uri }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(docTypeLabel(docType, localizedContext)) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = docNumber,
          onValueChange = { docNumber = it },
          label = { Text("Document Number") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("kyc_doc_number_input")
        )
        OutlinedTextField(
          value = expiryDate,
          onValueChange = { expiryDate = it },
          label = { Text("Expiry Date (optional, YYYY-MM-DD)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedButton(
            onClick = {
              photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            modifier = Modifier.weight(1f).testTag("kyc_pick_image_button")
          ) { Text("Pick Photo") }
          OutlinedButton(
            onClick = { pdfPicker.launch(arrayOf("application/pdf")) },
            modifier = Modifier.weight(1f).testTag("kyc_pick_pdf_button")
          ) { Text("Pick PDF") }
        }
        selectedUri?.let { uri ->
          Text(
            text = "Selected: ${uri.lastPathSegment ?: "document"}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val uri = selectedUri ?: return@Button
          onSubmit(docNumber, expiryDate.takeIf { it.isNotBlank() }, uri)
        },
        enabled = !isBusy && docNumber.trim().length >= 3 && selectedUri != null,
        modifier = Modifier.testTag("kyc_submit_upload_button")
      ) { Text("Submit") }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    }
  )
}

fun docTypeLabel(type: KycDocType, context: Context): String = when (type) {
  KycDocType.DRIVING_LICENCE -> context.getString(R.string.doc_driving_licence)
  KycDocType.VEHICLE_RC -> context.getString(R.string.doc_vehicle_rc)
  KycDocType.INSURANCE -> context.getString(R.string.doc_insurance)
  KycDocType.PUC -> context.getString(R.string.doc_puc)
  KycDocType.IDENTITY -> context.getString(R.string.doc_identity)
}
