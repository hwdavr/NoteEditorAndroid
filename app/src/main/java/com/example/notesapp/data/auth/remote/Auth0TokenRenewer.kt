package com.example.notesapp.data.auth.remote

import android.util.Log
import com.auth0.android.authentication.AuthenticationAPIClient
import com.auth0.android.authentication.AuthenticationException
import javax.inject.Inject

private const val TAG = "NotesApp/Auth0Renewer"
private const val STATUS_BAD_REQUEST = 400
private const val STATUS_FORBIDDEN = 403

// Credentials returned by a refresh grant; blank optional values mean the provider omitted them.
data class RenewedCredentials(
    val accessToken: String,
    val refreshToken: String?,
    val idToken: String?,
    val expiresAtMillis: Long?
) {
    override fun toString(): String = "RenewedCredentials()"
}

sealed class RenewalException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    // The provider definitively refused the refresh credential.
    class Rejected(cause: Throwable? = null) : RenewalException("Renewal was rejected", cause)

    // Connectivity, throttling or provider outage: the credential may still be valid.
    class Temporary(cause: Throwable? = null) : RenewalException("Renewal failed temporarily", cause)
}

interface Auth0TokenRenewer {
    @Throws(RenewalException::class, AuthGatewayException::class)
    suspend fun renew(refreshToken: String): RenewedCredentials
}

class Auth0RefreshTokenRenewer @Inject constructor(private val config: Auth0Config) : Auth0TokenRenewer {
    override suspend fun renew(refreshToken: String): RenewedCredentials {
        val client = AuthenticationAPIClient(config.toAccount())
        val credentials = try {
            client.renewAuth(refreshToken).await()
        } catch (error: AuthenticationException) {
            throw classify(error)
        }
        return RenewedCredentials(
            accessToken = credentials.accessToken,
            refreshToken = credentials.refreshToken?.takeIf { it.isNotBlank() },
            idToken = credentials.idToken.takeIf { it.isNotBlank() },
            expiresAtMillis = credentials.expiresAt?.time
        )
    }

    private fun classify(error: AuthenticationException): RenewalException {
        val status = error.statusCode
        if (!error.isNetworkError && status in STATUS_BAD_REQUEST..STATUS_FORBIDDEN) {
            Log.w(TAG, "Refresh grant rejected with HTTP $status")
            return RenewalException.Rejected(error)
        }
        Log.w(TAG, "Refresh grant did not complete: status $status, network ${error.isNetworkError}")
        return RenewalException.Temporary(error)
    }
}
