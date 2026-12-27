package com.example.notesapp.roborazzi

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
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

private const val EVIDENCE = "../../.scratch/2026-12-26-note-editor-code-blocks/evidence/ui"

/** Review capture of Home search with the keyboard open, over the results fixture of the other search captures. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeSearchKeyboardReviewCaptureTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    // state:home-search-keyboard
    @Test
    fun homeSearchKeyboard() {
        val results = HOME_SEARCH_REVIEW_STATES.getValue("home-search-results")
        val model = TabSelectionViewModel().apply { selectTab(AppTab.HOME) }
        compose.setContent {
            LinkReviewFrame(keyboard = true, dimmed = false) {
                MainTabsScreen(
                    account = AccountUi("Alex Morgan", "alex.morgan@example.com", SignOutUiStatus.IDLE),
                    onSignOut = {},
                    homeState = results.state,
                    homeSearchQuery = results.query,
                    model = model
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("home_search_field").performClick()
        compose.waitForIdle()
        val directory = File(EVIDENCE).canonicalFile.apply { mkdirs() }
        captureScreenRoboImage(File(directory, "home-search-keyboard.png").absolutePath)
    }
}
