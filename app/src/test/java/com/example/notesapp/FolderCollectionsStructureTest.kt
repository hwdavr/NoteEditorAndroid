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
private val TILES = listOf("folders_collection_all_notes", "folders_collection_favorites", "folders_collection_archive")

// Expected values come from the design/*.layout.json frames of folder-collections (UI-1 to UI-7).
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FolderCollectionsStructureTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    @Test
    fun readyTilesMatchTheDesign() {
        show("folders-collections-ready")
        assertTiles()
        TILES.forEach { compose.onNodeWithTag(it).assertIsEnabled() }
    }

    @Test
    fun loadingTilesAreDisabledWithProgress() {
        show("folders-collections-loading")
        assertTiles()
        TILES.forEach { compose.onNodeWithTag(it).assertIsNotEnabled() }
        compose.onAllNodesWithTag("folders_collections_progress", useUnmergedTree = true).assertCountEquals(3)
    }

    @Test
    fun failedShowsTheMessageAndRetryUnderTheTiles() {
        show("folders-collections-failed")
        assertTiles()
        TILES.forEach { compose.onNodeWithTag(it).assertIsNotEnabled() }
        val message = bounds("folders_collections_error")
        assertNear("error left", 15.dp, message.left)
        assertNear("error top", 265.dp, message.top)
        compose.onNodeWithTag("folders_collections_retry").assertIsDisplayed()
    }

    @Test
    fun allNotesCardsMatchTheDesign() {
        show("collection-all-notes")
        assertHeader()
        assertRows("collection_note_card", tops = listOf(113.dp, 205.dp, 297.dp, 389.dp), height = 84.dp)
    }

    @Test
    fun favoritesFolderRowPrecedesTheNoteCards() {
        show("collection-favorites")
        assertHeader()
        assertRows("collection_folder_row", tops = listOf(113.dp), height = 48.dp)
        assertRows("collection_note_card", tops = listOf(169.dp, 261.dp), height = 84.dp)
    }

    @Test
    fun archiveShowsAFolderRowAndANoteCard() {
        show("collection-archive")
        assertHeader()
        assertRows("collection_folder_row", tops = listOf(113.dp), height = 48.dp)
        assertRows("collection_note_card", tops = listOf(169.dp), height = 84.dp)
    }

    @Test
    fun emptyFavoritesShowsTheCentredMessage() {
        show("collection-favorites-empty")
        assertHeader()
        val message = bounds("collection_empty")
        assertNear("message top", 377.dp, message.top)
        assertNear("message centre", 195.dp, message.left + message.width / 2)
    }

    private fun assertTiles() {
        val lefts = listOf(15.dp, 134.dp, 253.dp)
        TILES.forEachIndexed { index, tag ->
            val tile = bounds(tag)
            assertNear("$tag left", lefts[index], tile.left)
            assertNear("$tag top", 155.dp, tile.top)
            assertNear("$tag width", 112.dp, tile.width, 5.6.dp)
            assertNear("$tag height", 98.dp, tile.height, 4.9.dp)
        }
    }

    private fun assertHeader() {
        compose.onNodeWithTag("collection_back").assertIsDisplayed()
        val title = bounds("collection_title")
        assertNear("title left", 48.dp, title.left)
        assertNear("title centre", 84.dp, title.top + title.height / 2)
    }

    private fun assertRows(tag: String, tops: List<Dp>, height: Dp) {
        val rows = compose.onAllNodesWithTag(tag)
        rows.assertCountEquals(tops.size)
        tops.forEachIndexed { index, top ->
            val row = rows[index].getUnclippedBoundsInRoot()
            assertNear("$tag $index left", 15.dp, row.left)
            assertNear("$tag $index top", top, row.top)
            assertNear("$tag $index width", 350.dp, row.width, 17.5.dp)
            assertNear("$tag $index height", height, row.height, height * 0.05f)
        }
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
                        foldersState = COLLECTION_REVIEW_STATES.getValue(state),
                        model = model
                    )
                }
            }
        }
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()
    }
}
