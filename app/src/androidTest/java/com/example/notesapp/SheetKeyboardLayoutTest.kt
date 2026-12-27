package com.example.notesapp

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import com.example.notesapp.auth.InitialAccount
import com.example.notesapp.auth.SessionStorage
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val TOLERANCE = 4f
private const val SIZE_SHARE = 0.05f
private const val MARGIN = 16f
private const val GAP = 16f
private const val ABOVE_KEYBOARD = 12f
private const val BUTTON_HEIGHT = 50f

/**
 * Structural checks of the keyboard and item-sheet states against their design frames, on the real keyboard: the
 * 16 dp margins and gaps, the control sizes, and the buttons ending 12 dp above the keyboard.
 */
@HiltAndroidTest
class SheetKeyboardLayoutTest : SheetKeyboardScreens() {
    // state:home-search-keyboard
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun homeSearchKeyboard() {
        openHomeSearch()
        assertSearch("home_search_field", "home_search_clear", left = MARGIN, trailing = 76f)
    }

    // state:folders-search-keyboard
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("folders-search")
    fun foldersSearchKeyboard() {
        openFoldersSearch()
        assertSearch("folders_search_field", "folders_search_clear", left = 15f, trailing = 81f)
    }

    // state:folders-add-name-keyboard
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("folders-tree")
    fun foldersAddNameKeyboard() {
        openAddName()
        assertSheet("folders_add_name_field", 48f, "folders_add_cancel", "folders_add_create", keyboard = true)
    }

    // state:item-rename-keyboard
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("sheet-actions")
    fun itemRenameKeyboard() {
        openSheet("item_action_rename", "sheet_rename_field", keyboard = true)
        assertSheet("sheet_rename_field", 48f, "sheet_cancel", "sheet_save", keyboard = true)
    }

    // state:item-rename-sheet
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("sheet-actions")
    fun itemRenameSheet() {
        openSheet("item_action_rename", "sheet_rename_field", keyboard = false)
        assertSheet("sheet_rename_field", 48f, "sheet_cancel", "sheet_save", keyboard = false)
    }

    // state:item-description-keyboard
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("sheet-actions")
    fun itemDescriptionKeyboard() {
        openSheet("item_action_description", "sheet_description_field", keyboard = true)
        assertSheet("sheet_description_field", 96f, "sheet_cancel", "sheet_save", keyboard = true)
    }

    // state:item-description-sheet
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("sheet-actions")
    fun itemDescriptionSheet() {
        openSheet("item_action_description", "sheet_description_field", keyboard = false)
        assertSheet("sheet_description_field", 96f, "sheet_cancel", "sheet_save", keyboard = false)
    }

    private fun assertSheet(
        fieldTag: String,
        fieldHeight: Float,
        cancelTag: String,
        confirmTag: String,
        keyboard: Boolean
    ) {
        listOf(fieldTag, cancelTag, confirmTag).forEach { compose.onNodeWithTag(it).assertIsDisplayed() }
        val field = onScreen(fieldTag)
        val cancel = onScreen(cancelTag)
        val confirm = onScreen(confirmTag)
        val width = screenWidth()
        val buttonWidth = (width - 2 * MARGIN - GAP) / 2
        assertNear("field left", MARGIN, field.left)
        assertSize("field width", width - 2 * MARGIN, field.width)
        assertSize("field height", fieldHeight, field.height)
        assertNear("gap under the field", GAP, cancel.top - field.bottom)
        assertNear("Cancel left", MARGIN, cancel.left)
        assertSize("Cancel width", buttonWidth, cancel.width)
        assertSize("Cancel height", BUTTON_HEIGHT, cancel.height)
        assertNear("gap between the buttons", GAP, confirm.left - cancel.right)
        assertNear("confirm top", cancel.top, confirm.top)
        assertSize("confirm width", buttonWidth, confirm.width)
        if (keyboard) assertNear("gap above the keyboard", ABOVE_KEYBOARD, keyboardTop(fieldTag) - cancel.bottom)
    }

    private fun assertSearch(fieldTag: String, clearTag: String, left: Float, trailing: Float) {
        compose.onNodeWithTag(fieldTag).assertIsDisplayed()
        compose.onNodeWithTag(clearTag).assertIsDisplayed()
        val field = onScreen(fieldTag)
        val clear = onScreen(clearTag)
        assertNear("field left", left, field.left)
        assertSize("field width", screenWidth() - trailing, field.width)
        assertTrue("the clear button is outside the field", clear.left >= field.left && clear.right <= field.right + 4f)
        assertTrue("the field is under the keyboard", field.bottom <= keyboardTop(fieldTag))
    }

    // Sizes have the contract's 5% tolerance, never less than the 4 dp of positions.
    private fun assertSize(what: String, expected: Float, actual: Float) =
        assertEquals("$what (dp)", expected, actual, maxOf(TOLERANCE, expected * SIZE_SHARE))

    private fun assertNear(what: String, expected: Float, actual: Float) =
        assertEquals("$what (dp)", expected, actual, TOLERANCE)
}
