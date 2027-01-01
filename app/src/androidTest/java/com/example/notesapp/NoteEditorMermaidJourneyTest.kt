package com.example.notesapp

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInputSelection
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private const val WAIT_MILLIS = 15_000L
private const val QUIET_MILLIS = 500L
private const val BODY = "editor_body"
private const val SOURCE_TAG = "mermaid_source"
private const val FIRST_LINE = "Milk, eggs, bread"
private const val STARTER = "flowchart TD\nA[Start]\nB[Finish]\nA --> B"
private const val EDITED = "flowchart TD\nA[\u7ec8\u70b9]"

// Diagram blocks in the shipped app on the real Android runtime, with the calls a keyboard makes.
@HiltAndroidTest
@OptIn(ExperimentalTestApi::class)
class NoteEditorMermaidJourneyTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val initialAccount = InitialAccountRule(hiltRule)

    @get:Rule(order = 2)
    val notes = NotesFixtureRule()

    @get:Rule(order = 3)
    val compose = createAndroidComposeRule<MainActivity>()

    // mermaid-diagrams#AC-001 mermaid-diagrams#AC-002 mermaid-diagrams#AC-007 mermaid-diagrams#AC-014
    // mermaid-diagrams#AC-030 mermaid-diagrams#AC-031 mermaid-diagrams#AC-032 note-editor#AC-029
    // note-editor#AC-030 note-editor#AC-041 note-editor#AC-163
    // keyboard-open:mermaid_source TC-US-1-PLATFORM
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun insertADiagramFillItSaveAndReopen() {
        openGroceries()
        focusAtEnd()
        insertDiagram()

        compose.onNodeWithTag(SOURCE_TAG).assertIsFocused()
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        assertEquals("", source())
        compose.onNodeWithTag("editor_tool_add").assertIsNotEnabled()
        compose.onNodeWithTag("editor_tool_format").assertIsNotEnabled()
        compose.onNodeWithTag("editor_tool_undo").assertIsEnabled()
        assertToolbarAboveKeyboard()

        chooseTemplate("flowchart")
        compose.waitUntil(WAIT_MILLIS) { source() == STARTER }
        compose.onAllNodesWithTag("mermaid_template_dialog").assertCountEquals(0)

        compose.onNodeWithTag(SOURCE_TAG).performClick()
        awaitQuietKeyboard()
        compose.onNodeWithTag(SOURCE_TAG).performTextInputSelection(TextRange(STARTER.length))
        awaitQuietKeyboard()
        assertEquals(TextRange(STARTER.length), sources().single().config[SemanticsProperties.TextSelectionRange])
        type("\nB --> A")
        val edited = "$STARTER\nB --> A"
        chooseTemplate("state")
        compose.waitUntilAtLeastOneExists(hasTestTag("mermaid_template_dialog"), WAIT_MILLIS)
        compose.onNodeWithTag("mermaid_template_cancel").performClick()
        compose.waitForIdle()
        assertEquals(edited, source())
        chooseTemplate("sequence")
        compose.onNodeWithTag("mermaid_template_replace").performClick()
        compose.waitUntil(WAIT_MILLIS) { source().startsWith("sequenceDiagram") }
        // The keyboard returns after the dialog and moves the toolbar.
        awaitQuietKeyboard()
        compose.onNodeWithTag("editor_tool_undo").performClick()
        compose.waitUntil(WAIT_MILLIS) { source() == edited }

        compose.waitUntil(WAIT_MILLIS) { savedBlocks().lastOrNull() == "mermaid:$edited" }
        assertEquals(listOf("paragraph:$FIRST_LINE", "mermaid:$edited"), savedBlocks())
        awaitSaved()
        compose.onNodeWithTag("editor_back").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("notes_title_card"), WAIT_MILLIS)
        openGroceries()
        compose.waitUntilAtLeastOneExists(hasTestTag(SOURCE_TAG), WAIT_MILLIS)
        assertEquals(edited, source())
    }

    // mermaid-diagrams#AC-030 keyboard-open:mermaid_source keyboard-dismiss:mermaid_source
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun backClosesTheKeyboardFromADiagramAndPutsTheToolbarBack() {
        openGroceries()
        val closedBottom = compose.onNodeWithTag("editor_tool_add").fetchSemanticsNode().boundsInWindow.bottom
        focusAtEnd()
        insertDiagram()
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        assertToolbarAboveKeyboard()

        Espresso.pressBack()

        compose.waitUntil(WAIT_MILLIS) { !imeVisible() }
        compose.waitForIdle()
        val insets = checkNotNull(ViewCompat.getRootWindowInsets(compose.activity.window.decorView))
        assertEquals(0, insets.getInsets(WindowInsetsCompat.Type.ime()).bottom)
        val restoredBottom = compose.onNodeWithTag("editor_tool_add").fetchSemanticsNode().boundsInWindow.bottom
        assertEquals("the toolbar did not go back down", closedBottom, restoredBottom, 1f)
        assertEquals("", source())
    }

    // mermaid-diagrams#AC-018 mermaid-diagrams#AC-019 mermaid-diagrams#AC-020
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun copyAndDeleteADiagramFromItsOptions() {
        setClipboard("unchanged")
        openGroceries()
        focusAtEnd()
        insertDiagram()

        openOptions()
        compose.onNodeWithTag("mermaid_option_copy").assertIsNotEnabled()
        compose.onNodeWithTag("mermaid_option_delete").assertIsEnabled()
        assertEquals("unchanged", clipboardText())
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitUntil(WAIT_MILLIS) {
            compose.onAllNodesWithTag("code_options_sheet").fetchSemanticsNodes().isEmpty()
        }

        compose.onNodeWithTag(SOURCE_TAG).performClick()
        awaitQuietKeyboard()
        type(EDITED)
        openOptions()
        compose.onNodeWithTag("mermaid_option_copy").performClick()
        compose.waitUntil(WAIT_MILLIS) { clipboardText() == EDITED }

        openOptions()
        compose.onNodeWithTag("mermaid_option_delete").performClick()
        compose.waitUntil(WAIT_MILLIS) { sources().isEmpty() }
        assertEquals(FIRST_LINE, bodies().first().config[SemanticsProperties.EditableText].text)
        compose.onNodeWithTag("editor_tool_undo").performClick()
        compose.waitUntil(WAIT_MILLIS) { sources().size == 1 && source() == EDITED }
        compose.onNodeWithTag("editor_tool_redo").performClick()
        compose.waitUntil(WAIT_MILLIS) { sources().isEmpty() }
        awaitSaved()
    }

    // mermaid-diagrams#AC-008 mermaid-diagrams#AC-021 mermaid-diagrams#AC-034 mermaid-diagrams#AC-035
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"], holdFirstChange = true)
    fun anUnacknowledgedDiagramComesBackAfterTheScreenIsRecreated() {
        openGroceries()
        focusAtEnd()
        insertDiagram()
        type(EDITED)
        compose.onAllNodesWithTag("editor_sync_status").onFirst().assertExists()

        compose.activityRule.scenario.recreate()
        compose.waitUntilAtLeastOneExists(hasTestTag(SOURCE_TAG), WAIT_MILLIS)

        assertEquals(EDITED, source())
        notes.releaseChange()
    }

    // mermaid-diagrams#AC-009 mermaid-diagrams#AC-022
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-conflict-latest", outcomes = ["conflict"], holdFirstChange = true)
    fun theKeptDraftShowsItsDiagramSourceToCopyOnly() {
        openGroceries()
        focusAtEnd()
        insertDiagram()
        type(EDITED)
        notes.releaseChange()
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_conflict_dialog"), WAIT_MILLIS)
        compose.onNodeWithTag("editor_view_draft").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_conflict_draft"), WAIT_MILLIS)

        compose.onNodeWithTag("mermaid_draft_source").assertTextEquals(EDITED)
        compose.onAllNodesWithTag(SOURCE_TAG).assertCountEquals(0)
        compose.onAllNodesWithTag("mermaid_template_flowchart").assertCountEquals(0)
        compose.onNodeWithTag("mermaid_draft_copy").performClick()
        compose.waitUntil(WAIT_MILLIS) { clipboardText() == EDITED }
    }

    private fun insertDiagram() {
        compose.onNodeWithTag("editor_tool_add").performClick()
        compose.waitUntil(WAIT_MILLIS) { !imeVisible() }
        compose.waitUntilAtLeastOneExists(hasTestTag("basic_blocks_panel"), WAIT_MILLIS)
        compose.onNodeWithTag("basic_blocks_panel").performScrollToNode(hasTestTag("editor_block_mermaid"))
        compose.onNodeWithTag("editor_block_mermaid").performClick()
        compose.waitUntil(WAIT_MILLIS) { sources().size == 1 && imeVisible() }
        compose.waitForIdle()
    }

    private fun chooseTemplate(name: String) {
        compose.onNodeWithTag("mermaid_template_$name").performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun openOptions() {
        compose.onNodeWithTag("mermaid_more").performScrollTo().performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("mermaid_option_copy"), WAIT_MILLIS)
        compose.waitUntil(WAIT_MILLIS) { !imeVisible() }
    }

    private fun sources() = compose.onAllNodesWithTag(SOURCE_TAG).fetchSemanticsNodes()

    private fun source(): String = sources().single().config[SemanticsProperties.EditableText].text

    private fun awaitSaved() = compose.waitUntil(WAIT_MILLIS) {
        compose.onAllNodesWithTag("editor_sync_status").fetchSemanticsNodes().isEmpty()
    }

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
        compose.waitUntil(WAIT_MILLIS) { bodies().first().config[SemanticsProperties.EditableText].text.isNotEmpty() }
    }

    private fun focusAtEnd() {
        compose.onNodeWithTag(BODY).performClick()
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        awaitQuietKeyboard()
        compose.onNodeWithTag(BODY).performTextInputSelection(TextRange(FIRST_LINE.length))
        // A tap on the toolbar misses while the keyboard is still moving it.
        awaitQuietKeyboard()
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

    private fun bodies() = compose.onAllNodesWithTag(BODY).fetchSemanticsNodes()

    private fun savedBlocks(): List<String> {
        val sent = notes.changes().lastOrNull()?.second ?: return emptyList()
        val blocks = JSONObject(JSONObject(sent).getString("content")).getJSONArray("blocks")
        return (0 until blocks.length()).map(blocks::getJSONObject).map { block ->
            val runs = block.getJSONArray("children")
            val text = (0 until runs.length()).joinToString("") { runs.getJSONObject(it).getString("text") }
            "${block.getString("type")}:$text"
        }
    }

    private fun boundsOf(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().first().boundsInRoot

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
