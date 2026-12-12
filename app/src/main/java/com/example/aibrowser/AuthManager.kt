package com.rugnath.aibrowser

import android.app.Activity
import androidx.credentials.Credential
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class AuthManager(
    private val firebaseAuth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance()
) {

    fun isSignedIn(): Boolean = firebaseAuth.currentUser != null

    suspend fun signInOrSyncProfile(activity: Activity): FirebaseUser {
        val user = firebaseAuth.currentUser ?: signInWithGoogle(activity)
        saveUserProfile(user)
        return user
    }

    private suspend fun signInWithGoogle(activity: Activity): FirebaseUser {
        val serverClientId = activity.getString(R.string.default_web_client_id).trim()
        if (serverClientId.isEmpty()) {
            throw IllegalStateException(
                "Google sign-in is not configured. Enable Google in Firebase Authentication " +
                    "and download the updated google-services.json."
            )
        }

        val credentialManager = CredentialManager.create(activity)
        val signInOption = GetSignInWithGoogleOption.Builder(serverClientId).build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(signInOption)
            .build()
        val result = try {
            credentialManager.getCredential(activity, request)
        } catch (error: GetCredentialException) {
            throw IllegalStateException(
                "Google account selection failed: ${error.localizedMessage ?: error.message ?: "Please try again."}",
                error
            )
        }
        val googleCredential = parseGoogleCredential(result.credential)
        if (googleCredential.idToken.isBlank()) {
            throw IllegalStateException("Google did not return an ID token. Check the Firebase OAuth configuration.")
        }

        val firebaseCredential = GoogleAuthProvider.getCredential(googleCredential.idToken, null)
        val authResult = try {
            firebaseAuth.signInWithCredential(firebaseCredential).awaitResult()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            throw IllegalStateException(
                "Firebase Authentication failed: ${error.localizedMessage ?: error.message ?: "Please try again."}",
                error
            )
        }
        return authResult.user
            ?: throw IllegalStateException("Google sign-in succeeded, but no user profile was returned.")
    }

    private fun parseGoogleCredential(credential: Credential): GoogleIdTokenCredential {
        if (credential !is CustomCredential ||
            credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            throw IllegalStateException("Google account credential was not returned. Please try again.")
        }

        return try {
            GoogleIdTokenCredential.createFrom(credential.data)
        } catch (error: GoogleIdTokenParsingException) {
            throw IllegalStateException("Could not read the Google sign-in response. Please try again.", error)
        }
    }

    private suspend fun saveUserProfile(user: FirebaseUser) {
        val profile = mapOf(
            "uid" to user.uid,
            "displayName" to user.displayName,
            "email" to user.email,
            "photoUrl" to user.photoUrl?.toString(),
            "provider" to "google.com",
            "updatedAt" to FieldValue.serverTimestamp()
        )
        try {
            firestore.collection("users")
                .document(user.uid)
                .set(profile)
                .awaitResult()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            throw IllegalStateException(
                "Signed in, but Firestore profile sync failed: ${error.localizedMessage ?: error.message ?: "Please try again."}",
                error
            )
        }
    }

    private suspend fun <T> Task<T>.awaitResult(): T =
        suspendCancellableCoroutine { continuation ->
            addOnCompleteListener { task ->
                if (!continuation.isActive) return@addOnCompleteListener
                if (task.isSuccessful) {
                    continuation.resume(task.result)
                } else {
                    continuation.resumeWithException(
                        task.exception ?: IllegalStateException("The Firebase request failed.")
                    )
                }
            }
        }
}
