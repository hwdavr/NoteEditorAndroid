package com.example.notesapp

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.example.notesapp.ui.auth.viewmodel.AccountUi
import com.example.notesapp.ui.auth.viewmodel.SignOutUiStatus
import com.example.notesapp.ui.tabs.screen.MainTabsScreen
import com.example.notesapp.ui.tabs.viewmodel.TabSelectionViewModel
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val TOLERANCE = 4f
private const val SIZE_TOLERANCE = 5f

// One element of a design frame: left, top, width and height in dp, from design/mockup_<state>.layout.json.
private data class SheetFrame(val tag: String, val x: Float, val y: Float, val width: Float, val height: Float)

private fun rows(top: Float, vararg actions: String) =
    actions.mapIndexed { index, action -> SheetFrame("item_action_$action", 16f, top + index * 52f, 358f, 52f) }

private fun buttons() =
    listOf(SheetFrame("sheet_cancel", 16f, 748f, 171f, 50f), SheetFrame("sheet_save", 203f, 748f, 171f, 50f))

private fun field(tag: String, top: Float, height: Float = 48f) = SheetFrame(tag, 16f, top, 358f, height)

// The destination rows keep the 48 dp touch target of the design system while the frames draw 44 dp rows on the same
// 48 dp step, so these rows are compared by their vertical centre (frame centre 175 + 48 per row).
private fun destinations(count: Int) =
    (0 until count).map { SheetFrame("move_destination_$it", 16f, 151f + it * 48f, 358f, 48f) }

private val CONFIRM = SheetFrame("move_confirm_button", 16f, 770f, 358f, 50f)

// UI-1 to UI-15 of the sheet-actions UI_contract.md.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SheetActionsStructureTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    // state:folders-folder-actions-enabled
    // intent#SC-004
    @Test
    fun folderActions() = assertFrames(
        "folders-folder-actions-enabled",
        rows(538f, "favorite", "move", "description", "rename", "archive")
    )

    @Test
    fun noteActions() {
        assertFrames("folders-note-actions-enabled", rows(590f, "favorite", "move", "rename", "archive"))
        compose.onAllNodesWithTag("item_action_description").assertCountEquals(0)
    }

    @Test
    fun actionsPending() {
        assertFrames("folders-actions-pending", rows(538f, "favorite", "move", "description", "rename", "archive"))
        assertPending("favorite", "move", "description", "rename")
    }

    @Test
    fun renameSheet() {
        assertFrames("folders-rename-sheet", buttons() + field("sheet_rename_field", 684f))
        compose.onNodeWithTag("sheet_save").assertIsNotEnabled()
        compose.onAllNodesWithTag("sheet_edit_error").assertCountEquals(0)
    }

    // state:folders-rename-failed
    // intent#SC-004
    @Test
    fun renameFailed() = assertFailedEdit("folders-rename-failed", field("sheet_rename_field", 664f))

    @Test
    fun descriptionSheet() {
        assertFrames("folders-description-sheet", buttons() + field("sheet_description_field", 636f, 96f))
        compose.onAllNodesWithTag("sheet_edit_error").assertCountEquals(0)
    }

    @Test
    fun descriptionFailed() =
        assertFailedEdit("folders-description-failed", field("sheet_description_field", 616f, 96f))

    @Test
    fun movePicker() {
        assertFrames("folders-move-picker", destinations(6) + CONFIRM)
        compose.onNodeWithTag("move_confirm_button").assertIsEnabled()
        compose.onAllNodesWithTag("move_error").assertCountEquals(0)
    }

    @Test
    fun movePickerLoading() {
        assertFrames("folders-move-picker-loading", listOf(CONFIRM))
        compose.onNodeWithTag("move_loading").assertIsDisplayed()
        compose.onNodeWithTag("move_confirm_button").assertIsNotEnabled()
        compose.onAllNodesWithTag("move_destination_root").assertCountEquals(0)
    }

    @Test
    fun movePickerFailed() {
        assertFrames("folders-move-picker-failed", destinations(6) + CONFIRM)
        val error = compose.onNodeWithTag("move_error").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("error above the button, was ${error.bottom}", error.bottom <= 770.dp)
        assertTrue("error sits just above the button, was ${error.top}", error.top >= 730.dp)
    }

    @Test
    fun movePickerEmpty() {
        assertFrames("folders-move-picker-empty", destinations(1) + CONFIRM)
        compose.onNodeWithTag("move_confirm_button").assertIsNotEnabled()
        compose.onAllNodesWithTag("move_destination").assertCountEquals(0)
    }

    @Test
    fun errorDialog() {
        show("folders-action-error-dialog")
        compose.onNodeWithTag("item_action_failed_dialog").assertIsDisplayed()
        compose.onNodeWithTag("item_action_failed_ok").assertIsDisplayed().assertIsEnabled()
    }

    @Test
    fun homeNoteOptions() = assertFrames(
        "home-note-options-enabled",
        rows(590f, "favorite", "move", "rename", "archive")
    )

    // state:home-rename-sheet
    // intent#SC-004
    @Test
    fun homeRename() = assertFrames("home-rename-sheet", buttons() + field("sheet_rename_field", 684f))

    @Test
    fun homeNoteOptionsPending() {
        assertFrames("home-note-options-pending", rows(590f, "favorite", "move", "rename", "archive"))
        assertPending("favorite", "move", "rename")
    }

    private fun assertPending(vararg dimmed: String) {
        compose.onNodeWithTag("item_action_progress", useUnmergedTree = true).assertIsDisplayed()
        (dimmed.toList() + "archive").forEach { compose.onNodeWithTag("item_action_$it").assertIsNotEnabled() }
    }

    private fun assertFailedEdit(state: String, input: SheetFrame) {
        assertFrames(state, buttons() + input)
        compose.onNodeWithTag("sheet_edit_error").assertIsDisplayed()
        compose.onNodeWithTag("sheet_save").assertIsEnabled()
    }

    // Checks presence, order and bounds, and reports every difference of the state at once.
    private fun assertFrames(state: String, frames: List<SheetFrame>) {
        show(state)
        val differences = mutableListOf<String>()
        val seen = mutableMapOf<String, Int>()
        frames.forEach { frame ->
            val numbered = frame.tag.startsWith("move_destination_")
            val node = if (numbered) {
                val index = frame.tag.removePrefix("move_destination_").toInt()
                if (index == 0) {
                    compose.onNodeWithTag("move_destination_root")
                } else {
                    compose.onAllNodesWithTag("move_destination")[index - 1]
                }
            } else {
                compose.onNodeWithTag(frame.tag)
            }
            val bounds = node.assertIsDisplayed().getUnclippedBoundsInRoot()
            seen[frame.tag] = 1
            fun check(what: String, expected: Float, actual: Float, tolerance: Float) {
                if (kotlin.math.abs(actual - expected) > tolerance) {
                    differences.add("${frame.tag} $what: design $expected, app $actual")
                }
            }
            check("left", frame.x, bounds.left.value, TOLERANCE)
            if (numbered) {
                check("centre", frame.y + frame.height / 2, (bounds.top.value + bounds.bottom.value) / 2, TOLERANCE)
            } else {
                check("top", frame.y, bounds.top.value, TOLERANCE)
            }
            check("width", frame.width, bounds.width.value, SIZE_TOLERANCE)
            check("height", frame.height, bounds.height.value, SIZE_TOLERANCE)
        }
        assertTrue("$state\n${differences.joinToString("\n")}", differences.isEmpty())
    }

    private fun show(state: String) {
        val review = SHEET_REVIEW_STATES.getValue(state)
        val model = TabSelectionViewModel().apply { selectTab(review.tab) }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Scaffold(contentWindowInsets = WindowInsets(top = 57.dp)) { inset ->
                Box(Modifier.fillMaxSize().padding(inset)) {
                    MainTabsScreen(
                        account = AccountUi("Alex Morgan", "alex.morgan@example.com", SignOutUiStatus.IDLE),
                        onSignOut = {},
                        homeState = review.home,
                        foldersState = review.folders,
                        itemState = review.items,
                        model = model
                    )
                }
            }
        }
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()
    }
}
