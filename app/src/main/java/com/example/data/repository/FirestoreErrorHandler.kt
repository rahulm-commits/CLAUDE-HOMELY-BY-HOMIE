package com.example.data.repository

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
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
}

fun handleFirestoreError(
  exception: Throwable,
  operationType: OperationType,
  path: String?,
): String {
  val causes = generateSequence(exception) { it.cause }
  val rootError =
    causes.firstOrNull { it is FirebaseFirestoreException }
      ?: causes.firstOrNull { it !is CancellationException }
      ?: exception

  val currentUser = try {
    Firebase.auth.currentUser
  } catch (_: Exception) {
    null
  }

  val providerInfoList =
    currentUser?.providerData?.map { provider ->
      JSONObject().apply {
        put("providerId", provider.providerId)
        put("email", provider.email)
      }
    } ?: emptyList()

  val authInfoJson = JSONObject().apply {
    put("userId", currentUser?.uid)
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

fun formatCloudErrorReason(error: Throwable?): String {
  val causes = if (error != null) generateSequence(error) { it.cause } else emptySequence()
  val firestoreError = causes.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
  if (firestoreError != null) {
    return when (firestoreError.code) {
      FirebaseFirestoreException.Code.PERMISSION_DENIED -> "permission denied"
      FirebaseFirestoreException.Code.NOT_FOUND -> "database not found"
      FirebaseFirestoreException.Code.UNAUTHENTICATED -> "sign-in expired"
      FirebaseFirestoreException.Code.DEADLINE_EXCEEDED -> "timed out"
      FirebaseFirestoreException.Code.UNAVAILABLE -> "service unavailable"
      FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED -> "quota exceeded"
      FirebaseFirestoreException.Code.INVALID_ARGUMENT -> "invalid data"
      FirebaseFirestoreException.Code.FAILED_PRECONDITION -> "database setup required"
      FirebaseFirestoreException.Code.ABORTED -> "conflict, retry sync"
      FirebaseFirestoreException.Code.ALREADY_EXISTS -> "record already exists"
      FirebaseFirestoreException.Code.CANCELLED -> "cancelled"
      else -> "sync failed"
    }
  }
  val root = causes.firstOrNull { it !is CancellationException } ?: error
  val msg = root?.message?.lowercase().orEmpty()
  return when {
    msg.contains("permission") || msg.contains("denied") -> "permission denied"
    msg.contains("not found") || msg.contains("database") -> "database not found"
    msg.contains("timed out") || msg.contains("timeout") -> "timed out"
    msg.contains("unauthenticated") || msg.contains("not signed in") || msg.contains("must be signed in") -> "sign-in required"
    msg.contains("unavailable") || msg.contains("network") || msg.contains("offline") || msg.contains("unable to resolve host") -> "service unavailable"
    msg.contains("quota") || msg.contains("exhausted") -> "quota exceeded"
    else -> "sync failed"
  }
}
