package com.example.notesapp

import com.example.notesapp.domain.auth.model.AccountProfile
import com.example.notesapp.domain.auth.model.SessionState
import com.example.notesapp.domain.auth.model.SignInResult
import com.example.notesapp.domain.auth.model.SignOutResult
import com.example.notesapp.domain.auth.model.SignOutStatus
import com.example.notesapp.domain.auth.repository.SessionRepository
import com.example.notesapp.ui.auth.viewmodel.AuthViewModel
import com.example.notesapp.ui.auth.viewmodel.OnboardingStatus
import com.example.notesapp.ui.auth.viewmodel.SignOutUiStatus
import com.example.notesapp.ui.navigation.AppScreen
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelTest {
    private class FakeSessionRepository : SessionRepository {
        val mutableState = MutableStateFlow<SessionState>(SessionState.Restoring)
        var pendingSignIn = CompletableDeferred<SignInResult>()
        var signInCalls = 0
        var signOutCalls = 0

        override val state: StateFlow<SessionState> = mutableState

        override suspend fun restore() {
            mutableState.value = SessionState.SignedOut()
        }

        override suspend fun signIn(): SignInResult {
            signInCalls++
            return pendingSignIn.await()
        }

        override suspend fun signOut(): SignOutResult {
            signOutCalls++
            return SignOutResult.SUCCESS
        }

        override suspend fun expire(generation: Long) = Unit
    }

    private lateinit var repository: FakeSessionRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        repository = FakeSessionRepository()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun restoringWithoutASessionShowsOnboarding() {
        val model = AuthViewModel(repository)
        assertEquals(AppScreen.ONBOARDING, model.uiState.value.screen)
        assertEquals(OnboardingStatus.READY, model.uiState.value.onboarding)
    }

    @Test
    fun signInIsPendingUntilTheHostedFlowEndsAndDuplicatesAreIgnored() {
        val model = AuthViewModel(repository)
        model.signIn()
        model.signIn()
        assertEquals(OnboardingStatus.PENDING, model.uiState.value.onboarding)
        assertEquals(1, repository.signInCalls)
    }

    @Test
    fun failedSignInShowsTheRecoverableError() {
        val model = AuthViewModel(repository)
        repository.pendingSignIn.complete(SignInResult.FAILED)
        model.signIn()
        assertEquals(OnboardingStatus.ERROR, model.uiState.value.onboarding)
    }

    @Test
    fun cancelledSignInReturnsToReady() {
        val model = AuthViewModel(repository)
        repository.pendingSignIn.complete(SignInResult.CANCELLED)
        model.signIn()
        assertEquals(OnboardingStatus.READY, model.uiState.value.onboarding)
        assertEquals(AppScreen.ONBOARDING, model.uiState.value.screen)
    }

    @Test
    fun expiredSessionShowsTheSignInAgainMessage() {
        val model = AuthViewModel(repository)
        repository.mutableState.value = SessionState.SignedOut(sessionExpired = true)
        assertEquals(OnboardingStatus.SESSION_EXPIRED, model.uiState.value.onboarding)
    }

    @Test
    fun signedInSessionShowsTheTabsWithTheProfile() {
        val model = AuthViewModel(repository)
        repository.mutableState.value =
            SessionState.SignedIn(2L, AccountProfile("Alex Morgan", "alex.morgan@example.com"))
        val state = model.uiState.value
        assertEquals(AppScreen.SIGNED_IN, state.screen)
        assertEquals("Alex Morgan", state.account.name)
        assertEquals("alex.morgan@example.com", state.account.email)
        assertEquals(2L, state.sessionKey)
    }

    @Test
    fun identicalNameAndEmailAreShownOnce() {
        val model = AuthViewModel(repository)
        val same = "same@example.com"
        repository.mutableState.value = SessionState.SignedIn(1L, AccountProfile(same, same))
        assertEquals("same@example.com", model.uiState.value.account.name)
        assertEquals(null, model.uiState.value.account.email)
    }

    @Test
    fun signOutIsIgnoredWhileItIsPending() {
        val model = AuthViewModel(repository)
        repository.mutableState.value =
            SessionState.SignedIn(1L, AccountProfile(null, null), SignOutStatus.PENDING)
        model.signOut()
        assertEquals(SignOutUiStatus.PENDING, model.uiState.value.account.signOut)
        assertEquals(0, repository.signOutCalls)
    }

    @Test
    fun signOutFromSettingsReachesTheRepository() {
        val model = AuthViewModel(repository)
        repository.mutableState.value = SessionState.SignedIn(1L, AccountProfile(null, null))
        model.signOut()
        assertEquals(1, repository.signOutCalls)
    }
}
