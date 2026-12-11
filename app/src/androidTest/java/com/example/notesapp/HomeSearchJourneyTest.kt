package com.example.notesapp

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.espresso.Espresso
import com.example.notesapp.auth.InitialAccount
import com.example.notesapp.auth.InitialAccountRule
import com.example.notesapp.auth.SessionStorage
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private const val WAIT_MILLIS = 10_000L
private const val SEARCH_FIELD = "home_search_field"
private const val SEARCH_CLEAR = "home_search_clear"
private const val SEARCH_EMPTY = "home_search_empty"
private const val NOTE_CARD = "notes_title_card"
private const val LOAD_PROGRESS = "notes_load_progress"
private const val HOME_TAB = "sample_tab_home"
private const val HOME_ADD = "home_floating_add"
private const val NO_MATCH_MESSAGE = "No notes match your search."

// home-tab search on the shipped MainActivity, driven through the real field and the Notes fixture. The titlesLoaded
// case holds "Groceries" (body "Milk, eggs, bread") and two untitled notes; the loadingPending case holds one note
// until the test releases it.
@HiltAndroidTest
@OptIn(ExperimentalTestApi::class)
class HomeSearchJourneyTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val initialAccount = InitialAccountRule(hiltRule)

    @get:Rule(order = 2)
    val notes = NotesFixtureRule()

    @get:Rule(order = 3)
    val compose = createAndroidComposeRule<MainActivity>()

    // home-tab#AC-036
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun typingNarrowsTheNotesAsTheUserTypes() {
        // Fixture: sharedContracts/test-scenarios/notes-authenticated-titles.json, case titlesLoaded.
        // Arrange
        compose.waitUntilAtLeastOneExists(hasTestTag(NOTE_CARD), WAIT_MILLIS)
        compose.onNodeWithTag(SEARCH_FIELD).performClick()

        // Act
        compose.onNodeWithTag(SEARCH_FIELD).performTextInput("eggs")

        // Assert
        compose.onAllNodesWithTag(NOTE_CARD).assertCountEquals(1)
        compose.onNodeWithText("Groceries").assertIsDisplayed()
    }

    // home-tab#AC-006
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun aQueryWithNoMatchShowsTheSearchEmptyMessage() {
        // Fixture: sharedContracts/test-scenarios/notes-authenticated-titles.json, case titlesLoaded.
        // Arrange
        compose.waitUntilAtLeastOneExists(hasTestTag(NOTE_CARD), WAIT_MILLIS)
        compose.onNodeWithTag(SEARCH_FIELD).performClick()

        // Act
        compose.onNodeWithTag(SEARCH_FIELD).performTextInput("zzqx")

        // Assert
        compose.onNodeWithTag(SEARCH_EMPTY).assertIsDisplayed()
        compose.onNodeWithText(NO_MATCH_MESSAGE).assertIsDisplayed()
        compose.onAllNodesWithTag(NOTE_CARD).assertCountEquals(0)
    }

    // home-tab#AC-039
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("loadingPending")
    fun theFieldAcceptsAQueryWhileTheListLoadsAndFiltersWhenItArrives() {
        // Fixture: sharedContracts/test-scenarios/notes-authenticated-titles.json, case loadingPending.
        // Arrange
        compose.waitUntilAtLeastOneExists(hasTestTag(LOAD_PROGRESS), WAIT_MILLIS)
        compose.onNodeWithTag(SEARCH_FIELD).assertIsDisplayed()
        compose.onNodeWithTag(SEARCH_FIELD).performClick()

        // Act
        compose.onNodeWithTag(SEARCH_FIELD).performTextInput("groceries")
        notes.releaseHeld()

        // Assert
        compose.waitUntilAtLeastOneExists(hasTestTag(NOTE_CARD), WAIT_MILLIS)
        compose.onNodeWithTag(SEARCH_FIELD).assertTextContains("groceries")
        compose.onNodeWithText("Groceries").assertIsDisplayed()
    }

    // keyboard-open:home_search_field
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun focusingTheFieldOpensTheKeyboardAboveTheFieldAndHidesTheTabBarAndAddButton() {
        // Fixture: sharedContracts/test-scenarios/notes-authenticated-titles.json, case titlesLoaded.
        // Arrange
        compose.waitUntilAtLeastOneExists(hasTestTag(NOTE_CARD), WAIT_MILLIS)

        // Act
        compose.onNodeWithTag(SEARCH_FIELD).performClick()
        awaitSettledKeyboard()
        compose.waitUntil(WAIT_MILLIS) { compose.onAllNodesWithTag(HOME_TAB).fetchSemanticsNodes().isEmpty() }

        // Assert
        compose.onNodeWithTag(HOME_TAB).assertDoesNotExist()
        compose.onNodeWithTag(HOME_ADD).assertDoesNotExist()
        val field = compose.onNodeWithTag(SEARCH_FIELD).fetchSemanticsNode().boundsInWindow
        val keyboardTop = keyboardTop()
        assertTrue(
            "field bottom ${field.bottom} must end above the keyboard top $keyboardTop",
            field.bottom <= keyboardTop
        )
    }

    // keyboard-dismiss:home_search_field
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun theBackKeyDismissesTheKeyboardRestoresTheTabBarAndKeepsTheQuery() {
        // Fixture: sharedContracts/test-scenarios/notes-authenticated-titles.json, case titlesLoaded.
        // Arrange: the tab bar's window bounds before the keyboard opens are the baseline the dismissal must restore.
        compose.waitUntilAtLeastOneExists(hasTestTag(NOTE_CARD), WAIT_MILLIS)
        val tabBefore = compose.onNodeWithTag(HOME_TAB).fetchSemanticsNode().boundsInWindow
        compose.onNodeWithTag(SEARCH_FIELD).performClick()
        awaitSettledKeyboard()
        compose.onNodeWithTag(SEARCH_FIELD).performTextInput("eggs")

        // Act: Back is the system gesture that hides the IME; the Activity stays on Home.
        Espresso.pressBack()
        compose.waitUntil(WAIT_MILLIS) { !imeVisible() && imeBottom() == 0 }
        compose.waitUntil(WAIT_MILLIS) {
            runCatching { compose.onNodeWithTag(HOME_TAB).assertIsDisplayed() }.isSuccess
        }

        // Assert
        compose.onNodeWithTag(HOME_TAB).assertIsDisplayed()
        compose.onNodeWithTag(HOME_ADD).assertIsDisplayed()
        compose.onNodeWithTag(SEARCH_FIELD).assertTextContains("eggs")
        compose.onAllNodesWithTag(NOTE_CARD).assertCountEquals(1)
        val tabAfter = compose.onNodeWithTag(HOME_TAB).fetchSemanticsNode().boundsInWindow
        assertEquals("the tab bar top is not restored after the keyboard closes", tabBefore.top, tabAfter.top, 1f)
    }

    // Supplemental (SC-001): clearing the query restores the whole selected list.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun clearingTheFieldRestoresTheWholeList() {
        // Fixture: sharedContracts/test-scenarios/notes-authenticated-titles.json, case titlesLoaded.
        compose.waitUntilAtLeastOneExists(hasTestTag(NOTE_CARD), WAIT_MILLIS)
        compose.onNodeWithTag(SEARCH_FIELD).performClick()
        compose.onNodeWithTag(SEARCH_FIELD).performTextInput("eggs")
        compose.onAllNodesWithTag(NOTE_CARD).assertCountEquals(1)

        compose.onNodeWithTag(SEARCH_CLEAR).performClick()

        compose.onAllNodesWithTag(NOTE_CARD).assertCountEquals(3)
    }

    // Window insets of the shipped activity; the keyboard top is the window height less the IME inset.
    private fun imeBottom(): Int {
        val insets = ViewCompat.getRootWindowInsets(compose.activity.window.decorView)
        return insets?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
    }

    private fun keyboardTop(): Float = (compose.activity.window.decorView.height - imeBottom()).toFloat()

    // The IME visibility the window reports for the activity's root insets.
    private fun imeVisible(): Boolean {
        val insets = ViewCompat.getRootWindowInsets(compose.activity.window.decorView)
        return insets?.isVisible(WindowInsetsCompat.Type.ime()) == true
    }

    // Waits until the keyboard is visible and its inset is unchanged between two checks, so the keyboard animation has ended.
    private fun awaitSettledKeyboard() {
        var previous = -1
        compose.waitUntil(WAIT_MILLIS) {
            val current = imeBottom()
            val settled = imeVisible() && current > 0 && current == previous
            previous = current
            settled
        }
    }
}
