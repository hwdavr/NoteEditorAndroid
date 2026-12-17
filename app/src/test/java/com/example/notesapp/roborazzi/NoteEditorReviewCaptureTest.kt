package com.example.notesapp.roborazzi

import androidx.compose.ui.test.junit4.createComposeRule
import com.example.notesapp.NOTE_EDITOR_REVIEW_STATES
import com.example.notesapp.NoteEditorReviewFrame
import com.example.notesapp.withRobolectricComposeHost
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// Review captures for the note editor states, at the design frame viewport (390x844 dp, 1x).
// Captures are written to the workspace evidence folder; they are reviewed, never compared pixel by pixel.
private const val EVIDENCE = "../../.scratch/2026-12-13-note-editor/evidence/android/ui"

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NoteEditorReviewCaptureTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    private fun capture(name: String) {
        val state = NOTE_EDITOR_REVIEW_STATES.getValue(name)
        val directory = File(EVIDENCE).canonicalFile.apply { mkdirs() }
        val path = File(directory, "$name.png").absolutePath
        compose.mainClock.autoAdvance = false
        compose.setContent { NoteEditorReviewFrame(state) }
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()
        captureScreenRoboImage(path)
    }

    // state:editor-loading
    @Test
    fun editorLoading() = capture("editor-loading")

    // state:editor-ready
    @Test
    fun editorReady() = capture("editor-ready")

    // state:editor-new
    @Test
    fun editorNew() = capture("editor-new")

    // state:editor-load-error
    @Test
    fun editorLoadError() = capture("editor-load-error")

    // state:editor-save-error
    @Test
    fun editorSaveError() = capture("editor-save-error")

    // state:editor-readonly
    @Test
    fun editorReadonly() = capture("editor-readonly")

    // state:editor-unsupported
    @Test
    fun editorUnsupported() = capture("editor-unsupported")

    // state:editor-conflict
    @Test
    fun editorConflict() = capture("editor-conflict")

    // state:editor-conflict-draft
    @Test
    fun editorConflictDraft() = capture("editor-conflict-draft")

    // state:editor-conflict-latest
    @Test
    fun editorConflictLatest() = capture("editor-conflict-latest")

    // state:editor-conflict-error
    @Test
    fun editorConflictError() = capture("editor-conflict-error")

    // state:editor-more-sheet
    @Test
    fun editorMoreSheet() = capture("editor-more-sheet")

    // state:editor-more-favorite
    @Test
    fun editorMoreFavorite() = capture("editor-more-favorite")

    // state:editor-more-guarded
    @Test
    fun editorMoreGuarded() = capture("editor-more-guarded")

    // state:editor-more-favorite-pending
    @Test
    fun editorMoreFavoritePending() = capture("editor-more-favorite-pending")

    // state:editor-more-archive-pending
    @Test
    fun editorMoreArchivePending() = capture("editor-more-archive-pending")

    // state:editor-more-favorite-error
    @Test
    fun editorMoreFavoriteError() = capture("editor-more-favorite-error")

    // state:editor-more-archive-error
    @Test
    fun editorMoreArchiveError() = capture("editor-more-archive-error")

    // state:editor-rename
    @Test
    fun editorRename() = capture("editor-rename")

    // state:editor-rename-changed
    @Test
    fun editorRenameChanged() = capture("editor-rename-changed")

    // state:editor-rename-pending
    @Test
    fun editorRenamePending() = capture("editor-rename-pending")

    // state:editor-rename-error
    @Test
    fun editorRenameError() = capture("editor-rename-error")

    // state:editor-move-ready
    @Test
    fun editorMoveReady() = capture("editor-move-ready")

    // state:editor-move-loading
    @Test
    fun editorMoveLoading() = capture("editor-move-loading")

    // state:editor-move-empty
    @Test
    fun editorMoveEmpty() = capture("editor-move-empty")

    // state:editor-move-pending
    @Test
    fun editorMovePending() = capture("editor-move-pending")

    // state:editor-move-error
    @Test
    fun editorMoveError() = capture("editor-move-error")

    // state:editor-draft-write-error
    @Test
    fun editorDraftWriteError() = capture("editor-draft-write-error")

    // state:editor-pending-sync
    @Test
    fun editorPendingSync() = capture("editor-pending-sync")

    // state:editor-new-pending-sync
    @Test
    fun editorNewPendingSync() = capture("editor-new-pending-sync")
}
