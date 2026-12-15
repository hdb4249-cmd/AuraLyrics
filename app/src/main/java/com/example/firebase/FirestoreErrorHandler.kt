package com.example.firebase

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException

enum class OperationType {
    CREATE,
    UPDATE,
    DELETE,
    GET,
    LIST
}

data class FirestoreErrorContext(
    val operationType: OperationType,
    val path: String,
    val uid: String?,
    val providerId: String?,
    val errorCode: String,
    val message: String
)

object FirestoreErrorHandler {
    private const val TAG = "AuraFirestoreError"

    fun handleFirestoreError(
        error: Throwable,
        operationType: OperationType,
        path: String,
        auth: FirebaseAuth
    ): String {
        val user = auth.currentUser
        val code = (error as? FirebaseFirestoreException)?.code?.name ?: error::class.java.simpleName
        val context = FirestoreErrorContext(
            operationType = operationType,
            path = path,
            uid = user?.uid,
            providerId = user?.providerData?.firstOrNull { it.providerId != "firebase" }?.providerId,
            errorCode = code,
            message = error.message ?: "Unknown Firestore error"
        )
        Log.e(
            TAG,
            "Firestore ${context.operationType} failed at '${context.path}' " +
                "[code=${context.errorCode}, uid=${context.uid ?: "none"}, provider=${context.providerId ?: "none"}]: ${context.message}",
            error
        )

        return when ((error as? FirebaseFirestoreException)?.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                "Access denied while syncing your account status. Please sign in again."
            FirebaseFirestoreException.Code.UNAVAILABLE,
            FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
                "Cloud server temporarily unreachable. Using cached account status."
            FirebaseFirestoreException.Code.UNAUTHENTICATED ->
                "Session expired. Sign in again to refresh Premium status."
            else -> "Unable to sync cloud account (${context.errorCode})."
        }
    }
}
