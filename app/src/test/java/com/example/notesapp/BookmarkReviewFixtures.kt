package com.example.notesapp

import com.example.notesapp.domain.notes.editor.bookmark.BookmarkDetails
import com.example.notesapp.domain.notes.editor.richtext.CodeRange
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.domain.notes.editor.richtext.TextSelection
import com.example.notesapp.ui.editor.viewmodel.BookmarkPrompt
import com.example.notesapp.ui.editor.viewmodel.BookmarkSession
import com.example.notesapp.ui.editor.viewmodel.ConflictUi
import com.example.notesapp.ui.editor.viewmodel.ConflictView
import com.example.notesapp.ui.editor.viewmodel.DraftStatus
import com.example.notesapp.ui.editor.viewmodel.EditorAccess
import com.example.notesapp.ui.editor.viewmodel.EditorUiState

// The note of the bookmark frames (UI_contract.md of web-bookmarks) and each state's deterministic values.
internal const val REVIEW_BOOKMARK_ADDRESS = "https://guide.example/field-notes"
private const val BOOKMARK_NOTE_TITLE = "Field journal"
private const val BOOKMARK_LEAD = "Reference for our next field visit."
private const val BOOKMARK_TAIL = "Add trail conditions below."
private val BOOKMARK_DETAILS = BookmarkDetails("Field notes", "A short guide to recording observations outdoors.")

private fun note(body: StyledText) = EditorUiState(
    loading = false,
    access = EditorAccess.EDITABLE,
    title = BOOKMARK_NOTE_TITLE,
    body = body,
    selection = TextSelection.cursor(BOOKMARK_LEAD.length),
    canUndo = true
)

private fun plainNote() = note(StyledText.plain("$BOOKMARK_LEAD\n$BOOKMARK_TAIL"))

private fun cardNote(details: BookmarkDetails = BOOKMARK_DETAILS): EditorUiState {
    val start = BOOKMARK_LEAD.length + 1
    val card = CodeRange("b1", start, start + REVIEW_BOOKMARK_ADDRESS.length, null, bookmark = details)
    return note(
        StyledText.of("$BOOKMARK_LEAD\n$REVIEW_BOOKMARK_ADDRESS\n$BOOKMARK_TAIL", emptyList(), codes = listOf(card))
    )
}

private fun adding(draft: String, lookingUp: Boolean = false) =
    plainNote().copy(bookmarkSession = BookmarkSession(null, draft, BOOKMARK_LEAD.length, lookingUp))

internal fun bookmarkReviewState(id: String): EditorUiState = when (id) {
    "bookmark-panel" -> plainNote().copy(blocksPanelOpen = true)
    "bookmark-add-empty-keyboard" -> adding("")
    "bookmark-address-invalid-keyboard" -> adding("guide.example/field-notes")
    "bookmark-address-ready" -> adding(REVIEW_BOOKMARK_ADDRESS)
    "bookmark-preview" -> adding(REVIEW_BOOKMARK_ADDRESS, lookingUp = true)
    "bookmark-card-saved", "bookmark-title-keyboard", "bookmark-body-keyboard" ->
        if (id == "bookmark-card-saved") cardNote() else cardNote().copy(status = DraftStatus.SAVED)
    "bookmark-actions" -> cardNote().copy(bookmarkPrompt = BookmarkPrompt.Actions("b1"))
    "bookmark-delete" -> cardNote().copy(bookmarkPrompt = BookmarkPrompt.ConfirmDelete("b1"))
    "bookmark-readonly" -> cardNote().copy(access = EditorAccess.READ_ONLY, canUndo = false)
    "bookmark-browser-error" -> cardNote().copy(bookmarkPrompt = BookmarkPrompt.BrowserError)
    "bookmark-unsupported" ->
        cardNote(BookmarkDetails.UNAVAILABLE).copy(access = EditorAccess.UNSUPPORTED, canUndo = false)
    "bookmark-save-error" -> cardNote().copy(saveError = true, status = DraftStatus.SAVED)
    "bookmark-conflict" -> cardNote().let {
        it.copy(conflict = ConflictUi(ConflictView.DRAFT, BOOKMARK_NOTE_TITLE, it.body))
    }
    else -> error("Unknown bookmark review state $id")
}
