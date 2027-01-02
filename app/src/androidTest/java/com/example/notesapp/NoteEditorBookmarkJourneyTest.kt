package com.example.notesapp

import android.view.accessibility.AccessibilityWindowInfo
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.example.notesapp.auth.InitialAccount
import com.example.notesapp.auth.InitialAccountRule
import com.example.notesapp.auth.SessionStorage
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private const val WAIT_MILLIS = 20_000L
private const val ABOVE_KEYBOARD = 12f
private const val TOLERANCE = 4f
private const val BODY = "editor_body"
private const val ADDRESS = "bookmark_address"
private const val SITE = "https://example.com/guide"

// Web bookmarks in the shipped app on the real Android runtime: its keyboard and recreation.
@HiltAndroidTest
@OptIn(ExperimentalTestApi::class)
class NoteEditorBookmarkJourneyTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val initialAccount = InitialAccountRule(hiltRule)

    @get:Rule(order = 2)
    val notes = NotesFixtureRule()

    @get:Rule(order = 3)
    val compose = createAndroidComposeRule<MainActivity>()

    // TC-US-1-07. web-bookmarks#AC-005 note-editor#AC-030 note-editor#AC-160 note-editor#AC-188
    // state:bookmark-add-empty-keyboard keyboard-open:bookmark_address keyboard-dismiss:bookmark_address
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun theAddressSheetStaysAboveTheRealKeyboard() {
        compose.openGroceries()
        compose.openAddressSheet()

        // Empty, invalid and valid addresses all keep the sheet's controls above the keyboard.
        compose.onNodeWithTag(ADDRESS).performClick()
        assertSheetAboveKeyboard()
        compose.onNodeWithTag(ADDRESS).performTextInput("not an address")
        compose.onNodeWithTag("bookmark_validation").assertIsDisplayed()
        assertSheetAboveKeyboard()
        compose.onNodeWithTag(ADDRESS).performTextReplacement(SITE)
        assertSheetAboveKeyboard()

        dismissKeyboard()
        compose.onNodeWithTag(ADDRESS).assertIsDisplayed()
        assertEquals(SITE, textOf(ADDRESS))
        compose.onNodeWithTag("bookmark_save").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("bookmark_block"), WAIT_MILLIS)

        // Edit enters the same sheet with the saved address.
        compose.onNodeWithTag("bookmark_more", useUnmergedTree = true).performClick()
        click("bookmark_action_edit")
        compose.waitUntilAtLeastOneExists(hasTestTag(ADDRESS), WAIT_MILLIS)
        assertEquals(SITE, textOf(ADDRESS))
        compose.onNodeWithTag(ADDRESS).performClick()
        assertSheetAboveKeyboard()
        dismissKeyboard()
        compose.onNodeWithTag("bookmark_cancel").performClick()
        compose.waitUntil(WAIT_MILLIS) { gone(ADDRESS) }
    }

    // note-editor#AC-030
    // keyboard-open:editor_body keyboard-dismiss:editor_body keyboard-open:editor_title keyboard-dismiss:editor_title
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun theToolbarKeepsItsPlaceAroundABookmark() {
        compose.openGroceries()
        compose.addBookmark(SITE)

        compose.onNodeWithTag(BODY).performClick()
        compose.waitUntil(WAIT_MILLIS) { keyboardShown() }
        compose.waitUntil(WAIT_MILLIS) { onScreen("editor_tool_add").bottom <= keyboardTop(BODY) + 1 }
        assertTrue("the toolbar is under the keyboard", onScreen("editor_tool_add").bottom <= keyboardTop(BODY) + 1)
        dismissKeyboard()
        compose.onNodeWithTag("editor_tool_add").assertIsDisplayed()

        val title = textOf("editor_title")
        compose.onNodeWithTag("editor_title").performClick()
        compose.waitUntil(WAIT_MILLIS) { keyboardShown() && gone("editor_tool_add") }
        dismissKeyboard()
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_tool_add"), WAIT_MILLIS)
        assertEquals(title, textOf("editor_title"))
    }

    // TC-US-1-08. web-bookmarks#AC-008 web-bookmarks#AC-005 web-bookmarks#AC-019
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun anUnfinishedAddressSurvivesRecreationAndTheSavedBookmarkReopens() {
        compose.openGroceries()
        compose.openAddressSheet()
        compose.onNodeWithTag(ADDRESS).performTextInput("https://example.com/gui")
        compose.waitForIdle()
        assertEquals("before recreation", "https://example.com/gui", textOf(ADDRESS))

        compose.activityRule.scenario.recreate()

        compose.waitUntilAtLeastOneExists(hasTestTag(ADDRESS), WAIT_MILLIS)
        assertEquals("https://example.com/gui", textOf(ADDRESS))
        assertTrue("a block appeared before Save", gone("bookmark_block"))
        compose.onNodeWithTag(ADDRESS).performTextReplacement(SITE)
        compose.onNodeWithTag("bookmark_save").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("bookmark_block"), WAIT_MILLIS)
        compose.waitUntil(WAIT_MILLIS) { savedBookmarks() == listOf(SITE) }

        compose.onNodeWithTag("editor_back").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("notes_title_card"), WAIT_MILLIS)
        compose.openGroceries()
        compose.waitUntilAtLeastOneExists(hasTestTag("bookmark_block"), WAIT_MILLIS)
        compose.onNodeWithTag("bookmark_saved_address", useUnmergedTree = true).assertTextEquals(SITE)
    }

    // A sheet has a window of its own, so the keyboard is also looked for among the system's windows.
    private fun keyboardShown(): Boolean {
        var shown = false
        compose.runOnUiThread {
            shown = ViewCompat.getRootWindowInsets(compose.activity.window.decorView)
                ?.isVisible(WindowInsetsCompat.Type.ime()) == true
        }
        return shown || InstrumentationRegistry.getInstrumentation().uiAutomation.windows
            .any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
    }

    /** The top of the keyboard on screen, in dp, as the window that holds [tag] is told by its insets. */
    private fun keyboardTop(tag: String): Float {
        val view = (compose.onAllNodesWithTag(tag)[0].fetchSemanticsNode().root as ViewRootForTest).view
        var inset = 0
        compose.runOnUiThread {
            inset = ViewCompat.getRootWindowInsets(view)?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
        }
        val screen = compose.activity.windowManager.maximumWindowMetrics.bounds.height()
        return (screen - inset) / compose.activity.resources.displayMetrics.density
    }

    /** Where the tagged control is on the screen, in dp, whichever window holds it. */
    private fun onScreen(tag: String): Rect {
        val node = compose.onNodeWithTag(tag).fetchSemanticsNode()
        val window = IntArray(2)
        (node.root as ViewRootForTest).view.getLocationOnScreen(window)
        val density = compose.activity.resources.displayMetrics.density
        val bounds = node.boundsInWindow.translate(window[0].toFloat(), window[1].toFloat())
        return Rect(bounds.left / density, bounds.top / density, bounds.right / density, bounds.bottom / density)
    }

    private fun click(tag: String) {
        compose.waitUntilAtLeastOneExists(hasTestTag(tag), WAIT_MILLIS)
        compose.onNodeWithTag(tag).performClick()
    }

    private fun assertSheetAboveKeyboard() {
        compose.waitUntil(WAIT_MILLIS) { keyboardShown() }
        compose.waitForIdle()
        // The sheet moves with the keyboard, outside Compose's clock.
        compose.waitUntil(WAIT_MILLIS) {
            kotlin.math.abs(keyboardTop(ADDRESS) - onScreen("bookmark_save").bottom - ABOVE_KEYBOARD) <= TOLERANCE
        }
        assertTrue("the field is under the keyboard", onScreen(ADDRESS).bottom < onScreen("bookmark_cancel").top)
    }

    private fun dismissKeyboard() {
        Espresso.closeSoftKeyboard()
        compose.waitUntil(WAIT_MILLIS) { !keyboardShown() }
        compose.waitForIdle()
    }

    private fun gone(tag: String) = compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isEmpty()

    private fun textOf(tag: String): String =
        compose.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    private fun savedBookmarks(): List<String> {
        val sent = notes.changes().lastOrNull()?.second ?: return emptyList()
        val blocks = JSONObject(JSONObject(sent).getString("content")).getJSONArray("blocks")
        return (0 until blocks.length()).map(blocks::getJSONObject)
            .filter { it.getString("type") == "web_bookmark" }.map { it.getString("url") }
    }
}
