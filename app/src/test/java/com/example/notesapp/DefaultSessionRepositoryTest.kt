package com.example.notesapp

import com.example.notesapp.data.auth.local.SessionStore
import com.example.notesapp.data.auth.remote.Auth0Gateway
import com.example.notesapp.data.auth.remote.AuthGatewayException
import com.example.notesapp.data.auth.repository.DefaultSessionRepository
import com.example.notesapp.domain.auth.model.AccountProfile
import com.example.notesapp.domain.auth.model.Session
import com.example.notesapp.domain.auth.model.SessionState
import com.example.notesapp.domain.auth.model.SignInResult
import com.example.notesapp.domain.auth.model.SignOutResult
import com.example.notesapp.domain.auth.model.SignOutStatus
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Branch coverage for the shipping session lifecycle: restore, sign-in and sign-out outcomes, and expiry.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DefaultSessionRepositoryTest {
    private class ScriptedGateway : Auth0Gateway {
        var loginBehavior: suspend () -> Session = { throw AuthGatewayException.Failed() }
        var logoutBehavior: suspend () -> Unit = {}

        override suspend fun login(): Session = loginBehavior()

        override suspend fun logout() = logoutBehavior()
    }

    private class MemoryStore(var failWrite: Boolean = false, var failClear: Boolean = false) : SessionStore {
        var current: Session? = null

        override suspend fun read(): Session? = current

        override suspend fun write(session: Session) {
            if (failWrite) throw IOException("write refused")
            current = session
        }

        override suspend fun clear() {
            if (failClear) throw IOException("clear refused")
            current = null
        }
    }

    private fun session(name: String?, email: String?) = Session(
        subject = "fixture|repository",
        generation = 0L,
        accessToken = "fixture-access-repository",
        refreshToken = null,
        idToken = null,
        expiresAtMillis = null,
        profile = AccountProfile.sanitized(name, email)
    )

    @Test
    fun testRestoreWithoutSavedSessionShowsOnboarding() = runBlocking {
        val repository = DefaultSessionRepository(ScriptedGateway(), MemoryStore(), ScriptedAuth0Renewer())
        repository.restore()
        assertEquals(SessionState.SignedOut(), repository.state.value)
    }

    @Test
    fun testRestoreWithSavedSessionOpensTheAccount() = runBlocking {
        val store = MemoryStore().apply { current = session("Saved Account", "saved@example.test") }
        val repository = DefaultSessionRepository(ScriptedGateway(), store, ScriptedAuth0Renewer())
        repository.restore()
        val restored = repository.state.value as SessionState.SignedIn
        assertEquals(1L, restored.generation)
        assertEquals(AccountProfile("Saved Account", "saved@example.test"), restored.profile)
    }

    @Test
    fun testSignInCancelledLeavesOnboardingWithoutSession() = runBlocking {
        val gateway = ScriptedGateway().apply { loginBehavior = { throw AuthGatewayException.Cancelled() } }
        val store = MemoryStore()
        val repository = DefaultSessionRepository(gateway, store, ScriptedAuth0Renewer())
        repository.restore()
        assertEquals(SignInResult.CANCELLED, repository.signIn())
        assertEquals(SessionState.SignedOut(), repository.state.value)
        assertNull(store.current)
    }

    @Test
    fun testSignInFailureReportsFailedAndKeepsOnboarding() = runBlocking {
        val gateway = ScriptedGateway().apply { loginBehavior = { throw AuthGatewayException.Failed() } }
        val repository = DefaultSessionRepository(gateway, MemoryStore(), ScriptedAuth0Renewer())
        repository.restore()
        assertEquals(SignInResult.FAILED, repository.signIn())
        assertEquals(SessionState.SignedOut(), repository.state.value)
    }

    @Test
    fun testSignInWhenPersistenceFailsDoesNotPublishASession() = runBlocking {
        val gateway = ScriptedGateway().apply { loginBehavior = { session("Unsaved", null) } }
        val store = MemoryStore(failWrite = true)
        val repository = DefaultSessionRepository(gateway, store, ScriptedAuth0Renewer())
        repository.restore()
        assertEquals(SignInResult.FAILED, repository.signIn())
        assertEquals(SessionState.SignedOut(), repository.state.value)
        assertNull(store.current)
    }

    @Test
    fun testSignInWhileSignedInIsBusy() = runBlocking {
        val store = MemoryStore().apply { current = session("Active", null) }
        val repository = DefaultSessionRepository(ScriptedGateway(), store, ScriptedAuth0Renewer())
        repository.restore()
        assertEquals(SignInResult.BUSY, repository.signIn())
    }

    @Test
    fun testSignOutClearsTheStoreAndReturnsToOnboarding() = runBlocking {
        val store = MemoryStore().apply { current = session("Leaving", null) }
        val repository = DefaultSessionRepository(ScriptedGateway(), store, ScriptedAuth0Renewer())
        repository.restore()
        assertEquals(SignOutResult.SUCCESS, repository.signOut())
        assertEquals(SessionState.SignedOut(), repository.state.value)
        assertNull(store.current)
    }

    @Test
    fun testSignOutFailureKeepsTheAccountAndMarksTheRowFailed() = runBlocking {
        val gateway = ScriptedGateway().apply { logoutBehavior = { throw AuthGatewayException.Failed() } }
        val store = MemoryStore().apply { current = session("Retained", null) }
        val repository = DefaultSessionRepository(gateway, store, ScriptedAuth0Renewer())
        repository.restore()
        assertEquals(SignOutResult.FAILED, repository.signOut())
        val retained = repository.state.value as SessionState.SignedIn
        assertEquals(SignOutStatus.FAILED, retained.signOut)
        assertEquals(AccountProfile("Retained", null), retained.profile)
    }

    @Test
    fun testSignOutWhenStoreCannotClearReportsFailed() = runBlocking {
        val store = MemoryStore(failClear = true).apply { current = session("Stuck", null) }
        val repository = DefaultSessionRepository(ScriptedGateway(), store, ScriptedAuth0Renewer())
        repository.restore()
        assertEquals(SignOutResult.FAILED, repository.signOut())
        assertEquals(SignOutStatus.FAILED, (repository.state.value as SessionState.SignedIn).signOut)
    }

    @Test
    fun testSignOutWithoutSessionReportsNotSignedIn() = runBlocking {
        val repository = DefaultSessionRepository(ScriptedGateway(), MemoryStore(), ScriptedAuth0Renewer())
        repository.restore()
        assertEquals(SignOutResult.NOT_SIGNED_IN, repository.signOut())
    }

    @Test
    fun testExpireRemovesTheCurrentGenerationOnly() = runBlocking {
        val store = MemoryStore().apply { current = session("Expiring", null) }
        val repository = DefaultSessionRepository(ScriptedGateway(), store, ScriptedAuth0Renewer())
        repository.restore()
        repository.expire(generation = 99L)
        assertEquals(SessionState.SignedIn(1L, AccountProfile("Expiring", null)), repository.state.value)
        repository.expire(generation = 1L)
        assertEquals(SessionState.SignedOut(sessionExpired = true), repository.state.value)
        assertNull(store.current)
    }
}
