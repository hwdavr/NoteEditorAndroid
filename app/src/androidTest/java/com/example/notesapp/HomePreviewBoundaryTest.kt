package com.example.notesapp

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import com.example.notesapp.domain.notes.model.FolderPreview
import com.example.notesapp.ui.notes.viewmodel.HomeUiState
import com.example.notesapp.ui.tabs.screen.HomeScreen
import kotlin.math.abs
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class HomePreviewBoundaryTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun folderPreviewCardsHaveConsistentHeightOnDevice() {
        val folders = listOf(
            FolderPreview("report", "Report", 3),
            FolderPreview("health", "Health", 4),
            FolderPreview("family", "My Family", 2),
            FolderPreview("business", "Business", 1_234)
        )
        compose.setContent {
            MaterialTheme {
                HomeScreen(PaddingValues(), HomeUiState.Loaded(emptyList(), folders))
            }
        }

        val cardCount = compose.onAllNodesWithTag("home_folder_card").fetchSemanticsNodes().size
        assertTrue("Expected four folder cards, found $cardCount", cardCount == 4)
        val density = compose.activity.resources.displayMetrics.density
        // The All Notes card leads the strip, so the last folder card starts off-screen: scroll each card into view before measuring it.
        val heights = (0 until cardCount).map { index ->
            compose.onAllNodesWithTag("home_folder_card").get(index).performScrollTo()
                .fetchSemanticsNode().boundsInRoot.height / density
        }
        assertTrue("Folder cards must match the approved 103 dp height: $heights", heights.all { abs(it - 103f) <= 1f })
        assertTrue("Folder card heights must match: $heights", heights.maxOrNull()!! - heights.minOrNull()!! <= 1f)
        listOf("3 notes", "4 notes", "2 notes").forEach { count ->
            compose.onNodeWithText(count, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        }
        compose.onNodeWithText("1.2K notes", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("1,234 notes", useUnmergedTree = true).assertExists()

        // All Notes leads the strip and shares the count tag, so folder card i pairs with count node i + 1.
        val counts = compose.onAllNodesWithTag("home_folder_note_count", useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue(
            "Expected All Notes plus four rendered note counts, found ${counts.size}",
            counts.size == cardCount + 1
        )
        (0 until cardCount).forEach { index ->
            val cardBounds = compose.onAllNodesWithTag("home_folder_card").get(index).performScrollTo()
                .fetchSemanticsNode().boundsInRoot
            val countBounds = compose.onAllNodesWithTag("home_folder_note_count", useUnmergedTree = true)
                .get(index + 1).fetchSemanticsNode().boundsInRoot
            assertTrue(
                "Folder note count $index is clipped by its card: card=$cardBounds count=$countBounds",
                countBounds.top >= cardBounds.top &&
                    countBounds.bottom <= cardBounds.bottom &&
                    countBounds.left >= cardBounds.left &&
                    countBounds.right <= cardBounds.right
            )

            val textLayouts = mutableListOf<TextLayoutResult>()
            var hasTextLayoutResult = false
            compose.onAllNodesWithTag("home_folder_note_count", useUnmergedTree = true)
                .get(index + 1)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { getResults ->
                    hasTextLayoutResult = getResults(textLayouts)
                }
            assertTrue("Folder note count $index should expose a text layout result", hasTextLayoutResult)
            assertTrue("Folder note count $index should expose one text layout result", textLayouts.size == 1)
            val layout = textLayouts.single()
            assertFalse(
                "Folder note count $index is vertically truncated: text=${layout.layoutInput.text.text}, " +
                    "size=${layout.size}, lineCount=${layout.lineCount}, overflowWidth=${layout.didOverflowWidth}, " +
                    "overflowHeight=${layout.didOverflowHeight}, card=$cardBounds, count=$countBounds",
                layout.didOverflowHeight
            )
            assertFalse(
                "Folder note count $index is horizontally truncated: text=${layout.layoutInput.text.text}, " +
                    "size=${layout.size}, lineCount=${layout.lineCount}, card=$cardBounds, count=$countBounds",
                layout.didOverflowWidth
            )
        }
    }
}
