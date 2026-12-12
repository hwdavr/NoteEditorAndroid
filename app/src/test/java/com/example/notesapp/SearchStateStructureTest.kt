package com.example.notesapp

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.example.notesapp.ui.auth.viewmodel.AccountUi
import com.example.notesapp.ui.auth.viewmodel.SignOutUiStatus
import com.example.notesapp.ui.tabs.screen.MainTabsScreen
import com.example.notesapp.ui.tabs.viewmodel.AppTab
import com.example.notesapp.ui.tabs.viewmodel.TabSelectionViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// Per-state structural checks of the search states (UI_contract.md). Bounds are the approved layout values in dp
// (the frame is 390 dp wide at density 1), compared with the contract tolerance of 4 dp for positions.
private const val TOLERANCE = 4f

// Status bar heights measured from the approved frames: home-search-* 62 dp, folders-search-* 57 dp.
private const val HOME_STATUS_BAR = 62
private const val FOLDERS_STATUS_BAR = 57
private val REVIEW_ACCOUNT = AccountUi("Alex Morgan", "alex.morgan@example.com", SignOutUiStatus.IDLE)

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SearchStateStructureTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    // Renders the production tab screen under the same status-bar inset as the review capture.
    private fun show(tab: AppTab, statusBar: Int, content: @Composable (TabSelectionViewModel) -> Unit) {
        val model = TabSelectionViewModel().apply { selectTab(tab) }
        compose.setContent {
            Scaffold(contentWindowInsets = WindowInsets(top = statusBar.dp)) { inset ->
                Box(Modifier.fillMaxSize().padding(inset)) { content(model) }
            }
        }
        compose.waitForIdle()
    }

    private fun boundsOf(tag: String): Rect = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    private fun assertTopWithin(tag: String, expectedTop: Float) {
        val actual = boundsOf(tag).top
        assertTrue(
            "$tag top $actual is not within $TOLERANCE dp of $expectedTop",
            kotlin.math.abs(actual - expectedTop) <= TOLERANCE
        )
    }

    private fun assertPresent(tag: String) = compose.onNodeWithTag(tag).assertIsDisplayed()

    private fun assertAbsent(tag: String) = assertEquals(0, compose.onAllNodesWithTag(tag).fetchSemanticsNodes().size)

    private fun home(name: String) {
        val state = HOME_SEARCH_REVIEW_STATES.getValue(name)
        show(AppTab.HOME, HOME_STATUS_BAR) { model ->
            MainTabsScreen(REVIEW_ACCOUNT, {}, homeState = state.state, homeSearchQuery = state.query, model = model)
        }
    }

    private fun folders(name: String) {
        val state = FOLDERS_SEARCH_REVIEW_STATES.getValue(name)
        show(AppTab.FOLDERS, FOLDERS_STATUS_BAR) { model ->
            MainTabsScreen(REVIEW_ACCOUNT, {}, foldersState = state, model = model)
        }
    }

    // state:home-search-idle
    @Test
    fun homeSearchIdle() {
        home("home-search-idle")
        assertPresent("home_search_field")
        assertTopWithin("home_search_field", 74f)
        assertAbsent("home_search_clear")
        assertAbsent("home_search_empty")
    }

    // state:home-search-typing
    @Test
    fun homeSearchTyping() {
        home("home-search-typing")
        assertPresent("home_search_field")
        assertTopWithin("home_search_field", 74f)
        assertPresent("home_search_clear")
    }

    // state:home-search-results
    @Test
    fun homeSearchResults() {
        home("home-search-results")
        assertPresent("home_search_field")
        assertTopWithin("home_search_field", 74f)
        assertPresent("home_search_clear")
        assertAbsent("home_search_empty")
    }

    // state:home-search-no-matches
    @Test
    fun homeSearchNoMatches() {
        home("home-search-no-matches")
        assertPresent("home_search_field")
        assertPresent("home_search_empty")
    }

    // state:home-search-loading
    @Test
    fun homeSearchLoading() {
        home("home-search-loading")
        assertPresent("home_search_field")
        assertAbsent("home_search_empty")
    }

    // state:home-search-failed
    @Test
    fun homeSearchFailed() {
        home("home-search-failed")
        assertPresent("home_search_field")
        assertAbsent("home_search_empty")
    }

    // state:folders-search-idle
    // intent#SC-004
    @Test
    fun foldersSearchIdle() {
        folders("folders-search-idle")
        assertPresent("folders_search_field")
        assertTopWithin("folders_search_field", 66.25f)
        assertAbsent("folders_search_results")
        assertPresent("folders_tree_row_personal")
    }

    // state:folders-search-results
    @Test
    fun foldersSearchResults() {
        folders("folders-search-results")
        assertPresent("folders_search_field")
        assertTopWithin("folders_search_field", 66.25f)
        assertPresent("folders_search_results")
        assertPresent("folders_tree_row_release-plan")
    }

    // state:folders-search-no-matches
    @Test
    fun foldersSearchNoMatches() {
        folders("folders-search-no-matches")
        assertPresent("folders_search_field")
        assertPresent("folders_search_empty")
        assertAbsent("folders_search_results")
    }

    // state:folders-search-loading
    @Test
    fun foldersSearchLoading() {
        folders("folders-search-loading")
        assertPresent("folders_search_field")
        assertPresent("folders_search_progress")
        assertAbsent("folders_search_results")
    }

    // state:folders-search-failed
    @Test
    fun foldersSearchFailed() {
        folders("folders-search-failed")
        assertPresent("folders_search_field")
        assertPresent("folders_collections_error")
        assertPresent("folders_collections_retry")
    }
}
