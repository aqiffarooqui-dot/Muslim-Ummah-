package com.example.ui.util

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.Credential
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.data.local.AppUser
import com.example.data.notification.FcmTokenRegistrar
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

object GoogleAuthManager {
    private const val TAG = "GoogleAuthManager"

    // Fallback Web Client ID if resource lookup fails
    private const val WEB_CLIENT_ID_FALLBACK = "518938483883-3f0vvd8bkcd8e0cc21h6ciifgg1j3euv.apps.googleusercontent.com"

    /**
     * Resolves the Web OAuth client ID dynamically from google-services generated resources:
     * R.string.default_web_client_id
     */
    fun getWebClientId(context: Context): String {
        return try {
            val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
            if (resId != 0) {
                context.getString(resId)
            } else {
                WEB_CLIENT_ID_FALLBACK
            }
        } catch (_: Throwable) {
            WEB_CLIENT_ID_FALLBACK
        }
    }

    /**
     * Checks if a Firebase user is actively authenticated
     */
    fun getCurrentFirebaseUser(): FirebaseUser? {
        return try {
            FirebaseAuth.getInstance().currentUser
        } catch (_: Throwable) {
            null
        }
    }

    fun isUserLoggedIn(): Boolean {
        return try {
            FirebaseAuth.getInstance().currentUser != null
        } catch (_: Throwable) {
            false
        }
    }

    fun getCurrentAppUser(): AppUser? {
        return try {
            val fbUser = FirebaseAuth.getInstance().currentUser ?: return null
            val email = fbUser.email ?: ""
            AppUser(
                uid = fbUser.uid,
                email = email.trim(),
                displayName = fbUser.displayName?.ifBlank { null } ?: email.substringBefore("@"),
                photoUrl = fbUser.photoUrl?.toString() ?: "",
                isPremium = false,
                planType = "Free",
                role = "USER",
                registeredDate = fbUser.metadata?.creationTimestamp ?: System.currentTimeMillis(),
                notes = "Google Authenticated"
            )
        } catch (e: Throwable) {
            Log.w(TAG, "FirebaseAuth not ready or not initialized: ${e.message}")
            null
        }
    }

    /**
     * Starts the official Sign in with Google button flow.
     *
     * The explicit button flow is the correct flow for a persistent
     * "Sign in with Google" button. It also handles accounts that require
     * re-authentication and devices where the Credential Manager sheet was dismissed.
     */
    suspend fun signInWithGoogleCredentialManager(
        context: Context,
        activity: Activity
    ): Result<AppUser> {
        val webClientId = getWebClientId(context)
        val credentialManager = CredentialManager.create(context)

        // Keep the regular Google ID-token flow as the primary path. This was
        // the previously working flow; the explicit button flow is only fallback.
        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)
            .setServerClientId(webClientId)
            .setAutoSelectEnabled(false)
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        return try {
            val result = credentialManager.getCredential(activity, request)
            handleCredentialResult(result.credential, context)
        } catch (e: GetCredentialCancellationException) {
            Log.i(TAG, "Google account picker was cancelled: ${e.message}", e)
            Result.failure(Exception("Google Sign-In was cancelled. Please tap Sign in with Google and select an account."))
        } catch (e: NoCredentialException) {
            Log.i(TAG, "No saved Google credential; opening explicit Google button flow.", e)
            signInWithGoogleButtonFlow(context, activity, webClientId)
        } catch (e: GetCredentialException) {
            Log.w(TAG, "Google ID credential flow failed; trying explicit button flow: ${e.message}", e)
            signInWithGoogleButtonFlow(context, activity, webClientId)
        } catch (e: Exception) {
            Log.e(TAG, "Google Sign-In failed: ${e.message}", e)
            Result.failure(getFriendlyAuthErrorMessage(e))
        }
    }

    /**
     * Explicit Google button flow used by the app's "Sign in with Google" button.
     * Credential Manager launches Google's official account selection/verification UI.
     */
    private suspend fun signInWithGoogleButtonFlow(
        context: Context,
        activity: Activity,
        webClientId: String
    ): Result<AppUser> {
        return try {
            val credentialManager = CredentialManager.create(context)
            val googleButtonOption = GetSignInWithGoogleOption.Builder(webClientId)
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleButtonOption)
                .build()

            val result = credentialManager.getCredential(activity, request)
            handleCredentialResult(result.credential, context)
        } catch (e: GetCredentialCancellationException) {
            Result.failure(Exception("Google Sign-In cancelled by user."))
        } catch (e: NoCredentialException) {
            Result.failure(Exception("No Google account is available. Please add a Google account to this device and try again."))
        } catch (e: GetCredentialException) {
            Log.w(TAG, "Google Credential Manager error: ${e.message}", e)
            Result.failure(getFriendlyAuthErrorMessage(e))
        } catch (e: Exception) {
            Log.e(TAG, "Explicit Google Sign-In failed: ${e.message}", e)
            Result.failure(getFriendlyAuthErrorMessage(e))
        }
    }
    private suspend fun unregisterPreviousAccountIfSwitching(context: Context, incomingEmail: String) {
        val existingUser = FirebaseAuth.getInstance().currentUser ?: return
        val existingEmail = existingUser.email?.trim().orEmpty()
        if (existingEmail.isNotBlank() && !existingEmail.equals(incomingEmail.trim(), ignoreCase = true)) {
            // Keep the old Firebase session active until its device token deletion
            // succeeds; Firestore owner-only rules intentionally reject cross-user cleanup.
            FcmTokenRegistrar.unregisterBeforeSignOut(context, existingUser.uid)
        }
    }

    private suspend fun handleCredentialResult(credential: androidx.credentials.Credential, context: Context): Result<AppUser> {
        if (credential !is androidx.credentials.CustomCredential ||
            credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            return Result.failure(Exception("Unexpected Google credential received. Please try again."))
        }

        return try {
            val googleCredential = GoogleIdTokenCredential.createFrom(credential.data)
            val firebaseAuth = FirebaseAuth.getInstance()
            unregisterPreviousAccountIfSwitching(context, googleCredential.id)
            val firebaseCredential = GoogleAuthProvider.getCredential(googleCredential.idToken, null)
            val authResult = firebaseAuth.signInWithCredential(firebaseCredential).await()
            val firebaseUser = authResult.user ?: throw Exception("Firebase user is null after Google sign-in")

            Result.success(
                AppUser(
                    uid = firebaseUser.uid,
                    email = (firebaseUser.email ?: googleCredential.id).trim(),
                    displayName = firebaseUser.displayName
                        ?.ifBlank { null }
                        ?: googleCredential.displayName
                        ?: googleCredential.id.substringBefore("@"),
                    photoUrl = firebaseUser.photoUrl?.toString()
                        ?: googleCredential.profilePictureUri?.toString()
                        ?: "",
                    isPremium = false,
                    planType = "Free",
                    role = "USER",
                    registeredDate = firebaseUser.metadata?.creationTimestamp
                        ?: System.currentTimeMillis(),
                    notes = "Google Authenticated"
                )
            )
        } catch (e: Exception) {
            Result.failure(getFriendlyAuthErrorMessage(e))
        }
    }

    /**
     * Firebase Email and Password Sign In
     */
    suspend fun signInWithEmailAndPassword(
        context: Context,
        email: String,
        password: String
    ): Result<AppUser> = withContext(Dispatchers.IO) {
        try {
            val cleanEmail = email.trim()
            val firebaseAuth = FirebaseAuth.getInstance()
            unregisterPreviousAccountIfSwitching(context, cleanEmail)
            val authResult = firebaseAuth.signInWithEmailAndPassword(cleanEmail, password).await()
            val firebaseUser = authResult.user ?: throw Exception("User is null after sign in")

            val user = AppUser(
                uid = firebaseUser.uid,
                email = cleanEmail,
                displayName = firebaseUser.displayName?.ifBlank { null } ?: cleanEmail.substringBefore("@"),
                photoUrl = firebaseUser.photoUrl?.toString() ?: "",
                isPremium = false,
                planType = "Free",
                role = "USER",
                registeredDate = firebaseUser.metadata?.creationTimestamp ?: System.currentTimeMillis(),
                notes = "Email Authenticated"
            )
            Result.success(user)
        } catch (e: Exception) {
            Log.e(TAG, "signInWithEmailAndPassword error: ${e.message}", e)
            Result.failure(getFriendlyAuthErrorMessage(e))
        }
    }

    /**
     * Firebase Email and Password Account Creation (Signup)
     */
    suspend fun createUserWithEmailAndPassword(
        context: Context,
        email: String,
        password: String,
        displayName: String? = null
    ): Result<AppUser> = withContext(Dispatchers.IO) {
        try {
            val cleanEmail = email.trim()
            val firebaseAuth = FirebaseAuth.getInstance()
            unregisterPreviousAccountIfSwitching(context, cleanEmail)
            val authResult = firebaseAuth.createUserWithEmailAndPassword(cleanEmail, password).await()
            val firebaseUser = authResult.user ?: throw Exception("User is null after account creation")

            val name = displayName?.trim()?.ifBlank { null } ?: cleanEmail.substringBefore("@")
            try {
                val profileUpdates = UserProfileChangeRequest.Builder()
                    .setDisplayName(name)
                    .build()
                firebaseUser.updateProfile(profileUpdates).await()
            } catch (_: Exception) {}

            val user = AppUser(
                uid = firebaseUser.uid,
                email = cleanEmail,
                displayName = name,
                photoUrl = "",
                isPremium = false,
                planType = "Free",
                role = "USER",
                registeredDate = System.currentTimeMillis(),
                notes = "Email Registered"
            )
            Result.success(user)
        } catch (e: Exception) {
            Log.e(TAG, "createUserWithEmailAndPassword error: ${e.message}", e)
            Result.failure(getFriendlyAuthErrorMessage(e))
        }
    }

    /**
     * Firebase Password Reset Email
     */
    suspend fun sendPasswordResetEmail(email: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val cleanEmail = email.trim()
            val firebaseAuth = FirebaseAuth.getInstance()
            firebaseAuth.sendPasswordResetEmail(cleanEmail).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "sendPasswordResetEmail error: ${e.message}", e)
            Result.failure(getFriendlyAuthErrorMessage(e))
        }
    }

    /**
     * Converts Firebase and CredentialManager exceptions into user-friendly messages.
     * Never displays raw system exceptions.
     */
    fun getFriendlyAuthErrorMessage(e: Throwable): Exception {
        val msg = e.message ?: ""
        return when {
            e is FirebaseAuthInvalidUserException || msg.contains("user-not-found", ignoreCase = true) ->
                Exception("No account found with this email. Please check your email or tap Create Account.")
            e is FirebaseAuthInvalidCredentialsException || msg.contains("wrong-password", ignoreCase = true) || msg.contains("invalid-credential", ignoreCase = true) ->
                Exception("Invalid email address or incorrect password. Please check and try again.")
            e is FirebaseAuthUserCollisionException || msg.contains("email-already-in-use", ignoreCase = true) ->
                Exception("An account already exists with this email address. Please sign in instead.")
            e is FirebaseAuthWeakPasswordException || msg.contains("weak-password", ignoreCase = true) ->
                Exception("Password is too weak. Please use at least 6 characters.")
            e is FirebaseNetworkException || msg.contains("network", ignoreCase = true) ->
                Exception("Network connection error. Please check your internet connection and try again.")
            e is FirebaseAuthRecentLoginRequiredException ->
                Exception("Please sign in again to continue.")
            msg.contains("TOO_MANY_ATTEMPTS", ignoreCase = true) || msg.contains("too-many-requests", ignoreCase = true) ->
                Exception("Too many failed attempts. Please wait a few moments before trying again.")
            e is GetCredentialCancellationException || msg.contains("cancelled", ignoreCase = true) ->
                Exception("Sign in was cancelled.")
            e is NoCredentialException || msg.contains("No credential", ignoreCase = true) ->
                Exception("No Google account selected or available on this device. Please select an account to continue.")
            else ->
                Exception(e.localizedMessage?.replace("com.google.firebase.auth.", "")?.replace("FirebaseAuthException: ", "") ?: "Authentication failed. Please try again.")
        }
    }

    /**
     * Signs out from Firebase and clears Android Credential Manager session
     */
    suspend fun signOut(context: Context): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            // Firebase sign-out is the authoritative session change. Clear the
            // Credential Manager state as best effort without undoing that result.
            FirebaseAuth.getInstance().signOut()
            runCatching {
                val credentialManager = CredentialManager.create(context)
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            }.onFailure { error ->
                Log.w(TAG, "Firebase signed out, but Credential Manager cleanup failed: ${error.message}", error)
            }
            Log.d(TAG, "Successfully signed out from Firebase")
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Error during Firebase sign out: ${e.message}", e)
            Result.failure(e)
        }
    }

}
