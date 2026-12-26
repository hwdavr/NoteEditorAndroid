package com.example.notesapp.ui.editor.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.platform.LocalTextInputService
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TextInputService
import com.example.notesapp.ui.editor.viewmodel.EditorUiState

/** Whether a field holds one part of a note with code, and whether it can be changed. */
internal class FieldEdge(val isPart: Boolean, val editable: Boolean)

/**
 * A delete before a field's first character or after its last changes nothing in the field, yet may end a typed line or
 * remove a blank one beside a block. [input] hears the keyboard's request and [handles] a hardware key's.
 */
internal class FieldEdges(
    val input: TextInputService?,
    private val atStart: () -> Boolean,
    private val atEnd: () -> Boolean
) {
    fun handles(event: KeyEvent): Boolean = isBackspaceDown(event) && atStart() || isForwardDeleteDown(event) && atEnd()
}

@Composable
internal fun rememberFieldEdges(
    state: EditorUiState,
    callbacks: EditorCallbacks,
    word: UnfinishedWord,
    edge: FieldEdge,
    field: () -> TextFieldValue
): FieldEdges {
    // Backspace before the first character changes no text; it may still end the item the note starts with.
    val atStart by rememberUpdatedState {
        // A part of a note with code may also lose the blank line before it, which the model decides.
        val item = edge.isPart || state.body.blocks.firstOrNull()?.start == 0
        val here = edge.editable && field().selection == TextRange.Zero && item
        // A keyboard marks the word after the cursor as unfinished; the note gets that word before its item ends.
        if (here) word.handOver()
        here && callbacks.backspaceAtStart()
    }
    val atEnd by rememberUpdatedState {
        val here = edge.isPart && edge.editable && field().selection == TextRange(field().text.length)
        if (here) word.handOver()
        here && callbacks.deleteForwardAtEnd()
    }
    val platform = LocalTextInputService.current
    return remember(platform) {
        val input = platform?.let { EditorBackspaceInput(it, { atEnd() }) { atStart() } }
        FieldEdges(input, { atStart() }, { atEnd() })
    }
}
