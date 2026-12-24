package com.example.notesapp

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import com.example.notesapp.domain.notes.editor.richtext.FormulaImage
import com.example.notesapp.domain.notes.editor.richtext.FormulaImageTile
import com.example.notesapp.domain.notes.editor.richtext.TextSelection
import com.example.notesapp.ui.editor.screen.FormulaSheet
import com.example.notesapp.ui.editor.viewmodel.FormulaSheetState
import com.example.notesapp.ui.editor.viewmodel.FormulaValidation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class EditorFormulaSheetTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    private var sheet by mutableStateOf(FormulaSheetState("", TextSelection.cursor(0)))
    private val rendered = mutableListOf<String>()
    private var tileWidth = 17
    private var tileHeight = 16

    private fun open(initial: FormulaSheetState, renders: Boolean = true) {
        sheet = initial
        val callbacks = NO_OP.copy(formulaRender = { source, _ ->
            rendered += source
            if (renders) image() else null
        })
        compose.setContent { FormulaSheet(sheet, callbacks, WindowInsets(0), WindowInsets(0)) }
        compose.waitForIdle()
    }

    private fun image(): FormulaImage {
        val png = checkNotNull(javaClass.getResourceAsStream("/formula-renders/square-0.png")).readBytes()
        return FormulaImage(listOf(FormulaImageTile(0, png, tileWidth)), tileWidth, tileHeight, 14)
    }

    private fun source(value: String, validation: FormulaValidation, editing: Int? = null) =
        FormulaSheetState(value, TextSelection.cursor(0), editing, validation)

    // note-editor#AC-123
    @Test
    fun anInsertionIsTitledAndConfirmedAsOne() {
        open(source("x^2", FormulaValidation.VALID))

        compose.onNodeWithText("Insert formula").assertIsDisplayed()
        compose.onNodeWithContentDescription("LaTeX formula").assertIsDisplayed()
        compose.onNodeWithText("Insert").assertIsDisplayed()
        compose.onNodeWithText("Cancel").assertIsDisplayed()
    }

    // note-editor#AC-123
    @Test
    fun anExistingFormulaIsTitledAndConfirmedAsAnEdit() {
        open(source("x^2", FormulaValidation.VALID, editing = 0))

        compose.onNodeWithText("Edit formula").assertIsDisplayed()
        compose.onNodeWithText("Update").assertIsDisplayed()
    }

    // note-editor#AC-121
    @Test
    fun anEmptySourceSaysWhatThePreviewWillShow() {
        open(source("", FormulaValidation.EMPTY))

        compose.onNodeWithText("Enter a formula to preview it.").assertIsDisplayed()
        compose.onNodeWithTag("formula_confirm").assertIsNotEnabled()
        assertEquals(emptyList<String>(), rendered)
    }

    // note-editor#AC-121 note-editor#AC-114
    @Test
    fun anInvalidSourceIsPreviewedAsTextWithTheError() {
        open(source("\\frac{", FormulaValidation.INVALID))

        compose.onNodeWithText("Enter a valid formula before inserting.").assertIsDisplayed()
        // Once in the field and once in the preview.
        compose.onNodeWithTag("formula_preview").assertIsDisplayed()
        compose.onAllNodesWithText("\\frac{", useUnmergedTree = true).assertCountEquals(2)
        compose.onNodeWithTag("formula_confirm").assertIsNotEnabled()
        assertEquals(emptyList<String>(), rendered)
    }

    // note-editor#AC-121
    @Test
    fun anAcceptedSourceThatCannotBeDrawnSaysSo() {
        open(source("x^2", FormulaValidation.VALID), renders = false)

        compose.onNodeWithText("Preview unavailable").assertIsDisplayed()
    }

    // note-editor#AC-120
    @Test
    fun thePreviewFollowsTheSourceAndKeepsTheLastDrawingWhileChecking() {
        open(source("x^2", FormulaValidation.VALID))
        compose.onNodeWithTag("formula_preview_image", useUnmergedTree = true).assertIsDisplayed()

        sheet = source("x^3", FormulaValidation.CHECKING)
        compose.waitForIdle()
        compose.onNodeWithTag("formula_preview_image", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(listOf("x^2"), rendered)

        sheet = source("x^3", FormulaValidation.VALID)
        compose.waitForIdle()
        assertEquals(listOf("x^2", "x^3"), rendered)
        compose.onNodeWithTag("formula_confirm").assertIsEnabled()
    }

    // note-editor#AC-120
    @Test
    fun aPreviewWiderThanTheSheetScrollsSideways() {
        tileWidth = 1000
        open(source("x^2", FormulaValidation.VALID))
        val preview = compose.onNodeWithTag("formula_preview_image", useUnmergedTree = true)
        fun offset() = preview.fetchSemanticsNode().config[SemanticsProperties.HorizontalScrollAxisRange].value()
        assertEquals(0f, offset())

        preview.performTouchInput { swipeLeft() }
        compose.waitForIdle()

        assertTrue("The preview did not scroll", offset() > 0f)
    }

    // note-editor#AC-120
    @Test
    @Config(qualifiers = "w390dp-h400dp-mdpi")
    fun aTallPreviewIsReachedByScrollingWithTheButtonsInView() {
        tileHeight = 300
        open(source("x^2", FormulaValidation.VALID))

        compose.onNodeWithTag("formula_preview_image", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("formula_cancel").assertIsDisplayed()
        compose.onNodeWithTag("formula_confirm").assertIsDisplayed()
    }

    // note-editor#AC-120
    @Test
    @Config(qualifiers = "w390dp-h400dp-mdpi")
    fun theButtonsStayInViewWhenTheContentIsTallerThanTheSheet() {
        open(source("x^2", FormulaValidation.VALID))

        compose.onNodeWithTag("formula_cancel").assertIsDisplayed()
        compose.onNodeWithTag("formula_confirm").assertIsDisplayed()
    }
}
