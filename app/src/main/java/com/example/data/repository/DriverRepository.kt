package com.example.data.repository

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import com.example.core.FirebaseServices
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.domain.model.ApprovalStatus
import com.example.domain.model.DriverDocument
import com.example.domain.model.DriverNotification
import com.example.domain.model.DriverProfile
import com.example.domain.model.KycDocType
import com.example.domain.model.KycVerificationStatus
import com.example.domain.model.SubscriptionStatus
import com.example.domain.model.SupportCategory
import com.example.domain.model.VehicleCategory
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.storage.StorageMetadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Locale
import java.util.UUID

class DriverRepository(private val appContext: Context) {

  private companion object {
    const val MAX_UPLOAD_BYTES = 10L * 1024L * 1024L // 10 MB — matches storage.rules
    val EXPIRY_DATE_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")
  }

  private data class ValidatedProfileFields(
    val fullName: String,
    val address: String,
    val vehicleReg: String,
    val vehicleModel: String,
    val drivingLicenceNumber: String,
    val drivingLicenceExpiry: String
  )

  private data class UploadFileSpec(
    val mimeType: String,
    val extension: String
  )

  private fun db(): FirebaseFirestore = FirebaseServices.firestore(appContext)

  private fun requireUserId(): String {
    if (FirebaseApp.getApps(appContext).isEmpty()) {
      throw IllegalStateException("Firebase is not configured.")
    }
    return FirebaseServices.auth().currentUser?.uid
      ?: throw IllegalStateException("Driver must be signed in before accessing Firestore.")
  }

  private fun validateProfileFields(
    fullName: String,
    address: String,
    vehicleRegistrationNumber: String,
    vehicleModel: String,
    drivingLicenceNumber: String,
    drivingLicenceExpiry: String
  ): ValidatedProfileFields {
    val cleanName = fullName.trim()
    val cleanAddress = address.trim()
    val cleanReg = vehicleRegistrationNumber.trim().uppercase(Locale.ROOT)
    val cleanModel = vehicleModel.trim()
    val cleanDl = drivingLicenceNumber.trim().uppercase(Locale.ROOT)
    val cleanExpiry = drivingLicenceExpiry.trim()

    require(cleanName.length in 2..80) { "Full name must be 2–80 characters." }
    require(cleanAddress.length in 5..240) { "Address must be 5–240 characters." }
    require(cleanReg.length in 4..24) { "Valid vehicle registration number required (4–24 characters)." }
    require(cleanModel.length in 2..80) { "Vehicle make & model required (2–80 characters)." }
    require(cleanDl.length in 5..40) { "Driving licence number required (5–40 characters)." }
    require(cleanExpiry.length == 10 && EXPIRY_DATE_REGEX.matches(cleanExpiry)) {
      "Licence expiry must follow YYYY-MM-DD."
    }

    return ValidatedProfileFields(
      fullName = cleanName,
      address = cleanAddress,
      vehicleReg = cleanReg,
      vehicleModel = cleanModel,
      drivingLicenceNumber = cleanDl,
      drivingLicenceExpiry = cleanExpiry
    )
  }

  private fun inspectUploadFile(fileUri: Uri, allowPdf: Boolean): UploadFileSpec {
    val resolver = appContext.contentResolver
    var displayName: String? = null
    var fileSizeBytes: Long? = null

    try {
      resolver.query(
        fileUri,
        arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
        null,
        null,
        null
      )?.use { cursor ->
        if (cursor.moveToFirst()) {
          val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
          if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
            displayName = cursor.getString(nameIdx)
          }
          val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
          if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
            fileSizeBytes = cursor.getLong(sizeIdx)
          }
        }
      }
    } catch (_: Exception) {
      // Fall back to AssetFileDescriptor / content type inspection below
    }

    if (fileSizeBytes == null) {
      try {
        resolver.openAssetFileDescriptor(fileUri, "r")?.use { afd ->
          if (afd.length >= 0) fileSizeBytes = afd.length
        }
      } catch (_: Exception) {
        // Unable to pre-read length; Storage rules still enforce the 10 MB ceiling
      }
    }

    val knownSize = fileSizeBytes
    if (knownSize != null) {
      require(knownSize > 0L) { "Selected file is empty." }
      require(knownSize <= MAX_UPLOAD_BYTES) {
        "File is too large. Maximum allowed size is 10 MB."
      }
    }

    val rawMime = resolver.getType(fileUri)?.trim()?.lowercase(Locale.ROOT)
    val nameLower = (displayName ?: fileUri.lastPathSegment).orEmpty().lowercase(Locale.ROOT)

    val resolvedMime = when {
      rawMime != null && rawMime.startsWith("image/") -> rawMime
      rawMime == "application/pdf" && allowPdf -> "application/pdf"
      allowPdf && nameLower.endsWith(".pdf") -> "application/pdf"
      nameLower.endsWith(".png") -> "image/png"
      nameLower.endsWith(".webp") -> "image/webp"
      nameLower.endsWith(".jpg") || nameLower.endsWith(".jpeg") -> "image/jpeg"
      rawMime == null || rawMime == "application/octet-stream" -> {
        if (allowPdf) {
          throw IllegalArgumentException("Unsupported file type. Please select a JPG, PNG, WebP, or PDF file.")
        } else {
          "image/jpeg"
        }
      }
      else -> {
        val allowed = if (allowPdf) "JPG, PNG, WebP, or PDF" else "JPG, PNG, or WebP image"
        throw IllegalArgumentException("Unsupported file type ($rawMime). Please select a $allowed.")
      }
    }

    val ext = when {
      resolvedMime == "application/pdf" -> "pdf"
      resolvedMime.contains("png") -> "png"
      resolvedMime.contains("webp") -> "webp"
      else -> "jpg"
    }

    return UploadFileSpec(mimeType = resolvedMime, extension = ext)
  }

  fun observeDriverProfile(driverId: String): Flow<DriverProfile?> = flow {
    require(driverId.isNotBlank()) { "driverId cannot be blank" }
    val docRef = db().collection("drivers").document(driverId)
    emitAll(
      docRef.snapshots()
        .map { snapshot ->
          if (!snapshot.exists()) null
          else snapshot.toObject(DriverProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }
        .catch { error ->
          val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          if (FirebaseServices.auth().currentUser?.uid == driverId) {
            handleFirestoreError(firestoreError ?: error, OperationType.GET, docRef.path)
          }
          throw error
        }
    )
  }

  suspend fun createDriverProfile(
    fullName: String,
    phoneNumber: String,
    address: String,
    vehicleCategory: VehicleCategory,
    vehicleRegistrationNumber: String,
    vehicleModel: String,
    drivingLicenceNumber: String,
    drivingLicenceExpiry: String,
    preferredLanguage: String,
    profilePhotoUri: Uri? = null
  ): Result<Unit> {
    var path = "drivers/unknown"
    return try {
      val uid = requireUserId()
      val docRef = db().collection("drivers").document(uid)
      path = docRef.path

      val cleanPhone = phoneNumber.trim()
      require(cleanPhone.length in 8..20) {
        "Valid mobile number required (8–20 characters, e.g. +919876543210)."
      }

      val validated = validateProfileFields(
        fullName = fullName,
        address = address,
        vehicleRegistrationNumber = vehicleRegistrationNumber,
        vehicleModel = vehicleModel,
        drivingLicenceNumber = drivingLicenceNumber,
        drivingLicenceExpiry = drivingLicenceExpiry
      )

      var photoPath: String? = null
      if (profilePhotoUri != null) {
        val fileSpec = inspectUploadFile(profilePhotoUri, allowPdf = false)
        val uploadResult = uploadPrivateImage(
          driverId = uid,
          folder = "profile",
          fileName = "avatar_${System.currentTimeMillis()}.${fileSpec.extension}",
          fileUri = profilePhotoUri,
          mimeType = fileSpec.mimeType
        )
        photoPath = uploadResult.getOrThrow()
      }

      val fcmToken = try {
        FirebaseMessaging.getInstance().token.await()
      } catch (_: Exception) {
        null
      }

      val payload = mutableMapOf<String, Any?>(
        "driverId" to uid,
        "phoneNumber" to cleanPhone,
        "fullName" to validated.fullName,
        "address" to validated.address,
        "profilePhotoPath" to photoPath,
        "vehicleCategory" to vehicleCategory.name,
        "vehicleRegistrationNumber" to validated.vehicleReg,
        "vehicleModel" to validated.vehicleModel,
        "drivingLicenceNumber" to validated.drivingLicenceNumber,
        "drivingLicenceExpiry" to validated.drivingLicenceExpiry,
        "approvalStatus" to ApprovalStatus.PENDING.name,
        "online" to false,
        "subscriptionStatus" to SubscriptionStatus.NONE.name,
        "fcmToken" to fcmToken,
        "preferredLanguage" to if (preferredLanguage == "te") "te" else "en",
        "notifyRideRequests" to true,
        "notifySubscriptionReminders" to true,
        "notifyPromotions" to false,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
      ).filterValues { it != null } as Map<String, Any>

      docRef.set(payload).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  suspend fun updateDriverProfile(
    fullName: String,
    address: String,
    vehicleCategory: VehicleCategory,
    vehicleRegistrationNumber: String,
    vehicleModel: String,
    drivingLicenceNumber: String,
    drivingLicenceExpiry: String,
    profilePhotoUri: Uri? = null
  ): Result<Unit> {
    var path = "drivers/unknown"
    return try {
      val uid = requireUserId()
      val docRef = db().collection("drivers").document(uid)
      path = docRef.path

      val validated = validateProfileFields(
        fullName = fullName,
        address = address,
        vehicleRegistrationNumber = vehicleRegistrationNumber,
        vehicleModel = vehicleModel,
        drivingLicenceNumber = drivingLicenceNumber,
        drivingLicenceExpiry = drivingLicenceExpiry
      )

      val updates = mutableMapOf<String, Any>(
        "fullName" to validated.fullName,
        "address" to validated.address,
        "vehicleCategory" to vehicleCategory.name,
        "vehicleRegistrationNumber" to validated.vehicleReg,
        "vehicleModel" to validated.vehicleModel,
        "drivingLicenceNumber" to validated.drivingLicenceNumber,
        "drivingLicenceExpiry" to validated.drivingLicenceExpiry,
        "updatedAt" to FieldValue.serverTimestamp()
      )

      if (profilePhotoUri != null) {
        val fileSpec = inspectUploadFile(profilePhotoUri, allowPdf = false)
        val storagePath = uploadPrivateImage(
          driverId = uid,
          folder = "profile",
          fileName = "avatar_${System.currentTimeMillis()}.${fileSpec.extension}",
          fileUri = profilePhotoUri,
          mimeType = fileSpec.mimeType
        ).getOrThrow()
        updates["profilePhotoPath"] = storagePath
      }

      docRef.update(updates).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun setOnlineStatus(online: Boolean): Result<Unit> {
    var path = "drivers/unknown"
    return try {
      val uid = requireUserId()
      val docRef = db().collection("drivers").document(uid)
      path = docRef.path
      docRef.update(
        mapOf(
          "online" to online,
          "updatedAt" to FieldValue.serverTimestamp()
        )
      ).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun updateDriverLocation(lat: Double, lng: Double, heading: Double): Result<Unit> {
    var path = "drivers/unknown"
    return try {
      val uid = requireUserId()
      require(lat.isFinite() && lat in -90.0..90.0) { "Latitude out of valid range (-90..90)." }
      require(lng.isFinite() && lng in -180.0..180.0) { "Longitude out of valid range (-180..180)." }
      val safeHeading = if (heading.isFinite()) heading else 0.0

      val docRef = db().collection("drivers").document(uid)
      path = docRef.path
      docRef.update(
        mapOf(
          "currentLat" to lat,
          "currentLng" to lng,
          "currentHeading" to safeHeading,
          "locationUpdatedAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp()
        )
      ).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun updateLanguagePreference(languageCode: String): Result<Unit> {
    var path = "drivers/unknown"
    return try {
      val uid = requireUserId()
      val docRef = db().collection("drivers").document(uid)
      path = docRef.path
      docRef.update(
        mapOf(
          "preferredLanguage" to if (languageCode == "te") "te" else "en",
          "updatedAt" to FieldValue.serverTimestamp()
        )
      ).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun updateNotificationPreferences(
    rideRequests: Boolean,
    subscriptionReminders: Boolean,
    promotions: Boolean
  ): Result<Unit> {
    var path = "drivers/unknown"
    return try {
      val uid = requireUserId()
      val docRef = db().collection("drivers").document(uid)
      path = docRef.path
      docRef.update(
        mapOf(
          "notifyRideRequests" to rideRequests,
          "notifySubscriptionReminders" to subscriptionReminders,
          "notifyPromotions" to promotions,
          "updatedAt" to FieldValue.serverTimestamp()
        )
      ).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun syncFcmToken(token: String): Result<Unit> {
    var path = "drivers/unknown"
    return try {
      val cleanToken = token.trim()
      if (cleanToken.isBlank() || cleanToken.length > 512) return Result.success(Unit)
      val uid = FirebaseServices.auth().currentUser?.uid ?: return Result.success(Unit)
      val docRef = db().collection("drivers").document(uid)
      path = docRef.path
      docRef.update(mapOf("fcmToken" to cleanToken, "updatedAt" to FieldValue.serverTimestamp())).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w("DriverRepository", "Deferred FCM sync for $path: ${e.message}")
      Result.failure(e)
    }
  }

  fun observeKycDocuments(driverId: String): Flow<List<DriverDocument>> = flow {
    require(driverId.isNotBlank()) { "driverId cannot be blank" }
    val colRef = db().collection("drivers").document(driverId).collection("documents")
    emitAll(
      colRef.snapshots()
        .map { snap -> snap.toObjects(DriverDocument::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
        .catch { error ->
          val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          if (FirebaseServices.auth().currentUser?.uid == driverId) {
            handleFirestoreError(firestoreError ?: error, OperationType.LIST, colRef.path)
          }
          throw error
        }
    )
  }

  suspend fun uploadKycDocument(
    docType: KycDocType,
    documentNumber: String,
    expiryDate: String?,
    fileUri: Uri
  ): Result<Unit> {
    var path = "drivers/unknown/documents/${docType.name}"
    return try {
      val uid = requireUserId()
      val cleanNum = documentNumber.trim()
      require(cleanNum.length in 3..60) { "Document number must be 3–60 characters." }

      val cleanExpiry = expiryDate?.trim()?.takeIf { it.isNotBlank() }
      if (cleanExpiry != null) {
        require(cleanExpiry.length <= 20) { "Expiry date must be 20 characters or fewer." }
      }

      val fileSpec = inspectUploadFile(fileUri, allowPdf = true)
      val fileName = "${docType.name.lowercase(Locale.ROOT)}_${System.currentTimeMillis()}.${fileSpec.extension}"
      val storagePath = uploadPrivateImage(uid, "kyc", fileName, fileUri, fileSpec.mimeType).getOrThrow()

      val docRef = db().collection("drivers").document(uid)
        .collection("documents").document(docType.name)
      path = docRef.path

      val payload = mutableMapOf<String, Any?>(
        "driverId" to uid,
        "docType" to docType.name,
        "documentNumber" to cleanNum,
        "expiryDate" to cleanExpiry,
        "storagePath" to storagePath,
        "fileName" to fileName,
        "mimeType" to fileSpec.mimeType,
        "verificationStatus" to KycVerificationStatus.PENDING_REVIEW.name,
        "uploadedAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
      ).filterValues { it != null } as Map<String, Any>

      docRef.set(payload).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  suspend fun resolvePrivateDocumentDownloadUrl(storagePath: String): Result<Uri> {
    return try {
      val uid = requireUserId()
      val cleanPath = storagePath.trim()
      require(cleanPath.isNotBlank()) { "Document storage path is missing." }
      require(cleanPath.startsWith("drivers/$uid/") && !cleanPath.contains("..")) {
        "Unauthorized document path."
      }
      val ref = FirebaseServices.storage().reference.child(cleanPath)
      val uri = ref.downloadUrl.await()
      Result.success(uri)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.STORAGE, storagePath)
      Result.failure(e)
    }
  }

  private suspend fun uploadPrivateImage(
    driverId: String,
    folder: String,
    fileName: String,
    fileUri: Uri,
    mimeType: String = "image/jpeg"
  ): Result<String> {
    val storagePath = "drivers/$driverId/$folder/$fileName"
    return try {
      val ref = FirebaseServices.storage().reference.child(storagePath)
      val metadata = StorageMetadata.Builder()
        .setContentType(mimeType)
        .build()
      ref.putFile(fileUri, metadata).await()
      Result.success(storagePath)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.STORAGE, storagePath)
      Result.failure(e)
    }
  }

  fun observeNotifications(driverId: String): Flow<List<DriverNotification>> = flow {
    require(driverId.isNotBlank()) { "driverId cannot be blank" }
    val colRef = db().collection("drivers").document(driverId).collection("notifications")
      .orderBy("createdAt", Query.Direction.DESCENDING)
      .limit(30)
    emitAll(
      colRef.snapshots()
        .map { snap -> snap.toObjects(DriverNotification::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
        .catch { error ->
          val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          if (FirebaseServices.auth().currentUser?.uid == driverId) {
            handleFirestoreError(firestoreError ?: error, OperationType.LIST, "drivers/$driverId/notifications")
          }
          throw error
        }
    )
  }

  suspend fun markNotificationRead(driverId: String, notificationId: String): Result<Unit> {
    val path = "drivers/$driverId/notifications/$notificationId"
    return try {
      val uid = requireUserId()
      require(driverId.isNotBlank() && notificationId.isNotBlank()) {
        "Valid driverId and notificationId are required."
      }
      check(uid == driverId)
      db().document(path).update(
        mapOf("read" to true, "updatedAt" to FieldValue.serverTimestamp())
      ).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun submitSupportTicket(
    category: SupportCategory,
    subject: String,
    description: String,
    rideId: String? = null
  ): Result<Unit> {
    val ticketId = "ticket_${UUID.randomUUID().toString().replace("-", "").take(16)}"
    val path = "supportTickets/$ticketId"
    return try {
      val uid = requireUserId()
      val cleanSubject = subject.trim()
      val cleanDesc = description.trim()
      require(cleanSubject.length in 3..120) { "Subject must be 3–120 characters." }
      require(cleanDesc.length in 10..1500) { "Description must be 10–1500 characters." }

      val cleanRideId = rideId?.trim()?.takeIf { it.isNotBlank() }
      if (cleanRideId != null) {
        require(cleanRideId.length <= 128) { "Ride ID must be 128 characters or fewer." }
      }

      val payload = mutableMapOf<String, Any?>(
        "driverId" to uid,
        "category" to category.name,
        "rideId" to cleanRideId,
        "subject" to cleanSubject,
        "description" to cleanDesc,
        "status" to "OPEN",
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
      ).filterValues { it != null } as Map<String, Any>

      db().document(path).set(payload).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
  }
}
