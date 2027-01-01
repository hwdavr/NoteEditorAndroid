package com.example.notesapp

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Structural checks of the diagram states (UI_contract.md of mermaid-diagrams). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MermaidReviewStructureTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    // state:mermaid-panel
    @Test
    fun mermaidPanel() = check("mermaid-panel", "editor_block_mermaid", "editor_block_code")

    // state:mermaid-source-empty
    @Test
    fun mermaidSourceEmpty() = check("mermaid-source-empty", *SOURCE_CONTROLS)

    // state:mermaid-source-keyboard
    @Test
    fun mermaidSourceKeyboard() = check("mermaid-source-keyboard", "mermaid_source", "editor_tool_undo")

    // state:mermaid-body-keyboard
    @Test
    fun mermaidBodyKeyboard() = check("mermaid-body-keyboard", "editor_body", "editor_tool_add")

    // state:mermaid-title-keyboard
    @Test
    fun mermaidTitleKeyboard() = check("mermaid-title-keyboard", "editor_title")

    // state:mermaid-source-ready
    @Test
    fun mermaidSourceReady() = check("mermaid-source-ready", *SOURCE_CONTROLS)

    // state:mermaid-template-confirm
    @Test
    fun mermaidTemplateConfirm() =
        check("mermaid-template-confirm", "mermaid_template_cancel", "mermaid_template_replace")

    // state:mermaid-chart
    @Test
    fun mermaidChart() = check("mermaid-chart", "mermaid_chart_canvas", "mermaid_fullscreen", "mermaid_more")

    // state:mermaid-error
    @Test
    fun mermaidError() = check("mermaid-error", "mermaid_chart_status", "mermaid_edit_code")

    // state:mermaid-unsupported
    @Test
    fun mermaidUnsupported() = check("mermaid-unsupported", "mermaid_chart_status", "mermaid_edit_code")

    // state:mermaid-empty-chart
    @Test
    fun mermaidEmptyChart() = check("mermaid-empty-chart", "mermaid_chart_status", "mermaid_edit_code")

    // state:mermaid-options
    @Test
    fun mermaidOptions() = check("mermaid-options", "mermaid_option_copy", "mermaid_option_delete")

    // state:mermaid-options-empty
    @Test
    fun mermaidOptionsEmpty() = check("mermaid-options-empty", "mermaid_option_copy", "mermaid_option_delete")

    // state:mermaid-readonly
    @Test
    fun mermaidReadOnly() = check("mermaid-readonly", "mermaid_chart_canvas", "mermaid_fullscreen")

    // state:mermaid-viewer
    @Test
    fun mermaidViewer() = check("mermaid-viewer", *VIEWER_CONTROLS)

    // state:mermaid-share-error
    @Test
    fun mermaidShareError() = check("mermaid-share-error", "mermaid_share_error_dismiss")

    // state:mermaid-source-empty-keyboard
    @Test
    fun mermaidSourceEmptyKeyboard() =
        check("mermaid-source-empty-keyboard", "mermaid_source", "editor_tool_undo", "editor_tool_redo")

    // state:mermaid-document-unsupported
    @Test
    fun mermaidDocumentUnsupported() = check("mermaid-document-unsupported", "editor_title")

    // state:mermaid-conflict-draft
    @Test
    fun mermaidConflictDraft() = check("mermaid-conflict-draft", "mermaid_draft_source", "mermaid_draft_copy")

    // Every control the state offers is displayed, whole, inside the 390 by 844 screen.
    private fun check(state: String, vararg controls: String) {
        compose.showMermaidReview(state)
        controls.forEach { tag ->
            val control = compose.onAllNodesWithTag(tag, useUnmergedTree = true)[0].assertIsDisplayed()
            val bounds = control.fetchSemanticsNode().boundsInRoot
            assertTrue("$state: $tag is cut off at $bounds", bounds.right <= SCREEN_WIDTH && bounds.width > 0)
        }
    }

    private companion object {
        const val SCREEN_WIDTH = 390f
        val SOURCE_CONTROLS = arrayOf(
            "mermaid_source",
            "mermaid_edit_code",
            "mermaid_view_chart",
            "mermaid_more",
            "mermaid_template_flowchart"
        )
        val VIEWER_CONTROLS = arrayOf(
            "mermaid_viewer_back",
            "mermaid_viewer_canvas",
            "mermaid_zoom_out",
            "mermaid_zoom_in",
            "mermaid_fit",
            "mermaid_copy_source",
            "mermaid_share_svg"
        )
    }
}
