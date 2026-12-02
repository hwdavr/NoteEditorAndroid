package com.example.notesapp

import com.example.notesapp.data.auth.local.SessionStore
import com.example.notesapp.data.auth.remote.Auth0Gateway
import com.example.notesapp.data.auth.repository.DefaultSessionRepository
import com.example.notesapp.domain.auth.model.AccountProfile
import com.example.notesapp.domain.auth.model.Session
import com.example.notesapp.domain.auth.model.SessionState
import com.example.notesapp.domain.auth.model.SignInResult
import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Drives the shipping DefaultSessionRepository with the hosted-result and token-grant contracts from sharedContracts.
// Robolectric supplies android.util.Log to the production repository; the JVM android.jar stub throws.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AuthSessionIntegrationTest {
    private class ScriptedGateway(private val session: Session) : Auth0Gateway {
        override suspend fun login(): Session = session

        override suspend fun logout() = Unit
    }

    private class MemorySessionStore : SessionStore {
        var current: Session? = null

        override suspend fun read(): Session? = current

        override suspend fun write(session: Session) {
            current = session
        }

        override suspend fun clear() {
            current = null
        }
    }

    @Test
    fun testAuthenticationReadTheActiveAccountProfile() {
        val authorization = scenario("auth0-authorization.json")
        val grants = scenario("auth0-token-grants.json")
        val hosted = authorization.getJSONObject("cases").getJSONObject("callbackSuccess")
        assertEquals("success", hosted.getString("hostedResult"))
        val grant = grants.getJSONObject("cases").getJSONObject(hosted.getString("grant"))
        val tokens = grant.getJSONObject("tokens")
        val claims = grant.getJSONObject("profile")
        val name = claims.getString("name")
        val email = claims.getString("email")
        val session = Session(
            subject = grant.getString("subject"),
            generation = 0L,
            accessToken = tokens.getString("accessToken"),
            refreshToken = tokens.getString("refreshToken"),
            idToken = tokens.getString("idToken"),
            expiresAtMillis = null,
            profile = AccountProfile.sanitized(name, email)
        )
        val store = MemorySessionStore()
        val repository = DefaultSessionRepository(ScriptedGateway(session), store, ScriptedAuth0Renewer())

        runBlocking {
            repository.restore()
            assertEquals(SignInResult.SUCCESS, repository.signIn())
        }

        val signedIn = repository.state.value as SessionState.SignedIn
        assertEquals(AccountProfile(name, email), signedIn.profile)
        assertEquals(AccountProfile(name, email), store.current?.profile)
        assertFalse("token-bearing session must not print profile values", session.toString().contains(email))
        assertTrue(session.toString().contains("generation=") && !session.toString().contains(name))
    }

    private fun scenario(name: String): JSONObject {
        // Gradle runs unit tests from android/app; the shared contracts live two levels up at the repository root.
        return JSONObject(File("../../sharedContracts/test-scenarios/$name").readText())
    }
}
