package com.example.notesapp

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.example.notesapp.domain.notes.model.CollectionItemType
import com.example.notesapp.ui.folders.screen.FoldersSearchArea
import com.example.notesapp.ui.folders.screen.TreeActions
import com.example.notesapp.ui.folders.viewmodel.CollectionsUiState
import com.example.notesapp.ui.folders.viewmodel.FoldersSearchUi
import com.example.notesapp.ui.folders.viewmodel.FoldersUiState
import com.example.notesapp.ui.folders.viewmodel.TreeRowUi
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val BODY_TEXT = "Team targets and budget lines"
private const val NO_MATCH_MESSAGE = "No folders or notes match your search."

// Folders search result structure on the Robolectric Compose host: the shipping FoldersSearchArea and TreeRow render the
// view-model rows, and each assertion reads the stable test tags and visible text of the result.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FoldersSearchStructureTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    private fun loaded(search: FoldersSearchUi?, query: String = "plan") = FoldersUiState(
        collections = CollectionsUiState.Loaded(rows = emptyMap()),
        searchQuery = query,
        search = search
    )

    private fun setArea(state: FoldersUiState) {
        compose.setContent {
            MaterialTheme { FoldersSearchArea(state, TreeActions()) }
        }
    }

    // folders-tab#AC-050
    @Test
    fun resultRowsShowTheTreeIconAndNameWithoutAnExcerptAndAnUntitledLabel() {
        // Arrange: a note row has no body field, so no excerpt can reach the row; an untitled note shows its label.
        val rows = listOf(
            TreeRowUi("work", "Work", CollectionItemType.FOLDER, 0, expanded = true, expandable = true),
            TreeRowUi("roadmap", "Quarterly roadmap", CollectionItemType.NOTE, 1, expanded = false, expandable = false),
            TreeRowUi("untitled", null, CollectionItemType.NOTE, 0, expanded = false, expandable = false)
        )

        // Act
        setArea(loaded(FoldersSearchUi(ownedRows = rows, sharedRows = emptyList())))

        // Assert
        compose.onNodeWithTag("folders_search_results").assertIsDisplayed()
        compose.onNodeWithTag("folders_tree_row_work").assertIsDisplayed()
        compose.onNodeWithTag("folders_tree_row_roadmap").assertIsDisplayed()
        compose.onNodeWithText("Quarterly roadmap").assertIsDisplayed()
        compose.onNodeWithTag("folders_tree_row_untitled").assertIsDisplayed()
        compose.onNodeWithText("Untitled note").assertIsDisplayed()
        compose.onAllNodesWithText(BODY_TEXT).assertCountEquals(0)
    }

    // folders-tab#AC-054
    @Test
    fun progressShowsInTheResultsAreaWhileTheItemsLoad() {
        // Arrange
        val loading = FoldersUiState(collections = CollectionsUiState.Loading, searchQuery = "plan")

        // Act
        setArea(loading)

        // Assert
        compose.onNodeWithTag("folders_search_progress").assertIsDisplayed()
        compose.onAllNodesWithTag("folders_search_results").assertCountEquals(0)
        compose.onAllNodesWithTag("folders_tree_row_work").assertCountEquals(0)
    }

    // folders-tab#AC-054
    @Test
    fun aQueryWithNoMatchShowsTheEmptyMessageAndNoRows() {
        // Arrange
        val empty = FoldersSearchUi(ownedRows = emptyList(), sharedRows = emptyList())

        // Act
        setArea(loaded(empty, query = "zebra"))

        // Assert
        compose.onNodeWithTag("folders_search_empty").assertIsDisplayed()
        compose.onNodeWithText(NO_MATCH_MESSAGE).assertIsDisplayed()
        compose.onAllNodesWithTag("folders_search_results").assertCountEquals(0)
    }
}
