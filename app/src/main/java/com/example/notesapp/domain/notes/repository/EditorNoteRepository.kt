package com.example.notesapp.domain.notes.repository

import com.example.notesapp.domain.notes.editor.EditorNote

interface EditorNoteRepository {
    suspend fun load(noteId: String, sessionGeneration: Long): EditorNote
}
