package com.example.notesapp

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val VIEWPORT_WIDTH_DP = 390f
private const val VIEWPORT_HEIGHT_DP = 844f
private const val KEYBOARD_TOP_DP = VIEWPORT_HEIGHT_DP - NOTE_EDITOR_REVIEW_KEYBOARD_DP

// Structural checks for the note editor conformance review states on the semantics tree: every required test
// identifier is present, displayed and inside the 390 x 844 dp viewport. Keyboard-open states must keep their
// required elements above the keyboard top; the title sits above the body. Bounds against the *.layout.json files
// are not compared here.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class NoteEditorStructureTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    private fun insideViewport(rect: Rect): Boolean =
        rect.left >= -0.5f && rect.top >= -0.5f && rect.right <= VIEWPORT_WIDTH_DP + 0.5f &&
            rect.bottom <= VIEWPORT_HEIGHT_DP + 0.5f

    private fun check(name: String) {
        val state = NOTE_EDITOR_REVIEW_STATES.getValue(name)
        compose.setContent { NoteEditorReviewFrame(state) }
        compose.waitForIdle()
        state.focusTag?.let { tag ->
            runCatching { compose.onNodeWithTag(tag).performClick() }
            compose.waitForIdle()
            runCatching {
                val node = compose.onNodeWithTag(tag)
                when (tag) {
                    "editor_body" -> node.performTextInputSelection(
                        TextRange(state.ui.selection.start, state.ui.selection.end)
                    )
                    "editor_title" -> node.performTextInputSelection(TextRange(state.ui.title.length))
                }
            }
            compose.waitForIdle()
        }
        if (state.ui.body.formulas.isNotEmpty() && !state.formulaRenderFailure) {
            compose.waitUntil(5_000) {
                compose.onAllNodesWithTag("editor_formula_rendered", useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
        }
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
                if (state.keyboard && rect.bottom > KEYBOARD_TOP_DP + 0.5f) {
                    problems += "$tag overlaps the keyboard (top $KEYBOARD_TOP_DP): ${rect.bottom}"
                }
            }.onFailure { problems += "$tag not displayed or missing: ${it.message?.lineSequence()?.first()}" }
        }
        val title = bounds["editor_title"]
        val body = bounds["editor_body"]
        if (title != null && body != null && title.top >= body.top) {
            problems += "editor_title is not above editor_body"
        }
        assertTrue("$name: ${problems.joinToString("; ")}", problems.isEmpty())
        if (name == "formula-wide-scroll") {
            val formula = checkNotNull(bounds["editor_formula_rendered"])
            assertTrue("wide formula viewport exceeds the note body width: $formula", formula.width <= 358.5f)
        }
    }

    @Test
    @Config(qualifiers = "w320dp-h844dp-mdpi")
    fun narrowFormatRowScrollsToCollapse() {
        val state = NOTE_EDITOR_REVIEW_STATES.getValue("editor-format-row-cursor")
        compose.setContent { NoteEditorReviewFrame(state) }
        compose.onNodeWithTag("editor_format_collapse", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w320dp-h844dp-mdpi")
    fun narrowToolbarScrollsToRedo() {
        val state = NOTE_EDITOR_REVIEW_STATES.getValue("editor-status-saving")
        compose.setContent { NoteEditorReviewFrame(state) }
        compose.onNodeWithTag("editor_tool_redo", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
    }

    // state:editor-skeleton-shimmer
    @Test
    fun editorSkeletonShimmer() = check("editor-skeleton-shimmer")

    // state:editor-skeleton-static
    @Test
    fun editorSkeletonStatic() = check("editor-skeleton-static")

    // state:editor-status-saving
    @Test
    fun editorStatusSaving() = check("editor-status-saving")

    // state:editor-status-pending
    @Test
    fun editorStatusPending() = check("editor-status-pending")

    // state:editor-status-none
    @Test
    fun editorStatusNone() = check("editor-status-none")

    // state:editor-status-truncated
    @Test
    fun editorStatusTruncated() = check("editor-status-truncated")

    // state:editor-new-status-pending
    @Test
    fun editorNewStatusPending() = check("editor-new-status-pending")

    // state:editor-status-readonly
    @Test
    fun editorStatusReadonly() = check("editor-status-readonly")

    // state:editor-status-unsupported
    @Test
    fun editorStatusUnsupported() = check("editor-status-unsupported")

    // state:editor-draft-banner
    @Test
    fun editorDraftBanner() = check("editor-draft-banner")

    // state:editor-title-kb
    @Test
    fun editorTitleKb() = check("editor-title-kb")

    // state:editor-body-kb-dismissed
    @Test
    fun editorBodyKbDismissed() = check("editor-body-kb-dismissed")

    // state:editor-draft-banner-kb
    @Test
    fun editorDraftBannerKb() = check("editor-draft-banner-kb")

    // state:editor-toolbar-format
    @Test
    fun editorToolbarFormat() = check("editor-toolbar-format")

    // state:editor-format-row-cursor
    @Test
    fun editorFormatRowCursor() = check("editor-format-row-cursor")

    // state:editor-format-row-bold-cursor
    @Test
    fun editorFormatRowBoldCursor() = check("editor-format-row-bold-cursor")

    // state:editor-format-row-selection
    @Test
    fun editorFormatRowSelection() = check("editor-format-row-selection")

    // state:editor-format-row-disabled
    @Test
    fun editorFormatRowDisabled() = check("editor-format-row-disabled")

    // state:editor-formatted-body
    @Test
    fun editorFormattedBody() = check("editor-formatted-body")

    // state:editor-conflict-draft-formatted
    @Test
    fun editorConflictDraftFormatted() = check("editor-conflict-draft-formatted")

    // state:editor-body-kb-toolbar
    @Test
    fun editorBodyKbToolbar() = check("editor-body-kb-toolbar")

    // state:editor-format-kb-cursor
    @Test
    fun editorFormatKbCursor() = check("editor-format-kb-cursor")

    // state:editor-format-kb-selection
    @Test
    fun editorFormatKbSelection() = check("editor-format-kb-selection")

    // state:editor-history-undo
    @Test
    fun editorHistoryUndo() = check("editor-history-undo")

    // state:editor-history-undo-redo
    @Test
    fun editorHistoryUndoRedo() = check("editor-history-undo-redo")

    // state:editor-history-kb
    @Test
    fun editorHistoryKb() = check("editor-history-kb")

    // state:formula-format-row
    @Test
    fun formulaFormatRow() = check("formula-format-row")

    // state:formula-insert-empty
    @Test
    fun formulaInsertEmpty() = check("formula-insert-empty")

    // state:formula-insert-keyboard
    @Test
    fun formulaInsertKeyboard() = check("formula-insert-keyboard")

    // state:formula-invalid
    @Test
    fun formulaInvalid() = check("formula-invalid")

    // state:formula-edit-existing
    @Test
    fun formulaEditExisting() = check("formula-edit-existing")

    // state:formula-rendered
    @Test
    fun formulaRendered() = check("formula-rendered")

    // state:formula-readonly
    @Test
    fun formulaReadonly() = check("formula-readonly")

    // state:formula-title-keyboard
    @Test
    fun formulaTitleKeyboard() = check("formula-title-keyboard")

    // state:formula-body-keyboard
    @Test
    fun formulaBodyKeyboard() = check("formula-body-keyboard")

    // state:formula-unavailable
    @Test
    fun formulaUnavailable() = check("formula-unavailable")

    // state:formula-wide-scroll
    @Test
    fun formulaWideScroll() = check("formula-wide-scroll")
}
