package com.example.notesapp

import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInputSelection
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
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private const val WAIT_MILLIS = 15_000L
private const val BODY = "editor_body"
private const val BOX = "editor_checkbox"
private const val TOOL = "editor_tool_checklist"

// Checklist items in the shipped app on the real Android runtime, with the calls a keyboard makes.
@HiltAndroidTest
@OptIn(ExperimentalTestApi::class)
class NoteChecklistJourneyTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val initialAccount = InitialAccountRule(hiltRule)

    @get:Rule(order = 2)
    val notes = NotesFixtureRule()

    @get:Rule(order = 3)
    val compose = createAndroidComposeRule<MainActivity>()

    // note-editor#AC-029 note-editor#AC-142 note-editor#AC-144 note-editor#AC-145 note-editor#AC-150
    // note-editor#AC-151 note-editor#AC-156 note-editor#AC-157 keyboard-open:editor_body
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun makeAChecklistTickItSaveAndReopen() {
        openGroceries()
        compose.onNodeWithTag(TOOL).assertIsEnabled().performClick()
        assertEquals(1, boxes().size)
        compose.onAllNodesWithTag(BOX)[0].performClick()
        compose.onNodeWithTag(BODY).assertIsNotFocused()
        assertFalse("ticking opened the keyboard", imeVisible())

        focusAtEnd()
        assertEquals(
            "active",
            compose.onNodeWithTag(TOOL).fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        )
        type("\n")
        type("Butter")
        type("\n")
        assertEquals(listOf(ToggleableState.On, ToggleableState.Off, ToggleableState.Off), boxes())
        type("\n")
        assertEquals(listOf(ToggleableState.On, ToggleableState.Off), boxes())
        assertAboveKeyboard()
        type("Later")

        compose.waitUntil(WAIT_MILLIS) { savedLines().lastOrNull() == "paragraph:false" && savedLines().size == 3 }
        assertEquals(listOf("checkbox:true", "checkbox:false", "paragraph:false"), savedLines())

        compose.onNodeWithTag("editor_back").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("notes_title_card"), WAIT_MILLIS)
        openGroceries()
        compose.waitUntil(WAIT_MILLIS) { boxes().size == 2 }
        assertEquals(listOf(ToggleableState.On, ToggleableState.Off), boxes())
    }

    // note-editor#AC-152
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun backspaceFromTheOnScreenKeyboardEndsTheFirstItemOfTheNote() = endsTheFirstItem {
        val connection = inputConnection()
        compose.runOnUiThread { connection.deleteSurroundingText(1, 0) }
    }

    // note-editor#AC-152
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun backspaceFromAHardwareKeyboardEndsTheFirstItemOfTheNote() = endsTheFirstItem {
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_DEL)
    }

    // note-editor#AC-160 note-editor#AC-171 keyboard-open:editor_body state:editor-blocks-keyboard
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun backspaceFromTheOnScreenKeyboardEndsAHeadingOnTheFirstLine() {
        openGroceries()
        focusAtEnd()
        chooseBlock("editor_block_heading_1")
        focusAt(0)
        assertAboveKeyboard()

        val connection = inputConnection()
        compose.runOnUiThread { connection.deleteSurroundingText(1, 0) }

        compose.waitUntil(WAIT_MILLIS) {
            compose.onAllNodesWithTag("editor_line_heading_1").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithTag(BODY).assertTextContains("Milk, eggs, bread")
    }

    // note-editor#AC-174 note-editor#AC-177 note-editor#AC-178
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun aDeleteFromTheKeyboardOpensAClosedToggleAndKeepsItsLines() {
        openGroceries()
        focusAtEnd()
        chooseBlock("editor_block_toggle")
        focusAt("Milk, eggs, bread".length)
        type("\n")
        type("Hidden")
        compose.onNodeWithTag("editor_toggle").performClick()
        compose.waitUntil(WAIT_MILLIS) { toggleState() == "closed" }
        focusAt("Milk, eggs, bread".length)

        // A forward delete at the end of the toggle's text would join the first hidden line.
        val connection = inputConnection()
        compose.runOnUiThread { connection.deleteSurroundingText(0, 1) }

        compose.waitUntil(WAIT_MILLIS) { toggleState() == "open" }
        compose.onNodeWithTag(BODY).assertTextContains("Hidden", substring = true)
    }

    private fun chooseBlock(tile: String) {
        compose.onNodeWithTag("editor_tool_add").performClick()
        compose.waitUntil(WAIT_MILLIS) { !imeVisible() }
        compose.onNodeWithTag(tile).performClick()
        compose.waitForIdle()
    }

    private fun focusAt(offset: Int) {
        compose.onNodeWithTag(BODY).performClick()
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        compose.onNodeWithTag(BODY).performTextInputSelection(TextRange(offset))
        compose.waitForIdle()
    }

    private fun toggleState() =
        compose.onNodeWithTag("editor_toggle").fetchSemanticsNode().config[SemanticsProperties.StateDescription]

    private fun endsTheFirstItem(backspace: () -> Unit) {
        openGroceries()
        focusAtEnd()
        compose.onNodeWithTag(BODY).performTextInputSelection(TextRange(0))
        // The second time the keyboard has marked the first word as unfinished.
        repeat(2) {
            compose.onNodeWithTag(TOOL).performClick()
            compose.waitForIdle()
            assertEquals(1, boxes().size)
            backspace()
            compose.waitUntil(WAIT_MILLIS) { boxes().isEmpty() }
            compose.onNodeWithTag(BODY).assertTextContains("Milk, eggs, bread")
        }
        assertTrue("the keyboard closed", imeVisible())
    }

    private fun openGroceries() {
        Auth0Scenarios.load("notes-authenticated-titles.json").case("titlesLoaded")
        compose.waitUntilAtLeastOneExists(hasTestTag("notes_title_card"), WAIT_MILLIS)
        compose.onNodeWithText("Groceries").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(BODY), WAIT_MILLIS)
        compose.waitUntil(WAIT_MILLIS) { bodyLength() > 0 }
    }

    private fun focusAtEnd() {
        compose.onNodeWithTag(BODY).performClick()
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        compose.onNodeWithTag(BODY).performTextInputSelection(TextRange("Milk, eggs, bread".length))
        compose.waitForIdle()
    }

    private fun type(text: String) {
        val connection = inputConnection()
        compose.runOnUiThread { connection.commitText(text, 1) }
        compose.waitForIdle()
    }

    private fun inputConnection(): InputConnection {
        var connection: InputConnection? = null
        compose.runOnUiThread { connection = compose.activity.currentFocus?.onCreateInputConnection(EditorInfo()) }
        return checkNotNull(connection) { "The focused view offered no input connection" }
    }

    private fun boxes(): List<ToggleableState> = compose.onAllNodesWithTag(BOX).fetchSemanticsNodes()
        .sortedBy { it.boundsInRoot.top }.map { it.config[SemanticsProperties.ToggleableState] }

    private fun bodyLength(): Int =
        compose.onNodeWithTag(BODY).fetchSemanticsNode().config[SemanticsProperties.EditableText].length

    // The lines of the last save, as type:checked.
    private fun savedLines(): List<String> {
        val sent = notes.changes().lastOrNull()?.second ?: return emptyList()
        val blocks = JSONObject(JSONObject(sent).getString("content")).getJSONArray("blocks")
        return (0 until blocks.length()).map(blocks::getJSONObject)
            .map { "${it.getString("type")}:${it.getBoolean("checked")}" }
    }

    // The items and the Checklist tool stay in view while the keyboard is open.
    private fun assertAboveKeyboard() {
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        val root = compose.activity.window.decorView
        val insets = checkNotNull(ViewCompat.getRootWindowInsets(root))
        val keyboardTop = root.height - insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
        val shown = compose.onAllNodesWithTag(BOX).fetchSemanticsNodes() +
            compose.onNodeWithTag(TOOL).fetchSemanticsNode()
        shown.forEach {
            val bottom = it.boundsInWindow.bottom
            assertTrue("a control's bottom $bottom is under the keyboard top $keyboardTop", bottom <= keyboardTop)
        }
    }

    private fun imeVisible(): Boolean {
        val insets = ViewCompat.getRootWindowInsets(compose.activity.window.decorView)
        return insets?.isVisible(WindowInsetsCompat.Type.ime()) == true
    }
}
