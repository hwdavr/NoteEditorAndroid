package com.example.notesapp.domain.notes.editor

enum class EditorContentAccess { READ_ONLY, UNSUPPORTED }

/** Full remote note source. Raw content is retained; preview text is never an editor source. */
class EditorNote(
    val id: String,
    val title: String?,
    val rawContent: String?,
    val access: EditorContentAccess
) {
    override fun toString(): String = "EditorNote(access=$access)"
}

enum class EditorNoteLoadFailure { SESSION_UNAVAILABLE, SESSION_CHANGED, NOT_FOUND, UNAVAILABLE }

class EditorNoteLoadException(val failure: EditorNoteLoadFailure) :
    Exception("Editor note load failed: $failure")
