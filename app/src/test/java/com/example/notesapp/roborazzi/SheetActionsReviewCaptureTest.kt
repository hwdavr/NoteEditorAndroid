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
import androidx.compose.ui.unit.dp
import com.example.notesapp.SHEET_REVIEW_STATES
import com.example.notesapp.ui.auth.viewmodel.AccountUi
import com.example.notesapp.ui.auth.viewmodel.SignOutUiStatus
import com.example.notesapp.ui.tabs.screen.MainTabsScreen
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

private const val EVIDENCE = "../../.scratch/2026-12-09-sheet-actions/evidence/android/ui"
private val REVIEW_ACCOUNT = AccountUi("Alex Morgan", "alex.morgan@example.com", SignOutUiStatus.IDLE)

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SheetActionsReviewCaptureTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    private fun captureSheetState(name: String) {
        val state = SHEET_REVIEW_STATES.getValue(name)
        val model = TabSelectionViewModel().apply { selectTab(state.tab) }
        val directory = File(EVIDENCE).canonicalFile.apply { mkdirs() }
        val path = File(directory, "$name.png").absolutePath
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Box(Modifier.fillMaxSize()) {
                Scaffold(contentWindowInsets = WindowInsets(top = 57.dp)) { inset ->
                    Box(Modifier.fillMaxSize().padding(inset)) {
                        MainTabsScreen(
                            account = REVIEW_ACCOUNT,
                            onSignOut = {},
                            homeState = state.home,
                            foldersState = state.folders,
                            itemState = state.items,
                            model = model
                        )
                    }
                }
                // Review-only system chrome: the 57 dp status bar band is not app UI.
                Row(
                    Modifier.fillMaxWidth().height(57.dp).background(Color(0xFFF0F4FF))
                        .padding(start = 16.dp, end = 16.dp, top = 18.dp)
                ) {
                    Text("9:41", Modifier.weight(1f))
                    Icon(Icons.Filled.SignalCellularAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Icon(Icons.Filled.Wifi, contentDescription = null, modifier = Modifier.size(16.dp))
                    Icon(Icons.Filled.BatteryFull, contentDescription = null, modifier = Modifier.size(16.dp))
                }
                // Review-only: Robolectric does not render the dialog window's dim, so draw the design's scrim.
                if (name == "folders-action-error-dialog") {
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)))
                }
            }
        }
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()
        captureScreenRoboImage(path)
    }

    // state:folders-folder-actions-enabled
    // intent#SC-004
    @Test
    fun foldersFolderActionsEnabled() = captureSheetState("folders-folder-actions-enabled")

    @Test
    fun foldersNoteActionsEnabled() = captureSheetState("folders-note-actions-enabled")

    @Test
    fun foldersActionsPending() = captureSheetState("folders-actions-pending")

    @Test
    fun foldersRenameSheet() = captureSheetState("folders-rename-sheet")

    // state:folders-rename-failed
    // intent#SC-004
    @Test
    fun foldersRenameFailed() = captureSheetState("folders-rename-failed")

    @Test
    fun foldersDescriptionSheet() = captureSheetState("folders-description-sheet")

    @Test
    fun foldersDescriptionFailed() = captureSheetState("folders-description-failed")

    @Test
    fun foldersMovePicker() = captureSheetState("folders-move-picker")

    @Test
    fun foldersMovePickerLoading() = captureSheetState("folders-move-picker-loading")

    @Test
    fun foldersMovePickerFailed() = captureSheetState("folders-move-picker-failed")

    @Test
    fun foldersMovePickerEmpty() = captureSheetState("folders-move-picker-empty")

    @Test
    fun foldersActionErrorDialog() = captureSheetState("folders-action-error-dialog")

    @Test
    fun homeNoteOptionsEnabled() = captureSheetState("home-note-options-enabled")

    // state:home-rename-sheet
    // intent#SC-004
    @Test
    fun homeRenameSheet() = captureSheetState("home-rename-sheet")

    @Test
    fun homeNoteOptionsPending() = captureSheetState("home-note-options-pending")
}
