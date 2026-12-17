package com.example.notesapp.domain.notes.repository

import com.example.notesapp.domain.notes.editor.PendingSave

class RemoteNote(val title: String, val content: String, val version: Long) {
    override fun toString(): String = "RemoteNote(version=$version)"
}

sealed interface RemoteWrite {
    data class Saved(val note: RemoteNote) : RemoteWrite

    // The stored note differs from what the request was based on.
    data object Conflict : RemoteWrite

    // The service refused the request, so nothing was written.
    data object Rejected : RemoteWrite

    // No usable answer: the write may or may not have happened.
    data object Unknown : RemoteWrite

    data object SessionEnded : RemoteWrite
}

sealed interface RemoteRead {
    data class Found(val note: RemoteNote) : RemoteRead

    data object Failed : RemoteRead

    data object SessionEnded : RemoteRead
}

interface NoteSyncRepository {
    // Creates the note under the client id; repeating the identical request is safe.
    suspend fun create(generation: Long, noteId: String, request: PendingSave): RemoteWrite

    suspend fun save(generation: Long, noteId: String, request: PendingSave): RemoteWrite

    suspend fun read(generation: Long, noteId: String): RemoteRead

    // A sort key after every top-level item, or null when the items cannot be read.
    suspend fun nextRootSortKey(generation: Long): String?
}
