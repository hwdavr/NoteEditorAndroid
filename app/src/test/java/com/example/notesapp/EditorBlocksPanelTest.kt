package com.example.notesapp

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.example.notesapp.domain.notes.editor.richtext.BlockType
import com.example.notesapp.ui.editor.screen.CodeCallbacks
import com.example.notesapp.ui.editor.screen.EditorScreenContent
import com.example.notesapp.ui.editor.viewmodel.EditorUiState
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
class EditorBlocksPanelTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    private val opened = mutableListOf<Boolean>()
    private val picked = mutableListOf<BlockType?>()
    private var converted = 0
    private var inserted = 0
    private var diagrams = 0

    private fun show(state: EditorUiState) {
        val callbacks = NO_OP.copy(
            blocksPanel = { opened += it },
            blockType = { picked += it },
            checklist = { converted++ },
            code = CodeCallbacks(insert = { if (it) diagrams++ else inserted++ })
        )
        compose.setContent { EditorScreenContent(state, callbacks) }
        compose.waitForIdle()
    }

    private fun tile(tag: String) = compose.onNodeWithTag("basic_blocks_panel")
        .performScrollToNode(hasTestTag(tag))
        .let { compose.onNodeWithTag(tag) }

    // state:editor-blocks-ready note-editor#AC-160
    @Test
    fun addAsksForThePanel() {
        show(blocksReady())

        compose.onNodeWithTag("basic_blocks_panel").assertDoesNotExist()
        compose.onNodeWithTag("editor_tool_add").assertIsEnabled().performClick()

        assertEquals(listOf(true), opened)
    }

    // state:editor-blocks-panel note-editor#AC-160 note-editor#AC-161 document-blocks#AC-001
    @Test
    fun eachBasicTileAsksForItsType() {
        show(blocksReady().copy(blocksPanelOpen = true))

        val tags = listOf(
            "text", "heading_1", "heading_2", "heading_3", "heading_4", "bulleted", "numbered", "todo", "toggle",
            "callout", "quote"
        )
        tags.forEach { tile("editor_block_$it").performClick() }

        assertEquals(
            listOf(
                null, BlockType.HEADING_1, BlockType.HEADING_2, BlockType.HEADING_3, BlockType.HEADING_4,
                BlockType.BULLETED, BlockType.NUMBERED, BlockType.TODO, BlockType.TOGGLE, BlockType.CALLOUT,
                BlockType.QUOTE
            ),
            picked
        )
    }

    // state:editor-blocks-panel note-editor#AC-162
    @Test
    fun addAgainAndAnotherToolCloseThePanel() {
        show(blocksReady().copy(blocksPanelOpen = true))

        compose.onNodeWithTag("editor_tool_add").performClick()
        compose.onNodeWithTag("editor_tool_checklist").performClick()
        compose.onNodeWithTag("editor_back").performClick()

        assertEquals(listOf(false, false, false), opened)
        assertEquals(1, converted)
    }

    // state:editor-blocks-panel-advanced note-editor#AC-187 document-blocks#AC-001
    @Test
    fun chartBlocksAreShownDisabled() {
        show(blocksReady().copy(blocksPanelOpen = true))

        listOf("bar_chart", "line_chart", "pie_chart").forEach {
            tile("editor_block_$it").assertIsNotEnabled().performClick()
        }

        assertEquals(emptyList<BlockType?>(), picked)
    }

    // state:editor-blocks-panel note-editor#AC-187 code-blocks#AC-001
    @Test
    fun theCodeTileAsksForACodeBlock() {
        show(blocksReady().copy(blocksPanelOpen = true))

        tile("editor_block_code").assertIsEnabled().performClick()

        assertEquals(1, inserted)
        assertEquals(emptyList<BlockType?>(), picked)
    }

    // state:mermaid-panel note-editor#AC-187 document-blocks#AC-001 mermaid-diagrams#AC-001
    @Test
    fun theMermaidTileAsksForADiagram() {
        show(blocksReady().copy(blocksPanelOpen = true))

        tile("editor_block_mermaid").assertIsEnabled().performClick()

        assertEquals(1, diagrams)
        assertEquals(0, inserted)
    }

    // state:editor-blocks-panel note-editor#AC-187 document-blocks#AC-001
    @Test
    fun theWebBookmarkTileIsEnabled() {
        show(blocksReady().copy(blocksPanelOpen = true))

        tile("editor_block_web_bookmark").assertIsEnabled()
        assertEquals(emptyList<BlockType?>(), picked)
    }

    // state:editor-blocks-readonly note-editor#AC-163
    @Test
    fun aReadOnlyNoteHasNoPanel() {
        show(blocksReadOnly().copy(blocksPanelOpen = true))

        compose.onNodeWithTag("editor_tool_add").assertIsNotEnabled()
        compose.onNodeWithTag("basic_blocks_panel").assertDoesNotExist()
    }
}
