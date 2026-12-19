package com.example.notesapp.ui.editor.viewmodel

import com.example.notesapp.domain.notes.editor.richtext.StyledText
import org.junit.Assert.assertEquals
import org.junit.Test

class EditorStatusDerivationTest {
    // note-editor#AC-095
    @Test
    fun idleEditableNoteShowsNoStatusAndNoBanner() {
        assertEquals(EditorStatusDisplay(EditorStatus.NONE, false), deriveEditorStatus(state()))
    }

    // note-editor#AC-093
    @Test
    fun savingShowsOnlyWhileTheWriteIsInProgress() {
        assertEquals(
            EditorStatusDisplay(EditorStatus.SAVING, false),
            deriveEditorStatus(state(status = DraftStatus.WRITING))
        )
    }

    // note-editor#AC-089 note-editor#AC-093
    @Test
    fun pendingSyncShowsOnlyAfterTheDraftIsStored() {
        assertEquals(
            EditorStatusDisplay(EditorStatus.PENDING_SYNC, false),
            deriveEditorStatus(state(status = DraftStatus.SAVED))
        )
    }

    // note-editor#AC-089 note-editor#AC-100
    @Test
    fun unstoredDraftShowsTheBannerAndNoPendingSync() {
        assertEquals(
            EditorStatusDisplay(EditorStatus.NONE, true),
            deriveEditorStatus(state(status = DraftStatus.ERROR))
        )
    }

    // note-editor#AC-100
    @Test
    fun loadingErrorsSessionEndsConflictsAndDialogsSuppressEveryStatus() {
        val covering = listOf(
            state(loading = true, status = DraftStatus.WRITING),
            state(loadError = true, status = DraftStatus.ERROR),
            state(sessionEnded = true, status = DraftStatus.SAVED),
            state(conflict = ConflictUi(ConflictView.PROMPT, "t", StyledText.plain("b")), status = DraftStatus.ERROR),
            state(leaveError = true, status = DraftStatus.ERROR),
            state(saveError = true, status = DraftStatus.ERROR),
            state(actionFailureShown = true, status = DraftStatus.ERROR)
        )
        covering.forEach { assertEquals(EditorStatusDisplay(EditorStatus.NONE, false), deriveEditorStatus(it)) }
    }

    // note-editor#AC-014 note-editor#AC-108
    @Test
    fun readOnlyAccessWinsOverWriteAndDraftStates() {
        assertEquals(
            EditorStatusDisplay(EditorStatus.READ_ONLY, false),
            deriveEditorStatus(state(access = EditorAccess.READ_ONLY, status = DraftStatus.WRITING))
        )
        assertEquals(
            EditorStatusDisplay(EditorStatus.READ_ONLY, false),
            deriveEditorStatus(state(access = EditorAccess.READ_ONLY, status = DraftStatus.ERROR))
        )
    }

    // note-editor#AC-108
    @Test
    fun unsupportedContentWinsOverPendingSyncAndNeverShowsTheBanner() {
        assertEquals(
            EditorStatusDisplay(EditorStatus.EDITING_UNAVAILABLE, false),
            deriveEditorStatus(state(access = EditorAccess.UNSUPPORTED, status = DraftStatus.SAVED))
        )
        assertEquals(
            EditorStatusDisplay(EditorStatus.EDITING_UNAVAILABLE, false),
            deriveEditorStatus(state(access = EditorAccess.UNSUPPORTED, status = DraftStatus.ERROR))
        )
    }

    private fun state(
        access: EditorAccess = EditorAccess.EDITABLE,
        loading: Boolean = false,
        status: DraftStatus = DraftStatus.NONE,
        loadError: Boolean = false,
        sessionEnded: Boolean = false,
        leaveError: Boolean = false,
        saveError: Boolean = false,
        conflict: ConflictUi? = null,
        actionFailureShown: Boolean = false
    ) = EditorUiState(
        access = access,
        loading = loading,
        status = status,
        loadError = loadError,
        sessionEnded = sessionEnded,
        leaveError = leaveError,
        saveError = saveError,
        conflict = conflict,
        actionFailureShown = actionFailureShown
    )
}
