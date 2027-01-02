package com.example.notesapp

import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.notesapp.domain.notes.editor.bookmark.BookmarkDetails
import com.example.notesapp.domain.notes.editor.richtext.CodeRange
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.domain.notes.editor.richtext.TextSelection
import com.example.notesapp.ui.editor.screen.BookmarkCallbacks
import com.example.notesapp.ui.editor.screen.EditorScreenContent
import com.example.notesapp.ui.editor.viewmodel.BookmarkPrompt
import com.example.notesapp.ui.editor.viewmodel.BookmarkSession
import com.example.notesapp.ui.editor.viewmodel.EditorAccess
import com.example.notesapp.ui.editor.viewmodel.EditorUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val SITE = "https://example.com/guide"

// TC-US-1-06: the bookmark card, sheets and dialogs of the shipped editor screen.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditorBookmarkScreenTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    private val calls = mutableListOf<String>()

    private fun card(details: BookmarkDetails = BookmarkDetails("Guide", "A short guide")) = blocksReady().copy(
        body = StyledText.of(
            "Before\n$SITE",
            emptyList(),
            codes = listOf(CodeRange("b1", 7, 7 + SITE.length, null, bookmark = details))
        ),
        selection = TextSelection.cursor(0)
    )

    private fun show(state: EditorUiState) {
        val callbacks = NO_OP.copy(
            blocksPanel = { calls += "panel:$it" },
            bookmark = BookmarkCallbacks(
                add = { calls += "add:$it" },
                cancel = { calls += "cancel" },
                save = { calls += "save" },
                open = { calls += "open:$it" },
                actions = { calls += "actions:$it" },
                edit = { calls += "edit:$it" },
                delete = { calls += "delete:$it" },
                confirmDelete = { calls += "confirmDelete" },
                dismissPrompt = { calls += "dismiss" }
            )
        )
        compose.setContent { EditorScreenContent(state, callbacks) }
        compose.waitForIdle()
    }

    // state:bookmark-card-saved web-bookmarks#AC-010 web-bookmarks#AC-019
    @Test
    fun aCardShowsTitleDescriptionAndAddressAndATapOpensIt() {
        show(card())

        compose.onNodeWithTag("bookmark_title", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("A short guide", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText(SITE, useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("bookmark_block")
            .assert(hasContentDescription("\u2068Guide\u2069, \u2068A short guide\u2069, \u2068$SITE\u2069"))
            .assertHasClickAction()
            .performClick()
        compose.onNodeWithTag("bookmark_more", useUnmergedTree = true).performClick()

        assertEquals(listOf("open:b1", "actions:b1"), calls)
    }

    // state:bookmark-card-saved web-bookmarks#AC-019
    @Test
    fun anEmptyDescriptionLeavesNoRow() {
        show(card(BookmarkDetails("example.com", "")))

        compose.onNodeWithTag("bookmark_description", useUnmergedTree = true).assertDoesNotExist()
    }

    // state:bookmark-address-ready web-bookmarks#AC-018 note-editor#AC-188
    @Test
    fun theAddressSheetSavesOnlyAValidAddressAndCancelsOut() {
        show(blocksReady().copy(bookmarkSession = BookmarkSession(null, "not an address", null)))

        compose.onNodeWithTag("bookmark_validation").assertIsDisplayed()
        compose.onNodeWithTag("bookmark_save").assertIsNotEnabled()
        compose.onNodeWithTag("bookmark_cancel").performClick()

        assertEquals(listOf("cancel"), calls)
    }

    // state:bookmark-address-ready web-bookmarks#AC-002
    @Test
    fun aValidAddressEnablesSave() {
        show(blocksReady().copy(bookmarkSession = BookmarkSession(null, SITE, null)))

        compose.onNodeWithTag("bookmark_validation").assertDoesNotExist()
        compose.onNodeWithTag("bookmark_save").assertIsEnabled().performClick()

        assertEquals(listOf("save"), calls)
    }

    // state:bookmark-actions web-bookmarks#AC-012
    @Test
    fun theActionsSheetOffersEditAndDelete() {
        show(card().copy(bookmarkPrompt = BookmarkPrompt.Actions("b1")))

        compose.onNodeWithTag("bookmark_action_edit").performClick()
        compose.onNodeWithTag("bookmark_action_delete").performClick()

        assertEquals(listOf("edit:b1", "delete:b1"), calls)
    }

    // state:bookmark-delete-confirm web-bookmarks#AC-012
    @Test
    fun deletingIsConfirmedOrKept() {
        show(card().copy(bookmarkPrompt = BookmarkPrompt.ConfirmDelete("b1")))

        compose.onNodeWithTag("bookmark_delete_cancel").performClick()
        compose.onNodeWithTag("bookmark_delete_confirm").performClick()

        assertEquals(listOf("dismiss", "confirmDelete"), calls)
    }

    // state:bookmark-browser-error web-bookmarks#AC-011
    @Test
    fun aBrowserFailureSaysSo() {
        show(card().copy(bookmarkPrompt = BookmarkPrompt.BrowserError))

        compose.onNodeWithTag("bookmark_browser_error").assertIsDisplayed()
        compose.onNodeWithTag("bookmark_browser_error_ok").performClick()

        assertEquals(listOf("dismiss"), calls)
    }

    // state:bookmark-card-readonly web-bookmarks#AC-010 note-editor#AC-029 note-editor#AC-163
    @Test
    fun aReadOnlyCardOpensAndOffersNoChange() {
        show(card().copy(access = EditorAccess.READ_ONLY, canUndo = false))

        compose.onNodeWithTag("bookmark_more", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("editor_tool_add").assertIsNotEnabled()
        compose.onNodeWithTag("bookmark_block").performClick()

        assertEquals(listOf("open:b1"), calls)
    }

    // state:bookmark-unavailable web-bookmarks#AC-024 note-editor#AC-028
    @Test
    fun aBookmarkThatCannotBeKeptIsAPlaceholderThatOpensNothing() {
        show(card(BookmarkDetails.UNAVAILABLE).copy(access = EditorAccess.UNSUPPORTED, canUndo = false))

        compose.onNodeWithTag("bookmark_unavailable").assertIsDisplayed()
        compose.onNodeWithTag("bookmark_block").assertDoesNotExist()
    }
}
