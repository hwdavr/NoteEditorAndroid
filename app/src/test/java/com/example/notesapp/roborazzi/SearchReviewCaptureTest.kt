package com.example.notesapp.roborazzi

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.example.notesapp.FOLDERS_SEARCH_REVIEW_STATES
import com.example.notesapp.HOME_SEARCH_REVIEW_STATES
import com.example.notesapp.ui.auth.viewmodel.AccountUi
import com.example.notesapp.ui.auth.viewmodel.SignOutUiStatus
import com.example.notesapp.ui.tabs.screen.MainTabsScreen
import com.example.notesapp.ui.tabs.viewmodel.AppTab
import com.example.notesapp.ui.tabs.viewmodel.TabSelectionViewModel
import com.example.notesapp.withRobolectricComposeHost
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// Review captures of the 11 search states (UI_contract.md): Home search states 1 to 6 and Folders search states 7 to 11.
// Status bar heights measured from the approved frames: home-search-* 62 dp, folders-search-* 57.25 dp.
private const val HOME_STATUS_BAR = 62
private const val FOLDERS_STATUS_BAR = 57
private const val EVIDENCE = "../../.scratch/2026-12-10-home-folders-search/evidence/android/ui"
private val REVIEW_ACCOUNT = AccountUi("Alex Morgan", "alex.morgan@example.com", SignOutUiStatus.IDLE)

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SearchReviewCaptureTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    private fun capture(
        name: String,
        tab: AppTab,
        statusBar: Int,
        content: @Composable (TabSelectionViewModel) -> Unit
    ) {
        val model = TabSelectionViewModel().apply { selectTab(tab) }
        val directory = File(EVIDENCE).canonicalFile.apply { mkdirs() }
        val path = File(directory, "$name.png").absolutePath
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Box(Modifier.fillMaxSize()) {
                Scaffold(contentWindowInsets = WindowInsets(top = statusBar.dp)) { inset ->
                    Box(Modifier.fillMaxSize().padding(inset)) { content(model) }
                }
                // Review-only system chrome: the status bar band (Home 62 dp, Folders 57 dp, from each design frame) is not app UI.
                Row(
                    Modifier.fillMaxWidth().height(statusBar.dp).background(Color(0xFFF0F4FF))
                        .padding(start = 16.dp, end = 16.dp, top = 18.dp)
                ) {
                    Text("9:41", Modifier.weight(1f))
                    Icon(Icons.Filled.SignalCellularAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Icon(Icons.Filled.Wifi, contentDescription = null, modifier = Modifier.size(16.dp))
                    Icon(Icons.Filled.BatteryFull, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            }
        }
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()
        captureScreenRoboImage(path)
    }

    private fun home(name: String) {
        val state = HOME_SEARCH_REVIEW_STATES.getValue(name)
        capture(name, AppTab.HOME, HOME_STATUS_BAR) { model ->
            MainTabsScreen(
                account = REVIEW_ACCOUNT,
                onSignOut = {},
                homeState = state.state,
                homeSearchQuery = state.query,
                model = model
            )
        }
    }

    private fun folders(name: String) {
        val state = FOLDERS_SEARCH_REVIEW_STATES.getValue(name)
        capture(name, AppTab.FOLDERS, FOLDERS_STATUS_BAR) { model ->
            MainTabsScreen(account = REVIEW_ACCOUNT, onSignOut = {}, foldersState = state, model = model)
        }
    }

    // state:home-search-idle
    @Test fun homeSearchIdle() = home("home-search-idle")

    // state:home-search-typing
    @Test fun homeSearchTyping() = home("home-search-typing")

    // state:home-search-results
    @Test fun homeSearchResults() = home("home-search-results")

    // state:home-search-no-matches
    @Test fun homeSearchNoMatches() = home("home-search-no-matches")

    // state:home-search-loading
    @Test fun homeSearchLoading() = home("home-search-loading")

    // state:home-search-failed
    @Test fun homeSearchFailed() = home("home-search-failed")

    // state:folders-search-idle
    @Test fun foldersSearchIdle() = folders("folders-search-idle")

    // state:folders-search-results
    @Test fun foldersSearchResults() = folders("folders-search-results")

    // state:folders-search-no-matches
    @Test fun foldersSearchNoMatches() = folders("folders-search-no-matches")

    // state:folders-search-loading
    @Test fun foldersSearchLoading() = folders("folders-search-loading")

    // state:folders-search-failed
    @Test fun foldersSearchFailed() = folders("folders-search-failed")
}
