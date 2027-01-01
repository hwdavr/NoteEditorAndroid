package com.example.notesapp

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import com.example.notesapp.roborazzi.LinkReviewFrame
import com.example.notesapp.ui.editor.screen.EditorScreenContent
import com.example.notesapp.ui.theme.AppTheme

private val FOCUSED = mapOf(
    "mermaid-source-keyboard" to "mermaid_source",
    "mermaid-source-empty-keyboard" to "mermaid_source",
    "mermaid-body-keyboard" to "editor_body",
    "mermaid-title-keyboard" to "editor_title"
)
private val DIMMED = setOf("mermaid-template-confirm")
private const val STATUS_BAR = 62

/** Shows one diagram state with the fixture and review chrome its approved capture uses. */
@OptIn(ExperimentalTestApi::class)
internal fun ComposeContentTestRule.showMermaidReview(name: String) {
    val target = mermaidReviewState(name)
    // A share fails while the viewer is already open, so its dialog window opens after the viewer's.
    var state by mutableStateOf(target.copy(diagrams = target.diagrams.copy(shareFailed = false)))
    val focused = FOCUSED[name]
    mainClock.autoAdvance = false
    setContent {
        AppTheme {
            LinkReviewFrame(focused != null, name in DIMMED, STATUS_BAR) { EditorScreenContent(state, NO_OP) }
        }
    }
    mainClock.advanceTimeBy(100)
    waitForIdle()
    state = target
    mainClock.advanceTimeBy(100)
    waitForIdle()
    if (focused != null) {
        val field = onAllNodesWithTag(focused)[0]
        field.performClick()
        mainClock.advanceTimeBy(100)
        // The cursor ends the text the design shows focused, counted within that field.
        val end = when (focused) {
            "mermaid_source" -> state.body.codes.single().let { it.end - it.start }
            "editor_body" -> "Diagram overview".length
            else -> state.title.length
        }
        field.performTextInputSelection(TextRange(end))
    }
    mainClock.advanceTimeBy(200)
    waitForIdle()
    mainClock.autoAdvance = true
    if (name == "mermaid-panel") {
        onNodeWithTag("basic_blocks_panel").performScrollToNode(hasTestTag("editor_block_pie_chart"))
    }
    mainClock.advanceTimeBy(500)
}
