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

private const val BORDER_EVIDENCE = "../../.scratch/2026-12-06-home-selected-folder-border-title/evidence/android/ui"
private val REVIEW_ACCOUNT = AccountUi("Alex Morgan", "alex.morgan@example.com", SignOutUiStatus.IDLE)
private const val FEATURE_EVIDENCE = "../../.scratch/2026-12-05-fix-home-folder-filter/evidence/android/ui"

// Fixture from sharedContracts/test-scenarios/home-preview-items.json, in the repository's recent order: Empty, Projects, Plans.
// Each state passes the notes the Home ViewModel shows for that selection; All Notes is always the first card.
private val FOLDERS = listOf(
    FolderPreview("empty", "Empty", 0),
    FolderPreview("root", "Projects", 2),
    FolderPreview("nested", "Plans", 1)
)
private val DIRECT_NOTE = HomeNoteUi("note-1", "Direct", "Direct body")
private val NESTED_NOTE = HomeNoteUi("note-2", "Nested", "Nested body")

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeFolderFilterReviewCaptureTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    private fun capture(state: HomeUiState, name: String, evidence: String = FEATURE_EVIDENCE) {
        val model = TabSelectionViewModel().apply { selectTab(AppTab.HOME) }
        val directory = File(evidence).canonicalFile.apply { mkdirs() }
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

    @Test
    fun folderFilterPopulated() = capture(
        HomeUiState.Loaded(
            notes = listOf(DIRECT_NOTE, NESTED_NOTE),
            folders = FOLDERS,
            selectedFolderId = null,
            allNotesCount = 2
        ),
        "folder-filter-populated"
    )

    @Test
    fun folderFilterPlansSelected() = capture(
        HomeUiState.Loaded(
            notes = listOf(NESTED_NOTE),
            folders = FOLDERS,
            selectedFolderId = "nested",
            allNotesCount = 2
        ),
        "folder-filter-plans-selected"
    )

    @Test
    fun folderFilterEmptySelected() = capture(
        HomeUiState.Loaded(
            notes = emptyList(),
            folders = FOLDERS,
            selectedFolderId = "empty",
            allNotesCount = 2
        ),
        "folder-filter-empty-selected"
    )

    // state:folder-border-populated
    // intent#SC-004
    @Test
    fun folderBorderPopulated() = capture(
        HomeUiState.Loaded(
            notes = listOf(DIRECT_NOTE, NESTED_NOTE),
            folders = FOLDERS,
            selectedFolderId = null,
            allNotesCount = 2
        ),
        "folder-border-populated",
        BORDER_EVIDENCE
    )

    // state:folder-border-plans-selected
    @Test
    fun folderBorderPlansSelected() = capture(
        HomeUiState.Loaded(
            notes = listOf(NESTED_NOTE),
            folders = FOLDERS,
            selectedFolderId = "nested",
            allNotesCount = 2
        ),
        "folder-border-plans-selected",
        BORDER_EVIDENCE
    )

    // state:folder-border-empty-selected
    @Test
    fun folderBorderEmptySelected() = capture(
        HomeUiState.Loaded(
            notes = emptyList(),
            folders = FOLDERS,
            selectedFolderId = "empty",
            allNotesCount = 2
        ),
        "folder-border-empty-selected",
        BORDER_EVIDENCE
    )
}
