package com.example.notesapp

import com.example.notesapp.domain.notes.editor.richtext.BlockType
import com.example.notesapp.domain.notes.editor.richtext.LineBlock
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.domain.notes.editor.richtext.TextSelection
import com.example.notesapp.ui.editor.viewmodel.DraftStatus
import com.example.notesapp.ui.editor.viewmodel.EditorAccess
import com.example.notesapp.ui.editor.viewmodel.EditorUiState

// The notes of the block frames (UI_contract.md of note-editor-blocks).
private class Line(
    val text: String,
    val type: BlockType? = null,
    val checked: Boolean = false,
    val open: Boolean = true
)

private val READY = listOf(
    Line("Goals", BlockType.HEADING_1),
    Line("Ship the update in January."),
    Line("Scope", BlockType.HEADING_2),
    Line("Both apps", BlockType.BULLETED),
    Line("Shared content rules for every block type on each platform", BlockType.BULLETED),
    Line("Steps", BlockType.HEADING_3),
    Line("Freeze the design", BlockType.NUMBERED),
    Line("Test on a real device", BlockType.NUMBERED),
    Line("From the review", BlockType.HEADING_4),
    Line("Keep the note as the writer left it.", BlockType.QUOTE)
)

private val MORE = listOf(
    Line("Confirm the date", BlockType.TODO, checked = true),
    Line("Book the demo room", BlockType.TODO),
    Line("Open questions", BlockType.TOGGLE),
    Line("Who writes the release notes?"),
    Line("Do we tell beta users first?"),
    Line("Last year's notes", BlockType.TOGGLE, open = false),
    Line("The store review takes about a week, so submit early.", BlockType.CALLOUT),
    Line("Small releases are easier to trust.", BlockType.QUOTE),
    Line("Said at the retro.", BlockType.QUOTE)
)

private val TYPING = listOf(
    Line("Scope", BlockType.HEADING_2),
    Line("Both apps", BlockType.BULLETED),
    Line("Shared content rules", BlockType.BULLETED),
    Line("", BlockType.BULLETED),
    Line("Notes from Monday are in the shared folder.")
)

private val READ_ONLY = listOf(
    Line("Scope", BlockType.HEADING_2),
    Line("Both apps", BlockType.BULLETED),
    Line("Freeze the design", BlockType.NUMBERED),
    Line("Book the demo room", BlockType.TODO),
    Line("Last year's notes", BlockType.TOGGLE, open = false),
    Line("The store review takes about a week, so submit early.", BlockType.CALLOUT)
)

internal fun blocksReady(): EditorUiState = blocksState(READY)

internal fun blocksMore(): EditorUiState = blocksState(MORE)

internal fun blocksTyping(): EditorUiState {
    val state = blocksState(TYPING)
    return state.copy(selection = TextSelection.cursor(state.body.blocks.last().start))
}

internal fun blocksReadOnly(): EditorUiState =
    blocksState(READ_ONLY).copy(access = EditorAccess.READ_ONLY, status = DraftStatus.NONE, canUndo = false)

private fun blocksState(lines: List<Line>): EditorUiState {
    val text = lines.joinToString("\n") { it.text }
    var start = 0
    val blocks = lines.mapNotNull { line ->
        val block = line.type?.let { LineBlock(start, line.checked, it, line.open) }
        start += line.text.length + 1
        block
    }
    return EditorUiState(
        loading = false,
        access = EditorAccess.EDITABLE,
        title = "Launch plan",
        body = StyledText.of(text, emptyList(), blocks = blocks),
        selection = TextSelection.cursor(text.length),
        status = DraftStatus.SAVED,
        canUndo = true
    )
}
