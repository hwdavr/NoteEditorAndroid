package com.example.notesapp.ui.editor.viewmodel

import com.example.notesapp.domain.notes.editor.richtext.StyledEdit
import com.example.notesapp.domain.notes.editor.richtext.canLink
import com.example.notesapp.domain.notes.editor.richtext.insertLink

/** Changes to note links, kept separate from the editor's broader state model. */
internal class EditorLinkActions(
    private val current: () -> EditorUiState,
    private val accepting: () -> Boolean,
    private val commit: (EditorUiState, StyledEdit) -> Unit
) {
    // The note picked in the link picker: the selected text becomes its link, or [title] is inserted as one.
    fun insert(targetId: String, title: String) {
        val state = current()
        if (!accepting() || !state.body.canLink(state.selection)) return
        commit(state, state.body.insertLink(state.selection, title, targetId))
    }
}
