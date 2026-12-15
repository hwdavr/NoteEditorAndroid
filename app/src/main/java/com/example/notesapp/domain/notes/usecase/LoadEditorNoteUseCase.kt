package com.example.notesapp.domain.notes.usecase

import com.example.notesapp.domain.notes.editor.EditorNote
import com.example.notesapp.domain.notes.editor.EditorNoteLoadException
import com.example.notesapp.domain.notes.editor.EditorNoteLoadFailure
import com.example.notesapp.domain.notes.repository.EditorNoteRepository
import javax.inject.Inject

class LoadEditorNoteUseCase @Inject constructor(
    private val repository: EditorNoteRepository
) {
    suspend operator fun invoke(noteId: String, sessionGeneration: Long): EditorNote {
        if (noteId.isBlank() || noteId.length > 1024 || sessionGeneration < 0) {
            throw EditorNoteLoadException(EditorNoteLoadFailure.NOT_FOUND)
        }
        return repository.load(noteId, sessionGeneration)
    }
}
