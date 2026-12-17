package com.example.notesapp

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.waitUntilDoesNotExist
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.espresso.Espresso
import com.example.notesapp.auth.InitialAccount
import com.example.notesapp.auth.InitialAccountRule
import com.example.notesapp.auth.SessionStorage
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private const val WAIT_MILLIS = 10_000L

// folders-tree-sheets (folders-tab FR-008 to FR-012): the shipping activity, repository and view model against the
// folders-tree loopback fixture, including the real input method for the name field.
@HiltAndroidTest
@OptIn(ExperimentalTestApi::class)
class FoldersTreeJourneyTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val initialAccount = InitialAccountRule(hiltRule)

    @get:Rule(order = 2)
    val notes = NotesFixtureRule()

    @get:Rule(order = 3)
    val compose = createAndroidComposeRule<MainActivity>()

    private fun openFolders() {
        compose.waitUntilAtLeastOneExists(hasTestTag("sample_tab_folders"), WAIT_MILLIS)
        compose.onNodeWithTag("sample_tab_folders").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("folders_tree_row_work"), WAIT_MILLIS)
    }

    // Test tags of every folders tree row currently in the semantics tree, in order.
    private fun treeRowTags(): List<String> = compose.onAllNodes(
        SemanticsMatcher("folders tree row") { node ->
            node.config.contains(SemanticsProperties.TestTag) &&
                node.config[SemanticsProperties.TestTag].startsWith("folders_tree_row_")
        }
    ).fetchSemanticsNodes().map { it.config[SemanticsProperties.TestTag] }

    private fun imeVisible(): Boolean {
        var visible = false
        compose.runOnUiThread {
            val root = compose.activity.window.decorView
            visible = ViewCompat.getRootWindowInsets(root)?.isVisible(WindowInsetsCompat.Type.ime()) == true
        }
        return visible
    }

    private fun keyboardTop(): Int {
        var top = Int.MAX_VALUE
        compose.runOnUiThread {
            val root = compose.activity.window.decorView
            val insets = ViewCompat.getRootWindowInsets(root)
            if (insets?.isVisible(WindowInsetsCompat.Type.ime()) == true) {
                top = root.height - insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            }
        }
        return top
    }

    private fun controlBottom(tag: String): Float {
        return compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow.bottom
    }

    private fun openNameSheet() {
        openFolders()
        compose.onNodeWithTag("folders_tree_add_work").performClick()
        compose.onNodeWithTag("folders_add_new_folder").performClick()
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
    }

    // keyboard-open:folders_add_name_field
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("folders-tree")
    fun imeOpenKeepsSheetButtonsAboveKeyboard() {
        openNameSheet()
        compose.waitUntil(WAIT_MILLIS) { keyboardTop() != Int.MAX_VALUE }
        // The sheet follows the keyboard's animation, so wait for it to settle above the edge.
        compose.waitUntil(WAIT_MILLIS) { controlBottom("folders_add_create") <= keyboardTop() }
        val edge = keyboardTop()
        assertTrue(controlBottom("folders_add_create") <= edge)
        assertTrue(controlBottom("folders_add_cancel") <= edge)
        assertTrue(controlBottom("folders_add_name_field") <= edge)
    }

    // keyboard-dismiss:folders_add_name_field
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("folders-tree")
    fun imeDismissKeepsSheetOpenAndRestoresGeometry() {
        openNameSheet()
        Espresso.closeSoftKeyboard()
        compose.waitUntil(WAIT_MILLIS) { !imeVisible() }
        compose.waitForIdle()
        assertEquals(Int.MAX_VALUE, keyboardTop())
        compose.onNodeWithTag("folders_add_name_sheet").assertIsDisplayed()

        // FoldersSheets places the action row above a 12 dp gap and the larger of the
        // navigation inset or 34 dp indicator band. This anchor does not depend on a prior dismissal.
        var expectedBottom = 0f
        compose.runOnUiThread {
            val root = compose.activity.window.decorView
            val density = root.resources.displayMetrics.density
            val navigationBottom = ViewCompat.getRootWindowInsets(root)
                ?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
            expectedBottom = root.height - 12f * density - maxOf(navigationBottom.toFloat(), 34f * density)
        }
        compose.waitUntil(WAIT_MILLIS) { kotlin.math.abs(controlBottom("folders_add_create") - expectedBottom) <= 2f }
        assertEquals("Create bottom", expectedBottom, controlBottom("folders_add_create"), 2f)
        assertEquals("Cancel bottom", expectedBottom, controlBottom("folders_add_cancel"), 2f)
    }

    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("editor-folder-tree-note")
    fun expandCollapseAndNoteOpensInEditor() {
        openFolders()
        compose.onAllNodesWithTag("folders_tree_row_plan").assertCountEquals(0)
        compose.onNodeWithTag("folders_tree_row_work").performClick()
        compose.onNodeWithTag("folders_tree_row_plan").assertIsDisplayed()
        compose.onNodeWithTag("folders_tree_row_plan").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_title"), WAIT_MILLIS)
        compose.onNodeWithTag("editor_title").assertTextContains("Roadmap")
        compose.onNodeWithTag("editor_back").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("folders_tree_row_work"), WAIT_MILLIS)
        compose.onNodeWithTag("folders_tree_row_work").assertIsDisplayed()
    }

    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("folders-tree")
    fun addSheetOpensAndDismisses() {
        openFolders()
        compose.onNodeWithTag("folders_tree_add_root").performClick()
        compose.onNodeWithTag("folders_add_sheet").assertIsDisplayed()
        compose.onNodeWithTag("folders_add_new_folder").assertIsEnabled()
        compose.onNodeWithTag("folders_add_new_note").assertIsEnabled()
        Espresso.pressBack()
        compose.waitUntilDoesNotExist(hasTestTag("folders_add_sheet"), WAIT_MILLIS)

        compose.onNodeWithTag("folders_tree_add_work").performClick()
        compose.onNodeWithTag("folders_add_new_note").performClick()
        compose.onNodeWithTag("folders_add_cancel").performClick()
        compose.waitUntilDoesNotExist(hasTestTag("folders_add_name_sheet"), WAIT_MILLIS)
        assertEquals(0, notes.createBodies().size)
    }

    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("folders-tree")
    fun actionsSheetsOfferEveryActionAndDismiss() {
        openFolders()
        compose.onNodeWithTag("folders_tree_more_work").performClick()
        compose.onNodeWithTag("item_actions_sheet").assertIsDisplayed()
        listOf("favorite", "move", "description", "rename", "archive").forEach {
            compose.onNodeWithTag("item_action_$it").assertIsEnabled()
        }
        Espresso.pressBack()
        compose.waitUntilDoesNotExist(hasTestTag("item_actions_sheet"), WAIT_MILLIS)

        compose.onNodeWithTag("folders_tree_row_work").performClick()
        compose.onNodeWithTag("folders_tree_more_plan").performClick()
        compose.onNodeWithTag("item_actions_sheet").assertIsDisplayed()
        compose.onAllNodesWithTag("item_action_description").assertCountEquals(0)
        compose.onNodeWithTag("item_action_rename").assertIsEnabled()
    }

    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("folders-tree")
    fun createFolderAppearsExpandedUnderItsParent() {
        openFolders()
        compose.onNodeWithTag("folders_tree_add_work").performClick()
        compose.onNodeWithTag("folders_add_sheet").assertIsDisplayed()
        compose.onNodeWithTag("folders_add_new_folder").performClick()
        compose.onNodeWithTag("folders_add_create").assertIsNotEnabled()
        // The real input method: the field takes focus, the keyboard shows, and the sheet stays open above it.
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        compose.onNodeWithTag("folders_add_name_field").performTextInput("Projects")
        compose.onNodeWithTag("folders_add_create").assertIsDisplayed()
        compose.onNodeWithTag("folders_add_create").assertIsEnabled()
        compose.onNodeWithTag("folders_add_cancel").assertIsDisplayed()
        compose.onNodeWithTag("folders_add_create").performClick()

        compose.waitUntilAtLeastOneExists(hasTestTag("folders_tree_row_new"), WAIT_MILLIS)
        compose.onNodeWithTag("folders_tree_row_plan").assertIsDisplayed()
        compose.onAllNodesWithTag("folders_add_name_sheet").assertCountEquals(0)
        val body = JSONObject(notes.createBodies().single())
        assertEquals("work", body.getString("parentId"))
        assertEquals("Projects", body.getString("name"))
        assertEquals("a00", body.getString("sortKey"))
        assertEquals(false, body.has("content"))
    }

    // folders-tab#AC-027 (top level), folders-tab#AC-028: a root note create sends empty content and opens in the editor.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-create-folder", outcomes = ["created"])
    fun createNoteAtTopLevelSendsEmptyContent() {
        // Shared scenario fixture: `folders-tree-items.json` (tree base of note-editor-create-folder), `note-editor-create-replay.json`
        openFolders()
        compose.onNodeWithTag("folders_tree_add_root").performClick()
        compose.onNodeWithTag("folders_add_new_note").performClick()
        compose.onNodeWithTag("folders_add_name_field").performTextInput("Plan")
        compose.onNodeWithTag("folders_add_create").performClick()
        compose.waitUntil(WAIT_MILLIS) { notes.createBodies().isNotEmpty() }
        // The created note opens in the editor (AC-017, AC-028); the tree is not the destination after a note create.
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_title"), WAIT_MILLIS)
        compose.onNodeWithTag("editor_title").assertTextContains("Plan", substring = true)
        val body = JSONObject(notes.createBodies().single())
        assertEquals(true, body.isNull("parentId"))
        assertEquals("", body.getString("content"))
        assertEquals("a10", body.getString("sortKey"))
    }

    // folders-tab#AC-026: the Add sheet names its target folder or My Notes, and dismissing it changes nothing.
    // The Add step has no Cancel button; Back is its dismissal (the Cancel tag belongs to the name step, AC-027).
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("folders-tree")
    fun addSheetNamesItsTargetAndDismissesWithoutChange() {
        // Shared scenario fixture: `folders-tree-items.json`
        openFolders()
        compose.onNodeWithTag("folders_tree_add_work").performClick()
        compose.onNodeWithTag("folders_add_sheet").assertIsDisplayed()
        compose.onNode(hasText("Work") and hasAnyAncestor(hasTestTag("folders_add_sheet"))).assertIsDisplayed()
        Espresso.pressBack()
        compose.waitUntilDoesNotExist(hasTestTag("folders_add_sheet"), WAIT_MILLIS)

        compose.onNodeWithTag("folders_tree_add_root").performClick()
        compose.onNodeWithTag("folders_add_sheet").assertIsDisplayed()
        compose.onNode(hasText("My Notes") and hasAnyAncestor(hasTestTag("folders_add_sheet"))).assertIsDisplayed()
        Espresso.pressBack()
        compose.waitUntilDoesNotExist(hasTestTag("folders_add_sheet"), WAIT_MILLIS)

        compose.onNodeWithTag("folders_tree_row_work").assertIsDisplayed()
        assertEquals(0, notes.createBodies().size)
        assertEquals(0, notes.changes().size)
    }

    // folders-tab#AC-027: Create is disabled while the name is blank and enabled once it is nonblank; Cancel sends nothing.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("folders-tree")
    fun nameStepEnablesCreateOnlyForNonblankNameAndCancelSendsNothing() {
        // Shared scenario fixture: `folders-tree-items.json`
        openFolders()
        compose.onNodeWithTag("folders_tree_add_work").performClick()
        compose.onNodeWithTag("folders_add_new_note").performClick()
        compose.onNodeWithTag("folders_add_create").assertIsNotEnabled()
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        compose.onNodeWithTag("folders_add_name_field").performTextInput("Draft")
        compose.onNodeWithTag("folders_add_create").assertIsEnabled()
        compose.onNodeWithTag("folders_add_cancel").performClick()
        compose.waitUntilDoesNotExist(hasTestTag("folders_add_name_sheet"), WAIT_MILLIS)
        assertEquals(0, notes.createBodies().size)
        compose.onNodeWithTag("folders_tree_row_work").assertIsDisplayed()
    }

    // folders-tab#AC-028: a note created from a folder row opens in the editor, and the tree shows it under its folder
    // once the editor returns, with the folder expanded.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-create-folder", outcomes = ["created"])
    fun createdNoteOpensEditorAndAppearsUnderItsFolderOnReturn() {
        // Shared scenario fixture: `note-editor-create-replay.json`
        openFolders()
        compose.onNodeWithTag("folders_tree_add_work").performClick()
        compose.onNodeWithTag("folders_add_new_note").performClick()
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        compose.onNodeWithTag("folders_add_name_field").performTextInput("Plan")
        compose.onNodeWithTag("folders_add_create").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_title"), WAIT_MILLIS)
        compose.onNodeWithTag("editor_title").assertTextContains("Plan", substring = true)
        compose.onNodeWithTag("editor_back").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("folders_tree_row_work"), WAIT_MILLIS)
        compose.waitUntil(WAIT_MILLIS) {
            compose.onAllNodesWithText("Plan", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Plan", substring = true).assertIsDisplayed()
        assertEquals("work", JSONObject(notes.createBodies().single()).getString("parentId"))
    }

    // Production Journey TC-US-2-01: MainActivity Folders tab. The created note opens in the editor; Back returns to
    // Folders, where the note is listed one level under Work. A child row exists only while Work is expanded.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-create-folder", outcomes = ["created"])
    fun productionJourneyCreatedNoteReturnsToFoldersUnderItsExpandedFolder() {
        // Shared scenario fixture: `note-editor-create-replay.json`
        openFolders()
        compose.onNodeWithTag("folders_tree_add_work").performClick()
        compose.onNodeWithTag("folders_add_new_note").performClick()
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        compose.onNodeWithTag("folders_add_name_field").performTextInput("Plan")
        compose.onNodeWithTag("folders_add_create").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_title"), WAIT_MILLIS)
        compose.onNodeWithTag("editor_title").assertTextContains("Plan", substring = true)
        compose.onNodeWithTag("editor_back").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("folders_tree_row_work"), WAIT_MILLIS)

        val createdId = JSONObject(notes.createBodies().single()).getString("id")
        val rowTag = "folders_tree_row_$createdId"
        compose.waitUntilAtLeastOneExists(hasTestTag(rowTag), WAIT_MILLIS)
        compose.onNodeWithTag(rowTag).assertIsDisplayed()
        assertTrue(
            "The created note sits one level under Work",
            leftOf(rowTag) > leftOf("folders_tree_row_work")
        )
        assertEquals("work", JSONObject(notes.createBodies().single()).getString("parentId"))
    }

    private fun leftOf(tag: String): Float = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.left

    // folders-tab#AC-029: a rejected create keeps the sheet open with the name and an error; Retry reuses the client ID.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-create-folder", outcomes = ["id-in-use", "created"])
    fun rejectedCreateKeepsSheetAndRetryReusesClientId() {
        // Shared scenario fixture: `note-editor-create-replay.json`
        openFolders()
        val treeBefore = treeRowTags()
        compose.onNodeWithTag("folders_tree_add_work").performClick()
        compose.onNodeWithTag("folders_add_new_note").performClick()
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        compose.onNodeWithTag("folders_add_name_field").performTextInput("Plan")
        compose.onNodeWithTag("folders_add_create").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("folders_add_error"), WAIT_MILLIS)
        compose.onNodeWithTag("folders_add_name_sheet").assertIsDisplayed()
        compose.onNodeWithTag("folders_add_name_field").assertTextContains("Plan")
        compose.onNodeWithTag("folders_add_create").assertIsEnabled()
        assertEquals("The tree is unchanged under the open sheet", treeBefore, treeRowTags())
        assertEquals(1, notes.createBodies().size)

        compose.onNodeWithTag("folders_add_create").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_title"), WAIT_MILLIS)
        assertEquals(2, notes.createBodies().size)
        val first = JSONObject(notes.createBodies()[0])
        val second = JSONObject(notes.createBodies()[1])
        assertEquals("Retry sends the same client id", first.getString("id"), second.getString("id"))
        assertEquals("Plan", second.getString("name"))
    }

    // folders-tab#AC-060: adding a note from a search result clears the query and shows the new item as in AC-028.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("folders-search-open-note", outcomes = ["created"])
    fun addNoteFromSearchResultClearsQueryAndShowsNewItem() {
        // Shared scenario fixture: `search-items.json`, `note-editor-create-replay.json`
        // Fixture: sharedContracts/test-scenarios/search-items.json, case folders-search, plus the note-detail read the
        // editor makes (folders-search-open-note), so the created note can open.
        compose.waitUntilAtLeastOneExists(hasTestTag("sample_tab_folders"), WAIT_MILLIS)
        compose.onNodeWithTag("sample_tab_folders").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("folders_tree_row_travel"), WAIT_MILLIS)
        compose.onNodeWithTag("folders_search_field").performClick()
        compose.onNodeWithTag("folders_search_field").performTextInput("plan")
        compose.waitUntilAtLeastOneExists(hasTestTag("folders_search_results"), WAIT_MILLIS)

        compose.waitUntilAtLeastOneExists(hasTestTag("folders_tree_add_work"), WAIT_MILLIS)
        compose.onNodeWithTag("folders_tree_add_work").performClick()
        compose.onNodeWithTag("folders_add_new_note").performClick()
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        compose.onNodeWithTag("folders_add_name_field").performTextInput("Brief")
        compose.onNodeWithTag("folders_add_create").performClick()
        try {
            compose.waitUntil(WAIT_MILLIS) { notes.createBodies().isNotEmpty() }
        } catch (timeout: Exception) {
            throw AssertionError(
                "No search-result create reached the fixture; received ${notes.receivedRequests()}",
                timeout
            )
        }
        try {
            compose.waitUntilAtLeastOneExists(hasTestTag("editor_title"), WAIT_MILLIS)
        } catch (timeout: Exception) {
            throw AssertionError("The search-result note did not open; received ${notes.receivedRequests()}", timeout)
        }
        compose.onNodeWithTag("editor_title").assertTextContains("Brief", substring = true)
        compose.onNodeWithTag("editor_back").performClick()

        compose.waitUntilAtLeastOneExists(hasTestTag("folders_tree_row_work"), WAIT_MILLIS)
        compose.waitUntil(WAIT_MILLIS) {
            compose.onAllNodesWithTag("folders_search_results").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithText("Brief", substring = true).assertIsDisplayed()
    }
}
