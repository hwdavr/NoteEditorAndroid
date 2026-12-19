package com.example.notesapp

import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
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

private const val WAIT_MILLIS = 10_000L
private const val HOME_ADD = "home_floating_add"
private const val HOME_NOTE = "notes_title_card"
private const val HOME_LOAD_PROGRESS = "notes_load_progress"
private const val EDITOR_BODY = "editor_body"
private const val EDITOR_TITLE = "editor_title"
private const val EDITOR_BACK = "editor_back"
private const val EDITOR_MORE = "editor_more"
private const val EDITOR_STATUS = "editor_sync_status"
private const val PENDING_SYNC = "Pending sync"

// TC-US-1-PLATFORM: the shipped MainActivity on the real emulator. Typing, the real software keyboard (WindowInsets),
// and the status semantics run through the production entry point, not a host.
@HiltAndroidTest
@OptIn(ExperimentalTestApi::class)
class NoteEditorStatusPlatformTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val initialAccount = InitialAccountRule(hiltRule)

    @get:Rule(order = 2)
    val notes = NotesFixtureRule()

    @get:Rule(order = 3)
    val compose = createAndroidComposeRule<MainActivity>()

    // note-editor#AC-090 note-editor#AC-091 note-editor#AC-094 intent#SC-001 intent#SC-002
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded", outcomes = ["created"], holdFirstChange = true)
    fun typingChangesTheStatusWithoutMovingTheNoteAndSettledStatusIsPolite() {
        // Shared scenario: notes-authenticated-titles.json, note-editor-create-replay.json (fixture base)
        openNewEditor()
        val before = positions()

        compose.onNodeWithTag(EDITOR_BODY).performTextInput("Layout check")
        compose.waitUntilAtLeastOneExists(hasText(PENDING_SYNC), WAIT_MILLIS)

        assertEquals(before, positions())
        val status = compose.onNodeWithTag(EDITOR_STATUS).fetchSemanticsNode()
        assertEquals(LiveRegionMode.Polite, status.config[SemanticsProperties.LiveRegion])
        notes.releaseChange()
    }

    // note-editor#AC-096 intent#SC-011
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded", outcomes = ["created"], holdFirstChange = true)
    fun statusStaysInsideTheVisibleAreaWithTheKeyboardOpen() {
        // Shared scenario: notes-authenticated-titles.json, note-editor-create-replay.json (fixture base)
        openNewEditor()
        compose.onNodeWithTag(EDITOR_BODY).performTextInput("Keyboard check")
        compose.waitUntilAtLeastOneExists(hasText(PENDING_SYNC), WAIT_MILLIS)

        compose.onNodeWithTag(EDITOR_BODY).performClick()
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        val keyboardTop = keyboardTop()

        compose.onNodeWithTag(EDITOR_STATUS).assertIsDisplayed()
        assertTrue("Status must stay above the keyboard", statusBottom() <= keyboardTop)
        notes.releaseChange()
    }

    // note-editor#AC-104 intent#SC-004
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("loadingPending")
    fun homeLoadingKeepsItsRingAndShowsNoNotesUntilTheListArrives() {
        // Shared scenario: notes-authenticated-titles.json (fixture base)
        Auth0Scenarios.load("notes-authenticated-titles.json").case("loadingPending")
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_LOAD_PROGRESS), WAIT_MILLIS)
        compose.onNodeWithTag(HOME_LOAD_PROGRESS).assertIsDisplayed()
        compose.onAllNodesWithTag(HOME_NOTE).assertCountEquals(0)
        assertEquals(200, notes.takeRequest().status)

        notes.releaseHeld()

        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.onAllNodesWithTag(HOME_LOAD_PROGRESS).assertCountEquals(0)
    }

    private fun openNewEditor() {
        Auth0Scenarios.load("notes-authenticated-titles.json").case("titlesLoaded")
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.onNodeWithTag(HOME_ADD).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(EDITOR_BODY), WAIT_MILLIS)
    }

    private data class Positions(
        val title: Float,
        val body: Float,
        val back: Float,
        val more: Float,
        val moreRight: Float
    )

    private fun positions(): Positions = Positions(
        title = compose.onNodeWithTag(EDITOR_TITLE).fetchSemanticsNode().boundsInWindow.top,
        body = compose.onNodeWithTag(EDITOR_BODY).fetchSemanticsNode().boundsInWindow.top,
        back = compose.onNodeWithTag(EDITOR_BACK).fetchSemanticsNode().boundsInWindow.top,
        more = compose.onNodeWithTag(EDITOR_MORE).fetchSemanticsNode().boundsInWindow.top,
        moreRight = compose.onNodeWithTag(EDITOR_MORE).fetchSemanticsNode().boundsInWindow.right
    )

    private fun statusBottom(): Float = compose.onNodeWithTag(EDITOR_STATUS).fetchSemanticsNode().boundsInWindow.bottom

    private fun imeVisible(): Boolean {
        var visible = false
        compose.runOnUiThread {
            visible = ViewCompat.getRootWindowInsets(compose.activity.window.decorView)
                ?.isVisible(WindowInsetsCompat.Type.ime()) == true
        }
        return visible
    }

    private fun keyboardTop(): Float {
        var top = Float.MAX_VALUE
        compose.runOnUiThread {
            val root = compose.activity.window.decorView
            val insets = ViewCompat.getRootWindowInsets(root)
            if (insets?.isVisible(WindowInsetsCompat.Type.ime()) == true) {
                top = root.height - insets.getInsets(WindowInsetsCompat.Type.ime()).bottom.toFloat()
            }
        }
        return top
    }
}
