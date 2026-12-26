package com.example.notesapp

import android.content.ClipboardManager
import android.view.KeyEvent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.test.platform.app.InstrumentationRegistry
import com.example.notesapp.auth.Auth0Scenarios
import com.example.notesapp.auth.InitialAccount
import com.example.notesapp.auth.InitialAccountRule
import com.example.notesapp.auth.SessionStorage
import com.example.notesapp.auth.case
import com.example.notesapp.domain.notes.editor.DraftStore
import com.example.notesapp.domain.notes.editor.EditorDraft
import com.example.notesapp.domain.notes.editor.VerifiedDraftAccount
import com.example.notesapp.domain.notes.editor.richtext.FORMULA_PLACEHOLDER
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private const val WAIT_MILLIS = 10_000L
private const val HOME_ADD = "home_floating_add"
private const val HOME_NOTE = "notes_title_card"
private const val EDITOR_TITLE = "editor_title"
private const val EDITOR_BODY = "editor_body"
private const val EDITOR_BACK = "editor_back"
private const val SAVED_LOCAL = "Pending sync"
private const val GROCERIES = "Groceries"
private const val GROCERIES_BODY = "Milk, eggs, bread"
private const val GROCERIES_NOTE_ID = "note_001"
private const val HTTP_OK = 200
private val MORE_MUTATION_TAGS = listOf(
    "editor_more_favorite",
    "editor_more_move",
    "editor_more_rename",
    "editor_more_archive"
)

// Rows TC-US-2-01 to TC-US-2-11 (note-editor AC-017 to AC-021, AC-024 to AC-027, AC-040, AC-041). Each test runs on the
// loopback Notes fixture; drafts are cleared between tests by InitialAccountRule, so the tests run in any order.
@HiltAndroidTest
@OptIn(ExperimentalTestApi::class)
class NoteEditorSyncJourneyTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val initialAccount = InitialAccountRule(hiltRule)

    @get:Rule(order = 2)
    val notes = NotesFixtureRule()

    @get:Rule(order = 3)
    val compose = createAndroidComposeRule<MainActivity>()

    // Local draft inspection (the store is encrypted on disk, so the test reads it through the production port).
    @Inject
    lateinit var drafts: DraftStore

    @Inject
    lateinit var account: VerifiedDraftAccount

    // TC-US-2-01: note-editor#AC-017. Folders: a note created in a folder carries its parent, name and client id.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-create-folder", outcomes = ["created"])
    fun createdNoteInFolderSendsParentNameAndClientIdAndOpensEditor() {
        // Shared scenario: note-editor-create-replay.json (`created` outcome) answers the create.
        openFolders()
        compose.onNodeWithTag("folders_tree_add_work").performClick()
        compose.onNodeWithTag("folders_add_new_note").performClick()
        compose.onNodeWithTag("folders_add_name_field").performTextInput("Plan")
        compose.onNodeWithTag("folders_add_create").performClick()
        try {
            compose.waitUntil(WAIT_MILLIS) { notes.createBodies().isNotEmpty() }
        } catch (timeout: Exception) {
            throw AssertionError("No create reached the fixture; received ${notes.receivedRequests()}", timeout)
        }
        try {
            compose.waitUntil(
                WAIT_MILLIS
            ) { compose.onAllNodesWithTag(EDITOR_TITLE).fetchSemanticsNodes().isNotEmpty() }
        } catch (timeout: Exception) {
            throw AssertionError("The created note did not open; received ${notes.receivedRequests()}", timeout)
        }
        compose.onNodeWithTag(EDITOR_TITLE).assertTextContains("Plan", substring = true)
        val body = JSONObject(notes.createBodies().single())
        assertEquals("work", body.getString("parentId"))
        assertEquals("Plan", body.getString("name"))
        assertTrue("A client id must be sent with the create", body.getString("id").isNotBlank())
    }

    // TC-US-2-02: note-editor#AC-018, intent#SC-001. A saved edit sends the base version, title and body.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun savedEditSendsBaseVersionTitleAndBody() {
        // Shared scenario fixture: `note-editor-sync-save.json`
        openNote(GROCERIES)
        appendBody(" today")
        awaitSaved(1)
        compose.waitForIdle()

        val patch = notes.changes().last()
        assertTrue(patch.first, patch.first.startsWith("PATCH /v1/notes/note_001"))
        val json = JSONObject(patch.second)
        assertEquals(groceriesVersion(), json.getLong("expectedVersion"))
        assertTrue(patch.second, json.getString("content").contains("$GROCERIES_BODY today"))
        assertEquals(0, notes.createBodies().size)

        compose.onNodeWithTag(EDITOR_BACK).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        openNote(GROCERIES)
        compose.onNodeWithTag(EDITOR_BODY).assertTextContains("$GROCERIES_BODY today", substring = true)
    }

    // Production Journey TC-US-2-02: MainActivity Home tab. Edit title and body, wait for saved, Back to Home, reopen.
    // Post-return: Home shows the saved title; the reopened editor shows the saved body and no pending draft.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun productionJourneyEditedTitleAndBodyReturnToHomeAndReopenWithoutDraft() {
        // Shared scenario fixture: `note-editor-sync-save.json`
        openNote(GROCERIES)
        compose.onNodeWithTag(EDITOR_TITLE).performTextReplacement("Groceries list")
        appendBody(" today")
        // The title edit autosaves 800 ms after it, so a slow body edit can be sent as a second save: wait for the
        // save that carries both edits instead of assuming the first save does.
        compose.waitUntil(WAIT_MILLIS) {
            val last = notes.changes().lastOrNull()?.second
            last != null && JSONObject(last).getString("content").contains("$GROCERIES_BODY today")
        }
        compose.waitForIdle()

        val patch = JSONObject(notes.changes().last().second)
        assertEquals("Groceries list", patch.getString("name"))

        compose.onNodeWithTag(EDITOR_BACK).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.onNodeWithText("Groceries list").assertIsDisplayed()

        openNote("Groceries list")
        compose.onNodeWithTag(EDITOR_BODY).assertTextContains("$GROCERIES_BODY today", substring = true)
        compose.onAllNodesWithTag("editor_view_draft").assertCountEquals(0)
        compose.onAllNodesWithText(SAVED_LOCAL).assertCountEquals(0)
    }

    // TC-US-2-02 sub-check, decided by the user 2026-12-16: a blank-title draft stays local and pending, nothing is sent.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun blankTitleDraftStaysLocalAndSendsNothing() {
        // Shared scenario fixture: `note-editor-sync-save.json`
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.onNodeWithTag(HOME_ADD).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(EDITOR_BODY), WAIT_MILLIS)
        appendBody("Local only")
        compose.waitUntilAtLeastOneExists(hasText(SAVED_LOCAL), WAIT_MILLIS)
        compose.waitForIdle()
        assertEquals(emptyList<String>(), notes.createBodies())
        assertTrue(notes.changes().isEmpty())
    }

    // TC-US-2-03: note-editor#AC-019. An older save answer does not replace a newer edit.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"], holdFirstChange = true)
    fun olderSaveAnswerDoesNotReplaceNewerEdit() {
        // Shared scenario fixture: `note-editor-sync-save.json`
        openNote(GROCERIES)
        appendBody(" first")
        compose.waitUntil(WAIT_MILLIS) { notes.receivedRequests().any { it.method == "PATCH" } }
        appendBody(" second")
        compose.onNodeWithTag(EDITOR_BODY).assertTextContains("second", substring = true)

        notes.releaseChange()
        awaitSaved(2)
        compose.waitForIdle()
        compose.onNodeWithTag(EDITOR_BODY).assertTextContains("second", substring = true)

        val changes = notes.changes()
        assertTrue("The first save carries the first edit only", changes.first().second.contains("first"))
        assertFalse(changes.first().second.contains("second"))
        val last = JSONObject(changes.last().second)
        assertTrue("The final save carries the latest text", last.getString("content").contains("second"))
        assertEquals(
            "The final save uses the version the older answer returned",
            groceriesVersion() + 1,
            last.getLong("expectedVersion")
        )
    }

    // TC-US-2-04: note-editor#AC-020. A rejected save shows the error with the text kept; Retry sends one new save.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["read-only", "saved"])
    fun rejectedSaveKeepsTextAndRetrySendsOneSave() {
        // Shared scenario fixture: `note-editor-sync-save.json`
        openNote(GROCERIES)
        appendBody(" retry")
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_save_error_dialog"), WAIT_MILLIS)
        compose.onNodeWithTag("editor_save_error_dialog").assertIsDisplayed()
        compose.onNodeWithTag(EDITOR_BODY).assertTextContains("retry", substring = true)
        assertEquals(1, notes.changes().size)
        // The unsaved text is persisted as a local draft while the save error shows.
        val persisted = localDraft(GROCERIES_NOTE_ID)
        assertNotNull("The rejected edit is persisted as a local draft", persisted)
        assertTrue(persisted?.body?.contains("retry") == true)

        compose.onNodeWithTag("editor_retry").performClick()
        awaitSaved(1)
        compose.waitUntil(WAIT_MILLIS) {
            compose.onAllNodesWithTag("editor_save_error_dialog").fetchSemanticsNodes().isEmpty()
        }
        assertEquals("Retry sends exactly one more save", 2, notes.changes().size)
        assertEquals(0, notes.createBodies().size)
        assertEquals(groceriesVersion(), JSONObject(notes.changes().last().second).getLong("expectedVersion"))
        assertTrue(JSONObject(notes.changes().last().second).getString("content").contains("retry"))
    }

    // TC-US-2-05 (account isolation) is in ColdRestartDraftJourneyTest-style runs; see the summary rows.

    // TC-US-2-06: note-editor#AC-024. After a save completes, a newer edit is sent on its own and not merged into it.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved", "saved"])
    fun newerEditAfterSaveIsSentSeparatelyAndStaysVisible() {
        // Shared scenario fixture: `note-editor-sync-save.json`
        openNote(GROCERIES)
        appendBody(" saved-part")
        awaitSaved(1)
        compose.waitForIdle()
        appendBody(" newer")
        awaitSaved(2)
        compose.waitForIdle()
        compose.onNodeWithTag(EDITOR_BODY).assertTextContains("newer", substring = true)

        val first = JSONObject(notes.changes().first().second)
        assertTrue(first.getString("content").contains("saved-part"))
        assertFalse("The saved part is sent before the newer edit", first.getString("content").contains("newer"))
        val second = JSONObject(notes.changes().last().second)
        assertTrue(second.getString("content").contains("newer"))
        assertEquals(
            "The saved part was acknowledged at the next version",
            groceriesVersion() + 1,
            second.getLong("expectedVersion")
        )
    }

    // TC-US-2-06 (draft removal and recovery): note-editor#AC-024. A saved generation's draft is removed once it is
    // acknowledged; a newer edit whose save fails stays as the local draft and on screen.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved", "read-only"])
    fun savedGenerationDraftEndsAndNewerUnsavedEditStaysRecoverable() {
        // Shared scenario fixture: `note-editor-sync-save.json` (`saved`, then `read-only`)
        openNote(GROCERIES)
        appendBody(" saved-part")
        awaitSaved(1)
        compose.waitUntil(WAIT_MILLIS) { localDraft(GROCERIES_NOTE_ID) == null }
        appendBody(" newer")
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_save_error_dialog"), WAIT_MILLIS)
        compose.waitUntil(WAIT_MILLIS) { localDraft(GROCERIES_NOTE_ID)?.body?.contains("newer") == true }
        compose.onNodeWithTag(EDITOR_BODY).assertTextContains("newer", substring = true)
        assertEquals(0, notes.createBodies().size)
    }

    // TC-US-2-08 (Copy): note-editor#AC-026. Copy puts the draft text on the clipboard; pasting it into the latest version
    // and saving uses the latest base version. Nothing is merged automatically.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-conflict-latest", outcomes = ["conflict", "saved"])
    fun copyDraftThenPasteIntoLatestAndSaveUsesLatestBaseVersion() {
        // Shared scenario fixture: `note-editor-sync-save.json`
        openNote(GROCERIES)
        appendBody(" mine")
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_conflict_dialog"), WAIT_MILLIS)
        // Copy is one of the draft actions, shown after View draft.
        compose.onNodeWithTag("editor_view_draft").performClick()
        compose.waitUntil(WAIT_MILLIS) {
            runCatching { compose.onNodeWithTag("editor_copy_draft").assertIsDisplayed() }.isSuccess
        }
        compose.onNodeWithTag("editor_copy_draft").performClick()
        compose.waitForIdle()
        val copied = clipboardText()
        assertTrue("Copy puts the draft text on the clipboard", copied.contains("mine"))

        compose.onNodeWithTag("editor_view_latest").performClick()
        compose.waitUntil(WAIT_MILLIS) {
            compose.onAllNodesWithTag(EDITOR_BODY).fetchSemanticsNodes().any { node ->
                node.config[SemanticsProperties.EditableText].text.contains("Server text")
            }
        }
        appendBody(" " + copied.substringAfter('\n'))
        awaitSaved(1)
        compose.waitForIdle()
        val last = JSONObject(notes.changes().last().second)
        assertEquals("The save uses the latest version as its base", 3L, last.getLong("expectedVersion"))
        val content = last.getString("content")
        assertTrue(content.contains("Server text"))
        assertTrue("The pasted draft text is saved", content.contains("mine"))
    }

    // TC-US-2-07: note-editor#AC-025. A conflict answer stops the save, offers both versions and sends no overwrite.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["conflict"])
    fun conflictStopsSaveAndOffersDraftAndLatest() {
        // Shared scenario fixture: `note-editor-sync-save.json`
        openNote(GROCERIES)
        appendBody(" conflicting")
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_conflict_dialog"), WAIT_MILLIS)
        compose.onNodeWithTag("editor_conflict_dialog").assertIsDisplayed()
        compose.onNodeWithTag("editor_view_latest").assertIsDisplayed()
        compose.onNodeWithTag("editor_view_draft").assertIsDisplayed()
        // The sync loop ends with the 409 and a new request needs a new trigger, so an overwrite would already be
        // recorded once the dialog shows.
        compose.waitForIdle()
        assertEquals("No overwrite request after the 409", 1, notes.changes().size)
        assertEquals(0, notes.createBodies().size)
    }

    // TC-US-2-08: note-editor#AC-026. Both versions stay until the user acts; the next save uses the latest base version.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-conflict-latest", outcomes = ["conflict", "saved"])
    fun viewLatestThenSaveUsesLatestBaseVersionWithoutMerge() {
        // Shared scenario fixture: `note-editor-sync-save.json`
        openNote(GROCERIES)
        appendBody(" mine")
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_conflict_dialog"), WAIT_MILLIS)
        compose.onNodeWithTag("editor_view_latest").performClick()
        compose.waitUntil(WAIT_MILLIS) {
            compose.onAllNodesWithTag(EDITOR_BODY).fetchSemanticsNodes().any { node ->
                node.config[SemanticsProperties.EditableText].text.contains("Server text")
            }
        }
        compose.onAllNodesWithTag("editor_conflict_dialog").assertCountEquals(0)

        appendBody(" copied")
        awaitSaved(1)
        compose.waitForIdle()
        val last = JSONObject(notes.changes().last().second)
        assertEquals("The save uses the latest version as its base", 3L, last.getLong("expectedVersion"))
        val content = last.getString("content")
        assertTrue(content.contains("Server text"))
        assertTrue(content.contains("copied"))
        assertFalse("The conflicting draft text is not merged automatically", content.contains(" mine"))
    }

    // TC-US-2-09: note-editor#AC-027. A failed latest load keeps the draft available; Retry loads the latest version.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-conflict-latest-fails", outcomes = ["conflict"])
    fun failedLatestLoadKeepsDraftAndRetryLoadsLatest() {
        // Shared scenario fixture: `note-editor-sync-save.json`
        openNote(GROCERIES)
        appendBody(" mine")
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_conflict_dialog"), WAIT_MILLIS)
        compose.onNodeWithTag("editor_view_latest").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_conflict_error_dialog"), WAIT_MILLIS)
        compose.onNodeWithTag("editor_retry_latest").assertIsDisplayed()
        compose.onNodeWithTag("editor_view_draft").assertIsDisplayed()

        compose.onNodeWithTag("editor_retry_latest").performClick()
        compose.waitUntil(WAIT_MILLIS) {
            compose.onAllNodesWithTag(EDITOR_BODY).fetchSemanticsNodes().any { node ->
                node.config[SemanticsProperties.EditableText].text.contains("Server text")
            }
        }
        assertEquals("A failed latest load sends no save", 1, notes.changes().size)
    }

    // TC-US-2-22: note-editor#AC-042. After the latest version is saved, the kept draft ends and More actions enable.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-conflict-latest", outcomes = ["conflict", "saved"])
    fun savedLatestVersionEndsConflictDraftAndEnablesMoreActions() {
        // Shared scenario fixture: `note-editor-sync-save.json`
        openNote(GROCERIES)
        appendBody(" mine")
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_conflict_dialog"), WAIT_MILLIS)
        compose.onNodeWithTag("editor_view_latest").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_view_draft"), WAIT_MILLIS)

        appendBody(" copied")
        awaitSaved(1)
        compose.waitUntil(WAIT_MILLIS) {
            compose.onAllNodesWithTag("editor_view_draft").fetchSemanticsNodes().isEmpty()
        }
        openMore()
        MORE_MUTATION_TAGS.forEach { compose.onNodeWithTag(it).assertIsEnabled() }
    }

    // TC-US-2-22: note-editor#AC-042. A failed save after a conflict keeps the draft; More actions stay blocked.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-conflict-latest", outcomes = ["conflict", "read-only"])
    fun failedSaveAfterConflictKeepsDraftAndMoreStaysBlocked() {
        // Shared scenario fixture: `note-editor-sync-save.json`
        openNote(GROCERIES)
        appendBody(" mine")
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_conflict_dialog"), WAIT_MILLIS)
        compose.onNodeWithTag("editor_view_latest").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_view_draft"), WAIT_MILLIS)

        appendBody(" copied")
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_save_error_dialog"), WAIT_MILLIS)
        compose.onNodeWithTag("editor_save_error_dialog").assertIsDisplayed()

        // The save-error dialog covers the More button and Back maps to Leave, which keeps the pending draft. A raw key
        // event, not Espresso.pressBack: Espresso waits for a root with window focus, and right after the save-error
        // dialog appears that wait timed out (RootViewWithoutFocusException), which left UiAutomation connected and
        // crashed the next test's instrumentation finish.
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        openNote(GROCERIES)
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_view_draft"), WAIT_MILLIS)
        openMore()
        MORE_MUTATION_TAGS.forEach { compose.onNodeWithTag(it).assertIsNotEnabled() }
    }

    // TC-US-2-12: note-editor#AC-032. An eligible saved note offers Favorite, Move to, Rename and Archive; Favorite runs
    // the Home note action and sends its request.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home")
    fun eligibleNoteMoreEnablesActionsAndFavoriteSendsRequest() {
        // Shared scenario fixture: `notes-authenticated-titles.json`
        openNote(GROCERIES)
        openMore()
        MORE_MUTATION_TAGS.forEach { compose.onNodeWithTag(it).assertIsEnabled() }
        compose.onNodeWithTag("editor_more_favorite").performClick()
        compose.waitUntil(WAIT_MILLIS) { notes.changes().isNotEmpty() }
        val (request, body) = notes.changes().single()
        assertEquals("PATCH /v1/items/note_001/favorite", request)
        assertEquals(true, JSONObject(body).getBoolean("isFavorite"))
    }

    // state:editor-rename. The More Rename sheet is headed "Rename" and its field holds the note name (UI_contract UI-19).
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home")
    fun editorRenameSheetHeadsWithRenameAndNamesTheNote() {
        openNote(GROCERIES)
        openMore()
        compose.onNodeWithTag("editor_more_rename").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("sheet_rename_field"), WAIT_MILLIS)
        compose.onNodeWithText("Rename").assertIsDisplayed()
        compose.onNodeWithTag("sheet_rename_field").assertTextContains(GROCERIES)
    }

    // TC-US-2-13: note-editor#AC-034. While a More action is in flight the other mutation actions and edits are blocked;
    // once it completes, the editor is enabled again and no save was sent for the blocked edit.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", holdFirstChange = true)
    fun heldMoreActionBlocksOtherActionsAndEditsUntilItCompletes() {
        // Shared scenario fixture: `notes-authenticated-titles.json`
        openNote(GROCERIES)
        openMore()
        compose.onNodeWithTag("editor_more_favorite").performClick()
        compose.waitUntil(WAIT_MILLIS) { notes.changes().isNotEmpty() }
        MORE_MUTATION_TAGS.drop(1).forEach { compose.onNodeWithTag(it).assertIsNotEnabled() }

        val bodyBefore = bodyText()
        appendBody(" typed during action")
        compose.waitForIdle()
        assertEquals("Only the held action is sent while it runs", 1, notes.changes().size)
        assertEquals("An edit made while the action runs changed the text", bodyBefore, bodyText())

        notes.releaseChange()
        // A merged action closes the More sheet and reloads the note; the sheet reopens with its actions enabled again.
        compose.waitUntil(WAIT_MILLIS) {
            compose.onAllNodesWithTag("editor_more_sheet").fetchSemanticsNodes().isEmpty()
        }
        compose.waitUntil(WAIT_MILLIS) {
            runCatching { compose.onNodeWithTag("editor_more").assertIsDisplayed() }.isSuccess
        }
        compose.waitForIdle()
        openMore()
        compose.waitUntil(WAIT_MILLIS) {
            runCatching { MORE_MUTATION_TAGS.forEach { compose.onNodeWithTag(it).assertIsEnabled() } }.isSuccess
        }
        assertEquals("The blocked edit never reaches a save", 1, notes.changes().size)
        assertEquals("The editor text changed across the action", bodyBefore, bodyText())
        assertEquals(0, notes.createBodies().size)
    }

    // TC-US-2-14: note-editor#AC-035. A failed More action shows the existing failure, keeps the saved note and does
    // not report success.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-action-failing")
    fun failedMoreActionShowsFailureAndKeepsSavedNote() {
        // Shared scenario fixture: `notes-authenticated-titles.json`
        openNote(GROCERIES)
        openMore()
        compose.onNodeWithTag("editor_more_favorite").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_action_failed_dialog"), WAIT_MILLIS)
        compose.onNodeWithTag("editor_action_failed_dialog").assertIsDisplayed()
        compose.waitUntil(WAIT_MILLIS) {
            compose.onAllNodesWithTag("editor_more_sheet").fetchSemanticsNodes().isEmpty()
        }
        assertEquals(1, notes.changes().size)
        assertEquals(0, notes.createBodies().size)

        compose.onNodeWithTag("editor_action_failed_ok").performClick()
        compose.waitUntil(WAIT_MILLIS) {
            compose.onAllNodesWithTag("editor_action_failed_dialog").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithTag(EDITOR_BODY).assertTextContains(GROCERIES_BODY, substring = true)
        assertEquals("A failed action sends no second request", 1, notes.changes().size)
    }

    // A closed toggle hides the body lines after it, up to the next typed line.
    private fun hiddenByToggle(case: JSONObject, line: Int): Boolean {
        val types = case.optJSONArray("types") ?: return false
        val closed = case.optJSONArray("closed") ?: return false
        if (!types.isNull(line)) return false
        val toggle = (line - 1 downTo 0).firstOrNull { !types.isNull(it) } ?: return false
        return (0 until closed.length()).any { closed.getInt(it) == toggle }
    }

    // TC-US-2-10: note-editor#AC-040 note-editor#AC-110. Stored formula content reopens and renders its source.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-classification")
    fun storedContentOpensEditableOrReadOnlyByClass() {
        val cases = Auth0Scenarios.load("note-editor-content-classification.json").getJSONArray("cases")
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        for (index in 0 until cases.length()) {
            val case = cases.getJSONObject(index)
            val name = case.getString("name")
            compose.onNodeWithText(name).performScrollTo().performClick()
            // A note that starts with a code block has no body field above it.
            val field = hasTestTag(EDITOR_BODY) or hasTestTag("code_block_input")
            compose.waitUntilAtLeastOneExists(field, WAIT_MILLIS)
            val code = case.getString("content").contains(""""type":"code"""")
            if (case.getBoolean("editable")) {
                compose.onAllNodesWithText("Editing unavailable").assertCountEquals(0)
                val lines = JSONArray(case.getJSONArray("lines").toString())
                for (line in 0 until lines.length()) {
                    val text = lines.getString(line)
                    if (code) {
                        // Each block and each run of text lines is its own field.
                        val shown = compose.onAllNodes(field).fetchSemanticsNodes()
                            .joinToString("\n") { it.config[SemanticsProperties.EditableText].text }
                        assertTrue("$name does not show $text in $shown", text in shown)
                    } else if (hiddenByToggle(case, line)) {
                        compose.onNodeWithTag(EDITOR_BODY).assert(!hasText(text, substring = true))
                    } else if (text.isNotEmpty() && !text.contains(FORMULA_PLACEHOLDER)) {
                        compose.onNodeWithTag(EDITOR_BODY).assertTextContains(text, substring = true)
                    }
                }
                val formulaSources = case.optJSONArray("formulaSources")
                if (formulaSources != null) {
                    compose.waitUntilAtLeastOneExists(hasTestTag("editor_formula_rendered"), WAIT_MILLIS)
                    val formulaDescription = compose.onNodeWithTag("editor_formula_rendered")
                        .fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString(" ")
                    for (formulaIndex in 0 until formulaSources.length()) {
                        val source = formulaSources.getString(formulaIndex)
                        assertTrue("Accessible formula source is missing: $source", formulaDescription.contains(source))
                    }
                }
            } else {
                compose.onNodeWithTag("editor_sync_status").assertIsDisplayed()
                compose.onNodeWithText("Editing unavailable").assertIsDisplayed()
                compose.onNodeWithTag(EDITOR_BODY).assertTextContains(case.getString("content"))
            }
            compose.onNodeWithTag(EDITOR_BACK).performClick()
            compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        }
        assertTrue("Opening notes without edits sends nothing", notes.changes().isEmpty())
        assertEquals(0, notes.createBodies().size)
    }

    // TC-US-2-11: note-editor#AC-041. A version-1 note saves as unformatted paragraphs with IDs kept; reopening without an edit saves nothing.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-document", outcomes = ["saved"])
    fun versionOneSaveKeepsParagraphIdsAndOpenWithoutEditSendsNothing() {
        // Shared scenario fixture: `note-editor-sync-save.json`
        openNote(GROCERIES)
        compose.onNodeWithTag(EDITOR_BODY).assertTextContains("First", substring = true)
        appendBody(" edited")
        awaitSaved(1)
        compose.waitForIdle()

        val doc = JSONObject(JSONObject(notes.changes().last().second).getString("content"))
        assertEquals(1, doc.getInt("version"))
        val blocks = doc.getJSONArray("blocks")
        assertEquals(2, blocks.length())
        assertEquals("block-1", blocks.getJSONObject(0).getString("id"))
        assertEquals("block-2", blocks.getJSONObject(1).getString("id"))
        assertTrue(
            blocks.getJSONObject(1).getJSONArray("children").getJSONObject(0).getString("text").contains("edited")
        )

        val before = notes.changes().size
        compose.onNodeWithTag(EDITOR_BACK).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        openNote(GROCERIES)
        compose.waitForIdle()
        assertEquals("Opening a note without an edit sends no save", before, notes.changes().size)
    }

    // Appends to the editor body at its end: reads the current text and replaces it, so the cursor position does not matter.
    private fun bodyText(): String =
        compose.onNodeWithTag(EDITOR_BODY).fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    private fun appendBody(suffix: String) {
        compose.onNodeWithTag(EDITOR_BODY).performTextReplacement(bodyText() + suffix)
    }

    private fun openFolders() {
        compose.waitUntilAtLeastOneExists(hasTestTag("sample_tab_folders"), WAIT_MILLIS)
        compose.onNodeWithTag("sample_tab_folders").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("folders_tree_row_work"), WAIT_MILLIS)
    }

    private fun openNote(name: String) {
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.onNodeWithText(name).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(EDITOR_BODY), WAIT_MILLIS)
    }

    private fun openMore() {
        compose.onNodeWithTag("editor_more").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_more_sheet"), WAIT_MILLIS)
    }

    // Waits until `count` save answers with HTTP 200 have arrived at the fixture.
    private fun awaitSaved(count: Int) {
        try {
            compose.waitUntil(WAIT_MILLIS) {
                notes.receivedRequests().count { it.method == "PATCH" && it.status == HTTP_OK } >= count
            }
        } catch (timeout: Exception) {
            throw AssertionError(
                "Fewer than $count saved answers; fixture received ${notes.receivedRequests()}",
                timeout
            )
        }
    }

    // The local draft for a note in the signed-in account, or null when none is stored.
    private fun localDraft(recordId: String): EditorDraft? {
        val identity = checkNotNull(account.currentIdentity()) { "No verified session" }
        return runBlocking { drafts.load(identity, recordId) }
    }

    private fun clipboardText(): String {
        val clipboard = InstrumentationRegistry.getInstrumentation().targetContext
            .getSystemService(ClipboardManager::class.java)
        return clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
    }

    private fun groceriesVersion(): Long {
        val items = Auth0Scenarios.load("notes-authenticated-titles.json").case("titlesLoaded")
            .getJSONArray("notes").getJSONObject(0).getJSONArray("body")
        return (0 until items.length()).map { items.getJSONObject(it) }.first { it.getString("id") == "note_001" }
            .getLong("version")
    }
}
