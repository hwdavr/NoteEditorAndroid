package com.example.notesapp.data.auth.repository

import android.util.Log
import com.example.notesapp.data.auth.local.SessionStore
import com.example.notesapp.data.auth.remote.Auth0Gateway
import com.example.notesapp.data.auth.remote.AuthGatewayException
import com.example.notesapp.domain.auth.model.Session
import com.example.notesapp.domain.auth.model.SessionState
import com.example.notesapp.domain.auth.model.SignInResult
import com.example.notesapp.domain.auth.model.SignOutResult
import com.example.notesapp.domain.auth.model.SignOutStatus
import com.example.notesapp.domain.auth.repository.SessionRepository
import java.io.IOException
import java.security.GeneralSecurityException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val TAG = "NotesApp/SessionRepository"

// App-scoped owner of the single session. `stateLock` serializes persistence and state publication;
// `attemptLock` admits one hosted browser operation (sign-in or sign-out) at a time.
@Singleton
class DefaultSessionRepository @Inject constructor(
    private val gateway: Auth0Gateway,
    private val store: SessionStore
) : SessionRepository {
    private val mutableState = MutableStateFlow<SessionState>(SessionState.Restoring)
    private val stateLock = Mutex()
    private val attemptLock = Mutex()
    private var restored = false
    private var generation = 0L

    override val state: StateFlow<SessionState> = mutableState.asStateFlow()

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
        mutableState.value = SessionState.SignedOut()
        Log.i(TAG, "Signed out; generation $signedOutGeneration cleared")
        return SignOutResult.SUCCESS
    }

    override suspend fun expire(generation: Long) {
        stateLock.withLock {
            if (!isCurrent(generation)) return
            try {
                store.clear()
            } catch (error: IOException) {
                Log.e(TAG, "Could not clear the rejected session: ${error.javaClass.simpleName}")
            }
            mutableState.value = SessionState.SignedOut(sessionExpired = true)
            Log.i(TAG, "Session generation $generation expired")
        }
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
}
