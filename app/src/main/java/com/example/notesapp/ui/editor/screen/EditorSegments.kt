package com.example.notesapp.ui.editor.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.notesapp.R
import com.example.notesapp.domain.notes.editor.MermaidTemplate
import com.example.notesapp.domain.notes.editor.highlight.CodeLanguage
import com.example.notesapp.domain.notes.editor.richtext.BodyPart
import com.example.notesapp.domain.notes.editor.richtext.CodeRange
import com.example.notesapp.domain.notes.editor.richtext.TextSelection
import com.example.notesapp.domain.notes.editor.richtext.codeText
import com.example.notesapp.domain.notes.editor.richtext.parts
import com.example.notesapp.domain.notes.editor.richtext.slice
import com.example.notesapp.ui.editor.viewmodel.EditorUiState
import com.example.notesapp.ui.editor.viewmodel.chartsOnly
import com.example.notesapp.ui.editor.viewmodel.renderOf
import com.example.notesapp.ui.editor.viewmodel.showsChart
import com.example.notesapp.ui.editor.viewmodel.sourceReachable

private val GAP_BETWEEN_CARDS = 24.dp
private val GAP_AFTER_LAST_CARD = 160.dp
private val ROW = 32.dp
private val ROW_INSET = 5.5.dp
private val BODY_HEIGHT = 48.dp

/** Whether a body field has focus, and how a field says that it gains or loses it. */
internal class BodyFocus(val focused: Boolean, val changed: (Boolean) -> Unit)

/** A field that holds one part of a note with code. [held] is whether the cursor is in it. */
internal class FieldPart(val held: Boolean, val selected: (TextRange) -> Unit)

/** Where a text field stands: the whole body, or one part of a note with code ([part] not null). */
internal class FieldPlace(
    val focus: FocusRequester,
    val onFocus: (Boolean) -> Unit,
    val part: FieldPart? = null
) {
    val minHeight: Dp get() = if (part == null) BODY_HEIGHT else ROW
    val spacing: Modifier
        get() = if (part == null) {
            Modifier.heightIn(min = BODY_HEIGHT)
        } else {
            Modifier.padding(vertical = ROW_INSET)
        }
}

/**
 * The body: one field for a note without code; for a note with blocks, a field for each run of text lines and a card for
 * each block, so that a selection stays inside one of them (code-blocks#AC-017).
 */
@Composable
internal fun NoteBody(
    state: EditorUiState,
    callbacks: EditorCallbacks,
    word: UnfinishedWord,
    editable: Boolean,
    focus: BodyFocus
) {
    val requesters = remember { HashMap<String, FocusRequester>() }
    val keyboard = LocalSoftwareKeyboardController.current
    val request = state.focusRequest
    LaunchedEffect(request) {
        if (request == null) return@LaunchedEffect
        if (request.openKeyboard || focus.focused) {
            requesters[request.partId]?.requestFocus()
            if (request.openKeyboard) keyboard?.show()
        }
        callbacks.code.focusMoved()
    }
    val parts = state.body.parts
    fun requester(part: BodyPart) = requesters.getOrPut(part.id) { FocusRequester() }
    if (state.body.codes.isEmpty()) {
        BodyField(state, callbacks, word, editable, FieldPlace(requester(parts.first()), focus.changed))
        return
    }
    parts.forEachIndexed { index, part ->
        key(part.id) {
            val code = part.code
            if (code == null) {
                TextPart(state, part, callbacks, word, editable, FocusAt(requester(part), focus.changed))
            } else {
                // Where no text line is, the empty space starts one.
                if (index == 0 || parts[index - 1].code != null) {
                    Gap(state.formatEnabled, GAP_BETWEEN_CARDS) { callbacks.code.bodyLine(code.id, true) }
                }
                val source = @Composable {
                    CodePart(state, part, callbacks, word, editable, FocusAt(requester(part), focus.changed))
                }
                val bookmark = code.bookmark
                if (bookmark != null) {
                    val actions = BookmarkCardActions(
                        { callbacks.bookmark.open(code.id) },
                        { callbacks.bookmark.actions(code.id) }.takeIf { state.formatEnabled }
                    )
                    BookmarkCard(bookmark, state.body.codeText(code), actions)
                } else if (code.diagram) {
                    DiagramBlock(state, code, callbacks.code, source)
                } else {
                    val header = CodeCardHeader(
                        CodeLanguage.of(code.language),
                        state.copiedBlock == code.id,
                        { callbacks.code.showOptions(code.id) },
                        { callbacks.code.languages(code.id) }.takeIf { state.formatEnabled }
                    )
                    CodeCard(state.body.codeText(code), header, source)
                }
                if (index == parts.lastIndex) {
                    Gap(state.formatEnabled, GAP_AFTER_LAST_CARD) { callbacks.code.bodyLine(code.id, false) }
                }
            }
        }
    }
}

@Composable
private fun DiagramBlock(
    state: EditorUiState,
    block: CodeRange,
    callbacks: CodeCallbacks,
    source: @Composable () -> Unit
) {
    val choose = { template: MermaidTemplate -> callbacks.diagram.chooseTemplate(block.id, template) }
    val focus = LocalFocusManager.current
    val view = MermaidView(
        chart = state.showsChart(block.id),
        render = state.renderOf(block.id),
        sourceEnabled = state.sourceReachable(block.id),
        show = { chart ->
            if (chart) focus.clearFocus()
            callbacks.diagram.show(block.id, chart)
        },
        fullScreen = { callbacks.diagram.openViewer(block.id) }
    )
    MermaidCard(
        state.body.codeText(block),
        MermaidCardHeader(state.copiedBlock == block.id, !state.chartsOnly) { callbacks.showOptions(block.id) },
        view,
        choose.takeIf { state.formatEnabled },
        source
    )
}

private class FocusAt(val requester: FocusRequester, val changed: (Boolean) -> Unit)

@Composable
private fun Gap(editable: Boolean, height: Dp, start: () -> Unit) {
    if (!editable) {
        Spacer(Modifier.height(GAP_BETWEEN_CARDS))
        return
    }
    val label = stringResource(R.string.editor_code_add_line)
    Box(
        Modifier.fillMaxWidth().height(height)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = start
            )
            .semantics { contentDescription = label }
            .testTag("editor_body_gap")
    )
}

// The cursor or selection as the field of a part has it; null when it is in another part.
private fun EditorUiState.selectionIn(part: BodyPart): TextSelection? =
    if (part.holds(selection.start) && part.holds(selection.end)) {
        TextSelection(selection.start - part.start, selection.end - part.start)
    } else {
        null
    }

// A run of text lines, edited by the body field as if it were the whole note.
@Composable
private fun TextPart(
    state: EditorUiState,
    part: BodyPart,
    callbacks: EditorCallbacks,
    word: UnfinishedWord,
    editable: Boolean,
    focus: FocusAt
) {
    val local = state.selectionIn(part)
    val body = remember(state.body, part) { state.body.slice(part) }
    val shown = state.copy(
        body = body,
        selection = local ?: TextSelection.cursor(0),
        typingOverride = state.typingOverride.takeIf { local != null }
    )
    val code = callbacks.code
    val own = callbacks.copy(
        body = { text, selection -> code.changed(part.id, text, selection, false) },
        paste = { text, selection -> code.changed(part.id, text, selection, true) },
        tick = { code.tick(part.id, it) },
        toggleOpen = { code.toggleOpen(part.id, it) },
        formulaOpen = { code.formulaOpen(part.id, it) },
        backspaceAtStart = { code.backspaceAtStart(part.id) },
        deleteForwardAtEnd = { code.deleteForwardAtEnd(part.id) }
    )
    val field = FieldPart(local != null) { code.selected(part.id, TextSelection(it.start, it.end)) }
    BodyField(shown, own, word, editable, FieldPlace(focus.requester, focus.changed, field))
}

// The code of one block, with the platform's own input and selection.
@Composable
private fun CodePart(
    state: EditorUiState,
    part: BodyPart,
    callbacks: EditorCallbacks,
    word: UnfinishedWord,
    editable: Boolean,
    focus: FocusAt
) {
    val block = checkNotNull(part.code)
    val text = state.body.codeText(block)
    val local = state.selectionIn(part)
    var field by remember(state.replaceToken) {
        val cursor = local?.let { TextRange(it.start, it.end) } ?: TextRange.Zero
        mutableStateOf(TextFieldValue(text, cursor))
    }
    var focused by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val pasteTracker = remember(clipboard) { EditorPasteTracker(clipboard) }
    HandOverUnfinished(word, focused) {
        if (editable && field.composition != null && field.text != text) {
            callbacks.code.changed(part.id, field.text, field.textSelection, false)
            field = field.copy(composition = null)
        }
    }
    WithClipboard(pasteTracker) {
        CodeInput(
            value = field,
            onValueChange = { next ->
                val previous = field.selection
                field = next
                val pasted = pasteTracker.consume()
                val model = local?.let { TextRange(it.start, it.end) } ?: previous
                if (next.composition == null && (next.text != text || next.selection != model)) {
                    callbacks.code.changed(part.id, next.text, next.textSelection, pasted)
                }
            },
            editable = editable,
            tokens = state.highlights[part.id]?.tokensFor(text).orEmpty(),
            kind = if (block.diagram) CodeInputKind.diagram() else CodeInputKind(),
            modifier = Modifier.focusRequester(focus.requester)
                .onFocusChanged {
                    if (it.isFocused != focused) {
                        focused = it.isFocused
                        focus.changed(it.isFocused)
                        if (it.isFocused) callbacks.code.selected(part.id, field.textSelection)
                    }
                }
                .onPreviewKeyEvent {
                    handleEditorHistoryKey(it, callbacks, editable && field.composition == null)
                }
        )
    }
}

private val TextFieldValue.textSelection: TextSelection get() = TextSelection(selection.start, selection.end)
