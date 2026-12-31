package com.example.notesapp

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.notesapp.domain.notes.model.FolderPreview
import com.example.notesapp.ui.auth.viewmodel.AccountUi
import com.example.notesapp.ui.auth.viewmodel.SignOutUiStatus
import com.example.notesapp.ui.notes.viewmodel.HomeUiState
import com.example.notesapp.ui.tabs.screen.MainTabsScreen
import com.example.notesapp.ui.tabs.viewmodel.AppTab
import com.example.notesapp.ui.tabs.viewmodel.TabSelectionViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val LONG_NAME = "Quarterly planning notes and follow ups for the whole team"
private val DESIGN_FOLDERS = listOf(
    FolderPreview("empty", "Empty", 0),
    FolderPreview("root", "Projects", 2),
    FolderPreview("nested", "Plans", 1)
)

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeNotesHeadingStructureTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    // The folder row, the selected card and, relative to it, the heading below.
    // state:folder-border-populated
    @Test
    fun allNotesSelectedMatchesTheDesignBounds() = assertDesignBounds(selectedFolderId = null, cardLeft = 16.dp)

    // state:folder-border-empty-selected
    @Test
    fun emptySelectedMatchesTheDesignBounds() {
        assertDesignBounds(selectedFolderId = "empty", cardLeft = 120.dp)

        val heading = compose.onNodeWithTag("home_notes_heading").getUnclippedBoundsInRoot()
        val message = compose.onNodeWithTag("notes_empty_message").getUnclippedBoundsInRoot()
        assertNear("empty message left", 28.dp, message.left, 4.dp)
        assertNear("empty message below the heading", 50.dp, message.top - heading.top, 4.dp)
    }

    // state:folder-border-plans-selected
    @Test
    fun plansSelectedMatchesTheDesignBounds() = assertDesignBounds(selectedFolderId = "nested", cardLeft = 328.dp)

    // At rest the row starts at the page margin; scrolled to its end, the last card stops at the same margin.
    @Test
    fun lastFolderCardScrollsFullyIntoView() {
        showHome(DESIGN_FOLDERS, selectedFolderId = null)

        compose.onNodeWithText("Plans").performScrollTo()

        val lastCard = compose.onAllNodesWithTag("home_folder_card").onLast().getUnclippedBoundsInRoot()
        assertTrue("the last card ends at ${lastCard.right}", lastCard.right <= 390.dp)
    }

    private fun assertDesignBounds(selectedFolderId: String?, cardLeft: Dp) {
        showHome(DESIGN_FOLDERS, selectedFolderId)

        val card = compose.onNode(isSelected() and hasAnyTestTag("home_all_notes_card", "home_folder_card"))
            .getUnclippedBoundsInRoot()
        val heading = compose.onNodeWithTag("home_notes_heading").getUnclippedBoundsInRoot()

        // boundsInRoot is clipped to what is visible; the viewport is mdpi, so 1 px is 1 dp.
        val visibleRow = compose.onNodeWithTag("notes_folder_preview").fetchSemanticsNode().boundsInRoot
        val firstCard = compose.onNodeWithTag("home_all_notes_card").getUnclippedBoundsInRoot()
        assertNear("first card left", 16.dp, firstCard.left, 4.dp)
        assertNear("folder row visible right edge", 390.dp, visibleRow.right.dp, 4.dp)
        assertNear("card left", cardLeft, card.left, 4.dp)
        assertNear("card width", 96.dp, card.right - card.left, 4.8.dp)
        assertNear("card height", 103.dp, card.bottom - card.top, 5.15.dp)
        assertNear("heading left", 16.dp, heading.left, 4.dp)
        assertNear("heading below the card", 119.dp, heading.top - card.top, 4.dp)
        assertNear("heading height", 22.dp, heading.bottom - heading.top, 1.1.dp)
    }

    private fun assertNear(what: String, expected: Dp, actual: Dp, tolerance: Dp) {
        assertTrue(
            "$what: expected $expected, was $actual",
            (actual - expected).value in -tolerance.value..tolerance.value
        )
    }

    private fun hasAnyTestTag(first: String, second: String) = hasTestTag(first) or hasTestTag(second)

    private fun showHome(folders: List<FolderPreview>, selectedFolderId: String?) {
        val model = TabSelectionViewModel().apply { selectTab(AppTab.HOME) }
        val state = HomeUiState.Loaded(
            notes = emptyList(),
            folders = folders,
            selectedFolderId = selectedFolderId,
            allNotesCount = 2
        )
        compose.setContent {
            MainTabsScreen(
                account = AccountUi("Alex Morgan", "alex.morgan@example.com", SignOutUiStatus.IDLE),
                onSignOut = {},
                homeState = state,
                model = model
            )
        }
    }

    // home-tab AC-027: a name too long for one line is truncated.
    @Test
    fun longFolderNameIsCutToOneLine() {
        showHome(listOf(FolderPreview("long", LONG_NAME, 0)), "long")

        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithTag("home_notes_heading")
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }

        assertEquals(1, layouts.single().lineCount)
        assertTrue("the long heading is not ellipsized", layouts.single().isLineEllipsized(0))
    }
}
