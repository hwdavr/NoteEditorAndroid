package com.example.notesapp

import android.text.InputType
import android.view.KeyEvent
import android.view.ViewTreeObserver
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.platform.app.InstrumentationRegistry
import com.example.notesapp.auth.Auth0Scenarios
import com.example.notesapp.auth.InitialAccount
import com.example.notesapp.auth.InitialAccountRule
import com.example.notesapp.auth.SessionStorage
import com.example.notesapp.auth.case
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private const val WAIT_MILLIS = 15_000L
private const val QUIET_MILLIS = 500L
private const val BODY = "editor_body"
private const val CODE = "code_block_input"
private const val FIRST_LINE = "Milk, eggs, bread"
private const val LONG_LINE_LENGTH = 160
private const val COMPOSED = "\u4f60"

// The real boundary of code-blocks AC-006 on the shipped app: MainActivity, the code card added from the blocks panel,
// and the calls the soft keyboard makes on the focused field's InputConnection, plus hardware keys through the
// instrumentation. Nothing here renders a test-only copy of the editor.
@HiltAndroidTest
@OptIn(ExperimentalTestApi::class)
class NoteEditorCodeInputPlatformTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val initialAccount = InitialAccountRule(hiltRule)

    @get:Rule(order = 2)
    val notes = NotesFixtureRule()

    @get:Rule(order = 3)
    val compose = createAndroidComposeRule<MainActivity>()

    // code-blocks#AC-006
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun composingAndCommittedInputStaysExactlyAsTypedAndTheAutomaticPeriodIsUndone() {
        openGroceries()
        focusAtEnd()
        insertCode()
        compose.onNodeWithTag(CODE).assertIsFocused()
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }

        // The keyboard's input type: no autocorrect, no capitals, and suggestions still offered.
        val info = EditorInfo()
        compose.runOnUiThread { compose.activity.currentFocus?.onCreateInputConnection(info) }
        assertEquals("autocorrect is asked for", 0, info.inputType and InputType.TYPE_TEXT_FLAG_AUTO_CORRECT)
        val capitals = InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_CAP_WORDS or
            InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        assertEquals("capitals are asked for", 0, info.inputType and capitals)
        assertEquals(InputType.TYPE_TEXT_VARIATION_URI, info.inputType and InputType.TYPE_MASK_VARIATION)
        assertEquals(0, info.inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)

        composing("va")
        composing("val")
        commit("val")
        say(" teh = \"a -- b\"...  'c'")
        press(KeyEvent.KEYCODE_ENTER)
        say("    ")
        composing("ni")
        composing(COMPOSED)
        keyboard { it.finishComposingText() }
        press(KeyEvent.KEYCODE_ENTER)
        press(KeyEvent.KEYCODE_ENTER)

        val entered = "val teh = \"a -- b\"...  'c'\n    $COMPOSED\n\n"
        assertEquals(entered, codeText())

        // Two spaces: the keyboard's automatic period is undone and both typed spaces stay.
        say("a ")
        automaticPeriod()
        assertEquals("${entered}a  ", codeText())

        // A delete of the two spaces, then a typed period and space: the period stays.
        keyboard { it.deleteSurroundingText(2, 0) }
        commit(".")
        commit(" ")
        assertEquals("${entered}a. ", codeText())
        assertEquals("${entered}a. ".length, selectionOf(CODE).end)
    }

    // code-blocks#AC-006
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun aLongLineScrollsSidewaysAloneAndFocusMovesBetweenFieldsWithTheKeyboardOpen() {
        openGroceries()
        focusAtEnd()
        insertCode()
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }

        val textLeft = boundsOf(BODY).left
        val bodyWidth = boundsOf(BODY).width
        say("x".repeat(LONG_LINE_LENGTH))
        assertEquals(1, layoutOf(CODE).lineCount)

        val end = scroll()
        assertTrue("The line did not become wider than the card", end.second > 0f)
        compose.waitUntil(WAIT_MILLIS) { cursorShownSideways() }
        assertEquals("The rest of the note moved sideways", textLeft, boundsOf(BODY).left)
        assertEquals("The rest of the note changed width", bodyWidth, boundsOf(BODY).width)

        compose.onNode(sidewaysScroller).performTouchInput { swipeRight() }
        compose.waitForIdle()
        assertTrue("A swipe did not scroll back", scroll().first < end.first)

        // The keyboard stays open between the code field and the text field, and each one takes the typed text.
        var hidden = 0
        val watch = ViewTreeObserver.OnPreDrawListener {
            if (!imeVisible()) hidden++
            true
        }
        compose.runOnUiThread { compose.activity.window.decorView.viewTreeObserver.addOnPreDrawListener(watch) }
        compose.onAllNodesWithTag(BODY)[0].performScrollTo().performClick()
        compose.waitForIdle()
        compose.onAllNodesWithTag(BODY)[0].assertIsFocused()
        assertTrue("the text field closed the keyboard", imeVisible())

        compose.onNodeWithTag(CODE).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(CODE).assertIsFocused()
        assertTrue("the code field closed the keyboard", imeVisible())
        compose.onNodeWithTag(CODE).performTextInputSelection(TextRange(codeText().length))
        compose.waitForIdle()
        say("y")
        compose.waitUntil(WAIT_MILLIS) { cursorShownSideways() }
        say("\nz")
        compose.waitUntil(WAIT_MILLIS) { cursorShownSideways() }
        compose.runOnUiThread { compose.activity.window.decorView.viewTreeObserver.removeOnPreDrawListener(watch) }

        assertEquals("The keyboard was away between two fields", 0, hidden)
        assertEquals("x".repeat(LONG_LINE_LENGTH) + "y\nz", codeText())
    }

    // code-blocks#AC-006
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun backspaceAtAFieldsStartChangesNothingInCodeOrInTheTextAfterIt() {
        openGroceries()
        focusAtEnd()
        insertCode()
        say("fun a()")
        keyboard { it.deleteSurroundingText(1, 0) }
        assertEquals("fun a(", codeText())

        // Hardware Backspace at the start of the code: heard, and the code and its block stay as they are.
        compose.onNodeWithTag(CODE).performTextInputSelection(TextRange.Zero)
        compose.waitForIdle()
        press(KeyEvent.KEYCODE_DEL)
        compose.onNodeWithTag(CODE).assertIsFocused()
        assertEquals("fun a(", codeText())
        assertEquals(1, codes().size)

        // Soft Backspace at the same place: nothing changes either.
        keyboard { it.deleteSurroundingText(1, 0) }
        assertEquals("fun a(", codeText())
        assertTrue(imeVisible())

        // The empty space below the block starts a text line; Backspace at its start changes no block.
        compose.onNodeWithTag("editor_body_gap").performScrollTo().performClick()
        compose.waitUntil(WAIT_MILLIS) { bodies().size == 2 }
        compose.onAllNodesWithTag(BODY)[1].assertIsFocused()
        say("After")
        compose.onAllNodesWithTag(BODY)[1].performTextInputSelection(TextRange.Zero)
        compose.waitForIdle()
        press(KeyEvent.KEYCODE_DEL)
        compose.onAllNodesWithTag(BODY)[1].assertIsFocused()
        assertEquals("After", bodyTextAt(1))
        assertEquals("fun a(", codeText())
        assertEquals(1, codes().size)
    }

    private fun openGroceries() {
        Auth0Scenarios.load("notes-authenticated-titles.json").case("titlesLoaded")
        compose.waitUntilAtLeastOneExists(hasTestTag("notes_title_card"), WAIT_MILLIS)
        compose.onNodeWithText("Groceries").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(BODY), WAIT_MILLIS)
        compose.waitUntil(WAIT_MILLIS) { bodyTextAt(0).isNotEmpty() }
    }

    private fun focusAtEnd() {
        compose.onNodeWithTag(BODY).performClick()
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        awaitQuietKeyboard()
        compose.onNodeWithTag(BODY).performTextInputSelection(TextRange(FIRST_LINE.length))
        compose.waitForIdle()
    }

    private fun insertCode() {
        val before = codes().size
        compose.onNodeWithTag("editor_tool_add").performClick()
        compose.waitUntil(WAIT_MILLIS) { !imeVisible() }
        compose.waitUntilAtLeastOneExists(hasTestTag("basic_blocks_panel"), WAIT_MILLIS)
        compose.onNodeWithTag("basic_blocks_panel").performScrollToNode(hasTestTag("editor_block_code"))
        compose.onNodeWithTag("editor_block_code").performClick()
        compose.waitUntil(WAIT_MILLIS) { codes().size == before + 1 && imeVisible() }
        compose.onAllNodesWithTag(CODE).assertCountEquals(before + 1)
        compose.waitForIdle()
    }

    // The keyboard answers a tap or a focus change on its own time; wait for its answer before typing.
    private fun awaitQuietKeyboard() {
        compose.waitForIdle()
        InstrumentationRegistry.getInstrumentation().uiAutomation.waitForIdle(QUIET_MILLIS, WAIT_MILLIS)
        compose.waitForIdle()
    }

    // A keyboard's composing text: the word being typed is marked, and a later call replaces the mark.
    private fun composing(text: String) = keyboard { it.setComposingText(text, 1) }

    // A keyboard commits the marked word as it is.
    private fun commit(text: String) = keyboard { it.commitText(text, 1) }

    // Typed text: the keyboard ends its own mark before it commits something new, in one turn of the main thread.
    private fun say(text: String) = keyboard {
        it.finishComposingText()
        it.commitText(text, 1)
    }

    // The keyboard turns the second space into ". " in one batch; the code field keeps the typed spaces.
    private fun automaticPeriod() = keyboard {
        it.finishComposingText()
        it.beginBatchEdit()
        it.deleteSurroundingText(1, 0)
        it.commitText(". ", 1)
        it.endBatchEdit()
    }

    // Runs one call the keyboard makes on the focused field's input connection, on the main thread.
    private fun keyboard(call: (InputConnection) -> Unit) {
        val connection = inputConnection()
        compose.runOnUiThread { call(connection) }
        compose.waitForIdle()
    }

    private fun press(key: Int) {
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(key)
        compose.waitForIdle()
    }

    private fun inputConnection(): InputConnection {
        var connection: InputConnection? = null
        compose.runOnUiThread { connection = compose.activity.currentFocus?.onCreateInputConnection(EditorInfo()) }
        return checkNotNull(connection) { "The focused view offered no input connection" }
    }

    private fun imeVisible(): Boolean {
        var visible = false
        compose.runOnUiThread {
            visible = ViewCompat.getRootWindowInsets(compose.activity.window.decorView)
                ?.isVisible(WindowInsetsCompat.Type.ime()) == true
        }
        return visible
    }

    private fun codes() = compose.onAllNodesWithTag(CODE).fetchSemanticsNodes()

    private fun bodies() = compose.onAllNodesWithTag(BODY).fetchSemanticsNodes()

    private fun codeText(): String =
        compose.onNodeWithTag(CODE).fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    private fun bodyTextAt(index: Int): String {
        return bodies()[index].config[SemanticsProperties.EditableText].text
    }

    private fun selectionOf(tag: String): TextRange =
        compose.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]

    private fun boundsOf(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().first().boundsInRoot

    private fun layoutOf(tag: String): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithTag(tag, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.first()
    }

    private val sidewaysScroller =
        SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange) and
            hasAnyDescendant(hasTestTag(CODE))

    /** The sideways scroll position and its greatest value. */
    private fun scroll(): Pair<Float, Float> {
        val range = compose.onNode(sidewaysScroller).fetchSemanticsNode()
            .config[SemanticsProperties.HorizontalScrollAxisRange]
        return range.value() to range.maxValue()
    }

    private fun cursorShownSideways(): Boolean {
        val cursor = layoutOf(CODE).getCursorRect(selectionOf(CODE).end)
        val field = compose.onNodeWithTag(CODE).fetchSemanticsNode().positionInWindow
        val shown = compose.onNode(sidewaysScroller).fetchSemanticsNode().boundsInWindow
        return field.x + cursor.left >= shown.left - 1 && field.x + cursor.left <= shown.right + 1
    }
}
