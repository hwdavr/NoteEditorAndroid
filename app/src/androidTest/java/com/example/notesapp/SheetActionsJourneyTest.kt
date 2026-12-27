package com.example.notesapp

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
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

// sheet-actions (folders-tab FR-011 to FR-015): favorite, rename, description, move and archive through the shipping
// activity against the loopback fixture, with the contracted request, the reloaded tree and the real input method.
@HiltAndroidTest
@OptIn(ExperimentalTestApi::class)
class SheetActionsJourneyTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val initialAccount = InitialAccountRule(hiltRule)

    @get:Rule(order = 2)
    val notes = NotesFixtureRule()

    @get:Rule(order = 3)
    val compose = createAndroidComposeRule<MainActivity>()

    private fun waitFor(tag: String) = compose.waitUntilAtLeastOneExists(hasTestTag(tag), WAIT_MILLIS)

    private fun waitGone(tag: String) = compose.waitUntilDoesNotExist(hasTestTag(tag), WAIT_MILLIS)

    private fun click(tag: String) {
        waitFor(tag)
        compose.onNodeWithTag(tag).performClick()
    }

    private fun openOptions() {
        click("sample_tab_folders")
        click("folders_tree_more_work")
        waitFor("item_actions_sheet")
    }

    private fun onlyChange(request: String): JSONObject {
        val (sent, body) = notes.changes().single()
        assertEquals(request, sent)
        return JSONObject(body)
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

    private fun bottom(tag: String): Float = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow.bottom

    // The sheet follows the keyboard's animation, so wait for it to settle above the edge.
    private fun assertSheetAboveKeyboard(field: String) {
        compose.waitUntil(WAIT_MILLIS) { keyboardTop() != Int.MAX_VALUE && bottom("sheet_save") <= keyboardTop() }
        val edge = keyboardTop()
        listOf(field, "sheet_save", "sheet_cancel").forEach { assertTrue(it, bottom(it) <= edge) }
    }

    private fun assertOpens(action: String, field: String) {
        openOptions()
        click(action)
        click(field)
        assertSheetAboveKeyboard(field)
    }

    private fun assertDismisses(action: String, field: String) {
        assertOpens(action, field)
        val resting = bottom("sheet_cancel")
        Espresso.closeSoftKeyboard()
        compose.waitUntil(WAIT_MILLIS) { keyboardTop() == Int.MAX_VALUE && bottom("sheet_cancel") >= resting }
        assertEquals("the keyboard is still shown", Int.MAX_VALUE, keyboardTop())
        compose.onNodeWithTag("item_edit_sheet").assertIsDisplayed()
    }

    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("sheet-actions")
    fun favoriteSendsTheOppositeStateAndCloses() {
        openOptions()
        click("item_action_favorite")
        waitGone("item_actions_sheet")
        assertEquals(true, onlyChange("PATCH /v1/items/work/favorite").getBoolean("isFavorite"))
    }

    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("sheet-actions-renamed")
    fun renameAppliesTheNewName() {
        openOptions()
        click("item_action_rename")
        waitFor("sheet_rename_field")
        compose.onNodeWithTag("sheet_save").assertIsNotEnabled()
        compose.onNodeWithTag("sheet_rename_field").performTextReplacement("Work Trips")
        click("sheet_save")
        waitGone("item_edit_sheet")
        waitFor("folders_tree_row_work")
        compose.onNodeWithTag("folders_tree_row_work").assertTextContains("Work Trips")
        assertEquals("Work Trips", onlyChange("PATCH /v1/items/work/rename").getString("name"))
    }

    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("sheet-actions-failing")
    fun failedRenameKeepsTheSheetWithTheError() {
        openOptions()
        click("item_action_rename")
        waitFor("sheet_rename_field")
        compose.onNodeWithTag("sheet_rename_field").performTextReplacement("Work Trips")
        click("sheet_save")
        waitFor("sheet_edit_error")
        compose.onNodeWithTag("sheet_rename_field").assertTextContains("Work Trips")
    }

    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("sheet-actions")
    fun descriptionIsSavedAsContent() {
        openOptions()
        click("item_action_description")
        waitFor("sheet_description_field")
        compose.onNodeWithTag("sheet_description_field").performTextReplacement("Team notes")
        click("sheet_save")
        waitGone("item_edit_sheet")
        assertEquals("Team notes", onlyChange("PATCH /v1/items/work/content").getString("content"))
    }

    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("sheet-actions")
    fun moveToTopLevelSendsNullParent() {
        click("sample_tab_folders")
        click("folders_tree_row_work")
        click("folders_tree_more_plan")
        click("item_action_move")
        waitFor("move_destination_root")
        compose.onNodeWithTag("move_confirm_button").assertIsNotEnabled()
        click("move_destination_root")
        click("move_confirm_button")
        waitGone("move_screen")
        waitFor("folders_tree_row_work")
        compose.onNodeWithTag("folders_tree_row_work").assertIsDisplayed()
        assertTrue(onlyChange("PATCH /v1/items/plan/move").isNull("parentId"))
    }

    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("sheet-actions-archived")
    fun archiveRemovesTheFolder() {
        openOptions()
        click("item_action_archive")
        waitGone("item_actions_sheet")
        waitGone("folders_tree_row_work")
        waitFor("folders_tree_row_ideas")
        onlyChange("DELETE /v1/items/work")
    }

    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("home-preview-items")
    fun homeNoteOptionsOfferEveryActionAndSendTheFavorite() {
        waitFor("home_note_options_button")
        compose.onAllNodesWithTag("home_note_options_button").onFirst().performClick()
        waitFor("item_actions_sheet")
        listOf("favorite", "move", "rename", "archive").forEach {
            compose.onNodeWithTag("item_action_$it").assertIsEnabled()
        }
        compose.onAllNodesWithTag("item_action_description").assertCountEquals(0)
        click("item_action_favorite")
        compose.waitUntil(WAIT_MILLIS) { notes.changes().isNotEmpty() }
        val (request, body) = notes.changes().single()
        assertTrue(request, request.startsWith("PATCH /v1/items/") && request.endsWith("/favorite"))
        assertEquals(true, JSONObject(body).getBoolean("isFavorite"))
    }

    // keyboard-open:sheet_rename_field
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("sheet-actions")
    fun imeOpenRenameKeepsButtonsAboveKeyboard() {
        assertOpens("item_action_rename", "sheet_rename_field")
    }

    // keyboard-dismiss:sheet_rename_field
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("sheet-actions")
    fun imeDismissRenameKeepsSheetOpenAndRestoresGeometry() {
        assertDismisses("item_action_rename", "sheet_rename_field")
    }

    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("sheet-actions")
    fun imeOpenDescriptionKeepsButtonsAboveKeyboard() {
        assertOpens("item_action_description", "sheet_description_field")
    }

    // keyboard-dismiss:sheet_description_field
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("sheet-actions")
    fun imeDismissDescriptionKeepsSheetOpenAndRestoresGeometry() {
        assertDismisses("item_action_description", "sheet_description_field")
    }
}
