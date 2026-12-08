package com.example.notesapp

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.test.espresso.Espresso
import com.example.notesapp.ui.notes.viewmodel.HomeNoteActionUi
import com.example.notesapp.ui.notes.viewmodel.HomeNoteUi
import com.example.notesapp.ui.notes.viewmodel.HomeUiState
import com.example.notesapp.ui.tabs.screen.HomeScreen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

// home-tab FR-011 (AC-031) and FR-010 (AC-030) on device: the Home note options sheet, its Archive row progress, and
// the failure dialog. Renders the stateless HomeScreen with the state the ViewModel would publish.
class HomeNoteArchiveSheetTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val editable = HomeNoteUi("note_1", "Groceries", editable = true)
    private val readOnly = HomeNoteUi("note_2", "Shared plan", editable = false)

    private fun render(
        action: HomeNoteActionUi,
        note: HomeNoteUi = editable,
        onArchive: () -> Unit = {},
        onDismiss: () -> Unit = {},
        onDismissFailed: () -> Unit = {}
    ) {
        compose.setContent {
            MaterialTheme {
                HomeScreen(
                    parentPadding = PaddingValues(),
                    state = HomeUiState.Loaded(listOf(note)),
                    noteAction = action,
                    onArchiveNote = onArchive,
                    onDismissNoteOptions = onDismiss,
                    onDismissArchiveFailed = onDismissFailed
                )
            }
        }
    }

    @Test
    fun optionsSheetShowsTheNoteAndItsArchiveRowAsEnabled() {
        render(HomeNoteActionUi.Options(editable))
        compose.onNodeWithTag("home_note_options_sheet").assertIsDisplayed()
        compose.onNodeWithTag("home_note_options_title").assert(hasAnyDescendant(hasText("Groceries")))
        compose.onNodeWithText("Note options").assertIsDisplayed()
        compose.onNodeWithTag("home_note_archive_action").assertIsEnabled()
        compose.onNodeWithText("Archive").assertIsDisplayed()
    }

    @Test
    fun unavailableRowsAreShownButNeverEnabled() {
        render(HomeNoteActionUi.Options(editable))
        compose.onNodeWithTag("home_note_favorite_action").assertIsNotEnabled()
        compose.onNodeWithTag("home_note_move_action").assertIsNotEnabled()
        compose.onNodeWithTag("home_note_rename_action").assertIsNotEnabled()
    }

    @Test
    fun tappingArchiveReportsTheArchiveRequest() {
        var archives = 0
        render(HomeNoteActionUi.Options(editable), onArchive = { archives++ })
        compose.onNodeWithTag("home_note_archive_action").performClick()
        assertEquals(1, archives)
    }

    @Test
    fun readOnlyNoteCannotArchive() {
        var archives = 0
        render(HomeNoteActionUi.Options(readOnly), note = readOnly, onArchive = { archives++ })
        compose.onNodeWithTag("home_note_archive_action").assertIsNotEnabled()
        compose.onNodeWithTag("home_note_archive_action").performClick()
        assertEquals(0, archives)
        compose.onNodeWithTag("home_note_favorite_action").assertIsNotEnabled()
        compose.onNodeWithTag("home_note_move_action").assertIsNotEnabled()
        compose.onNodeWithTag("home_note_rename_action").assertIsNotEnabled()
    }

    @Test
    fun backClosesTheOptionsWhenNothingIsInFlight() {
        var dismissals = 0
        render(HomeNoteActionUi.Options(editable), onDismiss = { dismissals++ })
        Espresso.pressBack()
        compose.waitUntil(5_000) { dismissals == 1 }
    }

    @Test
    fun backAndSwipeDoNotCloseTheSheetWhileArchiving() {
        render(HomeNoteActionUi.Archiving(editable))

        repeat(2) {
            Espresso.pressBack()
            compose.waitForIdle()
            compose.onNodeWithTag("home_note_archive_action").assertIsDisplayed()
        }
        compose.onNodeWithTag("home_note_options_title").performTouchInput { swipeDown(endY = bottom + 1000f) }
        compose.waitForIdle()

        compose.onNodeWithTag("home_note_archive_action").assertIsDisplayed()
    }

    @Test
    fun archivingShowsProgressAndLocksTheRow() {
        render(HomeNoteActionUi.Archiving(editable))
        compose.onNodeWithTag("home_note_archive_progress", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("home_note_archive_action").assertIsNotEnabled()
        compose.onNodeWithText("Archive").assertIsDisplayed()
        compose.onNodeWithText("Archiving", substring = true).assertDoesNotExist()
        // The label on screen stays "Archive"; a screen reader hears the progress state.
        compose.onNodeWithTag("home_note_archive_action")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Archiving…"))
    }

    @Test
    fun failedArchiveShowsTheErrorDialogAndOkDismissesIt() {
        var dismissals = 0
        render(HomeNoteActionUi.ArchiveFailed, onDismissFailed = { dismissals++ })
        compose.onNodeWithTag("home_note_archive_failed_dialog").assertIsDisplayed()
        compose.onNodeWithText("Couldn't archive note").assertIsDisplayed()
        compose.onNodeWithText("Your note wasn't changed. Try again.").assertIsDisplayed()
        compose.onNodeWithTag("home_note_archive_failed_ok").performClick()
        assertEquals(1, dismissals)
    }

    @Test
    fun noSheetOrDialogWhenNothingIsOpen() {
        render(HomeNoteActionUi.None)
        compose.onNodeWithTag("home_note_options_sheet").assertDoesNotExist()
        compose.onNodeWithTag("home_note_archive_failed_dialog").assertDoesNotExist()
        compose.onNodeWithTag("home_note_options_button").assertExists()
    }
}
