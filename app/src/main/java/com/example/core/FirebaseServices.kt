package com.example.core

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import com.example.R
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.storage.FirebaseStorage
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val value: String) {
  CREATE("create"),
  UPDATE("update"),
  DELETE("delete"),
  LIST("list"),
  GET("get"),
  WRITE("write"),
  FUNCTION("function"),
  STORAGE("storage")
}

fun handleFirestoreError(
  exception: Throwable,
  operationType: OperationType,
  path: String?
): String {
  val causes = generateSequence(exception) { it.cause }
  val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
    ?: causes.firstOrNull { it !is CancellationException }
    ?: exception

  val currentUser = try {
    FirebaseApp.getInstance()
    FirebaseAuth.getInstance().currentUser
  } catch (_: Exception) {
    null
  }

  val providerInfoList = currentUser?.providerData?.map { provider ->
    JSONObject().apply {
      put("providerId", provider.providerId)
      put("phoneNumber", provider.phoneNumber)
      put("email", provider.email)
    }
  } ?: emptyList()

  val authInfoJson = JSONObject().apply {
    put("userId", currentUser?.uid)
    put("phoneNumber", currentUser?.phoneNumber)
    put("email", currentUser?.email)
    put("emailVerified", currentUser?.isEmailVerified)
    put("tenantId", currentUser?.tenantId)
    put("providerInfo", JSONArray(providerInfoList))
  }

  val errorInfoJson = JSONObject().apply {
    put("error", rootError.message ?: rootError.toString())
    put("operationType", operationType.value)
    put("path", path)
    put("authInfo", authInfoJson)
  }

  val jsonString = errorInfoJson.toString()
  Log.e("FirestoreError", "Firestore Error: $jsonString")
  return jsonString
}

data class FirebaseConfigurationStatus(
  val isFirebaseInitialized: Boolean,
  val isMapsApiKeyConfigured: Boolean,
  val projectId: String?,
  val firestoreDatabaseId: String
)

object FirebaseServices {
  const val FUNCTIONS_REGION = "asia-south1"

  fun checkConfiguration(context: Context): FirebaseConfigurationStatus {
    val apps = FirebaseApp.getApps(context)
    val isFirebaseReady = apps.isNotEmpty()
    val projectId = apps.firstOrNull()?.options?.projectId
    val mapsKey = BuildConfig.MAPS_API_KEY
    val isMapsReady = mapsKey.isNotBlank() && mapsKey != "YOUR_GOOGLE_MAPS_API_KEY"
    return FirebaseConfigurationStatus(
      isFirebaseInitialized = isFirebaseReady,
      isMapsApiKeyConfigured = isMapsReady,
      projectId = projectId,
      firestoreDatabaseId = context.getString(R.string.firestore_database_id)
    )
  }

  fun firestore(context: Context): FirebaseFirestore {
    val dbId = context.applicationContext.getString(R.string.firestore_database_id)
    return FirebaseFirestore.getInstance(dbId)
  }

  fun auth(): FirebaseAuth = FirebaseAuth.getInstance()

  fun storage(): FirebaseStorage = FirebaseStorage.getInstance()

  fun functions(): FirebaseFunctions = FirebaseFunctions.getInstance(FUNCTIONS_REGION)
}
