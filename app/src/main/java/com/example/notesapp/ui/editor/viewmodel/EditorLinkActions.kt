package com.example.notesapp.ui.editor.viewmodel

import android.util.Log
import com.example.notesapp.domain.notes.editor.EditorNoteLoadException
import com.example.notesapp.domain.notes.editor.EditorNoteLoadFailure
import com.example.notesapp.domain.notes.editor.richtext.StyledEdit
import com.example.notesapp.domain.notes.editor.richtext.canLink
import com.example.notesapp.domain.notes.editor.richtext.insertLink
import com.example.notesapp.domain.notes.editor.richtext.removeLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

private const val TAG = "NotesApp/EditorLinks"

// Why a link's target did not open: it can no longer be opened, or it could not be checked.
enum class LinkNotice { UNAVAILABLE, UNREACHABLE }

/** Changes to and use of note links, kept separate from the editor's broader state model. */
internal class EditorLinkActions(
    private val current: () -> EditorUiState,
    private val update: (EditorUiState) -> Unit,
    private val accepting: () -> Boolean,
    private val commit: (EditorUiState, StyledEdit) -> Unit,
    // Fails with [EditorNoteLoadException] when the target cannot be opened.
    private val load: suspend (String) -> Unit,
    private val scope: CoroutineScope
) {
    private val targets = Channel<String>(Channel.BUFFERED)

    // The targets confirmed to open, one per request.
    val opened = targets.receiveAsFlow()
    private var checking = false

    // The note picked in the link picker: the selected text becomes its link, or [title] is inserted as one.
    fun insert(targetId: String, title: String) {
        val state = current()
        if (!accepting() || !state.body.canLink(state.selection)) return
        commit(state, state.body.insertLink(state.selection, title, targetId))
    }

    // The label and its marks stay; only the link goes.
    fun remove() {
        val state = current()
        val link = state.linkAtCursor ?: return
        if (!accepting()) return
        commit(state, StyledEdit(state.body.removeLink(link.start), state.selection, null))
    }

    // A target is checked before leaving the note, so a lost one is reported where the link is.
    fun open(targetId: String) {
        if (checking) return
        checking = true
        scope.launch {
            try {
                load(targetId)
                targets.send(targetId)
            } catch (error: EditorNoteLoadException) {
                report(error.failure)
            } finally {
                checking = false
            }
        }
    }

    fun dismissNotice() = update(current().copy(linkNotice = null))

    private fun report(failure: EditorNoteLoadFailure) {
        Log.w(TAG, "Unable to open a linked note: $failure")
        val notice = when (failure) {
            EditorNoteLoadFailure.NOT_FOUND -> LinkNotice.UNAVAILABLE
            EditorNoteLoadFailure.UNAVAILABLE, EditorNoteLoadFailure.SESSION_UNAVAILABLE -> LinkNotice.UNREACHABLE
            // The session changed: the app is already leaving this account's screens.
            EditorNoteLoadFailure.SESSION_CHANGED -> return
        }
        update(current().copy(linkNotice = notice))
    }
}
