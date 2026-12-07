package com.findit.app.data.repository

import android.content.ContentResolver
import android.net.Uri
import com.findit.app.domain.model.User
import kotlinx.coroutines.flow.Flow

interface AuthRepository {
    val currentUser: Flow<User?>

    suspend fun signIn(email: String, password: String): Result<User>
    suspend fun signUp(name: String, email: String, password: String, photoUrl: String? = null): Result<User>
    suspend fun signInWithGoogle(
        idToken: String,
        email: String,
        name: String? = null,
        photoUrl: String? = null
    ): Result<User>
    suspend fun updateGoogleProfile(name: String, photoUrl: String?): Result<Unit>
    suspend fun updateProfilePhoto(uri: Uri, contentResolver: ContentResolver): Result<String>
    suspend fun isCurrentUserAdmin(): Boolean
    /**
     * Returns whether the current user's token contains the admin custom claim.
     * This is the recommended method; it reads the claim from the ID token,
     * which was set by a trusted backend (Admin SDK), not from client-supplied email.
     */
    suspend fun isCurrentUserAdminFromClaims(): Boolean
    suspend fun signOut()
}

object AuthEmailPolicy {
    const val DOMAIN_ERROR =
        "Only official @sjp2cd.edu.ph school email addresses are allowed."
    const val VERIFICATION_ERROR =
        "Please check your @sjp2cd.edu.ph inbox and click the verification link before signing in."
    const val VERIFICATION_SENT_MESSAGE =
        "Verification email sent. Please check your @sjp2cd.edu.ph inbox and click the verification link before signing in."

    private const val SCHOOL_DOMAIN = "@sjp2cd.edu.ph"

    fun isAllowed(email: String): Boolean {
        val normalizedEmail = email.trim()
        return normalizedEmail.endsWith(SCHOOL_DOMAIN, ignoreCase = true)
    }

    /**
     * Administrators are identified by the trusted Firebase Auth custom claim
     * `admin` set to `true` by a trusted backend. Client code must never
     * determine admin status from an email address.
     */
    fun hasAdminClaim(claims: Map<String, Any?>): Boolean =
        claims["admin"] == true
}
