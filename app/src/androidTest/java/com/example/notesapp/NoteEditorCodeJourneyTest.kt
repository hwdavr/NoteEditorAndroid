package com.example.notesapp

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.example.notesapp.auth.Auth0Scenarios
import com.example.notesapp.auth.InitialAccount
import com.example.notesapp.auth.InitialAccountRule
import com.example.notesapp.auth.SessionStorage
import com.example.notesapp.auth.case
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private const val WAIT_MILLIS = 15_000L
private const val QUIET_MILLIS = 500L
private const val BODY = "editor_body"
private const val CODE = "code_block_input"
private const val OPTION = "code_language_option"
private const val FIRST_LINE = "Milk, eggs, bread"
private const val SNIPPET = "fun main() {\n    println(\"\u4f60\u597d\")\n\n}"

// Code blocks in the shipped app on the real Android runtime, with the calls a keyboard makes.
@HiltAndroidTest
@OptIn(ExperimentalTestApi::class)
class NoteEditorCodeJourneyTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val initialAccount = InitialAccountRule(hiltRule)

    @get:Rule(order = 2)
    val notes = NotesFixtureRule()

    @get:Rule(order = 3)
    val compose = createAndroidComposeRule<MainActivity>()

    // code-blocks#AC-001 code-blocks#AC-007 code-blocks#AC-011 code-blocks#AC-012 code-blocks#AC-014
    // code-blocks#AC-024 code-blocks#AC-037 document-blocks#AC-001 note-editor#AC-030 note-editor#AC-160
    // note-editor#AC-187 state:editor-code-keyboard keyboard-open:code_block_input
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun addCodeTypeItSaveAndReopen() {
        openGroceries()
        focusAtEnd()
        insertCode()

        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        type(SNIPPET)
        assertEquals(SNIPPET, textOf(CODE))
        assertLinesNumbered(4)
        press(KeyEvent.KEYCODE_ENTER)
        press(KeyEvent.KEYCODE_ENTER)
        assertEquals("$SNIPPET\n\n", textOf(CODE))
        assertLinesNumbered(6)
        assertAboveKeyboard(CODE, "editor_tool_undo")
        assertToolbarAboveKeyboard()

        val cardWidth = boundsOf("code_block").width
        val bodyLeft = boundsOf(BODY).left
        type("x".repeat(160))
        assertEquals(6, layoutOf(CODE).lineCount)
        assertEquals("the card grew with the line", cardWidth, boundsOf("code_block").width)
        assertEquals("the note moved sideways", bodyLeft, boundsOf(BODY).left)
        compose.onNodeWithContentDescription("Code, Plain Text").assertExists()
        compose.onNodeWithContentDescription("Code options").assertExists()

        val entered = textOf(CODE)
        compose.waitUntil(WAIT_MILLIS) { savedBlocks().lastOrNull() == "code:$entered" }
        assertEquals(listOf("paragraph:$FIRST_LINE", "code:$entered"), savedBlocks())

        compose.onNodeWithTag("editor_back").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("notes_title_card"), WAIT_MILLIS)
        openGroceries()
        compose.waitUntilAtLeastOneExists(hasTestTag(CODE), WAIT_MILLIS)
        assertEquals(entered, textOf(CODE))
    }

    // code-blocks#AC-001 code-blocks#AC-007 state:editor-code-empty keyboard-open:code_block_input
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun aNewCodeBlockIsEmptyFocusedAndNumbered() {
        openGroceries()
        focusAtEnd()
        insertCode()

        compose.onNodeWithTag(CODE).assertIsFocused()
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        assertEquals("", textOf(CODE))
        assertLinesNumbered(1)
        compose.onNodeWithTag("editor_tool_add").assertIsNotEnabled()
        compose.onNodeWithTag("editor_tool_checklist").assertIsNotEnabled()
        compose.onNodeWithTag("editor_tool_format").assertIsNotEnabled()
        compose.onNodeWithTag("editor_tool_undo").assertIsEnabled()
        assertToolbarAboveKeyboard()
    }

    // code-blocks#AC-009 code-blocks#AC-010 code-blocks#AC-015 code-blocks#AC-016 code-blocks#AC-017
    // note-editor#AC-029 note-editor#AC-058 note-editor#AC-059 note-editor#AC-060 note-editor#AC-061
    // note-editor#AC-163 state:editor-code-ready
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun moveBetweenTextAndCodeAndSelectInsideOne() {
        twoCodeBlocksAroundText()
        focusTheTextBetween()

        compose.onNodeWithTag("editor_tool_format").performClick()
        compose.onNodeWithTag("editor_format_bold").assertIsEnabled()
        compose.onAllNodesWithTag(CODE)[0].performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("editor_format_bold").assertIsNotEnabled()
        compose.onNodeWithTag("editor_format_formula").assertIsNotEnabled()
        compose.onNodeWithTag("editor_format_collapse").assertIsEnabled()

        // Select All takes the block alone.
        chord(KeyEvent.KEYCODE_A)
        assertEquals(TextRange(0, 9), selection(compose.onAllNodesWithTag(CODE)[0].fetchSemanticsNode().id))
        (bodies() + codes().drop(1)).forEach { assertTrue("another part is selected", selectionCollapsed(it.id)) }
        compose.onNodeWithTag("editor_tool_add", useUnmergedTree = true).assertDoesNotExist()

        compose.onNodeWithTag("editor_format_collapse").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithTag(CODE)[0].assertIsFocused()
        assertTrue("the keyboard closed", imeVisible())
        compose.onNodeWithTag("editor_tool_add").assertIsNotEnabled()

        // Undo and Redo work from code.
        compose.onNodeWithTag("editor_tool_undo").performClick()
        compose.waitUntil(WAIT_MILLIS) { codeTexts() != listOf("val a = 1", "two") }
        compose.onNodeWithTag("editor_tool_redo").performClick()
        compose.waitUntil(WAIT_MILLIS) { codeTexts() == listOf("val a = 1", "two") }
        awaitSaved()
    }

    // code-blocks#AC-009 code-blocks#AC-010 state:editor-code-text-keyboard keyboard-open:editor_body
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun aTextLineBetweenBlocksKeepsTheKeyboardAndToolbar() {
        twoCodeBlocksAroundText()
        focusTheTextBetween()

        compose.onNodeWithTag("editor_tool_add").assertIsEnabled()
        assertToolbarAboveKeyboard()
    }

    // code-blocks#AC-015 code-blocks#AC-016 state:editor-code-format-row keyboard-open:code_block_input
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun theFormatRowOffersNothingInsideCode() {
        twoCodeBlocksAroundText()
        focusTheTextBetween()
        compose.onNodeWithTag("editor_tool_format").performClick()
        compose.onNodeWithTag("editor_format_bold").assertIsEnabled()
        compose.onAllNodesWithTag(CODE)[0].performScrollTo().performClick()
        compose.waitForIdle()

        compose.onNodeWithTag("editor_format_bold").assertIsNotEnabled()
        compose.onNodeWithTag("editor_format_formula").assertIsNotEnabled()
        compose.onNodeWithTag("editor_format_collapse").assertIsEnabled()
        assertToolbarAboveKeyboard("editor_format_collapse")
    }

    // code-blocks#AC-004 code-blocks#AC-005 code-blocks#AC-047 code-blocks#AC-048 code-blocks#AC-049
    // code-blocks#AC-052 code-blocks#AC-054 code-blocks#AC-055 state:editor-code-options
    // code-blocks#AC-032 code-blocks#AC-034
    // code-blocks#AC-008
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun copyAndDeleteABlockFromItsOptions() {
        setClipboard("unchanged")
        openGroceries()
        focusAtEnd()
        insertCode()

        openOptions()
        compose.onNodeWithTag("code_option_copy").assertIsNotEnabled()
        compose.onNodeWithTag("code_option_delete").assertIsEnabled()
        assertEquals("unchanged", clipboardText())
        dismissSheet()
        assertFalse("the keyboard came back", imeVisible())

        // Pasted lines arrive as code, with no block added.
        compose.onNodeWithTag(CODE).performClick()
        setClipboard("  one\n\ntwo")
        paste(CODE)
        compose.waitUntil(WAIT_MILLIS) { textOf(CODE) == "  one\n\ntwo" }
        compose.onAllNodesWithTag(CODE).assertCountEquals(1)

        setClipboard("unchanged")
        openOptions()
        compose.onNodeWithTag("code_option_copy").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("code_copied"), WAIT_MILLIS)
        compose.onAllNodesWithTag("code_options_sheet").assertCountEquals(0)
        assertEquals("  one\n\ntwo", clipboardText())
        assertFalse("the keyboard came back", imeVisible())

        // It is plain text in the title and in a text line.
        setTitleFromClipboard()
        compose.onNodeWithTag(BODY).performClick()
        awaitQuietKeyboard()
        compose.onNodeWithTag(BODY).performTextInputSelection(TextRange(0))
        paste(BODY)
        compose.waitUntil(WAIT_MILLIS) { textOf(BODY).startsWith("  one\n\ntwo$FIRST_LINE") }
        compose.onAllNodesWithTag(CODE).assertCountEquals(1)

        openOptions()
        compose.onNodeWithTag("code_option_delete").performClick()
        compose.waitUntil(WAIT_MILLIS) { codes().isEmpty() }
        assertFalse("the keyboard came back", imeVisible())
        compose.waitUntil(WAIT_MILLIS) { savedBlocks().none { it.startsWith("code:") } && notes.changes().isNotEmpty() }
        compose.onNodeWithTag("editor_tool_undo").performClick()
        compose.waitUntil(WAIT_MILLIS) { codeTexts() == listOf("  one\n\ntwo") }
        awaitSaved()
    }

    // code-blocks#AC-047 code-blocks#AC-048 state:editor-code-options-empty
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun anEmptyBlocksOptionsOfferDeleteOnly() {
        openGroceries()
        focusAtEnd()
        insertCode()
        openOptions()

        compose.onNodeWithTag("code_option_copy").assertIsNotEnabled()
        compose.onNodeWithTag("code_option_delete").assertIsEnabled()
    }

    // code-blocks#AC-049 code-blocks#AC-052 state:editor-code-copied
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun copyingABlockSaysCopiedAndClosesTheSheet() {
        setClipboard("unchanged")
        openGroceries()
        focusAtEnd()
        insertCode()
        type("one")
        openOptions()
        compose.onNodeWithTag("code_option_copy").performClick()

        compose.waitUntilAtLeastOneExists(hasTestTag("code_copied"), WAIT_MILLIS)
        compose.onAllNodesWithTag("code_options_sheet").assertCountEquals(0)
        assertEquals("one", clipboardText())
    }

    // code-blocks#AC-027 code-blocks#AC-053 note-editor#AC-062 note-editor#AC-163 state:editor-code-options-readonly
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("editor-readonly-code-note")
    fun aReadOnlyNoteCopiesItsCodeAndOffersNothingElse() {
        openGroceries()
        val code = textOf(CODE)

        openOptions()
        compose.onAllNodesWithTag("code_option_delete").assertCountEquals(0)
        compose.onNodeWithTag("code_option_copy").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("code_copied"), WAIT_MILLIS)
        assertEquals(code, clipboardText())
        assertTrue(notes.changes().isEmpty())
    }

    // code-blocks#AC-027 note-editor#AC-062 state:editor-code-readonly
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("editor-readonly-code-note")
    fun aReadOnlyNoteOffersNoWayToChangeItsCode() {
        openGroceries()

        compose.onNodeWithTag(CODE).assertIsDisplayed()
        compose.onNodeWithTag("editor_tool_add").assertIsNotEnabled()
        compose.onNodeWithTag("editor_tool_undo").assertIsNotEnabled()
        compose.onAllNodesWithTag("editor_body_gap").assertCountEquals(0)
        compose.onNodeWithTag("code_language", useUnmergedTree = true).assert(hasClickAction().not())
    }

    // code-blocks#AC-035 code-blocks#AC-053
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-conflict-latest", outcomes = ["conflict"], holdFirstChange = true)
    fun theKeptDraftOffersCopyOnlyForItsCode() {
        openGroceries()
        focusAtEnd()
        insertCode()
        type("kept")
        // The first save is answered only now, so the kept draft holds what was typed.
        notes.releaseChange()
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_conflict_dialog"), WAIT_MILLIS)
        compose.onNodeWithTag("editor_view_draft").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_conflict_draft"), WAIT_MILLIS)

        compose.onNodeWithTag(CODE).assertIsDisplayed()
        openOptions()
        compose.onAllNodesWithTag("code_option_delete").assertCountEquals(0)
        compose.onNodeWithTag("code_option_copy").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("code_copied"), WAIT_MILLIS)
        assertEquals("kept", clipboardText())
    }

    // code-blocks#AC-019 code-blocks#AC-020 code-blocks#AC-021
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun backspaceAtABlocksEdgesChangesOnlyABlankLineAfterIt() {
        openGroceries()
        focusAtEnd()
        insertCode()
        type("val a = 1")

        // Backspace at the start of the code changes nothing.
        compose.onNodeWithTag(CODE).performClick()
        awaitQuietKeyboard()
        compose.onNodeWithTag(CODE).performTextInputSelection(TextRange.Zero)
        compose.waitForIdle()
        press(KeyEvent.KEYCODE_DEL)
        compose.onNodeWithTag(CODE).assertIsFocused()
        assertEquals("val a = 1", textOf(CODE))
        assertEquals(1, codes().size)

        // A blank line after the block is removed, and the cursor goes to the end of the code.
        compose.onNodeWithTag("editor_body_gap").performScrollTo().performClick()
        compose.waitUntil(WAIT_MILLIS) { bodies().size == 2 }
        compose.onAllNodesWithTag(BODY)[1].assertIsFocused()
        press(KeyEvent.KEYCODE_DEL)
        compose.waitUntil(WAIT_MILLIS) { bodies().size == 1 }
        compose.onNodeWithTag(CODE).assertIsFocused()
        assertEquals("val a = 1", textOf(CODE))
        assertEquals(TextRange(9), selection(codes().single().id))

        // A text line after the block: Backspace at its start changes nothing and joins nothing.
        compose.onNodeWithTag("editor_body_gap").performScrollTo().performClick()
        compose.waitUntil(WAIT_MILLIS) { bodies().size == 2 }
        type("After")
        compose.onAllNodesWithTag(BODY)[1].performClick()
        awaitQuietKeyboard()
        compose.onAllNodesWithTag(BODY)[1].performTextInputSelection(TextRange.Zero)
        compose.waitForIdle()
        press(KeyEvent.KEYCODE_DEL)
        compose.onAllNodesWithTag(BODY)[1].assertIsFocused()
        assertEquals("After", textOf(bodies()[1].id))
        assertEquals("val a = 1", textOf(CODE))
        assertEquals(1, codes().size)
        assertEquals(2, bodies().size)
        awaitSaved()
    }

    // note-editor#AC-161
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun applyingABlockTypeChangesTheTouchedLineAndClosesThePanel() {
        openGroceries()
        focusAtEnd()
        compose.onNodeWithTag("editor_tool_add").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("basic_blocks_panel"), WAIT_MILLIS)
        compose.waitUntil(WAIT_MILLIS) { !imeVisible() }
        compose.onNodeWithTag("basic_blocks_panel").performScrollToNode(hasTestTag("editor_block_heading_1"))
        compose.onNodeWithTag("editor_block_heading_1").performClick()
        compose.waitUntil(WAIT_MILLIS) { !panelShown() }
        compose.waitForIdle()
        compose.onNodeWithTag(BODY).assertIsFocused()
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        // A typed line's shown text begins with the two blank characters that draw its room; they are not in the note.
        assertEquals("\u202F\u202F$FIRST_LINE", textOf(BODY))
        compose.waitUntil(WAIT_MILLIS) { savedBlocks().firstOrNull() == "heading_1:$FIRST_LINE" }
        awaitSaved()
    }

    // note-editor#AC-162
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun closingThePanelWithAddOrBackChangesNoBlock() {
        openGroceries()
        focusAtEnd()
        compose.onNodeWithTag("editor_tool_add").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("basic_blocks_panel"), WAIT_MILLIS)
        compose.waitUntil(WAIT_MILLIS) { !imeVisible() }
        compose.onNodeWithTag("editor_tool_add").performClick()
        compose.waitUntil(WAIT_MILLIS) { !panelShown() }
        assertTrue(codes().isEmpty())

        compose.onNodeWithTag("editor_tool_add").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("basic_blocks_panel"), WAIT_MILLIS)
        compose.waitUntil(WAIT_MILLIS) { !imeVisible() }
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitUntil(WAIT_MILLIS) { !panelShown() }
        compose.onNodeWithTag("editor_back").assertExists()
        assertTrue(codes().isEmpty())
        assertEquals(FIRST_LINE, textOf(BODY))
    }

    // A save still in flight outlives the screen and leaves its draft for the next test, which then opens on a
    // conflict. The status shows from the edit until the service has acknowledged it.
    // code-blocks#AC-002 code-blocks#AC-041 code-blocks#AC-042 code-blocks#AC-043 code-blocks#AC-045
    // code-blocks#AC-056 state:editor-code-language
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun chooseALanguageSeeItColoredAndReopen() {
        openGroceries()
        focusAtEnd()
        insertCode()
        type("val a = \"b\" // c")
        compose.onNodeWithTag("code_language").assertTextEquals("Plain Text")
        assertEquals(emptyList<String>(), coloredText())

        openLanguages()
        compose.onAllNodesWithTag(OPTION).assertCountEquals(16)
        compose.onNode(hasTestTag(OPTION) and hasText("Plain Text")).assertIsSelected()
        compose.onNodeWithTag("code_language_cancel").performClick()
        compose.waitUntil(WAIT_MILLIS) { compose.onAllNodesWithTag(OPTION).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithTag("code_language").assertTextEquals("Plain Text")
        awaitQuietKeyboard()
        assertFalse("the keyboard came back", imeVisible())

        openLanguages()
        compose.onNode(hasTestTag(OPTION) and hasText("Kotlin")).performScrollTo().performClick()
        compose.waitUntil(WAIT_MILLIS) { coloredText() == listOf("val", "\"b\"", "// c") }
        compose.onNodeWithTag("code_language").assertTextEquals("Kotlin")
        compose.onNodeWithContentDescription("Code, Kotlin").assertExists()
        awaitQuietKeyboard()
        assertFalse("the keyboard came back", imeVisible())

        // Colors follow what is typed, which arrives as typed.
        compose.onNodeWithTag(CODE).performClick()
        compose.onNodeWithTag(CODE).performTextInputSelection(TextRange(textOf(CODE).length))
        press(KeyEvent.KEYCODE_ENTER)
        type("return")
        compose.waitUntil(WAIT_MILLIS) { coloredText() == listOf("val", "\"b\"", "// c", "return") }
        assertEquals("val a = \"b\" // c\nreturn", textOf(CODE))

        awaitSaved()
        compose.onNodeWithTag("editor_back").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("notes_title_card"), WAIT_MILLIS)
        openGroceries()
        compose.waitUntilAtLeastOneExists(hasTestTag(CODE), WAIT_MILLIS)
        compose.onNodeWithTag("code_language").assertTextEquals("Kotlin")
        compose.waitUntil(WAIT_MILLIS) { coloredText() == listOf("val", "\"b\"", "// c", "return") }
    }

    private fun openLanguages() {
        compose.onNodeWithTag("code_language").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(OPTION), WAIT_MILLIS)
    }

    // What the code field draws in a color of its own, as its semantics report it.
    private fun coloredText(): List<String> {
        val drawn = compose.onNodeWithTag(CODE).fetchSemanticsNode().config[SemanticsProperties.EditableText]
        return drawn.spanStyles.filter {
            it.item.color.isSpecified
        }.sortedBy { it.start }.map { drawn.text.substring(it.start, it.end) }
    }

    private fun twoCodeBlocksAroundText() {
        openGroceries()
        focusAtEnd()
        insertCode()
        type("val a = 1")

        // The empty space below the block starts a text line.
        compose.onNodeWithTag("editor_body_gap").performScrollTo().performClick()
        compose.waitUntil(WAIT_MILLIS) { bodies().size == 2 }
        compose.onAllNodesWithTag(BODY)[1].assertIsFocused()
        type("After")
        insertCode()
        type("two")
        compose.onAllNodesWithTag(CODE).assertCountEquals(2)
    }

    private fun focusTheTextBetween() {
        compose.onAllNodesWithTag(BODY)[1].performScrollTo().performClick()
        compose.waitForIdle()
        compose.onAllNodesWithTag(BODY)[1].assertIsFocused()
        assertTrue("the keyboard closed", imeVisible())
    }

    private fun awaitSaved() = compose.waitUntil(WAIT_MILLIS) {
        compose.onAllNodesWithTag("editor_sync_status").fetchSemanticsNodes().isEmpty()
    }

    // The keyboard answers a tap or a focus change on its own time. An answer that lands between a change made here and
    // the next frame still holds the old text, and the field takes it back.
    private fun awaitQuietKeyboard() {
        compose.waitForIdle()
        InstrumentationRegistry.getInstrumentation().uiAutomation.waitForIdle(QUIET_MILLIS, WAIT_MILLIS)
        compose.waitForIdle()
    }

    private fun openGroceries() {
        Auth0Scenarios.load("notes-authenticated-titles.json").case("titlesLoaded")
        compose.waitUntilAtLeastOneExists(hasTestTag("notes_title_card"), WAIT_MILLIS)
        compose.onNodeWithText("Groceries").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(BODY), WAIT_MILLIS)
        compose.waitUntil(WAIT_MILLIS) { textOf(bodies().first().id).isNotEmpty() }
    }

    private fun focusAtEnd() {
        compose.onNodeWithTag(BODY).performClick()
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        awaitQuietKeyboard()
        compose.onNodeWithTag(BODY).performTextInputSelection(TextRange(FIRST_LINE.length))
        compose.waitForIdle()
    }

    private fun panelShown() = compose.onAllNodesWithTag("basic_blocks_panel").fetchSemanticsNodes().isNotEmpty()

    private fun insertCode() {
        val before = codes().size
        compose.onNodeWithTag("editor_tool_add").performClick()
        compose.waitUntil(WAIT_MILLIS) { !imeVisible() }
        compose.waitUntilAtLeastOneExists(hasTestTag("basic_blocks_panel"), WAIT_MILLIS)
        compose.onNodeWithTag("basic_blocks_panel").performScrollToNode(hasTestTag("editor_block_code"))
        compose.onNodeWithTag("editor_block_code").performClick()
        compose.waitUntil(WAIT_MILLIS) { codes().size == before + 1 && imeVisible() }
        compose.waitForIdle()
    }

    private fun openOptions() {
        compose.onNodeWithTag("code_more").performScrollTo().performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("code_option_copy"), WAIT_MILLIS)
        compose.waitUntil(WAIT_MILLIS) { !imeVisible() }
    }

    private fun dismissSheet() {
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitUntil(WAIT_MILLIS) {
            compose.onAllNodesWithTag("code_options_sheet").fetchSemanticsNodes().isEmpty()
        }
        compose.waitForIdle()
    }

    private fun type(text: String) {
        val connection = inputConnection()
        compose.runOnUiThread {
            connection.finishComposingText()
            connection.commitText(text, 1)
        }
        compose.waitForIdle()
    }

    private fun press(key: Int) {
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(key)
        compose.waitForIdle()
    }

    private fun chord(key: Int) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.sendKeySync(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, key, 0, KeyEvent.META_CTRL_ON))
        instrumentation.sendKeySync(KeyEvent(0, 0, KeyEvent.ACTION_UP, key, 0, KeyEvent.META_CTRL_ON))
        compose.waitForIdle()
    }

    private fun inputConnection(): InputConnection {
        var connection: InputConnection? = null
        compose.runOnUiThread { connection = compose.activity.currentFocus?.onCreateInputConnection(EditorInfo()) }
        return checkNotNull(connection) { "The focused view offered no input connection" }
    }

    private fun clipboard() = compose.activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    private fun setClipboard(text: String) = compose.runOnUiThread {
        clipboard().setPrimaryClip(ClipData.newPlainText("test", text))
    }

    private fun clipboardText(): String {
        var text = ""
        compose.runOnUiThread { text = clipboard().primaryClip?.getItemAt(0)?.text.toString() }
        return text
    }

    private fun paste(tag: String) {
        awaitQuietKeyboard()
        compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.PasteText)
        compose.waitForIdle()
    }

    private fun setTitleFromClipboard() {
        compose.onNodeWithTag("editor_title").performClick()
        paste("editor_title")
        compose.waitUntil(WAIT_MILLIS) { "one" in textOf("editor_title") }
    }

    private fun bodies() = compose.onAllNodesWithTag(BODY).fetchSemanticsNodes()

    private fun codes() = compose.onAllNodesWithTag(CODE).fetchSemanticsNodes()

    private fun codeTexts() = codes().map { it.config[SemanticsProperties.EditableText].text }

    private fun textOf(tag: String): String =
        compose.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    private fun textOf(id: Int): String =
        (bodies() + codes()).first { it.id == id }.config[SemanticsProperties.EditableText].text

    private fun selection(id: Int): TextRange =
        (bodies() + codes()).first { it.id == id }.config[SemanticsProperties.TextSelectionRange]

    private fun selectionCollapsed(id: Int) = selection(id).collapsed

    private fun boundsOf(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().first().boundsInRoot

    private fun layoutOf(tag: String): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithTag(tag, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.first()
    }

    // Every code line stands exactly beside its number: the same top and baseline on screen, an empty line included.
    private fun assertLinesNumbered(lines: Int) {
        val numbers = layoutOf("code_line_numbers")
        val code = layoutOf(CODE)
        val numbersTop = compose.onNodeWithTag("code_line_numbers", useUnmergedTree = true)
            .fetchSemanticsNode().positionInRoot.y
        val codeTop = compose.onNodeWithTag(CODE).fetchSemanticsNode().positionInRoot.y
        assertEquals((1..lines).joinToString("\n"), numbers.layoutInput.text.text)
        assertEquals(lines, numbers.lineCount)
        assertEquals(lines, code.lineCount)
        repeat(lines) { line ->
            val number = line + 1
            assertEquals(
                "top of line $number",
                numbersTop + numbers.getLineTop(line),
                codeTop + code.getLineTop(line),
                0f
            )
            val bottom = codeTop + code.getLineBottom(line)
            assertEquals("bottom of line $number", numbersTop + numbers.getLineBottom(line), bottom, 0f)
        }
        assertEquals("first baseline", numbersTop + numbers.firstBaseline, codeTop + code.firstBaseline, 0f)
        assertEquals("last baseline", numbersTop + numbers.lastBaseline, codeTop + code.lastBaseline, 0f)
    }

    // The last save's blocks as type:text.
    private fun savedBlocks(): List<String> {
        val sent = notes.changes().lastOrNull()?.second ?: return emptyList()
        val blocks = JSONObject(JSONObject(sent).getString("content")).getJSONArray("blocks")
        return (0 until blocks.length()).map(blocks::getJSONObject).map { block ->
            val runs = block.getJSONArray("children")
            val text = (0 until runs.length()).joinToString("") { runs.getJSONObject(it).getString("text") }
            "${block.getString("type")}:$text"
        }
    }

    private fun assertAboveKeyboard(vararg tags: String) {
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        compose.waitForIdle()
        val root = compose.activity.window.decorView
        val insets = checkNotNull(ViewCompat.getRootWindowInsets(root))
        val keyboardTop = root.height - insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
        val cursor = layoutOf(CODE).getCursorRect(selection(codes().first().id).end)
        val cursorBottom = codes().first().positionInWindow.y + cursor.bottom
        assertTrue("the cursor is under the keyboard", cursorBottom <= keyboardTop + 1)
        tags.drop(1).forEach {
            assertTrue("$it is under the keyboard", boundsOf(it).bottom <= keyboardTop + 1)
        }
    }

    // code-blocks#AC-006 keyboard-dismiss:code_block_input
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun backClosesTheKeyboardFromCodeAndPutsTheToolbarBack() {
        openGroceries()
        val closedBottom = compose.onNodeWithTag("editor_tool_add").fetchSemanticsNode().boundsInWindow.bottom
        focusAtEnd()
        insertCode()
        assertToolbarAboveKeyboard()

        Espresso.pressBack()

        compose.waitUntil(WAIT_MILLIS) { !imeVisible() }
        compose.waitForIdle()
        val insets = checkNotNull(ViewCompat.getRootWindowInsets(compose.activity.window.decorView))
        assertEquals(0, insets.getInsets(WindowInsetsCompat.Type.ime()).bottom)
        val restoredBottom = compose.onNodeWithTag("editor_tool_add").fetchSemanticsNode().boundsInWindow.bottom
        assertEquals("the toolbar did not go back down", closedBottom, restoredBottom, 1f)
    }

    private fun assertToolbarAboveKeyboard(tag: String = "editor_tool_add") {
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        compose.waitForIdle()
        val root = compose.activity.window.decorView
        val insets = checkNotNull(ViewCompat.getRootWindowInsets(root))
        val keyboardTop = root.height - insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
        val toolbar = compose.onNodeWithTag(tag)
        // The keyboard reports itself visible while the toolbar is still moving up with it.
        compose.waitUntil(WAIT_MILLIS) { toolbar.fetchSemanticsNode().boundsInWindow.bottom <= keyboardTop + 1 }
        val toolbarBottom = toolbar.fetchSemanticsNode().boundsInWindow.bottom
        assertTrue("the toolbar is under the keyboard", toolbarBottom <= keyboardTop + 1)
    }

    private fun imeVisible(): Boolean {
        val insets = ViewCompat.getRootWindowInsets(compose.activity.window.decorView)
        return insets?.isVisible(WindowInsetsCompat.Type.ime()) == true
    }
}
