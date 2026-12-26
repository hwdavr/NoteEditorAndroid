package com.example.notesapp

import android.graphics.Paint
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalTextInputService
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.input.EditCommand
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.ImeOptions
import androidx.compose.ui.text.input.PlatformTextInputService
import androidx.compose.ui.text.input.SetComposingTextCommand
import androidx.compose.ui.text.input.SetSelectionCommand
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TextInputService
import com.example.notesapp.domain.notes.editor.richtext.FormulaElement
import com.example.notesapp.domain.notes.editor.richtext.FormulaImage
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.ui.editor.screen.EditorScreenContent
import com.example.notesapp.ui.editor.screen.LineStrut
import com.example.notesapp.ui.editor.viewmodel.EditorAccess
import com.example.notesapp.ui.editor.viewmodel.EditorUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditorLineFontTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    // The font that spaces the lines is first in line: what it says about underlines and missing characters shows.
    @Test
    fun theSpacedFontUnderlinesAndMarksMissingCharactersAsTheSystemFontDoes() {
        listOf(R.font.line_strut_4, R.font.line_strut_7).forEach { strut ->
            val resources = RuntimeEnvironment.getApplication().resources
            val paint = Paint().apply {
                typeface = LineStrut(resources, strut).typeface(weight = 400, italic = false)
                textSize = 1000f
            }

            assertEquals(73f, paint.underlinePosition, 3f)
            assertEquals(49f, paint.underlineThickness, 3f)
            assertTrue("a character no font has takes room", paint.measureText("\uDBFF\uDFF0") > 0f)
        }
    }

    // note-editor#AC-005: the input method's unfinished word must not collapse a formula before or after it.
    @Test
    fun aWordBeingTypedKeepsTheFormulaItsRoom() {
        val formulas = listOf(FormulaElement(2, "x", "payload"))
        val body = StyledText.of("A \uFFFC", emptyList(), formulas)
        val state = EditorUiState(body = body, access = EditorAccess.EDITABLE, loading = false)
        val image = FormulaImage(emptyList(), 40, 60, 40)
        // Stands for the keyboard: it keeps the field's edit callback, through which an input method types.
        val keyboard = RecordingInput()
        compose.setContent {
            CompositionLocalProvider(LocalTextInputService provides TextInputService(keyboard)) {
                EditorScreenContent(state, NO_OP.copy(formulaRender = { _, _ -> image }))
            }
        }
        compose.onNodeWithTag("editor_body").performClick()
        compose.waitForIdle()

        compose.runOnUiThread {
            checkNotNull(keyboard.type)(listOf(SetSelectionCommand(0, 0), SetComposingTextCommand("word", 1)))
        }
        compose.waitForIdle()

        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithTag("editor_body")
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val shown = layouts.single().layoutInput.text.text
        assertTrue("typed: $shown", shown.startsWith("wordA "))
        assertFalse("the formula keeps its placeholders: $shown", '\uFFFC' in shown)
    }

    // note-editor#AC-005: a formula opened while a word is unfinished is the tapped one, in the text as typed.
    @Test
    fun openingAFormulaMidWordHandsTheWordOverFirst() {
        val formulas = listOf(FormulaElement(0, "x", "payload"), FormulaElement(2, "y", "payload"))
        val body = StyledText.of("\uFFFC \uFFFC", emptyList(), formulas)
        val state = EditorUiState(body = body, access = EditorAccess.EDITABLE, loading = false)
        val image = FormulaImage(emptyList(), 40, 60, 40)
        val calls = mutableListOf<String>()
        val keyboard = RecordingInput()
        compose.setContent {
            CompositionLocalProvider(LocalTextInputService provides TextInputService(keyboard)) {
                EditorScreenContent(
                    state,
                    NO_OP.copy(
                        formulaRender = { _, _ -> image },
                        body = { text, _ -> calls.add("body $text") },
                        formulaOpen = { calls.add("open $it") }
                    )
                )
            }
        }
        compose.onNodeWithTag("editor_body").performClick()
        compose.waitForIdle()
        compose.runOnUiThread {
            checkNotNull(keyboard.type)(listOf(SetSelectionCommand(0, 0), SetComposingTextCommand("word", 1)))
        }
        compose.waitForIdle()
        calls.clear()

        compose.onAllNodesWithTag("editor_formula_rendered")[1].performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()

        assertEquals(listOf("body word\uFFFC \uFFFC", "open 6"), calls)
    }
}

internal class RecordingInput : PlatformTextInputService {
    var type: ((List<EditCommand>) -> Unit)? = null

    override fun startInput(
        value: TextFieldValue,
        imeOptions: ImeOptions,
        onEditCommand: (List<EditCommand>) -> Unit,
        onImeActionPerformed: (ImeAction) -> Unit
    ) {
        type = onEditCommand
    }

    override fun stopInput() = Unit

    override fun showSoftwareKeyboard() = Unit

    override fun hideSoftwareKeyboard() = Unit

    override fun updateState(oldValue: TextFieldValue?, newValue: TextFieldValue) = Unit
}
