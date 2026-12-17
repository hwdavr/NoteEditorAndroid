package com.example.notesapp

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val VIEWPORT_WIDTH_DP = 390f
private const val VIEWPORT_HEIGHT_DP = 844f

// Structural checks for the note editor states on the semantics tree: every required test identifier is present,
// displayed and inside the 390 x 844 dp viewport (1 px per dp at mdpi), and the title sits above the body.
// Bounds against each state's *.layout.json are not compared here.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NoteEditorStructureTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    private fun insideViewport(rect: Rect): Boolean =
        rect.left >= 0f && rect.top >= 0f && rect.right <= VIEWPORT_WIDTH_DP && rect.bottom <= VIEWPORT_HEIGHT_DP

    private fun check(name: String) {
        val state = NOTE_EDITOR_REVIEW_STATES.getValue(name)
        compose.setContent { NoteEditorReviewFrame(state) }
        compose.waitForIdle()
        // Every tag is checked so the failure lists all hidden or missing identifiers, not only the first.
        val problems = mutableListOf<String>()
        val bounds = mutableMapOf<String, Rect>()
        state.requiredTags.forEach { tag ->
            runCatching {
                compose.onNodeWithTag(tag, useUnmergedTree = true).assertIsDisplayed()
                val rect = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                bounds[tag] = rect
                if (!insideViewport(rect)) {
                    problems += "$tag outside the 390x844 viewport: $rect"
                }
            }.onFailure { problems += "$tag not displayed or missing: ${it.message?.lineSequence()?.first()}" }
        }
        val title = bounds["editor_title"]
        val body = bounds["editor_body"]
        if (title != null && body != null && title.top >= body.top) {
            problems += "editor_title is not above editor_body"
        }
        assertTrue("$name: ${problems.joinToString("; ")}", problems.isEmpty())
    }

    // state:editor-loading
    @Test
    fun editorLoading() = check("editor-loading")

    // state:editor-ready
    @Test
    fun editorReady() = check("editor-ready")

    // state:editor-new
    @Test
    fun editorNew() = check("editor-new")

    // state:editor-load-error
    @Test
    fun editorLoadError() = check("editor-load-error")

    // state:editor-save-error
    @Test
    fun editorSaveError() = check("editor-save-error")

    // state:editor-readonly
    @Test
    fun editorReadonly() = check("editor-readonly")

    // state:editor-unsupported
    @Test
    fun editorUnsupported() = check("editor-unsupported")

    // state:editor-conflict
    @Test
    fun editorConflict() = check("editor-conflict")

    // state:editor-conflict-draft
    @Test
    fun editorConflictDraft() = check("editor-conflict-draft")

    // state:editor-conflict-latest
    @Test
    fun editorConflictLatest() = check("editor-conflict-latest")

    // state:editor-conflict-error
    @Test
    fun editorConflictError() = check("editor-conflict-error")

    // state:editor-more-sheet
    @Test
    fun editorMoreSheet() = check("editor-more-sheet")

    // state:editor-more-favorite
    @Test
    fun editorMoreFavorite() = check("editor-more-favorite")

    // state:editor-more-guarded
    @Test
    fun editorMoreGuarded() = check("editor-more-guarded")

    // state:editor-more-favorite-pending
    @Test
    fun editorMoreFavoritePending() = check("editor-more-favorite-pending")

    // state:editor-more-archive-pending
    @Test
    fun editorMoreArchivePending() = check("editor-more-archive-pending")

    // state:editor-more-favorite-error
    @Test
    fun editorMoreFavoriteError() = check("editor-more-favorite-error")

    // state:editor-more-archive-error
    @Test
    fun editorMoreArchiveError() = check("editor-more-archive-error")

    // state:editor-rename
    @Test
    fun editorRename() = check("editor-rename")

    // state:editor-rename-changed
    @Test
    fun editorRenameChanged() = check("editor-rename-changed")

    // state:editor-rename-pending
    @Test
    fun editorRenamePending() = check("editor-rename-pending")

    // state:editor-rename-error
    @Test
    fun editorRenameError() = check("editor-rename-error")

    // state:editor-move-ready
    @Test
    fun editorMoveReady() = check("editor-move-ready")

    // state:editor-move-loading
    @Test
    fun editorMoveLoading() = check("editor-move-loading")

    // state:editor-move-empty
    @Test
    fun editorMoveEmpty() = check("editor-move-empty")

    // state:editor-move-pending
    @Test
    fun editorMovePending() = check("editor-move-pending")

    // state:editor-move-error
    @Test
    fun editorMoveError() = check("editor-move-error")

    // state:editor-draft-write-error
    @Test
    fun editorDraftWriteError() = check("editor-draft-write-error")

    // state:editor-pending-sync
    @Test
    fun editorPendingSync() = check("editor-pending-sync")

    // state:editor-new-pending-sync
    @Test
    fun editorNewPendingSync() = check("editor-new-pending-sync")
}
