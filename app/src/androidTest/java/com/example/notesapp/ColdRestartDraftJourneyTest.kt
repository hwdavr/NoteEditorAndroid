package com.example.notesapp

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import com.example.notesapp.auth.Auth0Scenarios
import com.example.notesapp.auth.InitialAccount
import com.example.notesapp.auth.InitialAccountRule
import com.example.notesapp.auth.RetainEditorDrafts
import com.example.notesapp.auth.SessionStorage
import com.example.notesapp.auth.case
import com.example.notesapp.auth.targetContext
import com.example.notesapp.data.auth.local.AndroidSessionStore
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private const val WAIT_MILLIS = 10_000L
private const val HOME_ADD = "home_floating_add"
private const val EDITOR_BODY = "editor_body"
private const val EDITOR_STATUS = "editor_sync_status"
private const val SAVED_STATUS = "Pending sync"
private const val EDITOR_BACK = "editor_back"
private const val HOME_NOTE = "notes_title_card"

// Runs in its own class: the draft-clearing rule must not run between these three invocations (see TC-US-1-24).
@HiltAndroidTest
@OptIn(ExperimentalTestApi::class)
class ColdRestartDraftJourneyTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val initialAccount = InitialAccountRule(hiltRule)

    @get:Rule(order = 2)
    val notes = NotesFixtureRule()

    @get:Rule(order = 3)
    val compose = createAndroidComposeRule<MainActivity>()

    // note-editor#AC-023 intent#SC-006
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @RetainEditorDrafts
    @NotesScenario("titlesLoaded")
    fun createDeviceDraftForColdRestartJourney() {
        // Shared scenario: notes-authenticated-titles.json (fixture base)
        // Retained drafts survive from earlier runs; the first step of the sequence starts from an empty draft store.
        targetContext().noBackupFilesDir.resolve("editor-drafts-v2").deleteRecursively()
        val firstNote = Auth0Scenarios.load("notes-authenticated-titles.json").case("titlesLoaded")
            .getJSONArray("notes").getJSONObject(0).getJSONArray("body").getJSONObject(0).getString("name")
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.onNodeWithText(firstNote).assertIsDisplayed()
        compose.onNodeWithTag(HOME_ADD).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(EDITOR_BODY), WAIT_MILLIS)
        compose.onNodeWithTag(EDITOR_BODY).performTextInput("Process death recovery draft")
        compose.waitUntilAtLeastOneExists(hasText(SAVED_STATUS), WAIT_MILLIS)
        compose.onNodeWithTag(EDITOR_BACK).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        assertEquals(emptyList<String>(), notes.createBodies())
    }

    // note-editor#AC-023 intent#SC-006
    @Test
    @InitialAccount(
        grant = "authorizationCodeGrant",
        storage = SessionStorage.DEVICE,
        subject = "fixture|account-two"
    )
    @RetainEditorDrafts
    @NotesScenario("titlesLoaded")
    fun anotherAccountCannotSeeTheDeviceDraft() {
        // Shared scenario: notes-authenticated-titles.json (fixture base)
        val firstNote = Auth0Scenarios.load("notes-authenticated-titles.json").case("titlesLoaded")
            .getJSONArray("notes").getJSONObject(0).getJSONArray("body").getJSONObject(0).getString("name")
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.onNodeWithText(firstNote).assertIsDisplayed()
        assertEquals("fixture|account-two", runBlocking { AndroidSessionStore(targetContext()).read()?.subject })
        assertTrue(
            "A different signed-in account must not see the original account's local draft",
            compose.onAllNodesWithTag(HOME_NOTE).fetchSemanticsNodes().none { node ->
                node.config[SemanticsProperties.Text].any { it.text.contains("Process death recovery draft") }
            }
        )
    }

    // note-editor#AC-023 intent#SC-006
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @RetainEditorDrafts
    @NotesScenario("titlesLoaded")
    fun originalAccountRecoversDraftAfterColdRestart() {
        // Shared scenario: notes-authenticated-titles.json (fixture base)
        val firstNote = Auth0Scenarios.load("notes-authenticated-titles.json").case("titlesLoaded")
            .getJSONArray("notes").getJSONObject(0).getJSONArray("body").getJSONObject(0).getString("name")
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.onNodeWithText(firstNote).assertIsDisplayed()
        compose.onNodeWithText("Process death recovery draft").assertIsDisplayed()
        compose.onNodeWithText("Process death recovery draft").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(EDITOR_BODY), WAIT_MILLIS)
        compose.onNodeWithTag(EDITOR_BODY).assertTextContains("Process death recovery draft")
        compose.onNodeWithTag(EDITOR_STATUS).assertIsDisplayed()
        compose.onNodeWithTag(EDITOR_BACK).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.onNodeWithText("Process death recovery draft").assertIsDisplayed()
        compose.onNodeWithText("Process death recovery draft").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(EDITOR_BODY), WAIT_MILLIS)
        compose.onNodeWithTag(EDITOR_BODY).assertTextContains("Process death recovery draft")
        compose.onNodeWithTag(EDITOR_STATUS).assertIsDisplayed()
        assertEquals(emptyList<String>(), notes.createBodies())
    }
}
