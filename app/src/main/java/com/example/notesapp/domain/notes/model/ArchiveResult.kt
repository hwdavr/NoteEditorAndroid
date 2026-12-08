package com.example.notesapp.domain.notes.model

sealed interface ArchiveResult {
    // The server merged the archive; the note is no longer active.
    data class Archived(val noteId: String) : ArchiveResult

    // The request was not applied (conflict, HTTP error, no response). The note is unchanged on this device.
    data object Failed : ArchiveResult

    // The requesting session ended or was replaced; the caller discards the result.
    data object SessionEnded : ArchiveResult
}
