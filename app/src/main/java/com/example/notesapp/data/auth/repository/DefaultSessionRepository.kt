package com.example.notesapp.data.auth.repository

import android.util.Log
import com.example.notesapp.data.auth.local.SessionStore
import com.example.notesapp.data.auth.remote.Auth0Gateway
import com.example.notesapp.data.auth.remote.Auth0TokenRenewer
import com.example.notesapp.data.auth.remote.AuthGatewayException
import com.example.notesapp.data.auth.remote.RenewalException
import com.example.notesapp.data.auth.remote.RenewedCredentials
import com.example.notesapp.domain.auth.model.Session
import com.example.notesapp.domain.auth.model.SessionState
import com.example.notesapp.domain.auth.model.SignInResult
import com.example.notesapp.domain.auth.model.SignOutResult
import com.example.notesapp.domain.auth.model.SignOutStatus
import com.example.notesapp.domain.auth.repository.AccessSnapshot
import com.example.notesapp.domain.auth.repository.ProtectedRequestSession
import com.example.notesapp.domain.auth.repository.RenewalResult
import com.example.notesapp.domain.auth.repository.SessionRepository
import com.example.notesapp.domain.notes.editor.DraftAccountIdentity
import com.example.notesapp.domain.notes.editor.VerifiedDraftAccount
import java.io.IOException
import java.security.GeneralSecurityException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val TAG = "NotesApp/SessionRepository"

// App-scoped owner of the single session. `stateLock` serializes persistence and state publication;
// `attemptLock` admits one hosted browser operation (sign-in or sign-out) at a time. Renewal of the active
// credential is shared per generation: concurrent rejected requests await one in-flight refresh.
@Singleton
class DefaultSessionRepository @Inject constructor(
    private val gateway: Auth0Gateway,
    private val store: SessionStore,
    private val renewer: Auth0TokenRenewer
) : SessionRepository, ProtectedRequestSession, VerifiedDraftAccount {
    private val mutableState = MutableStateFlow<SessionState>(SessionState.Restoring)
    private val mutableDraftIdentity = MutableStateFlow<DraftAccountIdentity?>(null)
    private val stateLock = Mutex()
    private val attemptLock = Mutex()
    private var restored = false
    private var generation = 0L
    private val renewalScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var renewal: Deferred<RenewalResult>? = null

    @Volatile
    private var active: Session? = null

    override val state: StateFlow<SessionState> = mutableState.asStateFlow()
    override val identityChanges: StateFlow<DraftAccountIdentity?> = mutableDraftIdentity.asStateFlow()

    override fun currentIdentity(): DraftAccountIdentity? = active?.let {
        DraftAccountIdentity(it.subject, it.generation)
    }

    override suspend fun restore() {
        stateLock.withLock {
            if (restored) return
            restored = true
            val saved = store.read()
            if (saved == null) {
                Log.i(TAG, "No saved session; showing onboarding")
                mutableState.value = SessionState.SignedOut()
            } else {
                val session = saved.copy(generation = ++generation)
                setActive(session)
                Log.i(TAG, "Saved session restored for generation ${session.generation}")
                mutableState.value = signedIn(session)
            }
        }
    }

    override suspend fun signIn(): SignInResult {
        if (mutableState.value !is SessionState.SignedOut) return SignInResult.BUSY
        if (!attemptLock.tryLock()) return SignInResult.BUSY
        try {
            val authenticated = try {
                gateway.login()
            } catch (error: AuthGatewayException.Cancelled) {
                Log.i(TAG, "Sign-in ended: ${error.message}")
                return SignInResult.CANCELLED
            } catch (error: AuthGatewayException) {
                Log.w(TAG, "Sign-in failed: ${error.javaClass.simpleName}")
                return SignInResult.FAILED
            }
            return stateLock.withLock { commitSignIn(authenticated) }
        } finally {
            attemptLock.unlock()
        }
    }

    // Commits the complete encrypted record before the signed-in state replaces onboarding.
    private suspend fun commitSignIn(authenticated: Session): SignInResult {
        val session = authenticated.copy(generation = generation + 1)
        try {
            store.write(session)
        } catch (error: IOException) {
            Log.e(TAG, "Could not persist the new session: ${error.javaClass.simpleName}")
            return SignInResult.FAILED
        } catch (error: GeneralSecurityException) {
            Log.e(TAG, "Could not encrypt the new session: ${error.javaClass.simpleName}")
            return SignInResult.FAILED
        }
        generation = session.generation
        setActive(session)
        mutableState.value = signedIn(session)
        Log.i(TAG, "Signed in; generation ${session.generation}")
        return SignInResult.SUCCESS
    }

    override suspend fun signOut(): SignOutResult {
        val active = mutableState.value as? SessionState.SignedIn ?: return SignOutResult.NOT_SIGNED_IN
        if (!attemptLock.tryLock()) return SignOutResult.BUSY
        try {
            stateLock.withLock {
                if (!isCurrent(active.generation)) return SignOutResult.NOT_SIGNED_IN
                mutableState.value = active.copy(signOut = SignOutStatus.PENDING)
            }
            try {
                gateway.logout()
            } catch (error: AuthGatewayException) {
                Log.w(TAG, "Sign-out did not complete: ${error.javaClass.simpleName}")
                markSignOutFailed(active.generation)
                return SignOutResult.FAILED
            }
            return stateLock.withLock { finishSignOut(active.generation) }
        } finally {
            attemptLock.unlock()
        }
    }

    // Local credentials are removed only after the hosted browser session has been cleared.
    private suspend fun finishSignOut(signedOutGeneration: Long): SignOutResult {
        if (!isCurrent(signedOutGeneration)) return SignOutResult.NOT_SIGNED_IN
        try {
            store.clear()
        } catch (error: IOException) {
            Log.e(TAG, "Could not clear the stored session: ${error.javaClass.simpleName}")
            signedInState(signedOutGeneration)?.let { mutableState.value = it.copy(signOut = SignOutStatus.FAILED) }
            return SignOutResult.FAILED
        }
        setActive(null)
        mutableState.value = SessionState.SignedOut()
        Log.i(TAG, "Signed out; generation $signedOutGeneration cleared")
        return SignOutResult.SUCCESS
    }

    override suspend fun expire(generation: Long) {
        stateLock.withLock { expireLocked(generation) }
    }

    private suspend fun expireLocked(generation: Long) {
        if (!isCurrent(generation)) return
        try {
            store.clear()
        } catch (error: IOException) {
            Log.e(TAG, "Could not clear the rejected session: ${error.javaClass.simpleName}")
        }
        setActive(null)
        mutableState.value = SessionState.SignedOut(sessionExpired = true)
        Log.i(TAG, "Session generation $generation expired")
    }

    override fun currentAccess(): AccessSnapshot? = active?.let { AccessSnapshot(it.generation, it.accessToken) }

    override suspend fun renew(rejected: AccessSnapshot): RenewalResult {
        val inFlight = stateLock.withLock {
            val current = active
            if (current == null || current.generation != rejected.generation) return RenewalResult.SessionEnded
            // An earlier renewal already committed a newer credential for this session: reuse it.
            if (current.accessToken != rejected.accessToken) {
                return RenewalResult.Renewed(AccessSnapshot(current.generation, current.accessToken))
            }
            renewal ?: renewalScope.async { renewCurrent(current) }.also { renewal = it }
        }
        return inFlight.await()
    }

    override suspend fun reject(rejected: AccessSnapshot) {
        stateLock.withLock {
            val current = active ?: return
            if (current.generation != rejected.generation || current.accessToken != rejected.accessToken) return
            expireLocked(current.generation)
        }
    }

    private suspend fun renewCurrent(current: Session): RenewalResult {
        try {
            val refreshToken = current.refreshToken
            if (refreshToken.isNullOrBlank()) {
                Log.w(TAG, "No refresh token for generation ${current.generation}; sign-in is required")
                return endRejected(current)
            }
            return when (val fetched = fetchRenewal(refreshToken, current.generation)) {
                is Fetched.Credentials -> stateLock.withLock { commitRenewal(current, fetched.value) }
                Fetched.Rejected -> endRejected(current)
                Fetched.Temporary -> RenewalResult.Unavailable
            }
        } finally {
            stateLock.withLock { renewal = null }
        }
    }

    private suspend fun fetchRenewal(refreshToken: String, forGeneration: Long): Fetched = try {
        Fetched.Credentials(renewer.renew(refreshToken))
    } catch (error: RenewalException.Rejected) {
        Log.w(TAG, "Renewal rejected for generation $forGeneration: ${error.javaClass.simpleName}")
        Fetched.Rejected
    } catch (error: RenewalException.Temporary) {
        Log.w(TAG, "Renewal failed temporarily for generation $forGeneration: ${error.javaClass.simpleName}")
        Fetched.Temporary
    } catch (error: AuthGatewayException) {
        Log.w(TAG, "Renewal could not start: ${error.javaClass.simpleName}")
        Fetched.Temporary
    }

    private sealed interface Fetched {
        data class Credentials(val value: RenewedCredentials) : Fetched

        data object Rejected : Fetched

        data object Temporary : Fetched
    }

    // Saves the renewed credential before any retry; a session ended meanwhile is left untouched.
    private suspend fun commitRenewal(rejected: Session, renewed: RenewedCredentials): RenewalResult {
        val current = active
        if (current == null || current.generation != rejected.generation) return RenewalResult.SessionEnded
        val updated = current.copy(
            accessToken = renewed.accessToken,
            refreshToken = renewed.refreshToken ?: current.refreshToken,
            idToken = renewed.idToken ?: current.idToken,
            expiresAtMillis = renewed.expiresAtMillis ?: current.expiresAtMillis
        )
        if (!persist(updated)) return RenewalResult.Unavailable
        setActive(updated)
        Log.i(TAG, "Renewed credentials committed for generation ${updated.generation}")
        return RenewalResult.Renewed(AccessSnapshot(updated.generation, updated.accessToken))
    }

    private suspend fun persist(session: Session): Boolean = try {
        store.write(session)
        true
    } catch (error: IOException) {
        Log.e(TAG, "Could not persist renewed credentials: ${error.javaClass.simpleName}")
        false
    } catch (error: GeneralSecurityException) {
        Log.e(TAG, "Could not encrypt renewed credentials: ${error.javaClass.simpleName}")
        false
    }

    private suspend fun endRejected(rejected: Session): RenewalResult = stateLock.withLock {
        val current = active
        if (current == null || current.generation != rejected.generation) return RenewalResult.SessionEnded
        if (current.accessToken != rejected.accessToken) {
            return RenewalResult.Renewed(AccessSnapshot(current.generation, current.accessToken))
        }
        expireLocked(current.generation)
        RenewalResult.SignInRequired
    }

    private suspend fun markSignOutFailed(signedOutGeneration: Long) {
        stateLock.withLock {
            val active = signedInState(signedOutGeneration) ?: return
            mutableState.value = active.copy(signOut = SignOutStatus.FAILED)
        }
    }

    private fun signedInState(expected: Long): SessionState.SignedIn? =
        (mutableState.value as? SessionState.SignedIn)?.takeIf { it.generation == expected }

    private fun isCurrent(expected: Long): Boolean = signedInState(expected) != null

    private fun signedIn(session: Session) = SessionState.SignedIn(session.generation, session.profile)

    private fun setActive(session: Session?) {
        active = session
        mutableDraftIdentity.value = session?.let { DraftAccountIdentity(it.subject, it.generation) }
    }
}
