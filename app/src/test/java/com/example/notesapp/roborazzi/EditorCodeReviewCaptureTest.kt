package com.example.notesapp.roborazzi

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import com.example.notesapp.KOTLIN_CODE
import com.example.notesapp.LEAD
import com.example.notesapp.NO_OP
import com.example.notesapp.SHELL
import com.example.notesapp.blocksReady
import com.example.notesapp.codeEmptyBlock
import com.example.notesapp.codeNote
import com.example.notesapp.codeReady
import com.example.notesapp.codeTypingState
import com.example.notesapp.cursorIn
import com.example.notesapp.domain.notes.editor.richtext.CodeRange
import com.example.notesapp.domain.notes.editor.richtext.TextSelection
import com.example.notesapp.readOnly
import com.example.notesapp.ui.editor.screen.EditorScreenContent
import com.example.notesapp.ui.editor.viewmodel.ConflictUi
import com.example.notesapp.ui.editor.viewmodel.ConflictView
import com.example.notesapp.ui.editor.viewmodel.DraftStatus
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

private const val CODE_EVIDENCE = "../../.scratch/2026-12-26-note-editor-code-blocks/evidence/ui"

/** Review captures of the code-block states (UI_contract.md of note-editor-code-blocks). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class, ExperimentalRoborazziApi::class)
class EditorCodeReviewCaptureTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    // state:editor-ready
    @Test
    fun editorReady() {
        val text = "Discuss roadmap for the next release.\nConfirm priorities and share the updated timeline."
        val ready = codeNote(text to null).copy(title = "Meeting notes", status = DraftStatus.NONE, canUndo = false)
        capture("editor-ready", ready)
    }

    // state:editor-code-ready
    @Test
    fun editorCodeReady() = capture("editor-code-ready", codeReady())

    // state:editor-code-copied
    @Test
    fun editorCodeCopied() = capture("editor-code-copied", codeReady().copy(copiedBlock = "c1"))

    // state:editor-code-readonly
    @Test
    fun editorCodeReadOnly() = capture("editor-code-readonly", codeReady().readOnly())

    // state:editor-code-language
    @Test
    fun editorCodeLanguage() = capture("editor-code-language", codeReady().copy(languageSheet = "c1"), dimmed = true)

    // state:editor-code-options
    @Test
    fun editorCodeOptions() = capture("editor-code-options", codeReady().copy(codeSheet = "c1"), dimmed = true)

    // state:editor-code-options-readonly
    @Test
    fun editorCodeOptionsReadOnly() =
        capture("editor-code-options-readonly", codeReady().readOnly().copy(codeSheet = "c1"), dimmed = true)

    // state:editor-code-options-empty
    @Test
    fun editorCodeOptionsEmpty() =
        capture("editor-code-options-empty", codeEmptyBlock().copy(codeSheet = "c1"), dimmed = true)

    // state:editor-conflict-draft-code
    @Test
    fun editorConflictDraftCode() {
        val draft = codeNote(LEAD to null, KOTLIN_CODE to "kotlin")
        capture(
            "editor-conflict-draft-code",
            draft.copy(
                conflict = ConflictUi(ConflictView.DRAFT, "Meeting notes", draft.body),
                status = DraftStatus.NONE
            )
        )
    }

    // state:editor-blocks-panel-code
    @Test
    fun editorBlocksPanelCode() = capture("editor-blocks-panel-code", blocksReady().copy(blocksPanelOpen = true)) {
        compose.onNodeWithTag("basic_blocks_panel").performScrollToNode(hasTestTag("editor_block_pie_chart"))
    }

    // state:editor-code-empty
    @Test
    fun editorCodeEmpty() = capture("editor-code-empty", codeEmptyBlock().cursorIn("c1"), typing = CODE_FIELD)

    // state:editor-code-keyboard
    @Test
    fun editorCodeKeyboard() = capture("editor-code-keyboard", codeTypingState(), typing = CODE_FIELD)

    // state:editor-code-format-row
    @Test
    fun editorCodeFormatRow() =
        capture("editor-code-format-row", codeTypingState().copy(formatRowOpen = true), typing = CODE_FIELD)

    // state:editor-code-text-keyboard
    @Test
    fun editorCodeTextKeyboard() {
        val state = codeNote(KOTLIN_CODE to "kotlin", "" to null, SHELL to CodeRange.PLAIN_TEXT)
        val between = KOTLIN_CODE.length + 1
        capture("editor-code-text-keyboard", state.copy(selection = TextSelection.cursor(between)), typing = TEXT_FIELD)
    }

    private fun capture(
        name: String,
        state: EditorUiState,
        dimmed: Boolean = false,
        typing: String? = null,
        before: () -> Unit = {}
    ) {
        compose.mainClock.autoAdvance = false
        compose.setContent { LinkReviewFrame(typing != null, dimmed) { EditorScreenContent(state, NO_OP) } }
        compose.mainClock.advanceTimeBy(100)
        compose.waitForIdle()
        if (typing != null) focus(typing, state)
        compose.mainClock.advanceTimeBy(200)
        compose.waitForIdle()
        compose.mainClock.autoAdvance = true
        before()
        compose.mainClock.advanceTimeBy(500)
        val directory = File(CODE_EVIDENCE).canonicalFile.apply { mkdirs() }
        captureScreenRoboImage(File(directory, "$name.png").absolutePath)
    }

    private fun focus(tag: String, state: EditorUiState) {
        val field = compose.onAllNodesWithTag(tag)[0]
        field.performClick()
        compose.mainClock.advanceTimeBy(100)
        // Each field holds its own part of the note, so the cursor is counted from that part's start.
        val start = state.body.codes.firstOrNull { it.holds(state.selection.start) }?.start ?: state.selection.start
        field.performTextInputSelection(TextRange(state.selection.start - start))
    }

    private companion object {
        const val CODE_FIELD = "code_block_input"
        const val TEXT_FIELD = "editor_body"
    }
}
