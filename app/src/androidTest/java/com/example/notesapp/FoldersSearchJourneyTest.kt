package com.example.notesapp

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.waitUntilDoesNotExist
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.espresso.Espresso
import com.example.notesapp.auth.InitialAccount
import com.example.notesapp.auth.InitialAccountRule
import com.example.notesapp.auth.SessionStorage
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlin.math.abs
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private const val WAIT_MILLIS = 10_000L
private const val FOLDERS_TAB = "sample_tab_folders"
private const val SEARCH_FIELD = "folders_search_field"
private const val SEARCH_RESULTS = "folders_search_results"
private const val ROW_ROADMAP = "folders_tree_row_roadmap"
private const val ROW_DAY_ONE = "folders_tree_row_day-one"
private const val ROW_TRAVEL = "folders_tree_row_travel"
private const val MOVE_CONFIRM = "move_confirm_button"
private const val MAX_SWIPES = 12

// folders-tab search (folders-tab FR-016, AC-049, AC-059) on the shipping MainActivity, driven through the real search
// field, tree rows, sheets and Move to screen against the search-items.json Folders fixture.
@HiltAndroidTest
@OptIn(ExperimentalTestApi::class)
class FoldersSearchJourneyTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val initialAccount = InitialAccountRule(hiltRule)

    @get:Rule(order = 2)
    val notes = NotesFixtureRule()

    @get:Rule(order = 3)
    val compose = createAndroidComposeRule<MainActivity>()

    private fun waitFor(tag: String) = compose.waitUntilAtLeastOneExists(hasTestTag(tag), WAIT_MILLIS)

    private fun waitGone(tag: String) = compose.waitUntilDoesNotExist(hasTestTag(tag), WAIT_MILLIS)

    private fun click(tag: String) {
        waitFor(tag)
        compose.onNodeWithTag(tag).performClick()
    }

    // Opens Folders, waits for the loaded tree, and types the query into the search field.
    // Every text node currently in the semantics tree; used to check what the Favorites collection shows.
    private fun favoritesTexts(): List<String> = compose.onAllNodes(
        SemanticsMatcher("has text") { it.config.contains(SemanticsProperties.Text) }
    ).fetchSemanticsNodes().flatMap { node -> node.config[SemanticsProperties.Text].map { it.text } }

    private fun searchFolders(query: String) {
        click(FOLDERS_TAB)
        waitFor(ROW_TRAVEL)
        click(SEARCH_FIELD)
        compose.onNodeWithTag(SEARCH_FIELD).performTextInput(query)
        waitFor(SEARCH_RESULTS)
    }

    // The Folders column scrolls as one node. The search keyboard hides the lower part of the window, so it is closed
    // first; then the results are swiped until the tagged row has placed bounds inside the visible window.
    private fun scrollUntilOnScreen(tag: String, scrollContainer: String = SEARCH_RESULTS) {
        Espresso.closeSoftKeyboard()
        compose.waitUntil(WAIT_MILLIS) { imeBottom() == 0 }
        repeat(MAX_SWIPES) {
            if (onScreen(tag)) return
            compose.onNodeWithTag(scrollContainer).performTouchInput { swipeUp() }
            compose.waitForIdle()
        }
        assertTrue("$tag never scrolled into view", onScreen(tag))
    }

    private fun onScreen(tag: String): Boolean = runCatching {
        val bounds = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow
        bounds.width > 0f && bounds.height > 0f && bounds.top >= 0f &&
            bounds.bottom <= (compose.activity.window.decorView.height - imeBottom()).toFloat()
    }.getOrDefault(false)

    private fun leftOf(tag: String): Float = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.left

    private fun topOf(tag: String): Float = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow.top

    private fun scrollUntilBothOnScreen(first: String, second: String) {
        Espresso.closeSoftKeyboard()
        compose.waitUntil(WAIT_MILLIS) { imeBottom() == 0 }
        repeat(MAX_SWIPES) {
            if (onScreen(first) && onScreen(second)) return
            compose.onNodeWithTag(SEARCH_RESULTS).performTouchInput { swipeUp() }
            compose.waitForIdle()
        }
        assertTrue(
            "$first and $second must be visible together for order measurement",
            onScreen(first) && onScreen(second)
        )
    }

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

    // folders-tab#AC-003
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("folders-search")
    fun sharedNotesAppearWhenFoldersIsNotSearching() {
        // Fixture: sharedContracts/test-scenarios/search-items.json (`folders-search`).
        click(FOLDERS_TAB)
        waitFor(ROW_TRAVEL)
        compose.onAllNodesWithText("Shared").assertCountEquals(1)
        compose.onNodeWithText("Alex Research Notes").performScrollTo().assertIsDisplayed()
    }

    // folders-tab#AC-048 folders-tab#AC-050 folders-tab#AC-051 folders-tab#AC-053 folders-tab#AC-058
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("folders-search")
    fun searchShowsMatchingTreeRowsWithoutBodiesOrArchivedItems() {
        // Fixture: sharedContracts/test-scenarios/search-items.json (`folders-search`).
        searchFolders("plan")

        listOf(
            "folders_tree_row_work",
            "folders_tree_row_projects",
            "folders_tree_row_roadmap",
            ROW_TRAVEL,
            ROW_DAY_ONE,
            "folders_tree_row_hong-kong",
            "folders_tree_row_meal",
            "folders_tree_row_untitled-plan",
            "folders_tree_row_cafe",
            "folders_tree_row_rich"
        ).forEach { waitFor(it) }
        compose.onNodeWithTag("folders_tree_row_ideas").assertDoesNotExist()
        compose.onNodeWithTag("folders_tree_row_archived-folder").assertDoesNotExist()
        compose.onNodeWithTag("folders_tree_row_archived-note").assertDoesNotExist()
        compose.onAllNodesWithText("Final plan approved.", useUnmergedTree = true).assertCountEquals(0)
        compose.onAllNodesWithTag("folders_tree_row_cafe").assertCountEquals(1)
        assertTrue(leftOf(ROW_ROADMAP) > leftOf("folders_tree_row_projects"))
        assertTrue(leftOf(ROW_DAY_ONE) > leftOf(ROW_TRAVEL))
        scrollUntilBothOnScreen("folders_tree_row_cafe", "folders_tree_row_rich")
        assertTrue(topOf("folders_tree_row_cafe") < topOf("folders_tree_row_rich"))
    }

    // folders-tab#AC-052 folders-tab#AC-056 folders-tab#AC-057
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("folders-search")
    fun searchUsesAllWordsCaseAndAccentsAcrossTitleAndBody() {
        // Fixture: sharedContracts/test-scenarios/search-items.json (`folders-search`).
        searchFolders("CAFÉ")
        waitFor("folders_tree_row_cafe")
        compose.onNodeWithTag("folders_tree_row_cafe").assertIsDisplayed()
        compose.onNodeWithTag("folders_tree_row_rich").assertDoesNotExist()

        compose.onNodeWithTag(SEARCH_FIELD).performTextReplacement("quarterly budget")
        compose.waitUntil(WAIT_MILLIS) { onScreen(ROW_ROADMAP) }
        compose.onNodeWithTag(ROW_ROADMAP).assertIsDisplayed()
        compose.onNodeWithTag("folders_tree_row_cafe").assertDoesNotExist()

        compose.onNodeWithTag(SEARCH_FIELD).performTextReplacement("description")
        compose.waitUntil(WAIT_MILLIS) { onScreen("folders_search_empty") }
        compose.onNodeWithTag("folders_search_empty").assertIsDisplayed()
    }

    // folders-tab#AC-054
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("folders-search-error")
    fun searchingShowsLoadFailureAndRetryLoadsResults() {
        // NotesFixtureRule injects its failure into sharedContracts/test-scenarios/search-items.json.
        click(FOLDERS_TAB)
        waitFor("folders_collections_error")
        click(SEARCH_FIELD)
        compose.onNodeWithTag(SEARCH_FIELD).performTextInput("plan")
        compose.onNodeWithTag("folders_collections_error").assertIsDisplayed()
        compose.onNodeWithTag("folders_collections_retry").assertIsDisplayed()
        compose.onNodeWithTag(SEARCH_RESULTS).assertDoesNotExist()

        compose.onNodeWithTag("folders_collections_retry").performClick()
        compose.waitUntil(WAIT_MILLIS) { onScreen(SEARCH_RESULTS) }
        compose.onNodeWithTag(ROW_ROADMAP).assertIsDisplayed()
        assertEquals(3, notes.receivedRequests().size)
    }

    // folders-tab#AC-055
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("folders-search")
    fun signOutClearsFoldersSearchResults() {
        // Fixture: sharedContracts/test-scenarios/search-items.json (`folders-search`).
        searchFolders("plan")
        Espresso.closeSoftKeyboard()
        compose.waitUntil(WAIT_MILLIS) { imeBottom() == 0 }
        compose.onNodeWithTag("sample_tab_settings").performClick()
        compose.onNodeWithTag("settings_sign_out").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("onboarding_content"), WAIT_MILLIS)

        compose.onNodeWithTag("onboarding_content").assertIsDisplayed()
        compose.onNodeWithTag(SEARCH_RESULTS).assertDoesNotExist()
        compose.onNodeWithTag(SEARCH_FIELD).assertDoesNotExist()
    }

    // folders-tab#AC-049
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("folders-search-open-note")
    fun resultRowsOpenAndCloseOpenSheetsAndKeepTheSharedLimits() {
        // Fixture: sharedContracts/test-scenarios/search-items.json, case folders-search.
        // Arrange
        searchFolders("plan")

        // Act and assert: a folder row closes and opens its matches, then a note opens in the editor
        compose.onNodeWithTag(ROW_DAY_ONE).assertIsDisplayed()
        compose.onNodeWithTag(ROW_TRAVEL).performClick()
        waitGone(ROW_DAY_ONE)
        compose.onNodeWithTag(ROW_TRAVEL).performClick()
        waitFor(ROW_DAY_ONE)
        compose.onNodeWithTag(ROW_DAY_ONE).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_title"), WAIT_MILLIS)
        compose.onNodeWithTag("editor_title").assertTextContains("Day 1 plan")
        compose.onNodeWithTag("editor_back").performClick()
        compose.onNodeWithTag(SEARCH_FIELD).performTextInput("plan")
        waitFor(SEARCH_RESULTS)

        // Assert: a shared folder's add button is disabled; a read-only shared note's sheet offers no change.
        // The Shared section sits below the fold of the scrolling Folders column, so swipe it into view first.
        scrollUntilOnScreen("folders_tree_row_release-plan")
        compose.onNodeWithTag("folders_tree_add_release-folder").assertIsNotEnabled()
        click("folders_tree_more_release-plan")
        compose.waitForIdle()
        click("folders_tree_more_release-plan")
        waitFor("item_actions_sheet")
        compose.onNodeWithTag("item_action_rename").assertIsNotEnabled()
        compose.onNodeWithTag("item_action_archive").assertIsNotEnabled()
        assertTrue(notes.changes().isEmpty())
    }

    // folders-tab#AC-059
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("folders-search-moved")
    fun moveFromTheResultsReturnsWithTheQueryAndTheUpdatedMatches() {
        // Fixture: sharedContracts/test-scenarios/search-items.json, case folders-search-moved.
        // Arrange
        searchFolders("plan")
        waitFor(ROW_ROADMAP)

        // Act: move the roadmap to Travel Plans from its results row
        click("folders_tree_more_roadmap")
        click("item_action_move")
        waitFor("move_screen")
        compose.onNode(hasTestTag("move_destination") and hasText("Travel Plans")).performClick()
        click(MOVE_CONFIRM)
        waitGone("move_screen")

        // Assert: the query stays, and the roadmap is listed one level under Travel Plans, beside Day 1 plan
        compose.onNodeWithTag(SEARCH_FIELD).assertTextContains("plan")
        waitFor(SEARCH_RESULTS)
        compose.waitUntil(WAIT_MILLIS) {
            runCatching { abs(leftOf(ROW_ROADMAP) - leftOf(ROW_DAY_ONE)) < 1f }.getOrDefault(false)
        }
        val (sent, body) = notes.changes().single()
        assertEquals("PATCH /v1/items/roadmap/move", sent)
        assertEquals("travel", JSONObject(body).getString("parentId"))
        compose.onAllNodesWithTag(ROW_ROADMAP).assertCountEquals(1)

        // Return boundary: the returned results open the same sheet again, and Back closes it onto the same query
        click("folders_tree_more_roadmap")
        waitFor("item_actions_sheet")
        Espresso.pressBack()
        waitGone("item_actions_sheet")
        compose.onNodeWithTag(SEARCH_FIELD).assertTextContains("plan")
        compose.onNodeWithTag(SEARCH_RESULTS).assertIsDisplayed()
    }

    // folders-tab#AC-059 (TC-US-2-20): rename from a result row; the query stays and the row shows the new name.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("folders-search-renamed")
    fun renameFromTheResultsKeepsTheQueryAndShowsTheNewName() {
        // Fixture: sharedContracts/test-scenarios/search-items.json, case folders-search-renamed.
        searchFolders("plan")
        waitFor(ROW_ROADMAP)

        click("folders_tree_more_roadmap")
        click("item_action_rename")
        waitFor("sheet_rename_field")
        compose.onNodeWithTag("sheet_rename_field").performTextReplacement("Roadmap 2")
        click("sheet_save")
        waitGone("item_edit_sheet")

        compose.onNodeWithTag(SEARCH_FIELD).assertTextContains("plan")
        waitFor(SEARCH_RESULTS)
        compose.waitUntil(WAIT_MILLIS) {
            runCatching { compose.onNodeWithTag(ROW_ROADMAP).assertTextContains("Roadmap 2") }.isSuccess
        }
        val (sent, body) = notes.changes().single()
        assertEquals("PATCH /v1/items/roadmap/rename", sent)
        assertEquals("Roadmap 2", JSONObject(body).getString("name"))
    }

    // folders-tab#AC-059 (TC-US-2-20): favorite from a result row sends the new state and keeps the query and results.
    // The favorite result is observed on the Favorites collection after the search is cleared.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("folders-search-favorited")
    fun favoriteFromTheResultsSendsTheStateAndKeepsTheQuery() {
        // Fixture: sharedContracts/test-scenarios/search-items.json, case folders-search-favorited.
        searchFolders("plan")
        waitFor(ROW_ROADMAP)

        click("folders_tree_more_roadmap")
        click("item_action_favorite")
        waitGone("item_actions_sheet")

        compose.onNodeWithTag(SEARCH_FIELD).assertTextContains("plan")
        waitFor(SEARCH_RESULTS)
        compose.onAllNodesWithTag(ROW_ROADMAP).assertCountEquals(1)
        val (sent, body) = notes.changes().single()
        assertEquals("PATCH /v1/items/roadmap/favorite", sent)
        assertEquals(true, JSONObject(body).getBoolean("isFavorite"))

        // The favorite result: after the search is cleared, the Favorites collection lists the favorited item.
        click("folders_search_clear")
        waitGone(SEARCH_RESULTS)
        click("folders_collection_favorites")
        waitFor("collection_note_card")
        // ComposeTimeoutException is not an Exception, so the wait is wrapped with runCatching.
        val listed = runCatching {
            compose.waitUntil(WAIT_MILLIS) { favoritesTexts().any { it.contains("Quarterly roadmap") } }
        }.isSuccess
        if (!listed) throw AssertionError("Favorites collection does not list the item; texts: ${favoritesTexts()}")
    }

    // folders-tab#AC-059 (TC-US-2-20): archive from a result row removes the row and keeps the query.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("folders-search-archived")
    fun archiveFromTheResultsRemovesTheRowAndKeepsTheQuery() {
        // Fixture: sharedContracts/test-scenarios/search-items.json, case folders-search-archived.
        searchFolders("plan")
        waitFor(ROW_ROADMAP)

        click("folders_tree_more_roadmap")
        click("item_action_archive")
        waitGone("item_actions_sheet")
        waitGone(ROW_ROADMAP)

        compose.onNodeWithTag(SEARCH_FIELD).assertTextContains("plan")
        val (sent, _) = notes.changes().single()
        assertEquals("DELETE /v1/items/roadmap", sent)
    }

    // keyboard-open:folders_search_field
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("folders-search")
    fun focusingTheFieldOpensTheKeyboardAboveTheFieldAndHidesTheTabBar() {
        // Fixture: sharedContracts/test-scenarios/search-items.json, case folders-search.
        // Arrange
        click(FOLDERS_TAB)
        waitFor(ROW_TRAVEL)

        // Act
        click(SEARCH_FIELD)
        awaitSettledKeyboard()
        compose.waitUntil(WAIT_MILLIS) { compose.onAllNodesWithTag(FOLDERS_TAB).fetchSemanticsNodes().isEmpty() }

        // Assert
        compose.onNodeWithTag(FOLDERS_TAB).assertDoesNotExist()
        val field = compose.onNodeWithTag(SEARCH_FIELD).fetchSemanticsNode().boundsInWindow
        val top = keyboardTop()
        assertTrue("field bottom ${field.bottom} must end above the keyboard top $top", field.bottom <= top)
    }

    // keyboard-dismiss:folders_search_field
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("folders-search")
    fun theBackKeyDismissesTheKeyboardRestoresTheTabBarAndKeepsTheQuery() {
        // Fixture: sharedContracts/test-scenarios/search-items.json, case folders-search.
        // Arrange: the tab bar's window bounds with the keyboard closed are the baseline the dismissal must restore.
        click(FOLDERS_TAB)
        waitFor(ROW_TRAVEL)
        val tabBefore = compose.onNodeWithTag(FOLDERS_TAB).fetchSemanticsNode().boundsInWindow
        click(SEARCH_FIELD)
        compose.onNodeWithTag(SEARCH_FIELD).performTextInput("plan")
        waitFor(SEARCH_RESULTS)
        awaitSettledKeyboard()

        // Act: Back is the system gesture that hides the IME; the Activity stays on Folders.
        Espresso.pressBack()
        compose.waitUntil(WAIT_MILLIS) { !imeVisible() && imeBottom() == 0 }
        compose.waitUntil(WAIT_MILLIS) {
            runCatching { compose.onNodeWithTag(FOLDERS_TAB).assertIsDisplayed() }.isSuccess
        }

        // Assert
        compose.onNodeWithTag(FOLDERS_TAB).assertIsDisplayed()
        compose.onNodeWithTag(SEARCH_FIELD).assertTextContains("plan")
        compose.onNodeWithTag(ROW_DAY_ONE).assertIsDisplayed()
        val tabAfter = compose.onNodeWithTag(FOLDERS_TAB).fetchSemanticsNode().boundsInWindow
        assertEquals("the tab bar top is not restored after the keyboard closes", tabBefore.top, tabAfter.top, 1f)
    }
}
