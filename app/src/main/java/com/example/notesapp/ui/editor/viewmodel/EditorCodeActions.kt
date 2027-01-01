package com.example.notesapp.ui.editor.viewmodel

import com.example.notesapp.domain.notes.editor.MermaidTemplate
import com.example.notesapp.domain.notes.editor.highlight.CodeLanguage
import com.example.notesapp.domain.notes.editor.richtext.BodyPart
import com.example.notesapp.domain.notes.editor.richtext.StyledEdit
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.domain.notes.editor.richtext.TextSelection
import com.example.notesapp.domain.notes.editor.richtext.backspaceAtPartStart
import com.example.notesapp.domain.notes.editor.richtext.bodyLineAfter
import com.example.notesapp.domain.notes.editor.richtext.bodyLineBefore
import com.example.notesapp.domain.notes.editor.richtext.codeText
import com.example.notesapp.domain.notes.editor.richtext.deleteForwardAtPartEnd
import com.example.notesapp.domain.notes.editor.richtext.insertCodeBlock
import com.example.notesapp.domain.notes.editor.richtext.partAt
import com.example.notesapp.domain.notes.editor.richtext.parts
import com.example.notesapp.domain.notes.editor.richtext.removeCodeBlock
import com.example.notesapp.domain.notes.editor.richtext.withBlockSource
import com.example.notesapp.domain.notes.editor.richtext.withCodeLanguage
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val COPIED_MILLIS = 2_000L

/** Where the cursor is to move; [openKeyboard] also asks for it when no body field has focus. */
data class FocusRequest(val partId: String, val openKeyboard: Boolean)

/** A starter the user chose for the diagram [blockId], not applied yet. */
data class PendingTemplate(val blockId: String, val template: MermaidTemplate)

/** How code blocks change the body. */
internal class BodyChanges(
    // The whole body's text and selection after a change the user made.
    val type: (String, TextSelection, Boolean) -> Unit,
    // A change the model makes to the text: the fields are reset.
    val commit: (EditorUiState, StyledEdit) -> Unit,
    // A change to how the body looks and not to its text: one step of history, with the fields left as they are.
    val restyle: (EditorUiState, StyledText) -> Unit
)

/**
 * Code and diagram blocks. A note that holds one is edited one part at a time, each text run and each block in its own field, so
 * what a field reports is relative to its part.
 */
internal class EditorCodeActions(
    private val current: () -> EditorUiState,
    private val update: (EditorUiState) -> Unit,
    private val accepting: () -> Boolean,
    private val changes: BodyChanges,
    private val scope: CoroutineScope
) {
    private var copied: Job? = null

    private fun part(id: String): BodyPart? = current().body.parts.firstOrNull { it.id == id }

    /** The offset in the whole body of an offset in a part; null when the part is gone. */
    fun offsetIn(partId: String, offset: Int): Int? = part(partId)?.let { it.start + offset }

    /** The field of a part has this text and selection; the rest of the body is as it was. */
    fun partChanged(partId: String, text: String, selection: TextSelection, pasted: Boolean) {
        val part = part(partId)?.takeIf { accepting() } ?: return
        val state = current()
        // A change can arrive before the field has said that the cursor is in it.
        if (!part.holds(state.selection.low) || state.selection.high > part.end) {
            update(state.copy(selection = TextSelection.cursor(minOf(part.start + selection.start, part.end))))
        }
        val moved = TextSelection(part.start + selection.start, part.start + selection.end)
        changes.type(state.body.text.replaceRange(part.start, part.end, text), moved, pasted)
    }

    /** The cursor or selection of a part's field moved. */
    fun partSelected(partId: String, selection: TextSelection) {
        val part = part(partId) ?: return
        val length = part.end - part.start
        val moved = TextSelection(
            part.start + selection.start.coerceAtMost(length),
            part.start + selection.end.coerceAtMost(length)
        )
        changes.type(current().body.text, moved, false)
    }

    /** The Code or Mermaid tile: the new block takes the cursor, with the keyboard shown. */
    fun insert(diagram: Boolean) {
        val state = current()
        if (accepting()) {
            val id = UUID.randomUUID().toString()
            changes.commit(state, state.body.insertCodeBlock(state.selection, id, diagram))
            moveFocus(true)
        }
        update(current().copy(blocksPanelOpen = false))
    }

    fun remove(id: String) {
        update(current().copy(codeSheet = null))
        val state = current()
        state.body.removeCodeBlock(id)?.takeIf { accepting() }?.let { changes.commit(state, it) }
    }

    /** A tap on the empty space above or below a block where no text line is. */
    fun startBodyLine(id: String, above: Boolean) {
        val state = current()
        val edit = if (above) state.body.bodyLineBefore(id) else state.body.bodyLineAfter(id)
        if (edit == null || !accepting()) return
        changes.commit(state, edit)
        moveFocus(true)
    }

    /** Backspace before a part's first character; true when it did something in place of the field. */
    fun backspaceAtStart(partId: String): Boolean = atPart(partId) { it.body.backspaceAtPartStart(it.selection) }

    /** Forward Delete at a part's end; true when it did something in place of the field. */
    fun deleteForwardAtEnd(partId: String): Boolean = atPart(partId) { it.body.deleteForwardAtPartEnd(it.selection) }

    private fun atPart(partId: String, change: (EditorUiState) -> StyledEdit?): Boolean {
        val state = current()
        val held = part(partId)?.holds(state.selection.start) == true
        val edit = if (held && accepting()) change(state) else null
        if (edit == null) return false
        changes.commit(state, edit)
        moveFocus(false)
        return true
    }

    fun moveFocus(openKeyboard: Boolean) {
        val state = current()
        val part = state.body.partAt(state.selection.start) ?: return
        // A cursor that moves into a diagram shows its source, which is where the field is.
        val diagrams = state.diagrams.copy(chosen = state.diagrams.chosen - part.id)
        update(state.copy(focusRequest = FocusRequest(part.id, openKeyboard), diagrams = diagrams))
    }

    fun focusMoved() = update(current().copy(focusRequest = null))

    /** A starter the user chose. It replaces an empty or starter source at once and any other only once confirmed. */
    fun chooseTemplate(id: String, template: MermaidTemplate) {
        val body = current().body
        val block = body.codes.firstOrNull { it.id == id && it.diagram }?.takeIf { accepting() } ?: return
        if (MermaidTemplate.replaceableWithoutAsking(body.codeText(block))) {
            replaceSource(id, template)
        } else {
            update(current().copy(pendingTemplate = PendingTemplate(id, template)))
        }
    }

    fun confirmTemplate() {
        val pending = current().pendingTemplate ?: return
        update(current().copy(pendingTemplate = null))
        replaceSource(pending.blockId, pending.template)
    }

    fun cancelTemplate() = update(current().copy(pendingTemplate = null))

    private fun replaceSource(id: String, template: MermaidTemplate) {
        val state = current()
        state.body.withBlockSource(id, template.source)?.takeIf { accepting() }?.let { changes.commit(state, it) }
    }

    fun showOptions(id: String) = update(current().copy(codeSheet = id))

    fun dismissOptions() = update(current().copy(codeSheet = null))

    /** Opens the language list of block [id]; null closes it. */
    fun languages(id: String?) {
        update(current().copy(languageSheet = id))
    }

    /** The language the user picked for a block; choosing the one it has changes nothing. */
    fun chooseLanguage(id: String, language: CodeLanguage) {
        update(current().copy(languageSheet = null))
        val state = current()
        state.body.withCodeLanguage(id, language.stored)?.takeIf { accepting() }?.let { changes.restyle(state, it) }
    }

    /** The code reached the clipboard: its card says so for a moment. */
    fun copied(id: String) {
        update(current().copy(codeSheet = null, copiedBlock = id))
        copied?.cancel()
        copied = scope.launch {
            delay(COPIED_MILLIS)
            update(current().copy(copiedBlock = null))
        }
    }
}
