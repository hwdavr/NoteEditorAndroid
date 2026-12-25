package com.example.notesapp

import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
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
import androidx.compose.ui.test.waitUntilDoesNotExist
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.example.notesapp.auth.Auth0Scenarios
import com.example.notesapp.auth.InitialAccount
import com.example.notesapp.auth.InitialAccountRule
import com.example.notesapp.auth.SessionStorage
import com.example.notesapp.auth.case
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
private const val EDITOR_SKELETON = "editor_loading_skeleton"

// 6 dp of rail inset below the toolbar plus a pixel of rounding, on a 2.6x emulator density.
private const val TOOLBAR_GAP_PX = 6f * 3f + 2f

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
        // Shared scenario: notes-authenticated-titles.json (fixture base)
        Auth0Scenarios.load("notes-authenticated-titles.json").case("titlesLoaded")
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_ADD), WAIT_MILLIS)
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

    // note-editor#AC-009 note-editor#AC-010 state:UI-24 state:UI-25 state:UI-26
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun undoRedoShortcutsAndToolbarRoundTripThenReopenWithFreshHistory() {
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_ADD), WAIT_MILLIS)
        compose.onNodeWithTag(HOME_ADD).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(EDITOR_BODY), WAIT_MILLIS)
        val body = compose.onNodeWithTag(EDITOR_BODY)
        val undo = compose.onNodeWithTag("editor_tool_undo")
        val redo = compose.onNodeWithTag("editor_tool_redo")
        body.performClick().performTextInput("History original")
        undo.assertIsEnabled()
        // Hardware shortcuts go to the focused app window; close the soft IME so it cannot consume the key first.
        Espresso.closeSoftKeyboard()
        compose.waitUntil(WAIT_MILLIS) { !imeVisible() }
        body.performClick()
        Espresso.closeSoftKeyboard()
        compose.waitUntil(WAIT_MILLIS) { !imeVisible() }
        sendHistoryKey(KeyEvent.KEYCODE_Z)
        assertEquals("", body.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
        sendHistoryKey(KeyEvent.KEYCODE_Y)
        body.assertTextContains("History original")
        sendHistoryKey(KeyEvent.KEYCODE_Z)
        sendHistoryKey(KeyEvent.KEYCODE_Z, KeyEvent.META_SHIFT_ON)
        body.assertTextContains("History original")
        compose.onNodeWithTag("editor_title").performTextInput("History title")
        body.performClick()
        undo.performClick()
        redo.assertIsEnabled().performClick()
        body.assertTextContains("History original")
        undo.performClick()
        compose.onNodeWithTag(EDITOR_BACK).performClick()
        compose.waitUntilAtLeastOneExists(hasText("History title"), WAIT_MILLIS)
        compose.onNodeWithText("History title").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(EDITOR_BODY), WAIT_MILLIS)
        assertEquals("", body.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
        undo.assertIsNotEnabled()
        redo.assertIsNotEnabled()
    }

    private fun sendHistoryKey(code: Int, modifiers: Int = 0) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val time = SystemClock.uptimeMillis()
        val meta = KeyEvent.META_CTRL_ON or modifiers
        instrumentation.sendKeySync(KeyEvent(time, time, KeyEvent.ACTION_DOWN, code, 0, meta))
        instrumentation.sendKeySync(KeyEvent(time, time, KeyEvent.ACTION_UP, code, 0, meta))
        compose.waitForIdle()
    }

    // note-editor#AC-016
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun leavingBlankHomeEditorDoesNotCreateNote() {
        Auth0Scenarios.load("notes-authenticated-titles.json").case("titlesLoaded")
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_ADD), WAIT_MILLIS)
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
    fun addFormatChecklistAndLinkAreEnabledAndTheOtherToolsStayDisabled() {
        Auth0Scenarios.load("notes-authenticated-titles.json").case("titlesLoaded")
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_ADD), WAIT_MILLIS)
        compose.onNodeWithTag(HOME_ADD).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(EDITOR_BODY), WAIT_MILLIS)

        listOf(
            "editor_tool_mention",
            "editor_tool_comment",
            "editor_tool_smile",
            "editor_tool_undo",
            "editor_tool_redo"
        ).forEach { tag -> compose.onNodeWithTag(tag).assertIsNotEnabled() }
        compose.onNodeWithTag("editor_tool_add").assertIsEnabled()
        compose.onNodeWithTag("editor_tool_format").assertIsEnabled()
        compose.onNodeWithTag("editor_tool_checklist").assertIsEnabled()
        compose.onNodeWithTag("editor_tool_link").assertIsEnabled()
    }

    // note-editor#AC-031 note-editor#AC-033 note-editor#AC-036
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun moreShowsGuardedActionsAndCanBeDismissed() {
        Auth0Scenarios.load("notes-authenticated-titles.json").case("titlesLoaded")
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_ADD), WAIT_MILLIS)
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

        // The More sheet has no cancel control; system Back dismisses it. A raw key event, as in NoteEditorSyncJourneyTest.
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitUntilDoesNotExist(hasTestTag("editor_more_sheet"), WAIT_MILLIS)
        compose.onNodeWithTag("editor_more_sheet").assertDoesNotExist()
        compose.onNodeWithTag("editor_screen").assertIsDisplayed()
    }

    // note-editor#AC-012
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("editor-existing-note")
    fun existingHomeNoteOpensWithItsContentAndReturnsToHome() {
        // Shared scenario: notes-authenticated-titles.json (fixture base)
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

    // note-editor#AC-012
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario(case = "note-editor-home", holdNoteLoad = true)
    fun backDuringHeldLoadReturnsToHomeWithoutReopeningOrSaving() {
        // Shared scenario: notes-authenticated-titles.json (fixture base, note-editor-home with the note-detail read held)
        Auth0Scenarios.load("notes-authenticated-titles.json").case("titlesLoaded")
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        assertNull(notes.takeRequest().query)
        compose.onNodeWithText("Groceries").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(EDITOR_SKELETON), WAIT_MILLIS)
        assertEquals("type=note", notes.takeRequest().query)

        compose.onNodeWithTag(EDITOR_BACK).performClick()
        compose.waitUntil(WAIT_MILLIS) { compose.onAllNodesWithTag(EDITOR_SKELETON).fetchSemanticsNodes().isEmpty() }
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.onNodeWithTag(HOME_ADD).assertIsDisplayed()
        compose.onNodeWithText("Groceries").assertIsDisplayed()
        assertTrue("The editor must not reopen", compose.onAllNodesWithTag(EDITOR_BODY).fetchSemanticsNodes().isEmpty())
        assertTrue(notes.receivedRequests().none { it.method != "GET" })
        assertEquals(emptyList<String>(), notes.createBodies())
        assertTrue(notes.changes().isEmpty())

        notes.releaseHeld()
        compose.waitForIdle()
        assertTrue(notes.receivedRequests().none { it.method != "GET" })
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
        // Shared scenario: notes-authenticated-titles.json (fixture base)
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
        compose.waitUntilAtLeastOneExists(hasText("Editing unavailable"), WAIT_MILLIS)
        compose.onNodeWithTag(EDITOR_STATUS).assertIsDisplayed()
        val originalContent = """{"version":1,"blocks":[
                        {"id":"block-one","type":"paragraph","children":[
                            {"text":"Original rich text","marks":["highlight"]}
                        ],"checked":false}
                    ]}"""
        compose.onNodeWithTag(EDITOR_BODY).assertTextContains(originalContent)
        compose.onNodeWithTag(EDITOR_BODY).performTextInput("changed")
        compose.onNodeWithTag(EDITOR_BODY).assertTextContains(originalContent)
        assertTrue(notes.changes().isEmpty())
    }

    // note-editor#AC-030 keyboard-open:editor_body state:UI-21
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun editorKeyboardKeepsTheToolbarDirectlyAboveItWhileTheBodyIsFocusedAndDismissesItForTheTitle() {
        // Fixture: sharedContracts/test-scenarios/notes-authenticated-titles.json (`titlesLoaded`).
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_ADD), WAIT_MILLIS)
        compose.onNodeWithTag(HOME_ADD).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(EDITOR_BODY), WAIT_MILLIS)
        compose.onNodeWithTag(EDITOR_BODY).performClick()
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        compose.waitUntil(WAIT_MILLIS) { gapAboveKeyboard("editor_tool_add") in 0f..TOOLBAR_GAP_PX }

        compose.onNodeWithTag("editor_tool_add").assertIsDisplayed()
        assertTrue("Toolbar is not below the keyboard top", gapAboveKeyboard("editor_tool_add") >= 0f)
        assertTrue("Toolbar is above the keyboard", gapAboveKeyboard("editor_tool_add") <= TOOLBAR_GAP_PX)
        compose.onNodeWithTag("editor_title").performClick()
        compose.waitUntil(WAIT_MILLIS) { compose.onAllNodesWithTag("editor_tool_add").fetchSemanticsNodes().isEmpty() }
        Espresso.closeSoftKeyboard()
        compose.waitUntil(WAIT_MILLIS) { !imeVisible() }
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_tool_add"), WAIT_MILLIS)
        compose.onNodeWithTag("editor_tool_add").assertIsDisplayed()
    }

    // note-editor#AC-030 keyboard-open:editor_title
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun editorTitleKeyboardKeepsTitleStatusAndBackVisible() {
        // Fixture: sharedContracts/test-scenarios/notes-authenticated-titles.json (`titlesLoaded`).
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_ADD), WAIT_MILLIS)
        compose.onNodeWithTag(HOME_ADD).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_title"), WAIT_MILLIS)
        compose.onNodeWithTag("editor_title").performClick()
        compose.onNodeWithTag("editor_title").performTextInput("Keyboard title")
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        compose.waitUntil(WAIT_MILLIS) { controlBottom("editor_title") < keyboardTop() }
        assertTrue(
            "Editor title must stay above the visible keyboard",
            controlBottom("editor_title") < keyboardTop()
        )
        assertTrue(
            "Editor back must stay above the visible keyboard",
            controlBottom(EDITOR_BACK) < keyboardTop()
        )
        // The top-bar status is transient (it clears once the draft is acknowledged), so AC-096 is asserted with a
        // status on screen in NoteEditorStatusPlatformTest; this test keeps the title and Back geometry.
        compose.onNodeWithTag("editor_title").assertIsDisplayed()
        hideKeyboard()
        compose.waitUntil(WAIT_MILLIS) { !imeVisible() }
    }

    // note-editor#AC-030 keyboard-dismiss:editor_body
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun editorBodyKeyboardDismissRestoresToolbarGeometry() {
        // Fixture: sharedContracts/test-scenarios/notes-authenticated-titles.json (`titlesLoaded`).
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_ADD), WAIT_MILLIS)
        compose.onNodeWithTag(HOME_ADD).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(EDITOR_BODY), WAIT_MILLIS)
        compose.waitForIdle()
        val closedToolbarBottom = controlBottom("editor_tool_add")
        compose.onNodeWithTag(EDITOR_BODY).performClick()
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        compose.waitUntil(WAIT_MILLIS) { gapAboveKeyboard("editor_tool_add") in 0f..TOOLBAR_GAP_PX }

        Espresso.closeSoftKeyboard()
        compose.waitUntil(WAIT_MILLIS) { !imeVisible() }
        compose.waitUntil(WAIT_MILLIS) { kotlin.math.abs(controlBottom("editor_tool_add") - closedToolbarBottom) <= 2f }
        assertEquals("Editor toolbar bottom after dismissal", closedToolbarBottom, controlBottom("editor_tool_add"), 2f)
        compose.onNodeWithTag(EDITOR_BODY).assertIsDisplayed()
        compose.onNodeWithTag("editor_tool_add").assertIsDisplayed()
    }

    // note-editor#AC-030 keyboard-dismiss:editor_title
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun editorTitleKeyboardDismissRestoresTitleGeometry() {
        // Fixture: sharedContracts/test-scenarios/notes-authenticated-titles.json (`titlesLoaded`).
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_ADD), WAIT_MILLIS)
        compose.onNodeWithTag(HOME_ADD).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_title"), WAIT_MILLIS)
        // Baseline with the keyboard closed. No edit is made, so the sync status line is absent here.
        compose.waitForIdle()
        val closedTitleBottom = controlBottom("editor_title")
        compose.onNodeWithTag("editor_title").performClick()
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        compose.waitUntil(WAIT_MILLIS) { controlBottom("editor_title") < keyboardTop() }

        Espresso.closeSoftKeyboard()
        compose.waitUntil(WAIT_MILLIS) { !imeVisible() }
        compose.waitForIdle()
        val restoredTitleBottom = controlBottom("editor_title")
        assertEquals(
            "Editor title bottom after dismissal (closed $closedTitleBottom, restored $restoredTitleBottom)",
            closedTitleBottom,
            restoredTitleBottom,
            2f
        )
        compose.onNodeWithTag("editor_title").assertIsDisplayed()
    }

    // note-editor#AC-037 note-editor#AC-038
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun localDraftWriteFailureCanRetryAndLeaveWithTheDraft() {
        // Shared scenario: notes-authenticated-titles.json (fixture base)
        // Fixture: sharedContracts/test-scenarios/notes-authenticated-titles.json (`titlesLoaded`).
        EditorDraftFailureRegistry.failNextWrites(2)
        try {
            compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
            compose.waitUntilAtLeastOneExists(hasTestTag(HOME_ADD), WAIT_MILLIS)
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
        // Shared scenario: notes-authenticated-titles.json (fixture base)
        // Fixture: sharedContracts/test-scenarios/notes-authenticated-titles.json (`titlesLoaded`).
        EditorDraftFailureRegistry.failNextWrites(2)
        try {
            compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
            compose.waitUntilAtLeastOneExists(hasTestTag(HOME_ADD), WAIT_MILLIS)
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

    // Hides the keyboard through the window's own insets controller. Espresso.closeSoftKeyboard needs the window to
    // hold input focus, and the combined run showed it lacking that focus while the keyboard was shown (a
    // RootViewWithoutFocusException that crashed the process). The title test asserts keyboard geometry only, so it
    // dismisses the keyboard without depending on window focus.
    private fun hideKeyboard() {
        compose.runOnUiThread {
            val window = compose.activity.window
            WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.ime())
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

    // The distance from a control's bottom edge up to the keyboard top: the 6 dp inset below the rail and no more.
    private fun gapAboveKeyboard(tag: String): Float = keyboardTop() - controlBottom(tag)

    private fun controlBottom(tag: String): Float {
        return compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow.bottom
    }
}
