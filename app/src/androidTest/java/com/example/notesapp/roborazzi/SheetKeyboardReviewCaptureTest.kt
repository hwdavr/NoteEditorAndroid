package com.example.notesapp.roborazzi

import android.graphics.Bitmap
import androidx.test.platform.app.InstrumentationRegistry
import com.example.notesapp.NotesScenario
import com.example.notesapp.SheetKeyboardScreens
import com.example.notesapp.auth.InitialAccount
import com.example.notesapp.auth.SessionStorage
import dagger.hilt.android.testing.HiltAndroidTest
import java.io.File
import org.junit.Test

/**
 * Review captures of the keyboard and item-sheet states, taken from the shipping activity with the real keyboard,
 * which the JVM renderer cannot draw.
 */
@HiltAndroidTest
class SheetKeyboardReviewCaptureTest : SheetKeyboardScreens() {
    // state:folders-search-keyboard
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("folders-search")
    fun foldersSearchKeyboard() {
        openFoldersSearch()
        capture("folders-search-keyboard")
    }

    // state:folders-add-name-keyboard
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("folders-tree")
    fun foldersAddNameKeyboard() {
        openAddName()
        capture("folders-add-name-keyboard")
    }

    // state:item-rename-keyboard
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("sheet-actions")
    fun itemRenameKeyboard() {
        openSheet("item_action_rename", "sheet_rename_field", keyboard = true)
        capture("item-rename-keyboard")
    }

    // state:item-rename-sheet
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("sheet-actions")
    fun itemRenameSheet() {
        openSheet("item_action_rename", "sheet_rename_field", keyboard = false)
        capture("item-rename-sheet")
    }

    // state:item-description-keyboard
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("sheet-actions")
    fun itemDescriptionKeyboard() {
        openSheet("item_action_description", "sheet_description_field", keyboard = true)
        capture("item-description-keyboard")
    }

    // state:item-description-sheet
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("sheet-actions")
    fun itemDescriptionSheet() {
        openSheet("item_action_description", "sheet_description_field", keyboard = false)
        capture("item-description-sheet")
    }

    private fun capture(name: String) {
        val folder = File(checkNotNull(InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")))
        folder.mkdirs()
        val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(folder, "$name.png").outputStream().use {
            checkNotNull(screenshot).compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
