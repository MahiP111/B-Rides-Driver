package com.example.data.repository

import android.content.Context
import android.net.Uri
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
import java.util.UUID

class DriverRepository(private val appContext: Context) {

  private fun db(): FirebaseFirestore = FirebaseServices.firestore(appContext)

  private fun requireUserId(): String {
    if (FirebaseApp.getApps(appContext).isEmpty()) {
      throw IllegalStateException("Firebase is not configured.")
    }
    return FirebaseServices.auth().currentUser?.uid
      ?: throw IllegalStateException("Driver must be signed in before accessing Firestore.")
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

      val cleanName = fullName.trim()
      val cleanAddress = address.trim()
      val cleanReg = vehicleRegistrationNumber.trim().uppercase()
      val cleanModel = vehicleModel.trim()
      val cleanDl = drivingLicenceNumber.trim().uppercase()
      val cleanExpiry = drivingLicenceExpiry.trim()

      require(cleanName.length in 2..80) { "Full name must be 2–80 characters." }
      require(cleanAddress.length in 5..240) { "Address must be 5–240 characters." }
      require(cleanReg.length in 4..24) { "Valid vehicle registration number required." }
      require(cleanModel.length in 2..80) { "Vehicle make & model required." }
      require(cleanDl.length in 5..40) { "Driving licence number required." }
      require(cleanExpiry.length == 10) { "Licence expiry must follow YYYY-MM-DD." }

      var photoPath: String? = null
      if (profilePhotoUri != null) {
        val uploadResult = uploadPrivateImage(uid, "profile", "avatar_${System.currentTimeMillis()}.jpg", profilePhotoUri)
        photoPath = uploadResult.getOrThrow()
      }

      val fcmToken = try {
        FirebaseMessaging.getInstance().token.await()
      } catch (_: Exception) {
        null
      }

      val payload = mutableMapOf<String, Any?>(
        "driverId" to uid,
        "phoneNumber" to phoneNumber,
        "fullName" to cleanName,
        "address" to cleanAddress,
        "profilePhotoPath" to photoPath,
        "vehicleCategory" to vehicleCategory.name,
        "vehicleRegistrationNumber" to cleanReg,
        "vehicleModel" to cleanModel,
        "drivingLicenceNumber" to cleanDl,
        "drivingLicenceExpiry" to cleanExpiry,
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

      val updates = mutableMapOf<String, Any>(
        "fullName" to fullName.trim(),
        "address" to address.trim(),
        "vehicleCategory" to vehicleCategory.name,
        "vehicleRegistrationNumber" to vehicleRegistrationNumber.trim().uppercase(),
        "vehicleModel" to vehicleModel.trim(),
        "drivingLicenceNumber" to drivingLicenceNumber.trim().uppercase(),
        "drivingLicenceExpiry" to drivingLicenceExpiry.trim(),
        "updatedAt" to FieldValue.serverTimestamp()
      )

      if (profilePhotoUri != null) {
        val storagePath = uploadPrivateImage(
          uid,
          "profile",
          "avatar_${System.currentTimeMillis()}.jpg",
          profilePhotoUri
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
      val docRef = db().collection("drivers").document(uid)
      path = docRef.path
      docRef.update(
        mapOf(
          "currentLat" to lat,
          "currentLng" to lng,
          "currentHeading" to heading,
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
      val uid = FirebaseServices.auth().currentUser?.uid ?: return Result.success(Unit)
      val docRef = db().collection("drivers").document(uid)
      path = docRef.path
      docRef.update(mapOf("fcmToken" to token, "updatedAt" to FieldValue.serverTimestamp())).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w("DriverRepository", "Deferred FCM sync for $path: ${e.message}")
      Result.failure(e)
    }
  }

  fun observeKycDocuments(driverId: String): Flow<List<DriverDocument>> = flow {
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

      val resolver = appContext.contentResolver
      val mimeType = resolver.getType(fileUri) ?: "image/jpeg"
      val ext = when {
        mimeType.contains("pdf") -> "pdf"
        mimeType.contains("png") -> "png"
        else -> "jpg"
      }
      val fileName = "${docType.name.lowercase()}_${System.currentTimeMillis()}.$ext"
      val storagePath = uploadPrivateImage(uid, "kyc", fileName, fileUri, mimeType).getOrThrow()

      val docRef = db().collection("drivers").document(uid)
        .collection("documents").document(docType.name)
      path = docRef.path

      val payload = mutableMapOf<String, Any?>(
        "driverId" to uid,
        "docType" to docType.name,
        "documentNumber" to cleanNum,
        "expiryDate" to expiryDate?.trim()?.takeIf { it.isNotBlank() },
        "storagePath" to storagePath,
        "fileName" to fileName,
        "mimeType" to mimeType,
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
      requireUserId()
      val ref = FirebaseServices.storage().reference.child(storagePath)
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

      val payload = mutableMapOf<String, Any?>(
        "driverId" to uid,
        "category" to category.name,
        "rideId" to rideId?.trim()?.takeIf { it.isNotBlank() },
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
