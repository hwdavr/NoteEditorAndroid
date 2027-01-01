package com.example.notesapp

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.platform.app.InstrumentationRegistry
import com.example.notesapp.data.diagram.parseDiagram
import com.example.notesapp.domain.notes.editor.richtext.CodeRange
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.ui.editor.screen.EditorCallbacks
import com.example.notesapp.ui.editor.screen.EditorScreenContent
import com.example.notesapp.ui.editor.viewmodel.DiagramsState
import com.example.notesapp.ui.editor.viewmodel.EditorAccess
import com.example.notesapp.ui.editor.viewmodel.EditorUiState
import com.example.notesapp.ui.editor.viewmodel.RenderedDiagram
import com.example.notesapp.ui.theme.AppTheme
import org.junit.Rule
import org.junit.Test

private const val SOURCE = "flowchart TD\nA --> B"

/** A failed share over the open viewer, each in its own window of a real device (mermaid-diagrams#AC-012). */
class DiagramShareErrorPlatformTest {
    @get:Rule val compose = createComposeRule()

    // state:mermaid-share-error mermaid-diagrams#AC-012
    @Test
    fun aFailedShareIsShownOverTheViewer() {
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        val ready = parseDiagram(assets.open("mermaid-review-chart.json").bufferedReader().use { it.readText() })
        val state = EditorUiState(
            loading = false,
            access = EditorAccess.EDITABLE,
            body = StyledText.of(
                SOURCE,
                emptyList(),
                codes = listOf(CodeRange("m1", 0, SOURCE.length, null, diagram = true))
            ),
            diagrams = DiagramsState(
                renders = mapOf("m1" to RenderedDiagram(SOURCE, ready)),
                viewer = "m1",
                shareFailed = true
            )
        )
        val callbacks = EditorCallbacks(
            title = {},
            body = { _, _ -> },
            back = {},
            more = {},
            dismissMore = {},
            retryLoad = {},
            retryLeave = {},
            discard = {}
        )

        compose.setContent { AppTheme { EditorScreenContent(state, callbacks) } }

        compose.onNodeWithTag("mermaid_share_error_dialog").assertIsDisplayed()
        compose.onNodeWithTag("mermaid_share_error_dismiss").assertIsDisplayed()
    }
}
