package com.example.core.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.example.core.firebase.FirebaseConfigGuard
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private const val TAG = "Auth"

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

internal fun formatGoogleAuthError(error: Throwable): String {
    val msg = error.message.orEmpty()
    val causeMsg = error.cause?.message.orEmpty()
    val combined = "$msg $causeMsg".lowercase()

    return when {
        combined.contains("developer_error") ||
            combined.contains("28444") ||
            combined.contains("reauth failed") ||
            combined.contains("[10]") ||
            combined.contains("sha-1") ||
            combined.contains("certificate") ||
            combined.contains("unregistered") -> {
            "Google Sign-In blocked: APK signing SHA-1 fingerprint does not match Firebase Console (gen-lang-client-0578789862 / com.aistudio.reelsflow.vqkrmx). Add this APK's SHA-1 fingerprint in Firebase Console → Project settings."
        }
        error is NoCredentialException || combined.contains("no credentials available") -> {
            "No Google account is available on this device for sign-in. Add a Gmail account in phone Settings → Accounts, or tap Continue with Google."
        }
        error is GetCredentialUnsupportedException ||
            error is GetCredentialProviderConfigurationException ||
            combined.contains("credential manager") && combined.contains("not available") -> {
            "Google Play Services Credential Manager is unavailable or outdated on this phone. Please update Google Play Services and try again."
        }
        combined.contains("network") -> {
            "Network error during Google Sign-In. Check your internet connection and try again."
        }
        else -> error.localizedMessage?.takeIf { it.isNotBlank() }
            ?: "Google Sign-In failed. Please try again."
    }
}

private suspend fun signInWithGoogleIdRequest(
    activity: Activity,
    credentialManager: CredentialManager,
    clientId: String,
    filterByAuthorizedAccounts: Boolean
): Boolean {
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(filterByAuthorizedAccounts)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    // Single option per request keeps API 36 Credential Manager bottom sheet responsive.
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()

    val credential = credentialManager.getCredential(activity, request).credential
    if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
        val idToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
        Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
        return true
    }
    return false
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope,
    allowAccountPickerFallback: Boolean = true,
    onAutoSignInStarted: () -> Unit = {},
    onAuthError: (String) -> Unit = {}
) {
    if (!FirebaseConfigGuard.checkStatus(context).isReady) {
        onUnauthenticated()
        return
    }
    if (Firebase.auth.currentUser != null) {
        onAuthSuccess()
        return
    }
    val activity = context.findActivity() ?: run {
        onUnauthenticated()
        return
    }
    val clientId = FirebaseConfigGuard.getWebClientId(context) ?: run {
        onUnauthenticated()
        return
    }

    onAutoSignInStarted()
    scope.launch {
        try {
            // Stage 1: Silently auto-select an already-authorized Google account.
            val signedIn = signInWithGoogleIdRequest(
                activity = activity,
                credentialManager = credentialManager,
                clientId = clientId,
                filterByAuthorizedAccounts = true
            )
            if (signedIn) {
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Auto sign-in cancelled or dismissed: ${e.message}")
            onUnauthenticated()
        } catch (_: NoCredentialException) {
            // Stage 2: On fresh installs, fall back to a separate request showing the phone's Gmail accounts.
            if (!allowAccountPickerFallback) {
                onUnauthenticated()
                return@launch
            }
            try {
                val signedIn = signInWithGoogleIdRequest(
                    activity = activity,
                    credentialManager = credentialManager,
                    clientId = clientId,
                    filterByAuthorizedAccounts = false
                )
                if (signedIn) {
                    onAuthSuccess()
                } else {
                    onUnauthenticated()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: GetCredentialCancellationException) {
                Log.w(TAG, "Auto sign-in account picker dismissed: ${e.message}")
                onUnauthenticated()
            } catch (e: NoCredentialException) {
                Log.i(TAG, "No Google account available for auto sign-in: ${e.message}")
                onUnauthenticated()
            } catch (e: Exception) {
                Log.e(TAG, "Auto sign-in account fallback failed", e)
                onAuthError(formatGoogleAuthError(e))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Auto sign-in failed", e)
            onAuthError(formatGoogleAuthError(e))
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {}
) {
    if (!FirebaseConfigGuard.checkStatus(context).isReady) {
        onAuthError("Firebase is not configured in this build. Add the real app/google-services.json and rebuild.")
        return
    }
    val activity = context.findActivity() ?: run {
        onAuthError("Unable to launch Google Sign-In without an Activity context.")
        return
    }
    val clientId = FirebaseConfigGuard.getWebClientId(context) ?: run {
        onAuthError("Google Sign-In configuration missing: default_web_client_id is blank or missing.")
        return
    }

    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    scope.launch {
        try {
            val credential = credentialManager.getCredential(activity, request).credential
            if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val idToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
                onAuthSuccess()
            } else {
                onAuthError("Unexpected credential type received from Google Sign-In.")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            onAuthCancelled()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Google Sign-In failed", e)
            onAuthError(formatGoogleAuthError(e))
        }
    }
}

fun signOutFromGoogle(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w(TAG, "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onComplete()
            }
        }
    }
}
