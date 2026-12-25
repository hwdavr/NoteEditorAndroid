package com.example.notesapp

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.example.notesapp.domain.notes.editor.richtext.FormulaElement
import com.example.notesapp.domain.notes.editor.richtext.Mark
import com.example.notesapp.domain.notes.editor.richtext.MarkSet
import com.example.notesapp.domain.notes.editor.richtext.MarkSpan
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.domain.notes.editor.richtext.TextSelection
import com.example.notesapp.ui.editor.screen.EditorCallbacks
import com.example.notesapp.ui.editor.screen.EditorScreenContent
import com.example.notesapp.ui.editor.viewmodel.ConflictUi
import com.example.notesapp.ui.editor.viewmodel.ConflictView
import com.example.notesapp.ui.editor.viewmodel.EditorAccess
import com.example.notesapp.ui.editor.viewmodel.EditorUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private const val BODY = "editor_body"
private const val TEXT = "Discuss roadmap for the next release"
private val ROW = listOf(
    "editor_format_body", "editor_format_bold", "editor_format_italic", "editor_format_underline",
    "editor_format_strike", "editor_format_link", "editor_format_code", "editor_format_formula",
    "editor_format_collapse"
)
private val RAIL = listOf(
    "editor_tool_add", "editor_tool_format", "editor_tool_checklist", "editor_tool_link", "editor_tool_mention",
    "editor_tool_comment", "editor_tool_smile", "editor_tool_undo", "editor_tool_redo"
)

// The production EditorScreenContent with an explicit state, in the real Compose and Android runtime. The state is
// held by the test and the callbacks act on it the way the ViewModel does for the intents under test; the model rules
// themselves are covered by the ViewModel tests, and TC-US-2-PLATFORM covers the shipped entry point.
@OptIn(ExperimentalTestApi::class)
class NoteEditorFormatRowTest {
    @get:Rule
    val compose = createComposeRule()

    private val toggled = mutableListOf<Mark>()
    private val clears = mutableListOf<Unit>()
    private val openCalls = mutableListOf<Boolean>()
    private val formulaCalls = mutableListOf<Int?>()
    private var pickLinkCalls = 0
    private lateinit var state: MutableState<EditorUiState>

    // state:UI-14 note-editor#AC-029
    @Test
    fun onlyAddFormatChecklistAndLinkActOnAnEditableNoteAndTheOtherFiveToolsAreDisabledAndInert() {
        host(editable())

        val acting = listOf("editor_tool_add", "editor_tool_format", "editor_tool_checklist", "editor_tool_link")
        acting.forEach { compose.onNodeWithTag(it).assertIsEnabled() }
        RAIL.filterNot(acting::contains).forEach { tag ->
            compose.onNodeWithTag(tag).assertIsNotEnabled()
            compose.onNodeWithTag(tag).performClick()
        }
        assertTrue(openCalls.isEmpty())
        assertEquals("Meeting notes", state.value.title)
    }

    // state:UI-14 state:UI-15 intent#SC-010 (the approved 40 x 48 exception: the rail is 358 wide, nine equal shares)
    @Test
    fun railToolsAndRowControlsAreNineEqualSharesAtLeastAboutFortyWideAndFortyEightHigh() {
        host(editable())
        assertShares(RAIL, 358f / 9)

        state.value = editable(open = true)
        compose.waitForIdle()
        assertShares(ROW, 358f / 9)
    }

    // state:UI-15 note-editor#AC-058
    @Test
    fun formatOpensTheRowInOrderAndTheRailReturnsOnCollapse() {
        host(editable())
        compose.onNodeWithTag("editor_tool_format").performClick()
        assertEquals(listOf(true), openCalls)
        compose.waitForIdle()

        val lefts = ROW.map { windowLeft(it) }
        assertEquals(lefts.sorted(), lefts)
        RAIL.forEach { compose.onAllNodesCount(it, 0) }

        compose.onNodeWithTag("editor_format_collapse").performClick()
        compose.waitForIdle()
        assertEquals(listOf(true, false), openCalls)
        RAIL.forEach { compose.onAllNodesCount(it, 1) }
        ROW.forEach { compose.onAllNodesCount(it, 0) }
    }

    // state:UI-15 note-editor#AC-059
    @Test
    fun linkOpensThePickerAndFormulaOpensTheEditor() {
        host(editable(open = true))
        compose.onNodeWithTag("editor_format_link").assertIsEnabled().performClick()
        assertEquals(1, pickLinkCalls)
        compose.onNodeWithTag("editor_format_formula").assertIsEnabled().performClick()
        assertEquals(listOf(null), formulaCalls)
        assertTrue(toggled.isEmpty() && clears.isEmpty() && openCalls.isEmpty())
        assertEquals(StyledText.plain(TEXT), state.value.body)
    }

    // state:UI-16 state:UI-17 note-editor#AC-066 note-editor#AC-065
    @Test
    fun markControlsAnnounceTheirNameAndWhetherTheyAreActive() {
        host(editable(open = true, marks = MarkSet.of(Mark.BOLD, Mark.UNDERLINE)))

        assertAnnounced("editor_format_bold", "Bold", "active")
        assertAnnounced("editor_format_underline", "Underline", "active")
        assertAnnounced("editor_format_italic", "Italic", "inactive")
        assertAnnounced("editor_format_strike", "Strikethrough", "inactive")
        assertAnnounced("editor_format_code", "Inline code", "inactive")

        state.value = editable(open = true, marks = MarkSet.of(Mark.ITALIC))
        compose.waitForIdle()
        assertAnnounced("editor_format_bold", "Bold", "inactive")
        assertAnnounced("editor_format_italic", "Italic", "active")
    }

    // state:UI-23 note-editor#AC-060 note-editor#AC-065
    @Test
    fun usingARowControlKeepsTheBodyFocusAndItsSelectionAndUpdatesTheActiveState() {
        host(editable(open = true, selection = TextSelection(8, 15)))
        compose.onNodeWithTag(BODY).performClick()
        compose.onNodeWithTag(BODY).assertIsFocused()
        val selectionBefore = compose.onNodeWithTag(
            BODY
        ).fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]

        compose.onNodeWithTag("editor_format_bold").performClick()
        compose.onNodeWithTag("editor_format_body").performClick()
        compose.waitForIdle()

        assertEquals(listOf(Mark.BOLD), toggled)
        assertEquals(1, clears.size)
        compose.onNodeWithTag(BODY).assertIsFocused()
        assertEquals(
            selectionBefore,
            compose.onNodeWithTag(BODY).fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]
        )
    }

    // state:UI-18 note-editor#AC-062 note-editor#AC-011
    @Test
    fun everyRowControlIsDisabledAndInertWhenTheNoteTurnsReadOnlyWhileTheRowIsOpen() {
        host(editable(open = true))
        state.value = editable(open = true, access = EditorAccess.READ_ONLY)
        compose.waitForIdle()

        ROW.forEach {
            compose.onNodeWithTag(it).assertIsNotEnabled()
            compose.onNodeWithTag(it).performClick()
        }
        assertTrue(toggled.isEmpty() && clears.isEmpty() && openCalls.isEmpty())
    }

    // state:UI-19 note-editor#AC-055 note-editor#AC-011
    @Test
    fun aReadOnlyNoteShowsItsMarksAndFormatUndoAndRedoAreDisabled() {
        host(editable(access = EditorAccess.READ_ONLY, body = MARKED))

        listOf("editor_tool_format", "editor_tool_undo", "editor_tool_redo").forEach {
            compose.onNodeWithTag(it).assertIsNotEnabled()
            compose.onNodeWithTag(it).performClick()
        }
        val spans = drawnSpans()
        assertTrue(spans.any { it.start == 8 && it.end == 15 && it.item.fontWeight?.weight == 700 })
        assertTrue(openCalls.isEmpty())
    }

    // state:formula-readonly note-editor#AC-112
    @Test
    fun aReadOnlyFormulaShowsTheDisabledExpandedFormatRow() {
        val body = StyledText.of(
            "Energy is \uFFFC today.",
            emptyList(),
            listOf(FormulaElement(10, "x^2", "{\"type\":\"formula\",\"source\":\"x^2\"}"))
        )
        host(editable(access = EditorAccess.READ_ONLY, body = body))

        ROW.forEach { compose.onNodeWithTag(it).assertIsNotEnabled() }
        RAIL.forEach { compose.onAllNodesCount(it, 0) }
    }

    // state:UI-19 (the body draws every mark of an editable note)
    @Test
    fun anEditableBodyDrawsAllFiveMarks() {
        val all = StyledText.of(
            "bold italic under strike code",
            listOf(
                MarkSpan(0, 4, MarkSet.of(Mark.BOLD)),
                MarkSpan(5, 11, MarkSet.of(Mark.ITALIC)),
                MarkSpan(12, 17, MarkSet.of(Mark.UNDERLINE)),
                MarkSpan(18, 24, MarkSet.of(Mark.STRIKETHROUGH)),
                MarkSpan(25, 29, MarkSet.of(Mark.CODE))
            )
        )
        host(editable(body = all))

        val spans = drawnSpans()
        assertEquals(5, spans.size)
        assertTrue(spans.single { it.start == 0 }.item.fontWeight != null)
        assertTrue(spans.single { it.start == 5 }.item.fontStyle != null)
        assertTrue(spans.single { it.start == 12 }.item.textDecoration != null)
        assertTrue(spans.single { it.start == 18 }.item.textDecoration != null)
        assertTrue(spans.single { it.start == 25 }.item.fontFamily != null)
    }

    // state:UI-20 note-editor#AC-077 note-editor#AC-078 note-editor#AC-057
    @Test
    fun theConflictingDraftIsShownFormattedAndReadOnlyAndCopyDraftCopiesPlainText() {
        val draft = ConflictUi(ConflictView.DRAFT, "Draft title", MARKED)
        host(editable().copy(conflict = draft))

        compose.onNodeWithTag("editor_conflict_draft").assertExists()
        RAIL.forEach { compose.onAllNodesCount(it, 0) }
        ROW.forEach { compose.onAllNodesCount(it, 0) }
        compose.onAllNodesCount(BODY, 0)
        val shown = compose.onNodeWithTag("editor_conflict_draft").fetchSemanticsNode()
        assertTrue("The draft text is not editable", !shown.config.contains(SemanticsProperties.EditableText))
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNode(androidx.compose.ui.test.hasText(TEXT, substring = true))
            .fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        assertTrue(layouts.single().layoutInput.text.spanStyles.any { it.start == 8 && it.end == 15 })

        compose.onNodeWithTag("editor_copy_draft").performClick()
        compose.waitForIdle()
        val clip = clipboard().primaryClip!!.getItemAt(0)
        assertEquals("Draft title\n$TEXT", clip.text.toString())
        val copied = clip.text
        val styled = copied is android.text.Spanned && copied.getSpans(0, copied.length, Any::class.java).isNotEmpty()
        assertFalse("Plain text only", styled)
        assertTrue(clip.htmlText == null)
    }

    private fun assertShares(tags: List<String>, share: Float) {
        val density = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
        tags.forEach { tag ->
            val bounds = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow
            // 358 / 9 = 39.8 dp: the approved "about 40" width; the height is the full 48 dp row.
            assertEquals("$tag width", share, bounds.width / density, 0.6f)
            assertTrue("$tag height ${bounds.height / density}", bounds.height / density >= 48f - 0.6f)
        }
    }

    private fun assertAnnounced(tag: String, name: String, stateText: String) {
        val config = compose.onNodeWithTag(tag).fetchSemanticsNode().config
        assertEquals(name, config[SemanticsProperties.ContentDescription].single())
        assertEquals(stateText, config[SemanticsProperties.StateDescription])
    }

    private fun windowLeft(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow.left

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesCount(tag: String, count: Int) {
        assertEquals(tag, count, onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().size)
    }

    private fun drawnSpans(): List<AnnotatedString.Range<SpanStyle>> {
        val layouts = mutableListOf<TextLayoutResult>()
        val node = compose.onNodeWithTag(BODY).fetchSemanticsNode()
        assertTrue(node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts))
        return layouts.single().layoutInput.text.spanStyles
    }

    private fun clipboard() = InstrumentationRegistry.getInstrumentation().targetContext
        .getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    private fun editable(
        open: Boolean = false,
        access: EditorAccess = EditorAccess.EDITABLE,
        body: StyledText = StyledText.plain(TEXT),
        marks: MarkSet? = null,
        selection: TextSelection = TextSelection.cursor(0)
    ) = EditorUiState(
        title = "Meeting notes",
        body = body,
        selection = selection,
        typingOverride = marks,
        formatRowOpen = open,
        access = access,
        loading = false
    )

    private fun host(initial: EditorUiState) {
        state = mutableStateOf(initial)
        val callbacks = EditorCallbacks(
            title = {},
            body = { _, _ -> },
            back = {},
            more = {},
            dismissMore = {},
            retryLoad = {},
            retryLeave = {},
            discard = {},
            toggleMark = { toggled += it },
            clearFormatting = { clears += Unit },
            formatRow = {
                openCalls += it
                state.value = state.value.copy(formatRowOpen = it)
            },
            formulaOpen = { formulaCalls += it },
            pickLink = { pickLinkCalls += 1 }
        )
        compose.setContent {
            Box(Modifier.width(390.dp).height(640.dp)) { EditorScreenContent(state.value, callbacks) }
        }
    }

    private companion object {
        val MARKED = StyledText.of(TEXT, listOf(MarkSpan(8, 15, MarkSet.of(Mark.BOLD))))
    }
}
