package com.example.notesapp

import com.auth0.android.authentication.AuthenticationException
import com.example.notesapp.data.auth.remote.Auth0Config
import com.example.notesapp.data.auth.remote.Auth0RefreshTokenRenewer
import com.example.notesapp.data.auth.remote.RenewalException
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Status classification of the shipping refresh grant. The renew() network call needs the hosted Auth0 HTTPS endpoint,
// which a loopback test cannot reach, so only the private classify seam is exercised here. Blank-token omission
// inside renew() is not covered by this class.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Auth0RefreshTokenRenewerClassificationTest {
    private val renewer = Auth0RefreshTokenRenewer(
        Auth0Config(domain = "example.test", clientId = "fixture-client", audience = "", scheme = "notesapp")
    )

    private fun classify(statusCode: Int): RenewalException {
        val method = Auth0RefreshTokenRenewer::class.java
            .getDeclaredMethod("classify", AuthenticationException::class.java)
        method.isAccessible = true
        val error = AuthenticationException(mapOf<String, Any>("error" to "invalid_grant"), statusCode)
        return method.invoke(renewer, error) as RenewalException
    }

    @Test
    fun testAuthenticationTreatsStatus400To403AsDefinitiveRejection() {
        for (status in 400..403) {
            assertTrue("HTTP $status must end the session", classify(status) is RenewalException.Rejected)
        }
    }

    @Test
    fun testAuthenticationTreatsOtherFailuresAsTemporary() {
        for (status in listOf(404, 429, 500, 503)) {
            assertTrue("HTTP $status must keep the session", classify(status) is RenewalException.Temporary)
        }
    }
}
