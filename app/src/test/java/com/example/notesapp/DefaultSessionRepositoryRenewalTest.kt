package com.example.notesapp

import com.example.notesapp.data.auth.local.SessionStore
import com.example.notesapp.data.auth.remote.Auth0Gateway
import com.example.notesapp.data.auth.remote.AuthGatewayException
import com.example.notesapp.data.auth.remote.RenewalException
import com.example.notesapp.data.auth.remote.RenewedCredentials
import com.example.notesapp.data.auth.repository.DefaultSessionRepository
import com.example.notesapp.domain.auth.model.AccountProfile
import com.example.notesapp.domain.auth.model.Session
import com.example.notesapp.domain.auth.model.SessionState
import com.example.notesapp.domain.auth.model.SignOutResult
import com.example.notesapp.domain.auth.model.SignOutStatus
import com.example.notesapp.domain.auth.repository.AccessSnapshot
import com.example.notesapp.domain.auth.repository.RenewalResult
import java.io.IOException
import java.security.GeneralSecurityException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Renewal and expiry branches of the shipping session repository. Each case drives one outcome of the refresh seam
// and checks what is persisted and what the signed-in state reports afterwards.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DefaultSessionRepositoryRenewalTest {
    private class ScriptedGateway : Auth0Gateway {
        var logoutBehavior: suspend () -> Unit = {}

        override suspend fun login(): Session = throw AuthGatewayException.Failed()

        override suspend fun logout() = logoutBehavior()
    }

    private class MemoryStore(var current: Session? = null) : SessionStore {
        var writeError: Throwable? = null
        var clearError: Throwable? = null

        override suspend fun read(): Session? = current

        override suspend fun write(session: Session) {
            writeError?.let { throw it }
            current = session
        }

        override suspend fun clear() {
            clearError?.let { throw it }
            current = null
        }
    }

    private fun seeded(refreshToken: String? = "fixture-refresh-account-one") = Session(
        subject = "fixture|account-one",
        generation = 0L,
        accessToken = "fixture-access-account-one",
        refreshToken = refreshToken,
        idToken = "fixture-id-account-one",
        expiresAtMillis = null,
        profile = AccountProfile.sanitized("Test Account", "account.one@example.test")
    )

    private fun restored(
        store: MemoryStore,
        renewer: ScriptedAuth0Renewer
    ): Pair<DefaultSessionRepository, AccessSnapshot> {
        val repository = DefaultSessionRepository(ScriptedGateway(), store, renewer)
        runBlocking { repository.restore() }
        return repository to checkNotNull(repository.currentAccess())
    }

    @Test
    fun testRenewWithoutARefreshTokenRequiresSignIn() {
        val store = MemoryStore(seeded(refreshToken = null))
        val renewer = ScriptedAuth0Renewer()
        val (repository, access) = restored(store, renewer)

        assertEquals(RenewalResult.SignInRequired, runBlocking { repository.renew(access) })
        assertEquals(0, renewer.calls.get())
        assertEquals(SessionState.SignedOut(sessionExpired = true), repository.state.value)
        assertNull(store.current)
    }

    @Test
    fun testRenewalRejectedRequiresSignInAndClearsTheSession() {
        val store = MemoryStore(seeded())
        val renewer = ScriptedAuth0Renewer { throw RenewalException.Rejected() }
        val (repository, access) = restored(store, renewer)

        assertEquals(RenewalResult.SignInRequired, runBlocking { repository.renew(access) })
        assertEquals(1, renewer.calls.get())
        assertEquals(SessionState.SignedOut(sessionExpired = true), repository.state.value)
        assertNull(store.current)
    }

    @Test
    fun testTemporaryRenewalFailureKeepsTheStoredCredentials() {
        val store = MemoryStore(seeded())
        val renewer = ScriptedAuth0Renewer { throw RenewalException.Temporary() }
        val (repository, access) = restored(store, renewer)

        assertEquals(RenewalResult.Unavailable, runBlocking { repository.renew(access) })
        assertTrue(repository.state.value is SessionState.SignedIn)
        assertEquals("fixture-refresh-account-one", store.current?.refreshToken)
        assertEquals(access, repository.currentAccess())
    }

    @Test
    fun testRenewalCannotStartIsTreatedAsTemporary() {
        val store = MemoryStore(seeded())
        val renewer = ScriptedAuth0Renewer { throw AuthGatewayException.NotConfigured("AUTH0_DOMAIN is blank") }
        val (repository, access) = restored(store, renewer)

        assertEquals(RenewalResult.Unavailable, runBlocking { repository.renew(access) })
        assertTrue(repository.state.value is SessionState.SignedIn)
    }

    @Test
    fun testRenewalCommitsRotatedCredentialsBeforeReturning() {
        val store = MemoryStore(seeded())
        val renewer = ScriptedAuth0Renewer {
            RenewedCredentials(
                accessToken = "fixture-access-renewed-account-one",
                refreshToken = "fixture-refresh-rotated-account-one",
                idToken = "fixture-id-rotated-account-one",
                expiresAtMillis = 1_234L
            )
        }
        val (repository, access) = restored(store, renewer)

        val result = runBlocking { repository.renew(access) }

        assertEquals(RenewalResult.Renewed(AccessSnapshot(1L, "fixture-access-renewed-account-one")), result)
        assertEquals("fixture-refresh-rotated-account-one", store.current?.refreshToken)
        assertEquals("fixture-id-rotated-account-one", store.current?.idToken)
        assertEquals(1_234L, store.current?.expiresAtMillis)
        assertEquals("fixture-access-renewed-account-one", repository.currentAccess()?.accessToken)
    }

    @Test
    fun testRenewalPersistenceFailureKeepsThePriorCredentials() {
        val store = MemoryStore(seeded())
        val renewer = ScriptedAuth0Renewer {
            RenewedCredentials("fixture-access-renewed-account-one", null, null, null)
        }
        val (repository, access) = restored(store, renewer)
        store.writeError = IOException("disk full")

        assertEquals(RenewalResult.Unavailable, runBlocking { repository.renew(access) })
        assertEquals(access, repository.currentAccess())
        assertEquals("fixture-access-account-one", store.current?.accessToken)
    }

    @Test
    fun testRenewalEncryptionFailureKeepsThePriorCredentials() {
        val store = MemoryStore(seeded())
        val renewer = ScriptedAuth0Renewer {
            RenewedCredentials("fixture-access-renewed-account-one", null, null, null)
        }
        val (repository, access) = restored(store, renewer)
        store.writeError = GeneralSecurityException("keystore unavailable")

        assertEquals(RenewalResult.Unavailable, runBlocking { repository.renew(access) })
        assertEquals(access, repository.currentAccess())
    }

    @Test
    fun testRenewalAfterSignOutEndsWithoutRetry() {
        val store = MemoryStore(seeded())
        val renewer = ScriptedAuth0Renewer()
        val (repository, access) = restored(store, renewer)
        assertEquals(SignOutResult.SUCCESS, runBlocking { repository.signOut() })

        assertEquals(RenewalResult.SessionEnded, runBlocking { repository.renew(access) })
        assertEquals(0, renewer.calls.get())
    }

    @Test
    fun testRenewalAlreadyCommittedByAnEarlierCallReusesTheNewerCredential() {
        val store = MemoryStore(seeded())
        val renewer = ScriptedAuth0Renewer {
            RenewedCredentials("fixture-access-renewed-account-one", null, null, null)
        }
        val (repository, access) = restored(store, renewer)
        runBlocking { repository.renew(access) }

        val again = runBlocking { repository.renew(access) }

        assertEquals(RenewalResult.Renewed(AccessSnapshot(1L, "fixture-access-renewed-account-one")), again)
        assertEquals(1, renewer.calls.get())
    }

    @Test
    fun testRejectEndsOnlyTheMatchingCredential() {
        val store = MemoryStore(seeded())
        val (repository, access) = restored(store, ScriptedAuth0Renewer())

        runBlocking { repository.reject(AccessSnapshot(1L, "fixture-access-some-other")) }
        assertTrue(repository.state.value is SessionState.SignedIn)

        runBlocking { repository.reject(access) }
        assertEquals(SessionState.SignedOut(sessionExpired = true), repository.state.value)
        assertNull(store.current)
    }

    @Test
    fun testExpireIgnoresAnotherGeneration() {
        val store = MemoryStore(seeded())
        val (repository, _) = restored(store, ScriptedAuth0Renewer())

        runBlocking { repository.expire(99L) }
        assertTrue(repository.state.value is SessionState.SignedIn)
    }

    @Test
    fun testExpireStillEndsTheSessionWhenTheStoreCannotClear() {
        val store = MemoryStore(seeded())
        val (repository, _) = restored(store, ScriptedAuth0Renewer())
        store.clearError = IOException("clear refused")

        runBlocking { repository.expire(1L) }
        assertEquals(SessionState.SignedOut(sessionExpired = true), repository.state.value)
    }

    @Test
    fun testSignOutClearFailureMarksTheSessionAsFailed() {
        val store = MemoryStore(seeded())
        val (repository, _) = restored(store, ScriptedAuth0Renewer())
        store.clearError = IOException("clear refused")

        assertEquals(SignOutResult.FAILED, runBlocking { repository.signOut() })
        val state = repository.state.value as SessionState.SignedIn
        assertEquals(SignOutStatus.FAILED, state.signOut)
    }

    @Test
    fun testRestoreRunsOnlyOnce() {
        val store = MemoryStore(seeded())
        val repository = DefaultSessionRepository(ScriptedGateway(), store, ScriptedAuth0Renewer())
        runBlocking { repository.restore() }
        store.current = null

        runBlocking { repository.restore() }

        assertEquals(1L, (repository.state.value as SessionState.SignedIn).generation)
    }
}
