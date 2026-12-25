package com.example.notesapp.roborazzi

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import com.example.notesapp.NO_OP
import com.example.notesapp.blocksMore
import com.example.notesapp.blocksReadOnly
import com.example.notesapp.blocksReady
import com.example.notesapp.blocksTyping
import com.example.notesapp.ui.editor.screen.EditorScreenContent
import com.example.notesapp.ui.editor.viewmodel.EditorUiState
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

// Review captures for the block states (UI_contract.md of note-editor-blocks) at the design frame viewport.
private const val BLOCKS_EVIDENCE = "../../.scratch/2026-12-25-note-editor-blocks/evidence/android/ui"

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class, ExperimentalRoborazziApi::class)
class NoteBlocksReviewCaptureTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    // state:editor-blocks-ready
    @Test
    fun editorBlocksReady() = editor("editor-blocks-ready", blocksReady())

    // state:editor-blocks-more
    @Test
    fun editorBlocksMore() = editor("editor-blocks-more", blocksMore())

    // state:editor-blocks-panel
    @Test
    fun editorBlocksPanel() = editor("editor-blocks-panel", blocksReady().copy(blocksPanelOpen = true))

    // state:editor-blocks-panel-advanced
    @Test
    fun editorBlocksPanelAdvanced() {
        editor("editor-blocks-panel-advanced", blocksReady().copy(blocksPanelOpen = true)) {
            compose.onNodeWithTag("basic_blocks_panel").performScrollToNode(hasTestTag("editor_block_pie_chart"))
        }
    }

    // state:editor-blocks-keyboard keyboard-open:editor_body
    @Test
    fun editorBlocksKeyboard() = editor("editor-blocks-keyboard", blocksTyping(), keyboard = true)

    // state:editor-blocks-readonly
    @Test
    fun editorBlocksReadOnly() = editor("editor-blocks-readonly", blocksReadOnly())

    private fun editor(name: String, state: EditorUiState, keyboard: Boolean = false, before: () -> Unit = {}) {
        compose.mainClock.autoAdvance = false
        compose.setContent { LinkReviewFrame(keyboard, dimmed = false) { EditorScreenContent(state, NO_OP) } }
        compose.mainClock.advanceTimeBy(100)
        compose.waitForIdle()
        if (keyboard) {
            compose.onNodeWithTag("editor_body").performClick()
            compose.mainClock.advanceTimeBy(100)
            compose.onNodeWithTag("editor_body")
                .performTextInputSelection(TextRange(state.selection.start, state.selection.end))
        }
        compose.mainClock.advanceTimeBy(200)
        compose.waitForIdle()
        compose.mainClock.autoAdvance = true
        before()
        compose.mainClock.advanceTimeBy(500)
        val directory = File(BLOCKS_EVIDENCE).canonicalFile.apply { mkdirs() }
        captureScreenRoboImage(File(directory, "$name.png").absolutePath)
    }
}
