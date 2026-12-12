package com.rugnath.aibrowser

import android.app.Activity
import androidx.credentials.Credential
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.android.gms.tasks.Task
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
        val clientIdResource = activity.resources.getIdentifier(
            "default_web_client_id",
            "string",
            activity.packageName
        )
        if (clientIdResource == 0) {
            throw IllegalStateException(
                "Google sign-in is not configured. Enable Google in Firebase Authentication " +
                    "and download the updated google-services.json."
            )
        }

        val serverClientId = activity.getString(clientIdResource)
        val credentialManager = CredentialManager.create(activity)
        val googleCredential = try {
            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(serverClientId)
                .setAutoSelectEnabled(false)
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()
            parseGoogleCredential(credentialManager.getCredential(activity, request).credential)
        } catch (error: NoCredentialException) {
            try {
                val signInOption = GetSignInWithGoogleOption.Builder(serverClientId).build()
                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(signInOption)
                    .build()
                parseGoogleCredential(credentialManager.getCredential(activity, request).credential)
            } catch (fallbackError: NoCredentialException) {
                throw IllegalStateException(
                    "No Google accounts are available for sign-in. Add a Google account to this " +
                        "device, then try again.",
                    fallbackError
                )
            }
        }

        val firebaseCredential = GoogleAuthProvider.getCredential(googleCredential.idToken, null)
        val authResult = firebaseAuth.signInWithCredential(firebaseCredential).awaitResult()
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
        firestore.collection("users")
            .document(user.uid)
            .set(profile)
            .awaitResult()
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
