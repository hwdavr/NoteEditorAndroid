package com.example.notesapp.ui.editor.screen

import com.example.notesapp.domain.notes.editor.richtext.BlockType
import com.example.notesapp.domain.notes.editor.richtext.FormulaImage
import com.example.notesapp.domain.notes.editor.richtext.Mark
import com.example.notesapp.domain.notes.editor.richtext.TextSelection
import com.example.notesapp.domain.notes.model.NoteTitle

internal data class EditorCallbacks(
    val title: (String) -> Unit,
    // The body field's text and selection after each change the user makes.
    val body: (String, TextSelection) -> Unit,
    val back: () -> Unit,
    val more: () -> Unit,
    val dismissMore: () -> Unit,
    val manage: (EditorManage) -> Unit = {},
    val retryLoad: () -> Unit,
    val retryLeave: () -> Unit,
    val discard: () -> Unit,
    val recover: (EditorRecovery) -> Unit = {},
    val toggleMark: (Mark) -> Unit = {},
    val clearFormatting: () -> Unit = {},
    val formatRow: (Boolean) -> Unit = {},
    val history: (Boolean) -> Unit = {},
    val paste: (String, TextSelection) -> Unit = body,
    val formulaOpen: (Int?) -> Unit = {},
    val formulaSource: (String) -> Unit = {},
    val formulaCancel: () -> Unit = {},
    val formulaConfirm: () -> Unit = {},
    val formulaRender: suspend (String, Float) -> FormulaImage? = { _, _ -> null },
    val pickLink: () -> Unit = {},
    val openLink: (String) -> Unit = {},
    val removeLink: () -> Unit = {},
    val dismissLinkNotice: () -> Unit = {},
    val checklist: () -> Unit = {},
    // Ticks or unticks the item whose line starts at the offset.
    val tick: (Int) -> Unit = {},
    // Backspace before the first character; true when it ended an item.
    val backspaceAtStart: () -> Boolean = { false },
    val blocksPanel: (Boolean) -> Unit = {},
    // Null is body text.
    val blockType: (BlockType?) -> Unit = {},
    // Opens or closes the toggle whose line starts at the offset.
    val toggleOpen: (Int) -> Unit = {}
)

// The choices offered after a failed save or a conflict.
internal enum class EditorRecovery { RETRY_SAVE, LEAVE, VIEW_DRAFT, VIEW_LATEST }

// The More rows that can run.
internal enum class EditorManage { FAVORITE, MOVE, RENAME, ARCHIVE }

internal data class LinkPickerCallbacks(
    val back: () -> Unit,
    val search: (String) -> Unit,
    val retry: () -> Unit,
    val pick: (NoteTitle) -> Unit
)

// Where a link leads out of the editor: to the picker, or to the note it names.
data class EditorLinkRoutes(val pick: () -> Unit, val open: (String) -> Unit)
