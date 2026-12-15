package com.example.auth

import android.app.Activity
import android.content.Context
import android.content.MutableContextWrapper
import android.util.Base64
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.ClearCredentialException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.example.firebase.AuthProviderType
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.OAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.security.SecureRandom

sealed interface AuthSignInOutcome {
    data class Success(
        val user: FirebaseUser,
        val provider: AuthProviderType
    ) : AuthSignInOutcome

    data object Cancelled : AuthSignInOutcome
    data class Error(val message: String) : AuthSignInOutcome
}

object AuthCoordinator {
    private const val TAG = "AuthCoordinator"

    private fun generateSecureRandomNonce(byteLength: Int = 32): String {
        val randomBytes = ByteArray(byteLength)
        SecureRandom().nextBytes(randomBytes)
        return Base64.encodeToString(
            randomBytes,
            Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING
        )
    }

    /**
     * Interactive Google Sign-In using Android Credential Manager (`GetSignInWithGoogleOption`)
     * exchanged into Firebase Auth via `GoogleAuthProvider`.
     */
    suspend fun signInWithGoogle(activity: Activity): AuthSignInOutcome {
        return try {
            val webClientId = activity.getString(R.string.default_web_client_id)
            if (webClientId.isBlank()) {
                return AuthSignInOutcome.Error("Google Sign-In client ID is missing in build configuration.")
            }

            val credentialManager = CredentialManager.create(activity)
            val signInWithGoogleOption = GetSignInWithGoogleOption.Builder(webClientId)
                .setNonce(generateSecureRandomNonce())
                .build()

            val request = GetCredentialRequest.Builder()
                .addCredentialOption(signInWithGoogleOption)
                .build()

            val mutableContext = MutableContextWrapper(activity)
            val result = credentialManager.getCredential(
                context = mutableContext,
                request = request
            )

            val credential = result.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
                val firebaseCredential = GoogleAuthProvider.getCredential(googleIdTokenCredential.idToken, null)
                val authResult = Firebase.auth.signInWithCredential(firebaseCredential).await()
                val user = authResult.user
                    ?: return AuthSignInOutcome.Error("Google sign-in completed without an active user session.")
                AuthSignInOutcome.Success(user, AuthProviderType.GOOGLE)
            } else {
                Log.w(TAG, "Unexpected credential type returned: ${credential.type}")
                AuthSignInOutcome.Error("Unsupported Google credential returned by device.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: GetCredentialCancellationException) {
            Log.d(TAG, "Google sign-in cancelled by user")
            AuthSignInOutcome.Cancelled
        } catch (e: NoCredentialException) {
            Log.w(TAG, "No Google credential found on device", e)
            AuthSignInOutcome.Error(
                "No Google account available on this device. Add a Google account in Android Settings or sign in with Microsoft or Facebook."
            )
        } catch (e: GoogleIdTokenParsingException) {
            Log.e(TAG, "Invalid Google ID token response", e)
            AuthSignInOutcome.Error("Could not verify Google ID token. Please try again.")
        } catch (e: GetCredentialException) {
            Log.e(TAG, "Credential Manager error during Google sign-in", e)
            AuthSignInOutcome.Error(e.errorMessage?.toString() ?: "Google sign-in failed. Check Play Services & internet.")
        } catch (e: Exception) {
            mapFirebaseAuthException(e, AuthProviderType.GOOGLE)
        }
    }

    /**
     * Microsoft OAuth Sign-In via Firebase Auth `OAuthProvider("microsoft.com")`.
     */
    suspend fun signInWithMicrosoft(activity: Activity): AuthSignInOutcome {
        return signInWithOAuthProvider(
            activity = activity,
            providerType = AuthProviderType.MICROSOFT,
            scopes = listOf("User.Read"),
            customParams = mapOf("prompt" to "select_account")
        )
    }

    /**
     * Facebook OAuth Sign-In via Firebase Auth `OAuthProvider("facebook.com")`.
     */
    suspend fun signInWithFacebook(activity: Activity): AuthSignInOutcome {
        return signInWithOAuthProvider(
            activity = activity,
            providerType = AuthProviderType.FACEBOOK,
            scopes = listOf("email", "public_profile"),
            customParams = emptyMap()
        )
    }

    private suspend fun signInWithOAuthProvider(
        activity: Activity,
        providerType: AuthProviderType,
        scopes: List<String>,
        customParams: Map<String, String>
    ): AuthSignInOutcome {
        return try {
            val auth = Firebase.auth
            val pending = auth.pendingAuthResult
            val authResult = if (pending != null) {
                pending.await()
            } else {
                val builder = OAuthProvider.newBuilder(providerType.providerId)
                    .setScopes(scopes)
                customParams.forEach { (k, v) -> builder.addCustomParameter(k, v) }
                auth.startActivityForSignInWithProvider(activity, builder.build()).await()
            }

            val user = authResult.user
                ?: return AuthSignInOutcome.Error("${providerType.displayLabel} sign-in returned no active user.")
            AuthSignInOutcome.Success(user, providerType)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            mapFirebaseAuthException(e, providerType)
        }
    }

    private fun mapFirebaseAuthException(
        e: Exception,
        provider: AuthProviderType
    ): AuthSignInOutcome {
        Log.e(TAG, "${provider.displayLabel} sign-in error", e)
        if (e is FirebaseAuthUserCollisionException) {
            return AuthSignInOutcome.Error(
                "An account with this email already exists using another sign-in provider. Sign in with your original provider."
            )
        }
        if (e is FirebaseAuthException) {
            val msg = e.message.orEmpty()
            return when {
                e.errorCode.equals("ERROR_OPERATION_NOT_ALLOWED", ignoreCase = true) ||
                    msg.contains("OPERATION_NOT_ALLOWED", ignoreCase = true) ||
                    msg.contains("provider is disabled", ignoreCase = true) ||
                    msg.contains("not enabled", ignoreCase = true) -> {
                    AuthSignInOutcome.Error(
                        "${provider.displayLabel} sign-in is not yet enabled in Firebase Console. Enable ${provider.displayLabel} under Authentication > Sign-in method."
                    )
                }
                msg.contains("canceled", ignoreCase = true) ||
                    msg.contains("cancelled", ignoreCase = true) ||
                    e.errorCode.contains("WEB_CONTEXT_CANCELED", ignoreCase = true) -> {
                    AuthSignInOutcome.Cancelled
                }
                else -> AuthSignInOutcome.Error(
                    e.localizedMessage ?: "${provider.displayLabel} authentication failed (${e.errorCode})."
                )
            }
        }
        val rawMsg = e.message.orEmpty()
        if (rawMsg.contains("canceled", ignoreCase = true) || rawMsg.contains("cancelled", ignoreCase = true)) {
            return AuthSignInOutcome.Cancelled
        }
        return AuthSignInOutcome.Error(
            rawMsg.ifBlank { "${provider.displayLabel} sign-in failed. Please check your connection." }
        )
    }

    suspend fun signOut(context: Context) {
        withContext(NonCancellable) {
            try {
                CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
            } catch (e: ClearCredentialException) {
                Log.w(TAG, "Unable to clear Credential Manager state: ${e.message}")
            } catch (e: Exception) {
                Log.w(TAG, "Credential state cleanup skipped: ${e.message}")
            }
            Firebase.auth.signOut()
        }
    }
}
