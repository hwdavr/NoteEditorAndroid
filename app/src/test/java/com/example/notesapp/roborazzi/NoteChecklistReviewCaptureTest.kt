package com.example.notesapp.roborazzi

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import com.example.notesapp.NO_OP
import com.example.notesapp.checklistReadOnly
import com.example.notesapp.checklistReady
import com.example.notesapp.checklistTyping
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

// Review captures for the checklist states (UI_contract.md of note-editor-checklists) at the design frame viewport.
private const val CHECKLIST_EVIDENCE = "../../.scratch/2026-12-24-note-editor-checklists/evidence/android/ui"

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class, ExperimentalRoborazziApi::class)
class NoteChecklistReviewCaptureTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    // state:editor-checklist-ready
    @Test
    fun editorChecklistReady() = editor("editor-checklist-ready", checklistReady())

    // state:editor-checklist-keyboard
    @Test
    fun editorChecklistKeyboard() = editor("editor-checklist-keyboard", checklistTyping(), keyboard = true)

    // state:editor-checklist-readonly
    @Test
    fun editorChecklistReadOnly() = editor("editor-checklist-readonly", checklistReadOnly())

    private fun editor(name: String, state: EditorUiState, keyboard: Boolean = false) {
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
        val directory = File(CHECKLIST_EVIDENCE).canonicalFile.apply { mkdirs() }
        captureScreenRoboImage(File(directory, "$name.png").absolutePath)
    }
}
