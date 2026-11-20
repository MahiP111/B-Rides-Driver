package com.example.data.repository

import android.content.Context
import com.example.BuildConfig
import com.example.core.FirebaseServices
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.domain.model.CommissionConfig
import com.example.domain.model.DriverEarning
import com.example.domain.model.PaymentUpiConfig
import com.example.domain.model.SubscriptionPayment
import com.example.domain.model.SubscriptionPlan
import com.example.domain.model.VehicleCategory
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import com.google.firebase.functions.FirebaseFunctionsException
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
  val amountPaise: Long,
  val currency: String,
  val razorpayKeyId: String,
  val planType: String,
  val planDescription: String,
  val driverName: String,
  val driverPhone: String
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

  /**
   * Uses a single-field equality filter and filters `active` client-side so it works
   * cleanly without requiring a manual composite index in Firestore.
   */
  fun observePlansForVehicle(category: VehicleCategory): Flow<List<SubscriptionPlan>> = flow {
    val query = db().collection("subscriptionPlans")
      .whereEqualTo("vehicleCategory", category.name)

    emitAll(
      query.snapshots()
        .map { snap ->
          snap.toObjects(SubscriptionPlan::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .filter { it.active && it.priceInr > 0.0 }
        }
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

  /**
   * Uses a single-field driverId filter and sorts descending by createdAt in memory so
   * payment history always loads without requiring a manual composite index.
   */
  fun observeSubscriptionPayments(driverId: String): Flow<List<SubscriptionPayment>> = flow {
    val query = db().collection("subscriptionPayments")
      .whereEqualTo("driverId", driverId)
      .limit(50)

    emitAll(
      query.snapshots()
        .map { snap ->
          snap.toObjects(SubscriptionPayment::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedByDescending { it.createdAt?.seconds ?: 0L }
        }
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
      .limit(100)

    emitAll(
      query.snapshots()
        .map { snap ->
          snap.toObjects(DriverEarning::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedByDescending { it.rideCompletedAt?.seconds ?: 0L }
        }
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
          emit(CommissionConfig(enabled = false, ratePercent = 0.0))
        }
    )
  }

  fun observePaymentUpiConfig(): Flow<PaymentUpiConfig> = flow {
    val docRef = db().collection("platformConfig").document("payment")
    emitAll(
      docRef.snapshots()
        .map { snap ->
          if (!snap.exists()) PaymentUpiConfig()
          else snap.toObject(PaymentUpiConfig::class.java) ?: PaymentUpiConfig()
        }
        .catch { error ->
          val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          emit(PaymentUpiConfig())
        }
    )
  }

  /**
   * Submits a manual UPI subscription payment request (`status = PENDING_VERIFICATION`)
   * directly to Firestore so drivers can submit UTR proofs even before Razorpay Cloud Functions
   * are deployed. Activation still remains strictly server/admin-authoritative.
   */
  suspend fun submitManualUpiSubscriptionPayment(
    plan: SubscriptionPlan,
    utrReference: String
  ): Result<String> {
    var path = "subscriptionPayments/unknown"
    return try {
      val uid = requireUserId()
      val cleanUtr = utrReference.trim().uppercase()
      require(cleanUtr.length in 8..32 && cleanUtr.matches(Regex("^[A-Za-z0-9_\\-]+$"))) {
        "Enter a valid UPI UTR / Transaction Reference (8–32 letters or digits)."
      }
      require(plan.priceInr > 0.0 && plan.priceInr <= 50000.0) {
        "Invalid subscription plan amount."
      }
      require(plan.id.isNotBlank() && plan.id.matches(Regex("^[A-Za-z0-9_\\-]+$"))) {
        "Invalid subscription plan identifier."
      }

      val idempotencyKey = UUID.randomUUID().toString().replace("-", "").take(20)
      val docId = "upi_${uid.take(24)}_$idempotencyKey"
      val orderRef = "UPI_${System.currentTimeMillis()}"
      val docRef = db().collection("subscriptionPayments").document(docId)
      path = docRef.path

      val payload = mapOf<String, Any>(
        "driverId" to uid,
        "planId" to plan.id,
        "planType" to plan.planType,
        "vehicleCategory" to plan.vehicleCategory,
        "amountInr" to plan.priceInr,
        "currency" to "INR",
        "paymentMode" to "UPI_MANUAL",
        "gatewayOrderId" to orderRef,
        "upiTransactionRef" to cleanUtr,
        "idempotencyKey" to idempotencyKey,
        "status" to "PENDING_VERIFICATION",
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
      )

      docRef.set(payload).await()
      Result.success(docId)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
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
      val data = res.getData() as? Map<*, *> ?: error("Empty Razorpay order response from server.")
      val amountInr = (data["amountInr"] as? Number)?.toDouble() ?: 0.0
      val amountPaise = (data["amountPaise"] as? Number)?.toLong() ?: Math.round(amountInr * 100.0)
      val serverKeyId = (data["razorpayKeyId"] as? String).orEmpty().trim()
      val fallbackBuildKey = BuildConfig.RAZORPAY_KEY_ID.trim()
        .takeIf { it.isNotBlank() && !it.contains("YOUR_", ignoreCase = true) }
        .orEmpty()
      val effectiveKeyId = serverKeyId.ifBlank { fallbackBuildKey }
      val gatewayOrderId = (data["gatewayOrderId"] as? String).orEmpty().trim()
      require(gatewayOrderId.isNotBlank()) { "Razorpay order ID missing from server response." }

      Result.success(
        CreatedSubscriptionOrder(
          paymentId = (data["paymentId"] as? String).orEmpty(),
          gatewayOrderId = gatewayOrderId,
          amountInr = amountInr,
          amountPaise = amountPaise,
          currency = (data["currency"] as? String).orEmpty().ifBlank { "INR" },
          razorpayKeyId = effectiveKeyId,
          planType = (data["planType"] as? String).orEmpty(),
          planDescription = (data["planDescription"] as? String).orEmpty(),
          driverName = (data["driverName"] as? String).orEmpty(),
          driverPhone = (data["driverPhone"] as? String).orEmpty()
        )
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: FirebaseFunctionsException) {
      handleFirestoreError(e, OperationType.FUNCTION, "functions/createSubscriptionOrder")
      val friendly = when (e.code) {
        FirebaseFunctionsException.Code.NOT_FOUND ->
          "Razorpay Cloud Function (`createSubscriptionOrder`) is not deployed yet on Firebase (asia-south1). Deploy functions or use 'UPI & UTR' below."
        FirebaseFunctionsException.Code.UNAVAILABLE ->
          "Razorpay backend is currently unreachable. Check your internet connection or use 'UPI & UTR'."
        FirebaseFunctionsException.Code.FAILED_PRECONDITION ->
          e.message ?: "Razorpay API keys or plan pricing are not configured on Firebase Cloud Functions."
        else -> e.localizedMessage ?: "Failed to create Razorpay order."
      }
      Result.failure(IllegalStateException(friendly, e))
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
    } catch (e: FirebaseFunctionsException) {
      handleFirestoreError(e, OperationType.FUNCTION, "functions/verifySubscriptionPayment")
      val friendly = e.message ?: "Razorpay payment signature verification failed on server."
      Result.failure(IllegalStateException(friendly, e))
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.FUNCTION, "functions/verifySubscriptionPayment")
      Result.failure(e)
    }
  }
}
