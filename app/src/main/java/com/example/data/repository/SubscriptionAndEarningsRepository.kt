package com.example.data.repository

import android.content.Context
import com.example.core.FirebaseServices
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.domain.model.CommissionConfig
import com.example.domain.model.DriverEarning
import com.example.domain.model.SubscriptionPayment
import com.example.domain.model.SubscriptionPlan
import com.example.domain.model.VehicleCategory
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

data class CreatedSubscriptionOrder(
  val paymentId: String,
  val gatewayOrderId: String,
  val amountInr: Double,
  val currency: String
)

class SubscriptionAndEarningsRepository(private val appContext: Context) {

  private fun db(): FirebaseFirestore = FirebaseServices.firestore(appContext)

  private fun requireUserId(): String {
    if (FirebaseApp.getApps(appContext).isEmpty()) {
      throw IllegalStateException("Firebase is not configured.")
    }
    return FirebaseServices.auth().currentUser?.uid
      ?: throw IllegalStateException("Driver must be signed in.")
  }

  fun observePlansForVehicle(category: VehicleCategory): Flow<List<SubscriptionPlan>> = flow {
    val query = db().collection("subscriptionPlans")
      .whereEqualTo("vehicleCategory", category.name)
      .whereEqualTo("active", true)

    emitAll(
      query.snapshots()
        .map { snap -> snap.toObjects(SubscriptionPlan::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
        .catch { error ->
          val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          handleFirestoreError(firestoreError ?: error, OperationType.LIST, "subscriptionPlans")
          throw error
        }
    )
  }

  fun observeSubscriptionPayments(driverId: String): Flow<List<SubscriptionPayment>> = flow {
    val query = db().collection("subscriptionPayments")
      .whereEqualTo("driverId", driverId)
      .orderBy("createdAt", Query.Direction.DESCENDING)
      .limit(50)

    emitAll(
      query.snapshots()
        .map { snap -> snap.toObjects(SubscriptionPayment::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
        .catch { error ->
          val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          if (FirebaseServices.auth().currentUser?.uid == driverId) {
            handleFirestoreError(firestoreError ?: error, OperationType.LIST, "subscriptionPayments")
          }
          throw error
        }
    )
  }

  fun observeDriverEarnings(driverId: String): Flow<List<DriverEarning>> = flow {
    val query = db().collection("driverEarnings")
      .whereEqualTo("driverId", driverId)
      .orderBy("rideCompletedAt", Query.Direction.DESCENDING)
      .limit(100)

    emitAll(
      query.snapshots()
        .map { snap -> snap.toObjects(DriverEarning::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
        .catch { error ->
          val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          if (FirebaseServices.auth().currentUser?.uid == driverId) {
            handleFirestoreError(firestoreError ?: error, OperationType.LIST, "driverEarnings")
          }
          throw error
        }
    )
  }

  fun observeCommissionConfig(): Flow<CommissionConfig> = flow {
    val docRef = db().collection("platformConfig").document("commission")
    emitAll(
      docRef.snapshots()
        .map { snap ->
          if (!snap.exists()) CommissionConfig(enabled = false, ratePercent = 0.0)
          else snap.toObject(CommissionConfig::class.java) ?: CommissionConfig(enabled = false, ratePercent = 0.0)
        }
        .catch { error ->
          val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          // Default disabled commission if doc hasn't been created by admin yet
          emit(CommissionConfig(enabled = false, ratePercent = 0.0))
        }
    )
  }

  suspend fun createSubscriptionOrder(planId: String): Result<CreatedSubscriptionOrder> {
    return try {
      requireUserId()
      val res = FirebaseServices.functions()
        .getHttpsCallable("createSubscriptionOrder")
        .call(
          mapOf(
            "planId" to planId,
            "idempotencyKey" to UUID.randomUUID().toString()
          )
        )
        .await()
      val data = res.getData() as? Map<*, *> ?: error("Empty order response from server.")
      Result.success(
        CreatedSubscriptionOrder(
          paymentId = data["paymentId"] as? String ?: "",
          gatewayOrderId = data["gatewayOrderId"] as? String ?: "",
          amountInr = (data["amountInr"] as? Number)?.toDouble() ?: 0.0,
          currency = data["currency"] as? String ?: "INR"
        )
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.FUNCTION, "functions/createSubscriptionOrder")
      Result.failure(e)
    }
  }

  suspend fun verifySubscriptionPayment(
    paymentId: String,
    gatewayOrderId: String,
    gatewayPaymentId: String,
    gatewaySignature: String
  ): Result<Unit> {
    return try {
      requireUserId()
      FirebaseServices.functions()
        .getHttpsCallable("verifySubscriptionPayment")
        .call(
          mapOf(
            "paymentId" to paymentId,
            "gatewayOrderId" to gatewayOrderId,
            "gatewayPaymentId" to gatewayPaymentId,
            "gatewaySignature" to gatewaySignature
          )
        )
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.FUNCTION, "functions/verifySubscriptionPayment")
      Result.failure(e)
    }
  }
}
