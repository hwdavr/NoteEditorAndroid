package com.example.notesapp.domain.auth.model

private const val MAX_PROFILE_VALUE_LENGTH = 256

data class AccountProfile(val name: String?, val email: String?) {
    companion object {
        fun sanitized(rawName: String?, rawEmail: String?): AccountProfile =
            AccountProfile(sanitizeValue(rawName), sanitizeValue(rawEmail))

        private fun sanitizeValue(raw: String?): String? =
            raw?.filterNot { it.isISOControl() }?.trim()?.take(MAX_PROFILE_VALUE_LENGTH)?.trim()?.ifEmpty { null }
    }
}

// Credentials stay inside the domain and data boundary; toString never prints a token or profile value.
data class Session(
    val subject: String,
    val generation: Long,
    val accessToken: String,
    val refreshToken: String?,
    val idToken: String?,
    val expiresAtMillis: Long?,
    val profile: AccountProfile
) {
    override fun toString(): String = "Session(generation=$generation)"
}

enum class SignOutStatus { IDLE, PENDING, FAILED }

sealed interface SessionState {
    data object Restoring : SessionState

    data class SignedOut(val sessionExpired: Boolean = false) : SessionState

    data class SignedIn(
        val generation: Long,
        val profile: AccountProfile,
        val signOut: SignOutStatus = SignOutStatus.IDLE
    ) : SessionState
}

enum class SignInResult { SUCCESS, CANCELLED, FAILED, BUSY }

enum class SignOutResult { SUCCESS, FAILED, BUSY, NOT_SIGNED_IN }
