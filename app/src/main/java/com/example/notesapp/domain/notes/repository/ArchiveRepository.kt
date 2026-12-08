package com.example.notesapp.domain.notes.repository

import com.example.notesapp.domain.notes.model.ArchiveResult
import com.example.notesapp.domain.notes.model.NoteTitle

interface ArchiveRepository {
    // Archives one editable note for the signed-in session identified by generation. Never applies a local archive.
    suspend fun archive(generation: Long, note: NoteTitle): ArchiveResult
}
