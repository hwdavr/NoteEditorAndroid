package com.example.notesapp

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.sp
import com.example.notesapp.ui.editor.screen.BlockLook
import com.example.notesapp.ui.editor.screen.EditorScreenContent
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditorBlocksScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private fun description(tag: String): List<String> = compose.onAllNodesWithTag(tag).fetchSemanticsNodes()
        .sortedBy { it.boundsInRoot.top }
        .map { it.config[SemanticsProperties.ContentDescription].single() }

    // state:editor-blocks-ready note-editor#AC-164 note-editor#AC-165 note-editor#AC-167
    @Test
    fun everyTypedLineIsReadWithItsTypeAndHeadingsStepDownInSize() {
        compose.setContent { EditorScreenContent(blocksReady(), NO_OP) }
        compose.waitForIdle()

        assertEquals(listOf("Heading 1, Goals"), description("editor_line_heading_1"))
        assertEquals(listOf("Heading 2, Scope"), description("editor_line_heading_2"))
        assertEquals(
            listOf("Numbered list, Freeze the design", "Numbered list, Test on a real device"),
            description("editor_line_numbered")
        )
        assertEquals(listOf("Quote, Keep the note as the writer left it."), description("editor_line_quote"))
        val heights = (1..4).map {
            compose.onNodeWithTag("editor_line_heading_$it").fetchSemanticsNode().boundsInRoot.height
        }
        assertEquals(listOf(40f, 36f, 32f, 32f), heights.map { Math.round(it).toFloat() })
        assertEquals(22.sp, BlockLook.HEADING_1.fontSize)
    }

    // state:editor-blocks-more note-editor#AC-166 note-editor#AC-167
    @Test
    fun calloutQuoteAndToggleLinesAreReadWithTheirTypes() {
        compose.setContent { EditorScreenContent(blocksMore(), NO_OP) }
        compose.waitForIdle()

        assertEquals(
            listOf("Callout, The store review takes about a week, so submit early."),
            description("editor_line_callout")
        )
        assertEquals(2, description("editor_line_quote").size)
        assertEquals(
            listOf("Toggle list, Open questions", "Toggle list, Last year's notes"),
            description("editor_line_toggle")
        )
    }
}
