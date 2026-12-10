package com.example.notesapp

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.test.espresso.Espresso
import com.example.notesapp.domain.notes.model.CollectionItemType
import com.example.notesapp.ui.items.screen.ItemActions
import com.example.notesapp.ui.items.screen.ItemActionsHost
import com.example.notesapp.ui.items.viewmodel.BusyAction
import com.example.notesapp.ui.items.viewmodel.EditField
import com.example.notesapp.ui.items.viewmodel.ItemActionsUiState
import com.example.notesapp.ui.items.viewmodel.ItemSheetUi
import com.example.notesapp.ui.items.viewmodel.ItemTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

// home-tab AC-032 and folders-tab AC-033 on device: a read-only note offers nothing, and a sheet with a request in
// flight cannot be closed by back or by swiping it down.
class ItemActionsSheetTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val note = ItemTarget("note_1", CollectionItemType.NOTE, "Groceries", 1L, false, null)

    private fun render(sheet: ItemSheetUi, actions: ItemActions = ItemActions()) {
        compose.setContent { MaterialTheme { ItemActionsHost(ItemActionsUiState(sheet = sheet), actions) } }
    }

    // Dragged by its heading, far past the bottom of the sheet.
    private fun swipeSheetDown() {
        compose.onNodeWithText("Groceries").performTouchInput { swipeDown(endY = bottom + 2000f) }
    }

    private fun headingTop(): Float = compose.onNodeWithText("Groceries").fetchSemanticsNode().positionInWindow.y

    // A hidden Material sheet still counts as displayed, so the test compares where its heading is.
    private fun assertStaysOpen() {
        val resting = headingTop()
        repeat(2) {
            Espresso.pressBack()
            compose.waitForIdle()
            assertEquals("back moved the sheet", resting, headingTop(), 1f)
        }
        swipeSheetDown()
        compose.waitForIdle()
        assertEquals("the swipe moved the sheet", resting, headingTop(), 1f)
    }

    @Test
    fun readOnlyNoteOptionsAreAllDisabled() {
        var calls = 0
        val actions = ItemActions(
            onFavorite = { calls++ },
            onMove = { calls++ },
            onRename = { calls++ },
            onArchive = { calls++ }
        )
        render(ItemSheetUi.Actions(note.copy(editable = false)), actions)
        listOf("favorite", "move", "rename", "archive").forEach {
            compose.onNodeWithTag("item_action_$it").assertIsNotEnabled()
            compose.onNodeWithTag("item_action_$it").performClick()
        }
        assertEquals(0, calls)
    }

    // Control for the two tests below: the same swipe does close a sheet that has nothing in flight.
    @Test
    fun swipeClosesAnIdleSheet() {
        var dismissals = 0
        render(ItemSheetUi.Actions(note), ItemActions(onDismiss = { dismissals++ }))
        val resting = headingTop()
        swipeSheetDown()
        compose.waitUntil(5_000) { dismissals > 0 }
        compose.waitForIdle()
        assertTrue("sheet stayed at $resting", headingTop() > resting)
    }

    @Test
    fun sheetStaysOpenWhileAnActionIsInFlight() {
        render(ItemSheetUi.Actions(note, BusyAction.ARCHIVE))
        assertStaysOpen()
    }

    @Test
    fun sheetStaysOpenWhileARenameIsSaving() {
        render(ItemSheetUi.Edit(note, EditField.RENAME, "Food", saving = true))
        assertStaysOpen()
    }
}
