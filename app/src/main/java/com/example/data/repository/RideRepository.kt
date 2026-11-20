package com.example.data.repository

import android.content.Context
import com.example.core.FirebaseServices
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.domain.model.Ride
import com.example.domain.model.RideOffer
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class RideRepository(private val appContext: Context) {

  private fun db(): FirebaseFirestore = FirebaseServices.firestore(appContext)

  private fun requireUserId(): String {
    if (FirebaseApp.getApps(appContext).isEmpty()) {
      throw IllegalStateException("Firebase is not configured.")
    }
    return FirebaseServices.auth().currentUser?.uid
      ?: throw IllegalStateException("Driver must be signed in.")
  }

  fun observePendingRideOffers(driverId: String): Flow<List<RideOffer>> = flow {
    val query = db().collection("drivers").document(driverId)
      .collection("rideOffers")
      .whereEqualTo("status", "PENDING")
      .orderBy("createdAt", Query.Direction.DESCENDING)
      .limit(5)

    emitAll(
      query.snapshots()
        .map { snap -> snap.toObjects(RideOffer::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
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
          handleFirestoreError(firestoreError ?: error, OperationType.GET, docRef.path)
          throw error
        }
    )
  }

  fun observeDriverRideHistory(driverId: String): Flow<List<Ride>> = flow {
    val query = db().collection("rides")
      .whereEqualTo("driverId", driverId)
      .orderBy("createdAt", Query.Direction.DESCENDING)
      .limit(50)

    emitAll(
      query.snapshots()
        .map { snap -> snap.toObjects(Ride::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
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

  suspend fun acceptRideOffer(rideId: String): Result<Unit> = callRideFunction(
    functionName = "acceptRideOffer",
    payload = mapOf(
      "rideId" to rideId,
      "idempotencyKey" to UUID.randomUUID().toString()
    )
  )

  suspend fun rejectRideOffer(rideId: String): Result<Unit> = callRideFunction(
    functionName = "rejectRideOffer",
    payload = mapOf("rideId" to rideId)
  )

  suspend fun markArrived(rideId: String): Result<Unit> = callRideFunction(
    functionName = "markDriverArrived",
    payload = mapOf("rideId" to rideId)
  )

  suspend fun startTrip(rideId: String, startOtp: String): Result<Unit> = callRideFunction(
    functionName = "startRideTrip",
    payload = mapOf(
      "rideId" to rideId,
      "startOtp" to startOtp.trim()
    )
  )

  suspend fun completeTrip(
    rideId: String,
    actualDistanceKm: Double,
    paymentCollected: Boolean
  ): Result<Unit> = callRideFunction(
    functionName = "completeRideTrip",
    payload = mapOf(
      "rideId" to rideId,
      "actualDistanceKm" to actualDistanceKm,
      "paymentCollected" to paymentCollected,
      "idempotencyKey" to UUID.randomUUID().toString()
    )
  )

  suspend fun cancelActiveRide(rideId: String, reason: String): Result<Unit> = callRideFunction(
    functionName = "cancelActiveRide",
    payload = mapOf(
      "rideId" to rideId,
      "reason" to reason.trim()
    )
  )

  private suspend fun callRideFunction(
    functionName: String,
    payload: Map<String, Any>
  ): Result<Unit> {
    return try {
      requireUserId()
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
