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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.example.notesapp.domain.notes.model.FolderPreview
import com.example.notesapp.ui.auth.viewmodel.AccountUi
import com.example.notesapp.ui.auth.viewmodel.SignOutUiStatus
import com.example.notesapp.ui.notes.viewmodel.HomeNoteUi
import com.example.notesapp.ui.notes.viewmodel.HomeUiState
import com.example.notesapp.ui.tabs.screen.MainTabsScreen
import com.example.notesapp.ui.tabs.viewmodel.AppTab
import com.example.notesapp.ui.tabs.viewmodel.TabSelectionViewModel
import com.example.notesapp.withRobolectricComposeHost
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private val REVIEW_ACCOUNT = AccountUi("Alex Morgan", "alex.morgan@example.com", SignOutUiStatus.IDLE)
private const val FEATURE_EVIDENCE = "../../.scratch/2026-12-04-home-recent-previews/evidence/ui"

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppTabsReviewCaptureTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    private fun capture(state: HomeUiState, name: String) {
        val model = TabSelectionViewModel().apply { selectTab(AppTab.HOME) }
        val directory = File(FEATURE_EVIDENCE).canonicalFile.apply { mkdirs() }
        val path = File(directory, "$name.png").absolutePath
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Box(Modifier.fillMaxSize()) {
                Scaffold(contentWindowInsets = WindowInsets(top = 62.dp)) { inset ->
                    Box(Modifier.fillMaxSize().padding(inset)) {
                        MainTabsScreen(
                            account = REVIEW_ACCOUNT,
                            onSignOut = {},
                            homeState = state,
                            model = model
                        )
                    }
                }
                // Review-only system chrome: the 62 dp status bar band is not app UI.
                Row(
                    Modifier.fillMaxWidth().height(62.dp).background(Color(0xFFF0F4FF))
                        .padding(start = 16.dp, end = 16.dp, top = 20.dp)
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
        compose.onRoot().captureRoboImage(path)
    }

    private fun populatedFixture(): HomeUiState.Loaded {
        val folders = listOf(
            FolderPreview("ideas", "Ideas", 3),
            FolderPreview("work", "Work", 1),
            FolderPreview("travel", "Travel", 0),
            FolderPreview("personal", "Personal", 0)
        )
        val notes = listOf(
            HomeNoteUi(
                "project-synthesis",
                "Project synthesis",
                "Review the project plan and identify the next steps."
            ),
            HomeNoteUi("reading-list", "Reading list", "Form follows function, but thoughtful details make it useful."),
            HomeNoteUi("shopping-list", "Shopping list", "Milk, bread and fresh fruit."),
            HomeNoteUi("untitled-note", "Untitled note", "Kyoto architecture and museums to visit.")
        )
        return HomeUiState.Loaded(notes, folders)
    }

    @Test fun loading() = capture(HomeUiState.Loading, "UI-01")

    @Test fun populated() = capture(populatedFixture(), "UI-02")

    @Test fun emptyFolders() = capture(populatedFixture().copy(folders = emptyList()), "UI-03")

    @Test fun emptyNotes() = capture(
        populatedFixture().copy(
            folders = listOf(
                FolderPreview("ideas", "Ideas", 0),
                FolderPreview("work", "Work", 0),
                FolderPreview("travel", "Travel", 0),
                FolderPreview("personal", "Personal", 0)
            ),
            notes = emptyList()
        ),
        "UI-04"
    )

    @Test fun loadError() = capture(HomeUiState.Error, "UI-05")

    @Test fun emptyBody() = capture(
        HomeUiState.Loaded(
            listOf(
                HomeNoteUi("project-synthesis", "Empty body", ""),
                HomeNoteUi(
                    "reading-list",
                    "Reading list",
                    "Form follows function, but thoughtful details make it useful."
                ),
                HomeNoteUi("shopping-list", "Shopping list", "Milk, bread and fresh fruit."),
                HomeNoteUi("untitled-note", "Untitled note", "Kyoto architecture and museums to visit.")
            ),
            populatedFixture().folders
        ),
        "UI-06"
    )
}
