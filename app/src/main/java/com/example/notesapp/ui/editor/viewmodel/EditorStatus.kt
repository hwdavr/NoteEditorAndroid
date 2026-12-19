package com.example.notesapp.ui.editor.viewmodel

// The one passive status the top bar shows; NONE draws nothing.
enum class EditorStatus { NONE, SAVING, PENDING_SYNC, READ_ONLY, EDITING_UNAVAILABLE }

// What the chrome shows for a state: at most one status, and the draft-not-saved banner, never both.
data class EditorStatusDisplay(val status: EditorStatus, val showBanner: Boolean)

private val NOTHING = EditorStatusDisplay(EditorStatus.NONE, false)

// First match wins (data-model.md section 7): nothing while loading, failed, ended, in conflict recovery or while a
// recovery dialog is up; then access; then the draft banner; then the write and storage progress.
fun deriveEditorStatus(state: EditorUiState): EditorStatusDisplay {
    val covered = state.loading || state.loadError || state.sessionEnded || state.conflict != null ||
        state.leaveError || state.saveError || state.actionFailureShown
    return when {
        covered -> NOTHING
        state.access == EditorAccess.READ_ONLY -> EditorStatusDisplay(EditorStatus.READ_ONLY, false)
        state.access == EditorAccess.UNSUPPORTED -> EditorStatusDisplay(EditorStatus.EDITING_UNAVAILABLE, false)
        state.status == DraftStatus.ERROR -> EditorStatusDisplay(EditorStatus.NONE, true)
        state.status == DraftStatus.WRITING -> EditorStatusDisplay(EditorStatus.SAVING, false)
        state.status == DraftStatus.SAVED -> EditorStatusDisplay(EditorStatus.PENDING_SYNC, false)
        else -> NOTHING
    }
}
