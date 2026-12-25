package com.example.firebase

import android.content.Context
import android.util.Log
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

class AccountRepository(context: Context) {

    private val appContext = context.applicationContext
    private val auth: FirebaseAuth by lazy { Firebase.auth }
    private val firestore: FirebaseFirestore by lazy {
        val dbId = appContext.getString(R.string.firestore_database_id)
        FirebaseFirestore.getInstance(dbId)
    }

    fun currentUser(): AuthUserInfo? = auth.currentUser?.toAuthUserInfo()

    fun observeAuthState(): Flow<AuthUserInfo?> = callbackFlow {
        trySend(auth.currentUser?.toAuthUserInfo())
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            trySend(firebaseAuth.currentUser?.toAuthUserInfo())
        }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }.flowOn(Dispatchers.IO)

    /**
     * Observes the signed-in user's Firestore entitlement document in real time.
     * Caller MUST pass a non-blank UID from an authenticated [FirebaseUser].
     */
    fun observeUserAccount(uid: String): Flow<AccountEntitlementState> {
        require(uid.isNotBlank()) { "observeUserAccount requires an authenticated UID" }
        val docRef = firestore.collection("users").document(uid)
        return docRef.snapshots(MetadataChanges.EXCLUDE)
            .map<DocumentSnapshot, AccountEntitlementState> { snapshot ->
                if (!snapshot.exists()) {
                    AccountEntitlementState.Loaded(
                        account = UserAccount(userId = uid),
                        fromCache = snapshot.metadata.isFromCache
                    )
                } else {
                    val account = snapshot.toObject(
                        UserAccount::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ) ?: UserAccount(userId = uid)
                    AccountEntitlementState.Loaded(
                        account = account,
                        fromCache = snapshot.metadata.isFromCache
                    )
                }
            }
            .catch { error ->
                if (error is CancellationException) throw error
                val friendly = FirestoreErrorHandler.handleFirestoreError(
                    error = error,
                    operationType = OperationType.GET,
                    path = "users/$uid",
                    auth = auth
                )
                emit(AccountEntitlementState.Error(friendly))
            }
            .flowOn(Dispatchers.IO)
    }

    /**
     * Ensures `/users/{uid}` exists after Google/Microsoft/Facebook authentication.
     * Creates with strict non-privileged free defaults if missing; otherwise syncs display profile only.
     * Client code never writes or modifies `premiumActive`, `premiumTier`, or `premiumSource` on updates.
     */
    suspend fun syncUserProfileOnSignIn(
        firebaseUser: FirebaseUser,
        preferredProviderId: String? = null
    ): Result<UserAccount> = withContext(Dispatchers.IO) {
        val uid = firebaseUser.uid
        val docRef = firestore.collection("users").document(uid)
        val path = "users/$uid"
        val resolvedProvider = resolveProviderId(firebaseUser, preferredProviderId)
        val safeEmail = firebaseUser.email.orEmpty().trim().take(254)
        val safeName = (
            firebaseUser.displayName?.takeIf { it.isNotBlank() }
                ?: safeEmail.substringBefore('@').takeIf { it.isNotBlank() }
                ?: "AuraLyrics Listener"
            ).trim().take(120)

        try {
            val snapshot = try {
                docRef.get(Source.SERVER).await()
            } catch (e: CancellationException) {
                throw e
            } catch (serverErr: Exception) {
                Log.w("AccountRepository", "Server profile read failed, checking cache: ${serverErr.message}")
                try {
                    docRef.get(Source.CACHE).await()
                } catch (_: Exception) {
                    return@withContext Result.failure(
                        IllegalStateException("Unable to verify your account while offline. Reconnect to the internet and try again.", serverErr)
                    )
                }
            }

            if (!snapshot.exists()) {
                if (snapshot.metadata.isFromCache) {
                    return@withContext Result.failure(
                        IllegalStateException("Unable to verify your account while offline. Reconnect to the internet and try again.")
                    )
                }
                val initialPayload = hashMapOf(
                    "userId" to uid,
                    "email" to safeEmail,
                    "displayName" to safeName,
                    "providerId" to resolvedProvider,
                    "premiumActive" to false,
                    "premiumTier" to "free",
                    "premiumSource" to "none",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(initialPayload).await()
                val created = try {
                    docRef.get().await().toObject(
                        UserAccount::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                } catch (_: Exception) {
                    null
                } ?: UserAccount(
                    userId = uid,
                    email = safeEmail,
                    displayName = safeName,
                    providerId = resolvedProvider,
                    premiumActive = false,
                    premiumTier = "free",
                    premiumSource = "none"
                )
                Result.success(created)
            } else {
                val existing = snapshot.toObject(
                    UserAccount::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ) ?: UserAccount(userId = uid)

                val profileUpdates = hashMapOf<String, Any>(
                    "email" to safeEmail.ifEmpty { existing.email },
                    "displayName" to safeName.ifEmpty { existing.displayName },
                    "providerId" to resolvedProvider,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (!snapshot.metadata.isFromCache) {
                    docRef.update(profileUpdates).await()
                }

                Result.success(
                    existing.copy(
                        email = safeEmail.ifEmpty { existing.email },
                        displayName = safeName.ifEmpty { existing.displayName },
                        providerId = resolvedProvider
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val op = if (e is FirebaseFirestoreException) OperationType.UPDATE else OperationType.GET
            val msg = FirestoreErrorHandler.handleFirestoreError(e, op, path, auth)
            Result.failure(IllegalStateException(msg, e))
        }
    }

    /**
     * Explicitly re-fetches `/users/{uid}` from the server to verify updated cloud Premium entitlement.
     */
    suspend fun refreshUserAccount(uid: String): Result<UserAccount> = withContext(Dispatchers.IO) {
        if (uid.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Not signed in."))
        }
        val docRef = firestore.collection("users").document(uid)
        try {
            val snap = try {
                docRef.get(Source.SERVER).await()
            } catch (e: CancellationException) {
                throw e
            } catch (serverErr: Exception) {
                Log.w("AccountRepository", "Server fetch failed, reading cache: ${serverErr.message}")
                docRef.get(Source.CACHE).await()
            }
            if (!snap.exists()) {
                if (snap.metadata.isFromCache) {
                    return@withContext Result.failure(
                        IllegalStateException("Unable to refresh account while offline. Please reconnect and try again.")
                    )
                }
                val user = auth.currentUser
                return@withContext if (user != null) {
                    syncUserProfileOnSignIn(user)
                } else {
                    Result.failure(IllegalStateException("Account record not found."))
                }
            }
            val account = snap.toObject(
                UserAccount::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: UserAccount(userId = uid)
            Result.success(account)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = FirestoreErrorHandler.handleFirestoreError(e, OperationType.GET, "users/$uid", auth)
            Result.failure(IllegalStateException(msg, e))
        }
    }

    private fun resolveProviderId(user: FirebaseUser, preferredProviderId: String?): String {
        val allowed = setOf("google.com", "microsoft.com", "facebook.com")
        if (!preferredProviderId.isNullOrBlank() && preferredProviderId in allowed) {
            return preferredProviderId
        }
        val fromUser = user.providerData
            .map { it.providerId }
            .firstOrNull { it in allowed }
        return fromUser ?: "firebase"
    }

    private fun FirebaseUser.toAuthUserInfo(): AuthUserInfo {
        val primaryProvider = providerData
            .map { it.providerId }
            .firstOrNull { it == "google.com" || it == "microsoft.com" || it == "facebook.com" }
        val resolvedEmail = email.orEmpty()
        val resolvedName = displayName?.takeIf { it.isNotBlank() }
            ?: resolvedEmail.substringBefore('@').takeIf { it.isNotBlank() }
            ?: "AuraLyrics Account"
        return AuthUserInfo(
            uid = uid,
            email = resolvedEmail,
            displayName = resolvedName,
            photoUrl = photoUrl?.toString(),
            providerType = AuthProviderType.fromProviderId(primaryProvider)
        )
    }
}
