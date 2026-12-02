package com.example.notesapp.ui.auth.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.notesapp.domain.auth.model.AccountProfile
import com.example.notesapp.domain.auth.model.SessionState
import com.example.notesapp.domain.auth.model.SignInResult
import com.example.notesapp.domain.auth.model.SignOutStatus
import com.example.notesapp.domain.auth.repository.SessionRepository
import com.example.notesapp.ui.navigation.AppScreen
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class OnboardingStatus { READY, PENDING, ERROR, SESSION_EXPIRED }

enum class SignOutUiStatus { IDLE, PENDING, FAILED }

// A distinct name and email render as two values; a single or repeated value renders once; none is the generic status.
data class AccountUi(
    val name: String?,
    val email: String?,
    val signOut: SignOutUiStatus
)

data class AuthUiState(
    val screen: AppScreen,
    val onboarding: OnboardingStatus,
    val account: AccountUi,
    val sessionKey: Long
)

private enum class Attempt { IDLE, PENDING, ERROR, CANCELLED }

@HiltViewModel
class AuthViewModel @Inject constructor(private val sessions: SessionRepository) : ViewModel() {
    private val attempt = MutableStateFlow(Attempt.IDLE)

    val uiState: StateFlow<AuthUiState> = combine(sessions.state, attempt) { session, current ->
        mapState(session, current)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, mapState(sessions.state.value, Attempt.IDLE))

    init {
        viewModelScope.launch { sessions.restore() }
    }

    fun signIn() {
        if (uiState.value.screen != AppScreen.ONBOARDING || attempt.value == Attempt.PENDING) return
        attempt.value = Attempt.PENDING
        viewModelScope.launch {
            when (sessions.signIn()) {
                SignInResult.SUCCESS -> attempt.value = Attempt.IDLE
                SignInResult.CANCELLED -> attempt.value = Attempt.CANCELLED
                SignInResult.FAILED -> attempt.value = Attempt.ERROR
                SignInResult.BUSY -> Unit
            }
        }
    }

    fun signOut() {
        val account = uiState.value.account
        if (uiState.value.screen != AppScreen.SIGNED_IN || account.signOut == SignOutUiStatus.PENDING) return
        viewModelScope.launch { sessions.signOut() }
    }

    private fun mapState(session: SessionState, current: Attempt): AuthUiState = when (session) {
        SessionState.Restoring -> AuthUiState(AppScreen.RESTORING, OnboardingStatus.READY, emptyAccount(), 0L)
        is SessionState.SignedOut -> AuthUiState(
            AppScreen.ONBOARDING,
            onboardingStatus(session, current),
            emptyAccount(),
            0L
        )
        is SessionState.SignedIn -> AuthUiState(
            AppScreen.SIGNED_IN,
            OnboardingStatus.READY,
            accountUi(session.profile, session.signOut),
            session.generation
        )
    }

    private fun onboardingStatus(session: SessionState.SignedOut, current: Attempt): OnboardingStatus = when (current) {
        Attempt.PENDING -> OnboardingStatus.PENDING
        Attempt.ERROR -> OnboardingStatus.ERROR
        Attempt.CANCELLED -> OnboardingStatus.READY
        Attempt.IDLE -> if (session.sessionExpired) OnboardingStatus.SESSION_EXPIRED else OnboardingStatus.READY
    }

    private fun accountUi(profile: AccountProfile, signOut: SignOutStatus): AccountUi {
        val email = profile.email.takeUnless { it == profile.name }
        return AccountUi(profile.name, email, signOut.toUi())
    }

    private fun emptyAccount() = AccountUi(null, null, SignOutUiStatus.IDLE)

    private fun SignOutStatus.toUi(): SignOutUiStatus = when (this) {
        SignOutStatus.IDLE -> SignOutUiStatus.IDLE
        SignOutStatus.PENDING -> SignOutUiStatus.PENDING
        SignOutStatus.FAILED -> SignOutUiStatus.FAILED
    }
}
