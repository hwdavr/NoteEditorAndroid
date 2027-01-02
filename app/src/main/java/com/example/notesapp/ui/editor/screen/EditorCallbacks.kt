package com.example.notesapp.ui.editor.screen

import com.example.notesapp.domain.notes.editor.MermaidTemplate
import com.example.notesapp.domain.notes.editor.highlight.CodeLanguage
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
    val toggleOpen: (Int) -> Unit = {},
    // Forward Delete after the last character; true when it did something in place of the field.
    val deleteForwardAtEnd: () -> Boolean = { false },
    val code: CodeCallbacks = CodeCallbacks(),
    val bookmark: BookmarkCallbacks = BookmarkCallbacks()
)

// Web bookmarks: each call names its block by identity.
internal data class BookmarkCallbacks(
    // True when a body field had focus, so the bookmark goes after its block.
    val add: (Boolean) -> Unit = {},
    val draft: (String) -> Unit = {},
    val cancel: () -> Unit = {},
    val save: () -> Unit = {},
    val open: (String) -> Unit = {},
    val actions: (String) -> Unit = {},
    val edit: (String) -> Unit = {},
    val delete: (String) -> Unit = {},
    val confirmDelete: () -> Unit = {},
    val dismissPrompt: () -> Unit = {}
)

// What a note with code adds: each call names the part or block it comes from, with offsets from the part's start.
internal data class CodeCallbacks(
    val changed: (String, String, TextSelection, Boolean) -> Unit = { _, _, _, _ -> },
    val selected: (String, TextSelection) -> Unit = { _, _ -> },
    // True for a Mermaid diagram.
    val insert: (Boolean) -> Unit = {},
    val diagram: DiagramCallbacks = DiagramCallbacks(),
    val remove: (String) -> Unit = {},
    // True for the empty space above the block.
    val bodyLine: (String, Boolean) -> Unit = { _, _ -> },
    val backspaceAtStart: (String) -> Boolean = { false },
    val deleteForwardAtEnd: (String) -> Boolean = { false },
    val showOptions: (String) -> Unit = {},
    val dismissOptions: () -> Unit = {},
    val copied: (String) -> Unit = {},
    val focusMoved: () -> Unit = {},
    val tick: (String, Int) -> Unit = { _, _ -> },
    val toggleOpen: (String, Int) -> Unit = { _, _ -> },
    val formulaOpen: (String, Int?) -> Unit = { _, _ -> },
    // The block whose language list to open; null closes it.
    val languages: (String?) -> Unit = {},
    val chooseLanguage: (String, CodeLanguage) -> Unit = { _, _ -> }
)

internal data class DiagramCallbacks(
    val chooseTemplate: (String, MermaidTemplate) -> Unit = { _, _ -> },
    val confirmTemplate: () -> Unit = {},
    val cancelTemplate: () -> Unit = {},
    // True for the chart of a block, false for its source.
    val show: (String, Boolean) -> Unit = { _, _ -> },
    val openViewer: (String) -> Unit = {},
    val closeViewer: () -> Unit = {},
    val share: (String) -> Unit = {},
    // True when the system took the file.
    val shared: (Boolean) -> Unit = {},
    val dismissShareError: () -> Unit = {}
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
