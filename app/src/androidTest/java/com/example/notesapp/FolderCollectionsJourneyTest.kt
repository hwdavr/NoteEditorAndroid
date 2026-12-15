package com.example.notesapp

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.test.espresso.Espresso
import com.example.notesapp.auth.InitialAccount
import com.example.notesapp.auth.InitialAccountRule
import com.example.notesapp.auth.SessionStorage
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Rule
import org.junit.Test

private const val WAIT_MILLIS = 10_000L
private const val ALL_NOTES = "folders_collection_all_notes"
private const val FAVORITES = "folders_collection_favorites"
private const val ARCHIVE = "folders_collection_archive"
private const val NOTE = "collection_note_card"
private const val FOLDER = "collection_folder_row"
private const val BACK = "collection_back"

// folder-collections (folders-tab FR-006, FR-007): the shipping activity, repository and view model against the
// shared folder-collections-items fixture over loopback TLS.
@HiltAndroidTest
@OptIn(ExperimentalTestApi::class)
class FolderCollectionsJourneyTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val initialAccount = InitialAccountRule(hiltRule)

    @get:Rule(order = 2)
    val notes = NotesFixtureRule()

    @get:Rule(order = 3)
    val compose = createAndroidComposeRule<MainActivity>()

    private fun openFolders(allNotesCount: String = "2 notes") {
        compose.waitUntilAtLeastOneExists(hasTestTag("notes_title_card"), WAIT_MILLIS)
        compose.onNodeWithTag("sample_tab_folders").performClick()
        compose.waitUntilAtLeastOneExists(hasText(allNotesCount), WAIT_MILLIS)
    }

    // folders-tab#AC-001 folders-tab#AC-018
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("folder-collections")
    fun openEachCollection() {
        // Fixture: sharedContracts/test-scenarios/folder-collections-items.json.
        openFolders()

        compose.onNodeWithTag(ALL_NOTES).performClick()
        compose.onAllNodesWithTag(NOTE).assertCountEquals(2)
        compose.onAllNodesWithTag(FOLDER).assertCountEquals(0)
        compose.onNodeWithText("Day 1: arrive and check in.", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Untitled note", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag(BACK).performClick()

        compose.onNodeWithTag(FAVORITES).performClick()
        compose.onAllNodesWithTag(NOTE).assertCountEquals(1)
        compose.onAllNodesWithTag(FOLDER).assertCountEquals(1)
        compose.onNodeWithText("Folder description", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag(FOLDER).assertHasNoClickAction()
        compose.onNodeWithTag(BACK).performClick()

        compose.onNodeWithTag(ARCHIVE).performClick()
        compose.onNodeWithText("Draft ideas", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Old Projects", useUnmergedTree = true).assertIsDisplayed()
    }

    // folders-tab#AC-019
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("folder-collections-no-favorites")
    fun emptyCollection() {
        // NotesFixtureRule builds this empty Favorites case from sharedContracts/test-scenarios/folder-collections-items.json.
        openFolders()
        compose.onNodeWithTag(FAVORITES).performClick()
        compose.onNodeWithTag("collection_empty").assertIsDisplayed()
    }

    // folders-tab#AC-020
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("folder-collections")
    fun backReturnsToTiles() {
        // Fixture: sharedContracts/test-scenarios/folder-collections-items.json.
        openFolders()
        compose.onNodeWithTag(ARCHIVE).performClick()
        compose.onNodeWithTag(BACK).performClick()
        compose.onNodeWithTag(ARCHIVE).assertIsDisplayed()

        compose.onNodeWithTag(ARCHIVE).performClick()
        Espresso.pressBack()
        compose.onNodeWithTag(ARCHIVE).assertIsDisplayed()
    }

    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("editor-folder-note")
    fun favoriteNoteOpensInEditorAndFolderRowStaysNonInteractive() {
        openFolders()
        compose.onNodeWithTag(FAVORITES).performClick()
        compose.onNodeWithTag(NOTE).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_title"), WAIT_MILLIS)
        compose.onNodeWithTag("editor_title").assertIsDisplayed()
        compose.onNodeWithTag("editor_back").performClick()
        compose.onNodeWithTag(FAVORITES).assertIsDisplayed()
    }
}
