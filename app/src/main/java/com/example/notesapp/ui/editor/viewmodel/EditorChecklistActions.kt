package com.example.notesapp.ui.editor.viewmodel

import com.example.notesapp.domain.notes.editor.richtext.BlockType
import com.example.notesapp.domain.notes.editor.richtext.StyledEdit
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.domain.notes.editor.richtext.TextSelection
import com.example.notesapp.domain.notes.editor.richtext.endBlock
import com.example.notesapp.domain.notes.editor.richtext.endBlockAtStart
import com.example.notesapp.domain.notes.editor.richtext.outOfHiddenLines
import com.example.notesapp.domain.notes.editor.richtext.revealInstead
import com.example.notesapp.domain.notes.editor.richtext.toggleChecklist
import com.example.notesapp.domain.notes.editor.richtext.toggleOpen
import com.example.notesapp.domain.notes.editor.richtext.toggleTick
import com.example.notesapp.domain.notes.editor.richtext.withBlockType

/** Changes to the types of lines and to checklist items, kept separate from the editor's broader state model. */
internal class EditorChecklistActions(
    private val current: () -> EditorUiState,
    private val accepting: () -> Boolean,
    private val update: (EditorUiState) -> Unit,
    // One history step that leaves the text, the selection and the field as they are.
    private val apply: (EditorUiState, StyledText) -> Unit,
    // One history step after which the field shows the model's text again.
    private val commit: (EditorUiState, StyledEdit) -> Unit
) {
    // The Checklist tool: the touched lines become items, or plain lines when all of them are items.
    fun toggle() {
        val state = current()
        if (accepting()) apply(state, state.body.toggleChecklist(state.selection))
    }

    fun showPanel(open: Boolean) = update(current().copy(blocksPanelOpen = open))

    // A tile of the blocks panel: every touched line takes the type, or becomes body text, and the panel closes.
    fun setType(type: BlockType?) {
        val state = current()
        if (accepting()) apply(state, state.body.withBlockType(state.selection, type))
        showPanel(false)
    }

    // A toggle's arrow. A note that cannot be changed opens and closes on screen only. The cursor leaves lines that
    // are about to be hidden.
    fun toggleOpen(lineStart: Int) {
        val state = current()
        val body = state.body.toggleOpen(lineStart)
        val selection = body.outOfHiddenLines(state.selection)
        val moved = state.copy(selection = selection)
        when {
            !accepting() -> update(moved.copy(body = body))
            selection == state.selection -> apply(state, body)
            else -> commit(state, StyledEdit(body, selection, state.typingOverride))
        }
    }

    // An edit that would delete or join hidden text opens the toggle and is not made.
    fun revealInstead(text: String, selection: TextSelection) =
        showInstead { it.body.revealInstead(it.selection, text, selection) }

    fun tick(lineStart: Int) {
        val state = current()
        if (accepting()) apply(state, state.body.toggleTick(lineStart))
    }

    // Backspace before the note's first character, which changes no text. False when there was no item to end.
    fun backspaceAtStart(): Boolean {
        val state = current()
        val ended = state.body.endBlockAtStart(state.selection)?.takeIf { accepting() } ?: return false
        apply(state, ended)
        return true
    }

    // Enter in a blank item, or Backspace at an item's start: the item ends and the typed change is not made.
    fun endBlock(text: String, selection: TextSelection) =
        showInstead { it.body.endBlock(it.selection, text, selection) }

    // Shows another body in place of a typed change, which is not made. False when there is none.
    private fun showInstead(change: (EditorUiState) -> StyledText?): Boolean {
        val state = current()
        val body = change(state) ?: return false
        commit(state, StyledEdit(body, state.selection, state.typingOverride))
        return true
    }
}
