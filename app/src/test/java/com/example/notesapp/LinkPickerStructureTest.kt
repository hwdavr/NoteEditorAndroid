package com.example.notesapp

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.example.notesapp.domain.notes.model.NoteTitle
import com.example.notesapp.ui.editor.screen.LinkPickerCallbacks
import com.example.notesapp.ui.editor.screen.LinkPickerScreenContent
import com.example.notesapp.ui.editor.viewmodel.LinkCandidates
import com.example.notesapp.ui.editor.viewmodel.LinkPickerUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private const val CENTER_TOLERANCE_DP = 12f

@RunWith(RobolectricTestRunner::class)
class LinkPickerStructureTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    private val picked = mutableListOf<String>()
    private val queries = mutableListOf<String>()
    private var backs = 0
    private var retries = 0
    private val notes = listOf(NoteTitle("a", "Release plan", "Freeze on Friday"), NoteTitle("b", null, null))

    private fun show(candidates: LinkCandidates, query: String = "") = compose.setContent {
        LinkPickerScreenContent(
            LinkPickerUiState(query, candidates),
            "Meeting notes",
            LinkPickerCallbacks(
                back = { backs++ },
                search = { queries += it },
                retry = { retries++ },
                pick = { picked += it.id }
            )
        )
    }

    private fun count(tag: String) = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().size

    // state:link-picker-results note-editor#AC-124 note-editor#AC-127 note-editor#AC-131
    @Test
    fun resultsShowACardPerNoteAndBackLeaves() {
        show(LinkCandidates.Ready(notes, none = false))

        compose.onNodeWithText("Link to note").assertIsDisplayed()
        compose.onNodeWithText("Meeting notes").assertIsDisplayed()
        compose.onNodeWithText("Untitled note").assertIsDisplayed()
        assertEquals(2, count("link_picker_note"))
        assertEquals(1, count("link_picker_note_preview"))
        compose.onAllNodesWithTag("link_picker_note")[0].performClick()
        compose.onNodeWithTag("link_picker_back").performClick()
        assertEquals(listOf("a"), picked)
        assertEquals(1, backs)
    }

    // state:link-picker-search-keyboard note-editor#AC-125
    @Test
    fun typingSearchesAndAQueryCanBeCleared() {
        show(LinkCandidates.Ready(notes.take(1), none = false), "plan")

        compose.onNodeWithTag("link_picker_search").performTextInput("s")
        compose.onNodeWithTag("link_picker_search_clear", useUnmergedTree = true).performClick()

        assertEquals("", queries.last())
        assertEquals(2, queries.size)
    }

    // state:link-picker-no-matches note-editor#AC-125
    @Test
    fun noMatchesSaysSo() {
        show(LinkCandidates.Ready(emptyList(), none = false), "zebra")

        compose.onNodeWithText("No matching notes").assertIsDisplayed()
    }

    // state:link-picker-loading note-editor#AC-126
    @Test
    fun loadingShowsProgress() {
        show(LinkCandidates.Loading)

        compose.onNodeWithTag("link_picker_loading").assertIsDisplayed()
        compose.onNodeWithText("Loading notes…").assertIsDisplayed()
    }

    // state:link-picker-empty note-editor#AC-126
    @Test
    fun anAccountWithNoOtherNoteSaysSo() {
        show(LinkCandidates.Ready(emptyList(), none = true))

        compose.onNodeWithText("No notes to link to yet").assertIsDisplayed()
        val screen = compose.onNodeWithTag("link_picker_screen").getUnclippedBoundsInRoot()
        val search = compose.onNodeWithTag("link_picker_search").getUnclippedBoundsInRoot()
        val message = compose.onNodeWithTag("link_picker_message").getUnclippedBoundsInRoot()
        val middle = (search.bottom + screen.bottom) / 2
        assertEquals(middle.value, ((message.top + message.bottom) / 2).value, CENTER_TOLERANCE_DP)
    }

    // state:link-picker-failed note-editor#AC-126
    @Test
    fun aFailedLoadOffersRetry() {
        show(LinkCandidates.Failed)

        compose.onNodeWithText("Couldn’t load notes. Check your connection and try again.").assertIsDisplayed()
        compose.onNodeWithTag("link_picker_retry").performClick()
        assertEquals(1, retries)
    }
}
