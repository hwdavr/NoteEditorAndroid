package com.example.notesapp

import com.example.notesapp.domain.notes.editor.richtext.ChecklistItem
import com.example.notesapp.domain.notes.editor.richtext.Mark
import com.example.notesapp.domain.notes.editor.richtext.MarkSet
import com.example.notesapp.domain.notes.editor.richtext.MarkSpan
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.domain.notes.editor.richtext.TextSelection
import com.example.notesapp.ui.editor.viewmodel.DraftStatus
import com.example.notesapp.ui.editor.viewmodel.EditorAccess
import com.example.notesapp.ui.editor.viewmodel.EditorUiState

// The note of the checklist frames (UI_contract.md of note-editor-checklists): fixtures checklist-ready,
// checklist-typing (one more, blank item with the cursor) and checklist-readonly.
internal const val CHECKLIST_INTRO = "Before the release:"
internal const val CHECKLIST_LONG = "Send the draft announcement to the design and support teams for review"
internal const val CHECKLIST_LAST = "Notes from Monday are in the shared folder."
private val CHECKLIST_ITEMS = listOf("Confirm the date", CHECKLIST_LONG, "Book the demo room")

internal fun checklistReady(): EditorUiState = checklistState(CHECKLIST_ITEMS).copy(canUndo = true)

internal fun checklistReadOnly(): EditorUiState =
    checklistReady().copy(access = EditorAccess.READ_ONLY, status = DraftStatus.NONE, canUndo = false)

internal fun checklistTyping(): EditorUiState {
    val state = checklistState(CHECKLIST_ITEMS + "")
    return state.copy(selection = TextSelection.cursor(state.body.items.last().start), canUndo = true)
}

private fun checklistState(items: List<String>): EditorUiState {
    val text = (listOf(CHECKLIST_INTRO) + items + CHECKLIST_LAST).joinToString("\n")
    var start = CHECKLIST_INTRO.length + 1
    val positions = items.mapIndexed { index, item ->
        ChecklistItem(start, checked = index == 0).also { start += item.length + 1 }
    }
    val bold = text.indexOf("Book")
    val marks = listOf(MarkSpan(bold, bold + "Book".length, MarkSet.of(Mark.BOLD)))
    return EditorUiState(
        loading = false,
        access = EditorAccess.EDITABLE,
        title = "Launch plan",
        body = StyledText.of(text, marks, items = positions),
        selection = TextSelection.cursor(text.length),
        status = DraftStatus.SAVED
    )
}
