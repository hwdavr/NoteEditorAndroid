package com.example.notesapp.domain.notes.model

// Read-only Home preview for a stable note identity. folderIds holds the note's folder ancestors shown on Home.
data class NoteTitle(
    val id: String,
    val title: String?,
    val body: String? = null,
    val folderIds: Set<String> = emptySet(),
    // Item version this device last synced; Archive sends it. Null when the server did not return one.
    val version: Long? = null,
    // Only full-access notes are editable; any other or missing role is read-only (fail closed).
    val editable: Boolean = false,
    val isFavorite: Boolean = false,
    // The folder that holds the note directly; null at the top level.
    val parentId: String? = null
)

sealed interface NoteTitleResult {
    data class Loaded(val titles: List<NoteTitle>) : NoteTitleResult

    // The load failed but the user stays signed in, so Home offers Retry.
    data object Failed : NoteTitleResult

    // The requesting session ended or was replaced; the caller discards the result.
    data object SessionEnded : NoteTitleResult
}
