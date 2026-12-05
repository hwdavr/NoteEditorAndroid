package com.example.notesapp.domain.notes.model

// Read-only Home preview for a stable note identity.
data class NoteTitle(val id: String, val title: String?, val body: String? = null)

sealed interface NoteTitleResult {
    data class Loaded(val titles: List<NoteTitle>) : NoteTitleResult

    // The load failed but the user stays signed in, so Home offers Retry.
    data object Failed : NoteTitleResult

    // The requesting session ended or was replaced; the caller discards the result.
    data object SessionEnded : NoteTitleResult
}
