package com.example.notesapp

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import com.example.notesapp.auth.InitialAccount
import com.example.notesapp.auth.InitialAccountRule
import com.example.notesapp.auth.SessionStorage
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private const val WAIT_MILLIS = 10_000L
private const val NOTE_CARD = "notes_title_card"
private const val FOLDER_CARD = "home_folder_card"
private const val ALL_NOTES_CARD = "home_all_notes_card"
private const val NOTES_HEADING = "home_notes_heading"
private const val HOME_TAB = "sample_tab_home"
private const val FOLDERS_TAB = "sample_tab_folders"

// fix-home-folder-filter (home-tab FR-002 / AC-004): the Home folder strip leads with All Notes, and selecting a folder
// filters the Notes section to its notes. Runs the production repositories and view models against the shared
// home-preview-items fixture: Projects holds "Direct", its subfolder Plans holds "Nested".
@HiltAndroidTest
@OptIn(ExperimentalTestApi::class)
class HomeFolderFilterJourneyTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val initialAccount = InitialAccountRule(hiltRule)

    @get:Rule(order = 2)
    val notes = NotesFixtureRule()

    @get:Rule(order = 3)
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("home-preview-items")
    fun allNotesCardLeadsTheRecentFolders() {
        compose.waitUntilAtLeastOneExists(hasTestTag(NOTE_CARD), WAIT_MILLIS)
        compose.onNodeWithTag(ALL_NOTES_CARD).assertExists()
        compose.onNodeWithTag(ALL_NOTES_CARD).assertIsSelected()
        val allNotesLeft = compose.onNodeWithTag(ALL_NOTES_CARD).fetchSemanticsNode().boundsInRoot.left
        val firstFolderLeft = compose.onAllNodesWithTag(FOLDER_CARD).fetchSemanticsNodes().first().boundsInRoot.left
        assertTrue(
            "All Notes must be the first folder card: all=$allNotesLeft first=$firstFolderLeft",
            allNotesLeft < firstFolderLeft
        )
    }

    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("home-preview-items")
    fun selectingAFolderFiltersTheNotesBelow() {
        compose.waitUntilAtLeastOneExists(hasTestTag(NOTE_CARD), WAIT_MILLIS)
        compose.onNodeWithText("Direct").assertIsDisplayed()
        compose.onNodeWithText("Plans").performClick()
        compose.onNodeWithText("Nested").assertIsDisplayed()
        compose.onNodeWithText("Direct").assertDoesNotExist()
    }

    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("home-preview-items")
    fun selectingAParentFolderIncludesSubfolderNotes() {
        compose.waitUntilAtLeastOneExists(hasTestTag(NOTE_CARD), WAIT_MILLIS)
        compose.onNodeWithText("Projects").performClick()
        compose.onNodeWithText("Direct").assertIsDisplayed()
        compose.onNodeWithText("Nested").assertIsDisplayed()
    }

    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("home-preview-items")
    fun reselectingAllNotesRestoresEveryNote() {
        compose.waitUntilAtLeastOneExists(hasTestTag(NOTE_CARD), WAIT_MILLIS)
        compose.onNodeWithText("Plans").performClick()
        compose.onNodeWithText("Nested").assertIsDisplayed()
        compose.onNodeWithTag(ALL_NOTES_CARD).assertIsNotSelected()
        compose.onNodeWithTag(ALL_NOTES_CARD).performClick()
        compose.onNodeWithTag(ALL_NOTES_CARD).assertIsSelected()
        compose.onNodeWithText("Direct").assertIsDisplayed()
        compose.onNodeWithText("Nested").assertIsDisplayed()
    }

    // Fix Plan Decision 5: tapping the selected folder keeps it selected and filtered.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("home-preview-items")
    fun tappingTheSelectedFolderKeepsItSelected() {
        compose.waitUntilAtLeastOneExists(hasTestTag(NOTE_CARD), WAIT_MILLIS)
        compose.onNodeWithText("Plans").performClick()
        compose.onNodeWithText("Plans").performClick()
        compose.onNodeWithTag(NOTES_HEADING).assertTextEquals("Notes in Plans")
        compose.onNodeWithText("Nested").assertIsDisplayed()
        compose.onNodeWithText("Direct").assertDoesNotExist()
    }

    // Fix Plan Decisions 1 and 5: the All Notes count stays the total, and a selected folder survives a tab switch.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("home-preview-items")
    fun selectedFolderSurvivesATabSwitchAndAllNotesKeepsTheTotal() {
        compose.waitUntilAtLeastOneExists(hasTestTag(NOTE_CARD), WAIT_MILLIS)
        compose.onNodeWithText("Plans").performClick()
        compose.onNodeWithTag(ALL_NOTES_CARD).assertTextContains("2 notes")
        compose.onNodeWithTag(FOLDERS_TAB).performClick()
        compose.onNodeWithTag(FOLDERS_TAB).assertIsSelected()
        compose.onNodeWithTag(HOME_TAB).performClick()
        compose.onNodeWithTag(HOME_TAB).assertIsSelected()
        compose.onNodeWithTag(NOTES_HEADING).assertTextEquals("Notes in Plans")
        compose.onNodeWithTag(ALL_NOTES_CARD).assertIsNotSelected()
        compose.onNodeWithTag(ALL_NOTES_CARD).assertTextContains("2 notes")
        compose.onNodeWithText("Nested").assertIsDisplayed()
        compose.onNodeWithText("Direct").assertDoesNotExist()
    }

    // home-tab AC-027 / AC-028: the heading names the selected folder and reads "Notes" for All Notes.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("home-preview-items")
    fun headingNamesTheSelectedFolder() {
        compose.waitUntilAtLeastOneExists(hasTestTag(NOTE_CARD), WAIT_MILLIS)
        compose.onNodeWithTag(NOTES_HEADING).assertTextEquals("Notes")
        compose.onNodeWithText("Plans").performClick()
        compose.onNodeWithTag(NOTES_HEADING).assertTextEquals("Notes in Plans")
        compose.onNodeWithText("Empty").performClick()
        compose.onNodeWithTag(NOTES_HEADING).assertTextEquals("Notes in Empty")
        compose.onNodeWithTag(ALL_NOTES_CARD).performClick()
        compose.onNodeWithTag(NOTES_HEADING).assertTextEquals("Notes")
    }

    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("home-preview-items")
    fun emptyFolderShowsNoNotes() {
        compose.waitUntilAtLeastOneExists(hasTestTag(NOTE_CARD), WAIT_MILLIS)
        compose.onNodeWithText("Empty").performClick()
        compose.onNodeWithText("No notes yet").assertIsDisplayed()
        compose.onNodeWithText("Direct").assertDoesNotExist()
        compose.onNodeWithText("Nested").assertDoesNotExist()
    }
}
