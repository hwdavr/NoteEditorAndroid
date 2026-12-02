package com.example.notesapp.data.auth.remote

import android.app.Activity
import android.util.Log
import com.auth0.android.Auth0
import com.auth0.android.authentication.AuthenticationException
import com.auth0.android.provider.WebAuthProvider
import com.example.notesapp.domain.auth.model.AccountProfile
import com.example.notesapp.domain.auth.model.Session
import javax.inject.Inject

private const val TAG = "NotesApp/Auth0Gateway"
private const val SCOPE = "openid profile email offline_access"
private val DOMAIN_PATTERN = Regex("[A-Za-z0-9]([A-Za-z0-9.-]*[A-Za-z0-9])?")

data class Auth0Config(
    val domain: String,
    val clientId: String,
    val audience: String,
    val scheme: String
)

sealed class AuthGatewayException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class Cancelled : AuthGatewayException("Hosted authentication was cancelled")

    class Failed(cause: Throwable? = null) : AuthGatewayException("Hosted authentication failed", cause)

    class NotConfigured(message: String) : AuthGatewayException(message)
}

interface Auth0Gateway {
    suspend fun login(): Session

    suspend fun logout()
}

class Auth0WebAuthGateway @Inject constructor(
    private val activities: ForegroundActivityTracker,
    private val config: Auth0Config
) : Auth0Gateway {
    override suspend fun login(): Session {
        val account = account()
        val credentials = try {
            val builder = WebAuthProvider.login(account).withScheme(config.scheme).withScope(SCOPE)
            if (config.audience.isNotBlank()) builder.withAudience(config.audience)
            builder.await(hostActivity())
        } catch (error: AuthenticationException) {
            throw classify(error)
        }
        val user = credentials.user
        val subject = user.getId()
        if (subject.isNullOrBlank()) {
            Log.e(TAG, "Authenticated credentials carry no subject; rejecting the sign-in")
            throw AuthGatewayException.Failed()
        }
        return Session(
            subject = subject,
            generation = 0L,
            accessToken = credentials.accessToken,
            refreshToken = credentials.refreshToken,
            idToken = credentials.idToken,
            expiresAtMillis = credentials.expiresAt?.time,
            profile = AccountProfile.sanitized(user.name, user.email)
        )
    }

    override suspend fun logout() {
        val account = account()
        try {
            WebAuthProvider.logout(account).withScheme(config.scheme).await(hostActivity())
        } catch (error: AuthenticationException) {
            throw classify(error)
        }
    }

    // Hosted browser flows must start from an Activity; the application context throws.
    private fun hostActivity(): Activity = activities.current() ?: run {
        Log.e(TAG, "No foreground activity is available to host the authentication flow")
        throw AuthGatewayException.Failed()
    }

    private fun account(): Auth0 = config.toAccount()

    private fun classify(error: AuthenticationException): AuthGatewayException {
        if (error.isCanceled) {
            Log.i(TAG, "Hosted authentication cancelled by the user")
            return AuthGatewayException.Cancelled()
        }
        Log.w(TAG, "Hosted authentication failed with code ${error.getCode()}")
        return AuthGatewayException.Failed(error)
    }
}

// Validated per use so a missing or malformed tenant fails loudly at the operation, never at startup.
internal fun Auth0Config.toAccount(): Auth0 {
    if (domain.isBlank() || clientId.isBlank()) {
        val message = "Auth0 is not configured: set AUTH0_DOMAIN and AUTH0_CLIENT_ID in android/local.properties"
        Log.e(TAG, message)
        throw AuthGatewayException.NotConfigured(message)
    }
    if (!DOMAIN_PATTERN.matches(domain)) {
        val message = "AUTH0_DOMAIN must be a bare host name without scheme or path"
        Log.e(TAG, message)
        throw AuthGatewayException.NotConfigured(message)
    }
    return Auth0(clientId, domain)
}
