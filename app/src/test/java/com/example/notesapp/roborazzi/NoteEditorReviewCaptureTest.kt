package com.example.notesapp.roborazzi

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import com.example.notesapp.NOTE_EDITOR_REVIEW_STATES
import com.example.notesapp.NoteEditorReviewFrame
import com.example.notesapp.withRobolectricComposeHost
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// Review captures for the note editor conformance review states, at the design frame viewport (390x844 dp, 1x).
// Captures go to the workspace evidence folder; they are reviewed beside the design, never compared pixel by pixel.
private const val EVIDENCE = "../../.scratch/2026-12-19-note-editor-formatting/evidence/android/ui"
private const val FORMULA_EVIDENCE = "../../.scratch/2026-12-20-note-editor-formulas/evidence/ui"
private const val SHEET_EVIDENCE = "../../.scratch/2026-12-24-formula-sheet-preview/evidence/android/ui"

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class, ExperimentalRoborazziApi::class)
class NoteEditorReviewCaptureTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    private fun capture(
        name: String,
        outputName: String = name,
        scrollTo: String? = null,
        evidence: String = EVIDENCE
    ) {
        val state = NOTE_EDITOR_REVIEW_STATES.getValue(name)
        val directory = File(evidence).canonicalFile.apply { mkdirs() }
        val path = File(directory, "$outputName.png").absolutePath
        compose.mainClock.autoAdvance = false
        compose.setContent { NoteEditorReviewFrame(state) }
        compose.mainClock.advanceTimeBy(100)
        compose.waitForIdle()
        if (state.ui.body.formulas.isNotEmpty() && !state.formulaRenderFailure) {
            compose.waitUntil(5_000) {
                compose.onAllNodesWithTag("editor_formula_rendered", useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
        }
        state.focusTag?.let { tag ->
            runCatching { compose.onNodeWithTag(tag).performClick() }
            compose.mainClock.advanceTimeBy(100)
            compose.waitForIdle()
            // A tap moves the caret to the tap point; restore the state's caret or selection for the capture.
            val node = compose.onNodeWithTag(tag)
            when (tag) {
                "editor_body" -> node.performTextInputSelection(
                    TextRange(state.ui.selection.start, state.ui.selection.end)
                )
                "editor_title" -> node.performTextInputSelection(TextRange(state.ui.title.length))
                "formula_source" -> node.performTextInputSelection(
                    TextRange(state.ui.formulaSheet?.source?.length ?: 0)
                )
            }
            compose.mainClock.advanceTimeBy(100)
            compose.waitForIdle()
        }
        // Keep the caret inside its visible blink phase (the default 500 ms blink starts off at 600 ms).
        compose.mainClock.advanceTimeBy(100)
        compose.waitForIdle()
        scrollTo?.let {
            compose.onNodeWithTag(it, useUnmergedTree = true).performScrollTo()
            compose.mainClock.advanceTimeBy(500)
            compose.waitForIdle()
        }
        captureScreenRoboImage(path)
    }

    @Test
    @Config(qualifiers = "w320dp-h700dp-mdpi")
    fun narrowToolbarStart() = capture("editor-toolbar-format", "narrow-toolbar-start")

    @Test
    @Config(qualifiers = "w320dp-h700dp-mdpi")
    fun narrowToolbarEnd() = capture("editor-toolbar-format", "narrow-toolbar-end", "editor_tool_redo")

    @Test
    @Config(qualifiers = "w320dp-h700dp-mdpi")
    fun narrowFormatStart() = capture("editor-format-row-cursor", "narrow-format-start")

    @Test
    @Config(qualifiers = "w320dp-h700dp-mdpi")
    fun narrowFormatEnd() = capture("editor-format-row-cursor", "narrow-format-end", "editor_format_collapse")

    // state:editor-skeleton-shimmer
    @Test
    fun editorSkeletonShimmer() = capture("editor-skeleton-shimmer")

    // state:editor-skeleton-static
    @Test
    fun editorSkeletonStatic() = capture("editor-skeleton-static")

    // state:editor-status-saving
    @Test
    fun editorStatusSaving() = capture("editor-status-saving")

    // state:editor-status-pending
    @Test
    fun editorStatusPending() = capture("editor-status-pending")

    // state:editor-status-none
    @Test
    fun editorStatusNone() = capture("editor-status-none")

    // state:editor-status-truncated
    @Test
    fun editorStatusTruncated() = capture("editor-status-truncated")

    // state:editor-new-status-pending
    @Test
    fun editorNewStatusPending() = capture("editor-new-status-pending")

    // state:editor-status-readonly
    @Test
    fun editorStatusReadonly() = capture("editor-status-readonly")

    // state:editor-status-unsupported
    @Test
    fun editorStatusUnsupported() = capture("editor-status-unsupported")

    // state:editor-draft-banner
    @Test
    fun editorDraftBanner() = capture("editor-draft-banner")

    // state:editor-title-kb
    @Test
    fun editorTitleKb() = capture("editor-title-kb")

    // state:editor-body-kb-dismissed
    @Test
    fun editorBodyKbDismissed() = capture("editor-body-kb-dismissed")

    // state:editor-draft-banner-kb
    @Test
    fun editorDraftBannerKb() = capture("editor-draft-banner-kb")

    // state:editor-toolbar-format
    @Test
    fun editorToolbarFormat() = capture("editor-toolbar-format")

    // state:editor-format-row-cursor
    @Test
    fun editorFormatRowCursor() = capture("editor-format-row-cursor")

    // state:editor-format-row-bold-cursor
    @Test
    fun editorFormatRowBoldCursor() = capture("editor-format-row-bold-cursor")

    // state:editor-format-row-selection
    @Test
    fun editorFormatRowSelection() = capture("editor-format-row-selection")

    // state:editor-format-row-disabled
    @Test
    fun editorFormatRowDisabled() = capture("editor-format-row-disabled")

    // state:editor-formatted-body
    @Test
    fun editorFormattedBody() = capture("editor-formatted-body")

    // state:editor-conflict-draft-formatted
    @Test
    fun editorConflictDraftFormatted() = capture("editor-conflict-draft-formatted")

    // state:editor-body-kb-toolbar
    @Test
    fun editorBodyKbToolbar() = capture("editor-body-kb-toolbar")

    // state:editor-format-kb-cursor
    @Test
    fun editorFormatKbCursor() = capture("editor-format-kb-cursor")

    // state:editor-format-kb-selection
    @Test
    fun editorFormatKbSelection() = capture("editor-format-kb-selection")

    // state:editor-history-undo
    @Test
    fun editorHistoryUndo() = capture("editor-history-undo")

    // state:editor-history-undo-redo
    @Test
    fun editorHistoryUndoRedo() = capture("editor-history-undo-redo")

    // state:editor-history-kb
    @Test
    fun editorHistoryKb() = capture("editor-history-kb")

    // state:formula-format-row
    @Test
    fun formulaFormatRow() = capture("formula-format-row", evidence = FORMULA_EVIDENCE)

    // state:formula-insert-empty
    @Test
    fun formulaInsertEmpty() = capture("formula-insert-empty", evidence = SHEET_EVIDENCE)

    // state:formula-insert-keyboard
    @Test
    fun formulaInsertKeyboard() = capture("formula-insert-keyboard", evidence = SHEET_EVIDENCE)

    // state:formula-invalid
    @Test
    fun formulaInvalid() = capture("formula-invalid", evidence = SHEET_EVIDENCE)

    // state:formula-edit-existing
    @Test
    fun formulaEditExisting() = capture("formula-edit-existing", evidence = SHEET_EVIDENCE)

    // state:formula-rendered
    @Test
    fun formulaRendered() = capture("formula-rendered", evidence = FORMULA_EVIDENCE)

    // state:formula-readonly
    @Test
    fun formulaReadonly() = capture("formula-readonly", evidence = FORMULA_EVIDENCE)

    // state:formula-title-keyboard
    @Test
    fun formulaTitleKeyboard() = capture("formula-title-keyboard", evidence = FORMULA_EVIDENCE)

    // state:formula-body-keyboard
    @Test
    fun formulaBodyKeyboard() = capture("formula-body-keyboard", evidence = FORMULA_EVIDENCE)

    // state:formula-unavailable
    @Test
    fun formulaUnavailable() = capture("formula-unavailable", evidence = FORMULA_EVIDENCE)

    // state:formula-wide-scroll
    @Test
    fun formulaWideScroll() = capture("formula-wide-scroll", evidence = FORMULA_EVIDENCE)
}
