package com.example.notesapp

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextDecoration
import com.example.notesapp.domain.notes.editor.richtext.LineBlock
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.domain.notes.editor.richtext.TextSelection
import com.example.notesapp.ui.editor.screen.EditorScreenContent
import com.example.notesapp.ui.editor.viewmodel.EditorUiState
import com.example.notesapp.ui.theme.AppColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val TOLERANCE = 4f

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditorChecklistScreenTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    private val ticked = mutableListOf<Int>()
    private var converted = 0
    private val selections = mutableListOf<TextSelection>()

    private fun show(state: EditorUiState) {
        val callbacks = NO_OP.copy(
            tick = { ticked += it },
            checklist = { converted++ },
            body = { _, selection -> selections += selection }
        )
        compose.setContent { EditorScreenContent(state, callbacks) }
        compose.waitForIdle()
    }

    private fun boxes(): List<SemanticsNode> =
        compose.onAllNodesWithTag("editor_checkbox").fetchSemanticsNodes().sortedBy { it.boundsInRoot.top }

    private fun layout(): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithTag("editor_body").fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.single()
    }

    // state:editor-checklist-ready note-editor#AC-145 note-editor#AC-149
    @Test
    fun checkboxesStandBesideTheirItemsInRowsOf32() {
        show(checklistReady())
        val boxes = boxes()

        assertEquals(
            listOf("Confirm the date", CHECKLIST_LONG, "Book the demo room"),
            boxes.map { it.config[SemanticsProperties.ContentDescription].single() }
        )
        assertEquals(
            listOf(ToggleableState.On, ToggleableState.Off, ToggleableState.Off),
            boxes.map { it.config[SemanticsProperties.ToggleableState] }
        )
        assertTrue(boxes.all { it.config[SemanticsProperties.Role] == Role.Checkbox })
        boxes.forEach {
            assertEquals(0f, it.boundsInRoot.left, 1f)
            assertEquals(44f, it.boundsInRoot.width, 1f)
            assertEquals(32f, it.boundsInRoot.height, 1f)
        }
        // From the design's layout: one row, then the wrapped item with one line more.
        assertEquals(32f, boxes[1].boundsInRoot.top - boxes[0].boundsInRoot.top, TOLERANCE)
        assertEquals(53f, boxes[2].boundsInRoot.top - boxes[1].boundsInRoot.top, TOLERANCE)
        compose.onNodeWithTag("editor_tool_checklist").assertIsEnabled().performClick()
        assertEquals(1, converted)
    }

    // state:editor-checklist-ready note-editor#AC-145 note-editor#AC-146 note-editor#AC-147
    @Test
    fun tappingACheckboxTicksItWithoutOpeningTheBody() {
        show(checklistReady())

        compose.onAllNodesWithTag("editor_checkbox")[1].performTouchInput { click(center) }
        compose.waitForIdle()

        assertEquals(listOf(checklistReady().body.blocks[1].start), ticked)
        assertTrue(selections.isEmpty())
        compose.onNodeWithTag("editor_body").assertIsNotFocused()
        val drawn = layout().layoutInput.text
        val struck = drawn.spanStyles.single { it.item.textDecoration == TextDecoration.LineThrough }
        assertEquals("Confirm the date", drawn.text.substring(struck.start, struck.end))
        assertEquals(AppColors.Secondary, struck.item.color)
    }

    // note-editor#AC-142
    @Test
    fun wrappedLinesOfAnItemAlignAndTapsReachTheirCharacters() {
        show(checklistReady())
        val layout = layout()
        val shown = layout.layoutInput.text.text
        val first = shown.indexOf("Send")
        val wrapped = layout.getLineStart(layout.getLineForOffset(first) + 1) + 2

        assertEquals(28f, layout.getHorizontalPosition(first, true), 1f)
        assertEquals(28f, layout.getHorizontalPosition(wrapped, true), 1f)
        val word = shown.indexOf("room")
        val at = layout.getBoundingBox(word)
        compose.onNodeWithTag("editor_body").performTouchInput { click(Offset(at.left + 1, at.center.y)) }
        compose.waitForIdle()
        assertEquals(checklistReady().body.text.indexOf("room"), selections.last().start)
    }

    // state:editor-checklist-keyboard note-editor#AC-144 note-editor#AC-151
    @Test
    fun theToolIsActiveInABlankItemThatHasItsCheckbox() {
        show(checklistTyping())

        val state = compose.onNodeWithTag("editor_tool_checklist").fetchSemanticsNode()
            .config[SemanticsProperties.StateDescription]
        assertEquals("active", state)
        assertEquals(4, boxes().size)
        assertEquals("", boxes().last().config[SemanticsProperties.ContentDescription].single())
        assertEquals(32f, boxes()[3].boundsInRoot.top - boxes()[2].boundsInRoot.top, TOLERANCE)
    }

    // note-editor#AC-142
    @Test
    fun aBlankNoteThatIsOneItemShowsItsCheckboxAndNoPlaceholder() {
        val body = StyledText.of("", emptyList(), blocks = listOf(LineBlock(0, false)))
        show(checklistReady().copy(body = body, selection = TextSelection.cursor(0)))

        assertEquals(1, boxes().size)
        assertTrue(boxes().single().boundsInRoot.height > 0)
    }

    // state:editor-checklist-readonly note-editor#AC-148 note-editor#AC-149
    @Test
    fun readOnlyCheckboxesAreShownAndDisabled() {
        show(checklistReadOnly())

        assertEquals(3, boxes().size)
        compose.onAllNodesWithTag("editor_checkbox")[1].assertIsNotEnabled().performTouchInput { click(center) }
        compose.waitForIdle()
        assertTrue(ticked.isEmpty())
        compose.onNodeWithTag("editor_tool_checklist").assertIsNotEnabled()
    }
}
