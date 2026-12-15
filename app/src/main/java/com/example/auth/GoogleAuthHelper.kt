package com.example.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.Credential
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private const val AUTH_TAG = "Auth"

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

private suspend fun signInFirebaseWithGoogleCredential(
    cred: Credential,
    credentialManager: CredentialManager
): Result<Unit> {
    if (cred !is CustomCredential || cred.type != TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
        return Result.failure(IllegalStateException("Unexpected credential type received: ${cred.type}"))
    }
    val idToken = try {
        GoogleIdTokenCredential.createFrom(cred.data).idToken
    } catch (e: GoogleIdTokenParsingException) {
        Log.e(AUTH_TAG, "Invalid Google ID token response", e)
        return Result.failure(IllegalStateException("Invalid Google ID token received.", e))
    }
    return try {
        Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: FirebaseAuthException) {
        Log.e(AUTH_TAG, "Firebase signInWithCredential failed (${e.errorCode}): ${e.message}", e)
        // Clear any stale/expired cached credential so the next attempt requests a fresh token
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (_: Exception) {
                // Best effort
            }
        }
        Result.failure(e)
    } catch (e: Exception) {
        Log.e(AUTH_TAG, "Firebase signInWithCredential failed", e)
        Result.failure(e)
    }
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope
): Job? {
    if (Firebase.auth.currentUser != null) {
        onAuthSuccess()
        return null
    }
    val activity = context.findActivity() ?: run {
        onUnauthenticated()
        return null
    }
    val clientId = try {
        context.getString(R.string.default_web_client_id).trim()
    } catch (_: Exception) {
        onUnauthenticated()
        return null
    }
    if (clientId.isBlank()) {
        onUnauthenticated()
        return null
    }
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()
    return scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            val signInResult = signInFirebaseWithGoogleCredential(cred, credentialManager)
            if (signInResult.isSuccess) {
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(AUTH_TAG, "Silent auto sign-in skipped (${e.javaClass.simpleName}): ${e.message}")
            onUnauthenticated()
        }
    }
}

private suspend fun fetchInteractiveGoogleCredential(
    activity: Activity,
    credentialManager: CredentialManager,
    clientId: String
): Credential {
    // Primary interactive sign-in option (strictly 1 option per GetCredentialRequest for API 36 compatibility)
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val primaryRequest = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    return try {
        credentialManager.getCredential(activity, primaryRequest).credential
    } catch (e: GetCredentialInterruptedException) {
        // Transient Play Services / concurrent request interruption: retry primary option once
        Log.w(AUTH_TAG, "Google Sign-In interrupted, retrying once: ${e.message}", e)
        delay(250)
        credentialManager.getCredential(activity, primaryRequest).credential
    } catch (e: NoCredentialException) {
        // Fallback separate single-option GetGoogleIdOption (unfiltered) when SiWG reports no credentials
        Log.w(AUTH_TAG, "GetSignInWithGoogleOption returned NoCredentialException, retrying with unfiltered GetGoogleIdOption", e)
        val fallbackOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)
            .setServerClientId(clientId)
            .setAutoSelectEnabled(false)
            .build()
        val fallbackRequest = GetCredentialRequest.Builder()
            .addCredentialOption(fallbackOption)
            .build()
        credentialManager.getCredential(activity, fallbackRequest).credential
    } catch (e: GetCredentialUnsupportedException) {
        Log.w(AUTH_TAG, "GetSignInWithGoogleOption unsupported, retrying with GetGoogleIdOption", e)
        val fallbackOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)
            .setServerClientId(clientId)
            .setAutoSelectEnabled(false)
            .build()
        val fallbackRequest = GetCredentialRequest.Builder()
            .addCredentialOption(fallbackOption)
            .build()
        credentialManager.getCredential(activity, fallbackRequest).credential
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {},
    inFlightAutoSignInJob: Job? = null
) {
    val activity = context.findActivity() ?: run {
        onAuthError("Unable to launch Google Sign-In without an Activity context")
        return
    }
    val clientId = try {
        context.getString(R.string.default_web_client_id).trim()
    } catch (_: Exception) {
        onAuthError("Google Sign-In configuration missing: default_web_client_id not found")
        return
    }
    if (clientId.isBlank()) {
        onAuthError("Google Sign-In configuration missing: default_web_client_id is empty")
        return
    }

    scope.launch {
        try {
            // Cancel any startup auto-sign-in check so two CredentialManager requests never collide
            if (inFlightAutoSignInJob != null && inFlightAutoSignInJob.isActive) {
                inFlightAutoSignInJob.cancelAndJoin()
                delay(120)
            }

            val cred = fetchInteractiveGoogleCredential(activity, credentialManager, clientId)
            val signInResult = signInFirebaseWithGoogleCredential(cred, credentialManager)
            if (signInResult.isSuccess) {
                onAuthSuccess()
            } else {
                val err = signInResult.exceptionOrNull()
                onAuthError(err?.localizedMessage ?: "Firebase Google authentication failed")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w(AUTH_TAG, "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            onAuthCancelled()
        } catch (e: CancellationException) {
            // Rethrow so LeftCompositionCancellationException on AuthScreen unmount never logs as failure
            throw e
        } catch (e: GetCredentialException) {
            Log.e(AUTH_TAG, "Google Sign-In credential error (${e.type}): ${e.errorMessage}", e)
            onAuthError(e.errorMessage?.toString()?.takeIf { it.isNotBlank() } ?: e.localizedMessage ?: "Google Sign-In failed")
        } catch (e: Exception) {
            Log.e(AUTH_TAG, "Google Sign-In failed", e)
            onAuthError(e.localizedMessage ?: "Sign in failed")
        }
    }
}

fun signOutUser(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w(AUTH_TAG, "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onSignOutComplete()
            }
        }
    }
}
