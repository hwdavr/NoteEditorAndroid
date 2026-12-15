package com.example.notesapp

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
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
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.espresso.Espresso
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
private const val SAVED_STATUS = "Saved on this device · Pending sync"
private const val EDITOR_BACK = "editor_back"
private const val HOME_NOTE = "notes_title_card"

@HiltAndroidTest
@OptIn(ExperimentalTestApi::class)
class NoteEditorJourneyTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val initialAccount = InitialAccountRule(hiltRule)

    @get:Rule(order = 2)
    val notes = NotesFixtureRule()

    @get:Rule(order = 3)
    val compose = createAndroidComposeRule<MainActivity>()

    // note-editor#AC-015 note-editor#AC-022 intent#SC-006
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun homeDraftPersistsAcrossEditorReturnAndReopen() {
        Auth0Scenarios.load("notes-authenticated-titles.json").case("titlesLoaded")
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.onNodeWithTag(HOME_ADD).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(EDITOR_BODY), WAIT_MILLIS)

        compose.onNodeWithTag(EDITOR_BODY).performTextInput("Local recovery draft")
        compose.waitUntilAtLeastOneExists(hasText(SAVED_STATUS), WAIT_MILLIS)
        compose.onNodeWithTag(EDITOR_STATUS).assertIsDisplayed()
        assertEquals(emptyList<String>(), notes.createBodies())

        compose.activityRule.scenario.recreate()
        compose.waitUntilAtLeastOneExists(hasTestTag(EDITOR_BODY), WAIT_MILLIS)
        compose.onNodeWithTag(EDITOR_BODY).assertTextContains("Local recovery draft")
        compose.onNodeWithTag(EDITOR_STATUS).assertIsDisplayed()

        compose.onNodeWithTag(EDITOR_BACK).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.onNodeWithTag("notes_loaded_content").assertIsDisplayed()
        val cards = compose.onAllNodesWithTag(HOME_NOTE).fetchSemanticsNodes()
        val draftIndex = cards.indexOfFirst { node ->
            node.config[SemanticsProperties.Text]
                .any { it.text.contains("Local recovery draft") }
        }
        assertTrue("Home must show the saved local draft", draftIndex >= 0)
        compose.onAllNodesWithTag(HOME_NOTE)[draftIndex].performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(EDITOR_BODY), WAIT_MILLIS)
        compose.onNodeWithTag(EDITOR_BODY).assertTextContains("Local recovery draft")
        compose.onNodeWithTag(EDITOR_STATUS).assertIsDisplayed()
    }

    // note-editor#AC-023 intent#SC-006
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @RetainEditorDrafts
    @NotesScenario("titlesLoaded")
    fun createDeviceDraftForColdRestartJourney() {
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

    // note-editor#AC-016
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun leavingBlankHomeEditorDoesNotCreateNote() {
        Auth0Scenarios.load("notes-authenticated-titles.json").case("titlesLoaded")
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.onNodeWithTag(HOME_ADD).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(EDITOR_BODY), WAIT_MILLIS)
        compose.onNodeWithTag(EDITOR_BACK).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)

        assertEquals(emptyList<String>(), notes.createBodies())
    }

    // note-editor#AC-029
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun deferredToolbarActionsStayDisabled() {
        Auth0Scenarios.load("notes-authenticated-titles.json").case("titlesLoaded")
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.onNodeWithTag(HOME_ADD).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(EDITOR_BODY), WAIT_MILLIS)

        listOf(
            "editor_tool_add",
            "editor_tool_format",
            "editor_tool_checklist",
            "editor_tool_link",
            "editor_tool_mention",
            "editor_tool_comment",
            "editor_tool_smile",
            "editor_tool_undo",
            "editor_tool_redo"
        ).forEach { tag -> compose.onNodeWithTag(tag).assertIsNotEnabled() }
    }

    // note-editor#AC-031 note-editor#AC-033 note-editor#AC-036
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun moreShowsGuardedActionsAndCanBeDismissed() {
        Auth0Scenarios.load("notes-authenticated-titles.json").case("titlesLoaded")
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.onNodeWithTag(HOME_ADD).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(EDITOR_BODY), WAIT_MILLIS)
        compose.onNodeWithTag("editor_more").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_more_sheet"), WAIT_MILLIS)

        listOf(
            "editor_more_favorite",
            "editor_more_share",
            "editor_more_comment",
            "editor_more_comments",
            "editor_more_move",
            "editor_more_rename",
            "editor_more_export",
            "editor_more_archive"
        ).forEach { tag -> compose.onNodeWithTag(tag).assertIsNotEnabled() }

        compose.onNodeWithTag("editor_more_cancel").performClick()
        compose.onNodeWithTag("editor_more_sheet").assertDoesNotExist()
        compose.onNodeWithTag("editor_screen").assertIsDisplayed()
    }

    // note-editor#AC-012
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("editor-existing-note")
    fun existingHomeNoteOpensWithItsContentAndReturnsToHome() {
        Auth0Scenarios.load("notes-authenticated-titles.json").case("titlesLoaded")
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.onNodeWithText("Groceries").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(EDITOR_BODY), WAIT_MILLIS)
        compose.onNodeWithTag("editor_title").assertTextContains("Groceries")
        compose.onNodeWithTag(EDITOR_BODY).assertTextContains("Milk, eggs, bread")

        compose.onNodeWithTag(EDITOR_BACK).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.onNodeWithText("Groceries").assertIsDisplayed()
        assertEquals(emptyList<String>(), notes.createBodies())
        assertTrue(notes.changes().isEmpty())
    }

    // folders-tab#AC-021
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("editor-folder-note")
    fun existingFoldersCollectionNoteOpensAndReturnsToItsOrigin() {
        val collectionNote = Auth0Scenarios.load("folder-collections-items.json")
            .getJSONArray("apiMocks").getJSONObject(0).getJSONArray("response").getJSONObject(0)
        val noteTitle = collectionNote.getString("name")
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.onNodeWithTag("sample_tab_folders").performClick()
        compose.waitUntil(WAIT_MILLIS) { notes.receivedRequests().size >= 2 }
        assertTrue(notes.receivedRequests().toString(), notes.receivedRequests().all { it.status == 200 })
        compose.waitUntilAtLeastOneExists(hasTestTag("folders_tree_row_folder-travel"), WAIT_MILLIS)
        compose.waitUntilAtLeastOneExists(hasTestTag("folders_collection_all_notes"), WAIT_MILLIS)
        compose.onNodeWithTag("folders_collection_all_notes").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("collection_note_card"), WAIT_MILLIS)
        compose.onNodeWithText(noteTitle).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(EDITOR_BODY), WAIT_MILLIS)
        compose.onNodeWithTag("editor_title").assertTextContains(noteTitle)
        compose.onNodeWithTag(EDITOR_BODY).assertTextContains("Day 1: arrive and check in.")

        compose.onNodeWithTag(EDITOR_BACK).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("sample_folders_content"), WAIT_MILLIS)
        compose.onNodeWithTag("folders_collection_all_notes").assertIsDisplayed()
        assertEquals(emptyList<String>(), notes.createBodies())
        assertTrue(notes.changes().isEmpty())
    }

    // folders-tab#AC-002
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("editor-folder-tree-note")
    fun existingFolderTreeNoteOpensInEditorAndReturnsToTheTree() {
        val treeItems = Auth0Scenarios.load("folders-tree-items.json").getJSONArray("apiMocks")
            .getJSONObject(0).getJSONArray("response")
        val noteTitle = (0 until treeItems.length()).map(treeItems::getJSONObject)
            .first { it.getString("id") == "plan" }.getString("name")
        compose.waitUntilAtLeastOneExists(hasTestTag("sample_tab_folders"), WAIT_MILLIS)
        compose.onNodeWithTag("sample_tab_folders").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("folders_tree_row_work"), WAIT_MILLIS)
        compose.onNodeWithTag("folders_tree_row_work").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("folders_tree_row_plan"), WAIT_MILLIS)
        compose.onNodeWithTag("folders_tree_row_plan").performClick()
        compose.waitUntil(WAIT_MILLIS) { notes.receivedRequests().size >= 3 }
        assertTrue(notes.receivedRequests().toString(), notes.receivedRequests().all { it.status == 200 })
        compose.waitUntilAtLeastOneExists(hasTestTag(EDITOR_BODY), WAIT_MILLIS)
        compose.onNodeWithTag("editor_title").assertTextContains(noteTitle)

        compose.onNodeWithTag(EDITOR_BACK).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("folders_tree_row_work"), WAIT_MILLIS)
        compose.onNodeWithTag("folders_tree_row_work").assertIsDisplayed()
    }

    // note-editor#AC-013
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("editor-load-failure")
    fun selectedNoteLoadFailureCanRetryWithoutChangingTheNote() {
        val expectedTitle = Auth0Scenarios.load("notes-authenticated-titles.json").case("titlesLoaded")
            .getJSONArray("notes").getJSONObject(0).getJSONArray("body").getJSONObject(0).getString("name")
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.onNodeWithText(expectedTitle).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_retry"), WAIT_MILLIS)
        compose.onNodeWithTag("editor_retry").assertIsDisplayed()
        compose.onNodeWithTag("editor_body").assertDoesNotExist()
        compose.onNodeWithTag("editor_retry").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_title"), WAIT_MILLIS)
        compose.onNodeWithTag("editor_title").assertTextContains(expectedTitle)
        compose.onNodeWithTag(EDITOR_BODY).assertTextContains("Milk, eggs, bread")
        assertTrue(notes.changes().isEmpty())
    }

    // note-editor#AC-014
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("editor-readonly-note")
    fun readOnlyNoteCannotBeChangedOrSaved() {
        // NotesFixtureRule builds this editor case from sharedContracts/test-scenarios/notes-authenticated-titles.json.
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.onNodeWithText("Groceries").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(EDITOR_BODY), WAIT_MILLIS)
        compose.onNodeWithText("Read-only").assertIsDisplayed()
        compose.onNodeWithTag(EDITOR_BODY).performTextInput("not allowed")
        compose.onNodeWithTag(EDITOR_BODY).assertTextContains("Milk, eggs, bread")
        compose.onNodeWithTag(EDITOR_BACK).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        assertEquals(emptyList<String>(), notes.createBodies())
        assertTrue(notes.changes().isEmpty())
    }

    // note-editor#AC-028
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("editor-unsupported-note")
    fun unsupportedDocumentPreservesItsOriginalContent() {
        // NotesFixtureRule builds this editor case from sharedContracts/test-scenarios/notes-authenticated-titles.json.
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.onNodeWithText("Groceries").performClick()
        compose.waitUntil(WAIT_MILLIS) { notes.receivedRequests().size >= 2 }
        assertTrue(notes.receivedRequests().toString(), notes.receivedRequests().all { it.status == 200 })
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_document_outline"), WAIT_MILLIS)
        compose.onNodeWithText("Editing unavailable for this note.").assertIsDisplayed()
        val originalContent = """{"version":1,"blocks":[
                        {"id":"block-one","type":"paragraph","children":[
                            {"text":"Original rich text","marks":["bold"]}
                        ],"checked":false}
                    ]}"""
        compose.onNodeWithTag(EDITOR_BODY).assertTextContains(originalContent)
        compose.onNodeWithTag(EDITOR_BODY).performTextInput("changed")
        compose.onNodeWithTag(EDITOR_BODY).assertTextContains(originalContent)
        assertTrue(notes.changes().isEmpty())
    }

    // note-editor#AC-030 keyboard-open:editor_body
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun editorKeyboardHidesToolbarAndRestoresItAfterDismissal() {
        // Fixture: sharedContracts/test-scenarios/notes-authenticated-titles.json (`titlesLoaded`).
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.onNodeWithTag(HOME_ADD).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(EDITOR_BODY), WAIT_MILLIS)
        compose.onNodeWithTag(EDITOR_BODY).performClick()
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }

        compose.waitUntil(WAIT_MILLIS) { controlBottom("editor_tool_add") > keyboardTop() }
        assertTrue(
            "Editor toolbar must be behind the visible keyboard",
            controlBottom("editor_tool_add") > keyboardTop()
        )
        Espresso.closeSoftKeyboard()
        compose.waitUntil(WAIT_MILLIS) { !imeVisible() }
        compose.onNodeWithTag("editor_tool_add").assertIsDisplayed()
    }

    // note-editor#AC-037 note-editor#AC-038
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun localDraftWriteFailureCanRetryAndLeaveWithTheDraft() {
        // Fixture: sharedContracts/test-scenarios/notes-authenticated-titles.json (`titlesLoaded`).
        EditorDraftFailureRegistry.failNextWrites(2)
        try {
            compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
            compose.onNodeWithTag(HOME_ADD).performClick()
            compose.waitUntilAtLeastOneExists(hasTestTag(EDITOR_BODY), WAIT_MILLIS)
            compose.onNodeWithTag(EDITOR_BODY).performTextInput("Retry local recovery")
            compose.waitUntilAtLeastOneExists(hasText("Draft not saved locally"), WAIT_MILLIS)
            compose.onNodeWithTag(EDITOR_BACK).performClick()
            compose.waitUntilAtLeastOneExists(hasTestTag("editor_draft_failure_dialog"), WAIT_MILLIS)
            compose.onNodeWithTag(EDITOR_BODY).assertTextContains("Retry local recovery")
            compose.onNodeWithTag("editor_draft_retry").performClick()
            compose.waitUntil(WAIT_MILLIS) { compose.onAllNodesWithTag(EDITOR_BODY).fetchSemanticsNodes().isEmpty() }
            compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
            compose.onNodeWithText("Retry local recovery").assertIsDisplayed()
            assertEquals(emptyList<String>(), notes.createBodies())
        } finally {
            EditorDraftFailureRegistry.failNextWrites(0)
        }
    }

    // note-editor#AC-037 note-editor#AC-039
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun localDraftWriteFailureCanBeDiscardedWithoutCreatingANote() {
        // Fixture: sharedContracts/test-scenarios/notes-authenticated-titles.json (`titlesLoaded`).
        EditorDraftFailureRegistry.failNextWrites(2)
        try {
            compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
            compose.onNodeWithTag(HOME_ADD).performClick()
            compose.waitUntilAtLeastOneExists(hasTestTag(EDITOR_BODY), WAIT_MILLIS)
            compose.onNodeWithTag(EDITOR_BODY).performTextInput("Discard failed draft")
            compose.waitUntilAtLeastOneExists(hasText("Draft not saved locally"), WAIT_MILLIS)
            compose.onNodeWithTag(EDITOR_BACK).performClick()
            compose.waitUntilAtLeastOneExists(hasTestTag("editor_draft_failure_dialog"), WAIT_MILLIS)
            compose.onNodeWithTag(EDITOR_BODY).assertTextContains("Discard failed draft")
            compose.onNodeWithTag("editor_draft_discard").performClick()
            compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
            compose.onNodeWithText("Discard failed draft").assertDoesNotExist()
            assertEquals(emptyList<String>(), notes.createBodies())
        } finally {
            EditorDraftFailureRegistry.failNextWrites(0)
        }
    }

    private fun imeVisible(): Boolean {
        var visible = false
        compose.runOnUiThread {
            visible = ViewCompat.getRootWindowInsets(compose.activity.window.decorView)
                ?.isVisible(WindowInsetsCompat.Type.ime()) == true
        }
        return visible
    }

    private fun keyboardTop(): Float {
        var top = Float.MAX_VALUE
        compose.runOnUiThread {
            val root = compose.activity.window.decorView
            val insets = ViewCompat.getRootWindowInsets(root)
            if (insets?.isVisible(WindowInsetsCompat.Type.ime()) == true) {
                top = root.height - insets.getInsets(WindowInsetsCompat.Type.ime()).bottom.toFloat()
            }
        }
        return top
    }

    private fun controlBottom(tag: String): Float =
        compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow.bottom
}
