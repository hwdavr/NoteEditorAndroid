package com.example.notesapp.domain.auth.repository

// The credential a protected request was sent with; toString never prints the token.
data class AccessSnapshot(val generation: Long, val accessToken: String) {
    override fun toString(): String = "AccessSnapshot(generation=$generation)"
}

sealed interface RenewalResult {
    // A usable credential for the same session: either freshly renewed or already committed by an earlier renewal.
    data class Renewed(val snapshot: AccessSnapshot) : RenewalResult

    // The rejected session needs sign-in again (cleared if it was still current).
    data object SignInRequired : RenewalResult

    // The session ended or was replaced while the request or renewal was in flight.
    data object SessionEnded : RenewalResult

    // Renewal failed temporarily; the stored credentials stay available for later recovery.
    data object Unavailable : RenewalResult
}

// Session access for authenticated requests: one renewal per session generation, committed before any retry.
interface ProtectedRequestSession {
    fun currentAccess(): AccessSnapshot?

    suspend fun renew(rejected: AccessSnapshot): RenewalResult

    // The retried request was rejected too: end the session only if it is still current with the same credential.
    suspend fun reject(rejected: AccessSnapshot)
}
