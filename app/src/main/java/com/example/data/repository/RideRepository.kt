package com.example.data.repository

import android.content.Context
import com.example.core.FirebaseServices
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.domain.model.Ride
import com.example.domain.model.RideMessage
import com.example.domain.model.RideOffer
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class RideRepository(private val appContext: Context) {

  private fun db(): FirebaseFirestore = FirebaseServices.firestore(appContext)

  private fun requireUserId(): String {
    if (FirebaseApp.getApps(appContext).isEmpty()) {
      throw IllegalStateException("Firebase is not configured.")
    }
    return FirebaseServices.auth().currentUser?.uid
      ?: throw IllegalStateException("Driver must be signed in.")
  }

  /**
   * Uses a single-field status filter and sorts descending by createdAt in memory so
   * incoming offers work immediately without failing on a missing composite index.
   */
  fun observePendingRideOffers(driverId: String): Flow<List<RideOffer>> = flow {
    require(driverId.isNotBlank()) { "driverId cannot be blank" }
    val query = db().collection("drivers").document(driverId)
      .collection("rideOffers")
      .whereEqualTo("status", "PENDING")
      .limit(25)

    emitAll(
      query.snapshots()
        .map { snap ->
          snap.toObjects(RideOffer::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedByDescending { it.createdAt?.seconds ?: 0L }
            .take(20)
        }
        .catch { error ->
          val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          if (FirebaseServices.auth().currentUser?.uid == driverId) {
            handleFirestoreError(firestoreError ?: error, OperationType.LIST, "drivers/$driverId/rideOffers")
          }
          throw error
        }
    )
  }

  fun observeRide(rideId: String): Flow<Ride?> = flow {
    require(rideId.isNotBlank()) { "rideId cannot be blank" }
    val docRef = db().collection("rides").document(rideId)
    emitAll(
      docRef.snapshots()
        .map { snap ->
          if (!snap.exists()) null
          else snap.toObject(Ride::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }
        .catch { error ->
          val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          if (FirebaseServices.auth().currentUser != null) {
            handleFirestoreError(firestoreError ?: error, OperationType.GET, docRef.path)
          }
          throw error
        }
    )
  }

  /**
   * Streams real-time chat messages between the assigned driver and customer for an active ride.
   */
  fun observeRideMessages(rideId: String): Flow<List<RideMessage>> = flow {
    require(rideId.isNotBlank()) { "rideId cannot be blank" }
    val colRef = db().collection("rides").document(rideId).collection("messages")
    emitAll(
      colRef.limit(100).snapshots()
        .map { snap ->
          snap.toObjects(RideMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedBy { it.createdAt?.seconds ?: Long.MAX_VALUE }
        }
        .catch { error ->
          val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          if (FirebaseServices.auth().currentUser != null) {
            handleFirestoreError(firestoreError ?: error, OperationType.LIST, colRef.path)
          }
          throw error
        }
    )
  }

  suspend fun sendRideMessage(
    rideId: String,
    senderName: String,
    text: String
  ): Result<Unit> = runCatching {
    val uid = requireUserId()
    val cleanRideId = rideId.trim()
    val cleanText = text.trim()
    val cleanName = senderName.trim().ifBlank { "Driver" }.take(80)
    require(cleanRideId.isNotBlank()) { "Valid rideId is required." }
    require(cleanText.isNotBlank() && cleanText.length <= 400) { "Message must be between 1 and 400 characters." }

    val colRef = db().collection("rides").document(cleanRideId).collection("messages")
    val payload = mapOf(
      "rideId" to cleanRideId,
      "senderId" to uid,
      "senderRole" to "DRIVER",
      "senderName" to cleanName,
      "text" to cleanText,
      "createdAt" to FieldValue.serverTimestamp()
    )
    try {
      colRef.document().set(payload).await()
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, colRef.path)
      throw e
    }
  }

  /**
   * Uses a single-field driverId filter and sorts descending by createdAt in memory so
   * ride history loads reliably without requiring a manual composite index.
   */
  fun observeDriverRideHistory(driverId: String): Flow<List<Ride>> = flow {
    require(driverId.isNotBlank()) { "driverId cannot be blank" }
    val query = db().collection("rides")
      .whereEqualTo("driverId", driverId)
      .limit(100)

    emitAll(
      query.snapshots()
        .map { snap ->
          snap.toObjects(Ride::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedByDescending { it.createdAt?.seconds ?: 0L }
            .take(50)
        }
        .catch { error ->
          val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          if (FirebaseServices.auth().currentUser?.uid == driverId) {
            handleFirestoreError(firestoreError ?: error, OperationType.LIST, "rides")
          }
          throw error
        }
    )
  }

  suspend fun acceptRideOffer(
    rideId: String,
    idempotencyKey: String = "accept_${rideId.trim()}"
  ): Result<Unit> = callRideFunction(
    functionName = "acceptRideOffer"
  ) {
    val cleanRideId = rideId.trim()
    val cleanKey = idempotencyKey.trim()
    require(cleanRideId.isNotBlank()) { "Valid rideId is required." }
    require(cleanKey.isNotBlank()) { "Valid idempotencyKey is required." }
    mapOf(
      "rideId" to cleanRideId,
      "idempotencyKey" to cleanKey
    )
  }

  suspend fun rejectRideOffer(rideId: String): Result<Unit> = callRideFunction(
    functionName = "rejectRideOffer"
  ) {
    val cleanRideId = rideId.trim()
    require(cleanRideId.isNotBlank()) { "Valid rideId is required." }
    mapOf("rideId" to cleanRideId)
  }

  /**
   * Triggers server-side rebroadcast if 15 seconds elapsed and no driver accepted yet.
   */
  suspend fun rebroadcastRideIfUnassigned(rideId: String): Result<Unit> = callRideFunction(
    functionName = "rebroadcastRideIfUnassigned"
  ) {
    val cleanRideId = rideId.trim()
    require(cleanRideId.isNotBlank()) { "Valid rideId is required." }
    mapOf("rideId" to cleanRideId)
  }

  suspend fun markArrived(rideId: String): Result<Unit> = callRideFunction(
    functionName = "markDriverArrived"
  ) {
    val cleanRideId = rideId.trim()
    require(cleanRideId.isNotBlank()) { "Valid rideId is required." }
    mapOf("rideId" to cleanRideId)
  }

  suspend fun startTrip(rideId: String, startOtp: String): Result<Unit> = callRideFunction(
    functionName = "startRideTrip"
  ) {
    val cleanRideId = rideId.trim()
    val cleanOtp = startOtp.trim()
    require(cleanRideId.isNotBlank()) { "Valid rideId is required." }
    require(cleanOtp.length in 4..8) { "Enter a valid customer start OTP." }
    mapOf(
      "rideId" to cleanRideId,
      "startOtp" to cleanOtp
    )
  }

  suspend fun completeTrip(
    rideId: String,
    actualDistanceKm: Double,
    paymentCollected: Boolean,
    idempotencyKey: String = "complete_${rideId.trim()}"
  ): Result<Unit> = callRideFunction(
    functionName = "completeRideTrip"
  ) {
    val cleanRideId = rideId.trim()
    val cleanKey = idempotencyKey.trim()
    require(cleanRideId.isNotBlank()) { "Valid rideId is required." }
    require(cleanKey.isNotBlank()) { "Valid idempotencyKey is required." }
    require(actualDistanceKm.isFinite() && actualDistanceKm >= 0.0) {
      "Actual trip distance must be a valid non-negative number."
    }
    mapOf(
      "rideId" to cleanRideId,
      "actualDistanceKm" to actualDistanceKm,
      "paymentCollected" to paymentCollected,
      "idempotencyKey" to cleanKey
    )
  }

  suspend fun cancelActiveRide(rideId: String, reason: String): Result<Unit> = callRideFunction(
    functionName = "cancelActiveRide"
  ) {
    val cleanRideId = rideId.trim()
    val cleanReason = reason.trim()
    require(cleanRideId.isNotBlank()) { "Valid rideId is required." }
    require(cleanReason.length in 3..240) { "Cancellation reason must be 3–240 characters." }
    mapOf(
      "rideId" to cleanRideId,
      "reason" to cleanReason
    )
  }

  private suspend fun callRideFunction(
    functionName: String,
    buildPayload: () -> Map<String, Any>
  ): Result<Unit> {
    return try {
      requireUserId()
      val payload = buildPayload()
      FirebaseServices.functions()
        .getHttpsCallable(functionName)
        .call(payload)
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.FUNCTION, "functions/$functionName")
      Result.failure(e)
    }
  }
}
