package com.example.notesapp

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import com.example.notesapp.domain.notes.model.CollectionItemType
import com.example.notesapp.ui.items.screen.ItemActions
import com.example.notesapp.ui.items.screen.ItemActionsHost
import com.example.notesapp.ui.items.viewmodel.DestinationUi
import com.example.notesapp.ui.items.viewmodel.ItemActionsUiState
import com.example.notesapp.ui.items.viewmodel.ItemTarget
import com.example.notesapp.ui.items.viewmodel.MoveUi
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
class MoveScreenLongTreeTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    @Test
    fun lastFolderOfALongTreeScrollsFullyAboveTheFailureMessage() {
        val destinations = (1..30).map {
            DestinationUi("f$it", "Folder $it", 0, root = false, current = false)
        }
        val move = MoveUi(
            ItemTarget("note", CollectionItemType.NOTE, "Note", 1, false, null),
            destinations = destinations,
            loading = false,
            hasSelection = true,
            selectedParentId = "f1",
            failed = true
        )
        compose.setContent { ItemActionsHost(ItemActionsUiState(move = move), ItemActions()) }

        compose.onNode(hasScrollToNodeAction() and hasAnyAncestor(hasTestTag("move_screen")))
            .performScrollToNode(hasText("Folder 30"))

        val last = compose.onNodeWithText("Folder 30").assertIsDisplayed().fetchSemanticsNode()
        val error = compose.onNodeWithTag("move_error").assertIsDisplayed().fetchSemanticsNode()
        assertTrue(last.boundsInRoot.bottom <= error.boundsInRoot.top)
        assertTrue(last.boundsInRoot.height >= 48f)
    }
}
