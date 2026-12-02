package com.example.notesapp.domain.notes.model

// Read-only Home row: a stable identity and an optional display title. Bodies and timestamps never enter the app.
data class NoteTitle(val id: String, val title: String?)

sealed interface NoteTitleResult {
    data class Loaded(val titles: List<NoteTitle>) : NoteTitleResult

    // The load failed but the user stays signed in, so Home offers Retry.
    data object Failed : NoteTitleResult

    // The requesting session ended or was replaced; the caller discards the result.
    data object SessionEnded : NoteTitleResult
}
