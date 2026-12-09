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
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.example.notesapp.ui.auth.viewmodel.AccountUi
import com.example.notesapp.ui.auth.viewmodel.SignOutUiStatus
import com.example.notesapp.ui.tabs.screen.MainTabsScreen
import com.example.notesapp.ui.tabs.viewmodel.AppTab
import com.example.notesapp.ui.tabs.viewmodel.TabSelectionViewModel
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private val TOLERANCE = 4.dp
private val ROW_TOPS = listOf(296.3f, 333.3f, 370.3f, 407.3f, 444.3f, 481.3f)
private val ROW_IDS = listOf("personal", "travel", "hong-kong", "health", "work", "ideas")

// Expected values come from the design/*.layout.json frames of folders-tree-sheets (UI-1 to UI-10).
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FoldersTreeStructureTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    @Test
    fun treeReady() {
        show("folders-tree-ready")
        assertHeading(enabled = true)
        ROW_IDS.forEachIndexed { index, id ->
            val row = bounds("folders_tree_row_$id")
            assertNear("$id left", 15.dp + if (id in NESTED) 24.dp else 0.dp, row.left)
            assertNear("$id top", ROW_TOPS[index].dp, row.top)
            assertNear("$id height", 37.dp, row.height)
            compose.onNodeWithTag("folders_tree_more_$id").assertIsDisplayed()
        }
        compose.onAllNodesWithTag("folders_tree_add_hong-kong").assertCountEquals(0)
        compose.onNodeWithTag("folders_tree_add_personal").assertIsDisplayed()
        compose.onNodeWithTag("sample_folders_item").assertIsDisplayed()
    }

    @Test
    fun treeLoading() = assertNoRows("folders-tree-loading", top = 263.3.dp)

    // The design's Retry is 20 dp tall; the app keeps the 48 dp target approved with folder-collections, so the
    // heading sits up to 28 dp lower.
    @Test
    fun treeFailed() = assertNoRows("folders-tree-failed", top = 325.3.dp, tolerance = 28.dp)

    @Test
    fun treeEmpty() {
        show("folders-tree-empty")
        assertHeading(enabled = true)
        compose.onAllNodesWithTag("folders_tree_row_personal").assertCountEquals(0)
        val message = compose.onNodeWithText("No folders or notes yet").assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertNear("message left", 15.dp, message.left)
        assertNear("message top", 305.3.dp, message.top, 8.dp)
    }

    @Test
    fun addSheet() {
        show("folders-add-sheet")
        compose.onNodeWithTag("folders_add_heading").assertIsDisplayed()
        compose.onNodeWithTag("folders_add_new_folder").assertIsEnabled()
        compose.onNodeWithTag("folders_add_new_note").assertIsEnabled()
        assertRow("folders_add_new_folder", top = 694.dp)
        assertRow("folders_add_new_note", top = 746.dp)
    }

    @Test
    fun addNameFolder() = assertNameSheet("folders-add-name-folder", failed = false)

    @Test
    fun addNameNote() = assertNameSheet("folders-add-name-note", failed = false)

    @Test
    fun addNameFailed() = assertNameSheet("folders-add-name-failed", failed = true)

    @Test
    fun folderActions() {
        show("folders-folder-actions")
        listOf("favorite", "move", "description", "rename", "archive").forEachIndexed { index, name ->
            compose.onNodeWithTag("folders_action_$name").assertIsNotEnabled()
            assertRow("folders_action_$name", top = (538 + 52 * index).dp)
        }
    }

    @Test
    fun noteActions() {
        show("folders-note-actions")
        listOf("favorite", "move", "rename", "archive").forEachIndexed { index, name ->
            compose.onNodeWithTag("folders_action_$name").assertIsNotEnabled()
            assertRow("folders_action_$name", top = (590 + 52 * index).dp)
        }
        compose.onAllNodesWithTag("folders_action_description").assertCountEquals(0)
    }

    private fun assertNameSheet(state: String, failed: Boolean) {
        show(state)
        compose.onNodeWithTag("folders_add_name_heading").assertIsDisplayed()
        val field = bounds("folders_add_name_field")
        assertNear("field left", 16.dp, field.left)
        assertNear("field width", 358.dp, field.width)
        assertNear("field height", 48.dp, field.height)
        compose.onNodeWithTag("folders_add_cancel").assertIsEnabled()
        compose.onNodeWithTag("folders_add_create").assertIsEnabled()
        if (failed) {
            compose.onNodeWithTag("folders_add_error").assertIsDisplayed()
        } else {
            compose.onAllNodesWithTag("folders_add_error").assertCountEquals(0)
        }
        val create = bounds("folders_add_create")
        assertNear("create width", 171.dp, create.width)
        assertNear("create height", 50.dp, create.height)
    }

    private fun assertNoRows(state: String, top: Dp, tolerance: Dp = TOLERANCE) {
        show(state)
        assertHeading(enabled = false, top = top, tolerance = tolerance)
        compose.onAllNodesWithTag("folders_tree_row_personal").assertCountEquals(0)
    }

    private fun assertHeading(enabled: Boolean, top: Dp = 263.3.dp, tolerance: Dp = TOLERANCE) {
        val add = bounds("folders_tree_add_root")
        assertNear("add left", 335.5.dp, add.left)
        assertNear("add top", top, add.top, tolerance)
        assertNear("add size", 29.5.dp, add.width)
        if (enabled) {
            compose.onNodeWithTag("folders_tree_add_root").assertIsEnabled()
        } else {
            compose.onNodeWithTag("folders_tree_add_root").assertIsNotEnabled()
        }
    }

    private fun assertRow(tag: String, top: Dp) {
        val row = bounds(tag)
        assertNear("$tag left", 20.dp, row.left)
        assertNear("$tag top", top, row.top)
        assertNear("$tag height", 52.dp, row.height, 5.dp)
    }

    private fun bounds(tag: String): DpRect = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot()

    private fun assertNear(what: String, expected: Dp, actual: Dp, tolerance: Dp = TOLERANCE) {
        assertTrue(
            "$what: expected $expected, was $actual",
            (actual - expected).value in -tolerance.value..tolerance.value
        )
    }

    private fun show(state: String) {
        val model = TabSelectionViewModel().apply { selectTab(AppTab.FOLDERS) }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Scaffold(contentWindowInsets = WindowInsets(top = 57.dp)) { inset ->
                Box(Modifier.fillMaxSize().padding(inset)) {
                    MainTabsScreen(
                        account = AccountUi("Alex Morgan", "alex.morgan@example.com", SignOutUiStatus.IDLE),
                        onSignOut = {},
                        foldersState = TREE_REVIEW_STATES.getValue(state),
                        model = model
                    )
                }
            }
        }
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()
    }

    private companion object {
        val NESTED = setOf("travel", "hong-kong", "health")
    }
}
