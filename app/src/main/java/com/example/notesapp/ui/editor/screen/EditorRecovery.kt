package com.example.notesapp.ui.editor.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.notesapp.R
import com.example.notesapp.domain.notes.editor.highlight.CodeHighlight
import com.example.notesapp.domain.notes.editor.highlight.CodeLanguage
import com.example.notesapp.domain.notes.editor.richtext.FormulaImage
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.domain.notes.editor.richtext.codeText
import com.example.notesapp.domain.notes.editor.richtext.parts
import com.example.notesapp.domain.notes.editor.richtext.slice
import com.example.notesapp.domain.notes.editor.richtext.toggleOpen
import com.example.notesapp.ui.editor.viewmodel.BookmarkPrompt
import com.example.notesapp.ui.editor.viewmodel.ConflictUi
import com.example.notesapp.ui.editor.viewmodel.ConflictView
import com.example.notesapp.ui.editor.viewmodel.EditorUiState
import com.example.notesapp.ui.editor.viewmodel.LinkNotice
import com.example.notesapp.ui.items.viewmodel.BusyAction
import com.example.notesapp.ui.theme.AppColors

private data class DialogChoice(
    val label: Int,
    val tag: String,
    val style: ActionStyle = ActionStyle.PRIMARY,
    val onClick: () -> Unit
)

internal enum class ActionStyle { PRIMARY, SECONDARY, DESTRUCTIVE, DESTRUCTIVE_FILLED }

// The conflict prompt has its own frame: a narrower inset, a regular title and ink-coloured message.

private enum class Recovery(val title: Int, val message: Int, val tag: String) {
    LOCAL(R.string.editor_draft_error_title, R.string.editor_draft_error_message, "editor_draft_failure_dialog"),
    CONFLICT(R.string.editor_conflict_title, R.string.editor_conflict_message, "editor_conflict_dialog"),
    LATEST(R.string.editor_latest_error_title, R.string.editor_draft_kept, "editor_conflict_error_dialog"),
    SAVE(R.string.editor_save_error_title, R.string.editor_draft_kept, "editor_save_error_dialog"),
    FAVORITE(R.string.editor_favorite_error, R.string.item_action_failed_message, "editor_action_failed_dialog"),
    ARCHIVE(R.string.editor_archive_error, R.string.item_action_failed_message, "editor_action_failed_dialog"),
    LINK_UNAVAILABLE(
        R.string.editor_link_unavailable_title,
        R.string.editor_link_unavailable_message,
        "editor_link_unavailable_dialog"
    ),
    LINK_UNREACHABLE(
        R.string.editor_link_unreachable_title,
        R.string.editor_link_unreachable_message,
        "editor_link_unavailable_dialog"
    ),
    TEMPLATE(R.string.editor_mermaid_replace_title, R.string.editor_mermaid_replace_message, "mermaid_template_dialog"),
    SHARE(
        R.string.editor_mermaid_share_error_title,
        R.string.editor_mermaid_share_error_message,
        "mermaid_share_error_dialog"
    ),
    BOOKMARK_DELETE(R.string.bookmark_delete_title, R.string.bookmark_delete_message, "bookmark_delete_dialog"),
    BOOKMARK_BROWSER(R.string.bookmark_browser_error_title, R.string.bookmark_browser_error, "bookmark_browser_error")
}

// At most one recovery dialog is shown; the local-draft failure comes first because text is at risk.
@Composable
internal fun EditorDialogs(state: EditorUiState, callbacks: EditorCallbacks) {
    val viewDraft = DialogChoice(R.string.editor_view_draft, "editor_view_draft", ActionStyle.SECONDARY) {
        callbacks.recover(EditorRecovery.VIEW_DRAFT)
    }
    fun latest(label: Int, tag: String) = DialogChoice(label, tag) { callbacks.recover(EditorRecovery.VIEW_LATEST) }
    when {
        state.leaveError -> {
            val retry = DialogChoice(R.string.editor_retry_label, "editor_draft_retry", onClick = callbacks.retryLeave)
            val discard = DialogChoice(
                R.string.editor_discard_label,
                "editor_draft_discard",
                ActionStyle.DESTRUCTIVE,
                callbacks.discard
            )
            RecoveryDialog(Recovery.LOCAL, retry, discard)
        }
        state.conflict?.view == ConflictView.PROMPT -> RecoveryDialog(
            Recovery.CONFLICT,
            latest(R.string.editor_view_latest, "editor_view_latest"),
            viewDraft,
            onBack = callbacks.back
        )
        state.conflict?.view == ConflictView.ERROR -> {
            val retry = latest(R.string.editor_retry_label, "editor_retry_latest")
            RecoveryDialog(Recovery.LATEST, retry, viewDraft, onBack = viewDraft.onClick)
        }
        state.saveError -> {
            val retry = DialogChoice(R.string.editor_retry_label, "editor_retry") {
                callbacks.recover(EditorRecovery.RETRY_SAVE)
            }
            RecoveryDialog(Recovery.SAVE, retry) { callbacks.recover(EditorRecovery.LEAVE) }
        }
        state.pendingTemplate != null && state.formatEnabled -> TemplateDialog(callbacks.code.diagram)
        state.bookmarkPrompt is BookmarkPrompt.ConfirmDelete && state.formatEnabled ->
            BookmarkDeleteDialog(callbacks.bookmark)
        state.bookmarkPrompt == BookmarkPrompt.BrowserError -> BookmarkBrowserDialog(callbacks.bookmark.dismissPrompt)
        state.linkNotice != null -> {
            val ok = DialogChoice(
                R.string.editor_link_unavailable_ok,
                "editor_link_unavailable_ok",
                ActionStyle.SECONDARY,
                onClick = callbacks.dismissLinkNotice
            )
            val kind = when (state.linkNotice) {
                LinkNotice.UNAVAILABLE -> Recovery.LINK_UNAVAILABLE
                LinkNotice.UNREACHABLE -> Recovery.LINK_UNREACHABLE
            }
            RecoveryDialog(kind, ok, onBack = callbacks.dismissLinkNotice)
        }
    }
}

@Composable
private fun TemplateDialog(callbacks: DiagramCallbacks) {
    DestructiveDialog(
        Recovery.TEMPLATE,
        Confirmation(R.string.editor_mermaid_replace, "mermaid_template_replace", callbacks.confirmTemplate),
        Confirmation(R.string.editor_mermaid_cancel, "mermaid_template_cancel", callbacks.cancelTemplate)
    )
}

@Composable
private fun BookmarkDeleteDialog(callbacks: BookmarkCallbacks) {
    DestructiveDialog(
        Recovery.BOOKMARK_DELETE,
        Confirmation(R.string.bookmark_delete, "bookmark_delete_confirm", callbacks.confirmDelete),
        Confirmation(R.string.bookmark_cancel, "bookmark_delete_cancel", callbacks.dismissPrompt),
        dismissOutside = true
    )
}

private class Confirmation(val label: Int, val tag: String, val onClick: () -> Unit)

// A question with one destructive answer; leaving it any other way is the same as cancelling.
@Composable
private fun DestructiveDialog(
    kind: Recovery,
    confirm: Confirmation,
    cancel: Confirmation,
    dismissOutside: Boolean = false
) {
    RecoveryDialog(
        kind,
        DialogChoice(confirm.label, confirm.tag, ActionStyle.DESTRUCTIVE_FILLED, confirm.onClick),
        DialogChoice(cancel.label, cancel.tag, ActionStyle.SECONDARY, cancel.onClick),
        dismissOutside = dismissOutside,
        onBack = cancel.onClick
    )
}

@Composable
private fun BookmarkBrowserDialog(onDismiss: () -> Unit) {
    RecoveryDialog(
        Recovery.BOOKMARK_BROWSER,
        DialogChoice(R.string.bookmark_ok, "bookmark_browser_error_ok", ActionStyle.SECONDARY, onDismiss),
        onBack = onDismiss
    )
}

@Composable
internal fun ShareFailedDialog(onDismiss: () -> Unit) {
    RecoveryDialog(
        Recovery.SHARE,
        DialogChoice(
            R.string.editor_mermaid_share_error_ok,
            "mermaid_share_error_dismiss",
            ActionStyle.SECONDARY,
            onDismiss
        ),
        onBack = onDismiss
    )
}

@Composable
internal fun EditorActionFailedDialog(action: BusyAction, onDismiss: () -> Unit) {
    RecoveryDialog(
        if (action == BusyAction.FAVORITE) Recovery.FAVORITE else Recovery.ARCHIVE,
        DialogChoice(R.string.item_action_failed_ok, "editor_action_failed_ok", onClick = onDismiss),
        onBack = onDismiss
    )
}

// A single action sits at the end; two actions share the width equally.
@Composable
private fun RecoveryDialog(
    kind: Recovery,
    primary: DialogChoice,
    secondary: DialogChoice? = null,
    // Only a question that keeps everything as it was when left unanswered may be left by a tap outside it.
    dismissOutside: Boolean = false,
    onBack: () -> Unit = {}
) {
    val prompt = kind == Recovery.CONFLICT
    Dialog(
        onDismissRequest = onBack,
        properties = DialogProperties(dismissOnClickOutside = dismissOutside, usePlatformDefaultWidth = false)
    ) {
        Column(
            Modifier.padding(horizontal = if (prompt) 24.dp else 30.dp).widthIn(max = 342.dp).fillMaxWidth()
                .background(AppColors.Surface, RoundedCornerShape(12.dp))
                .verticalScroll(rememberScrollState()).padding(24.dp).testTag(kind.tag)
        ) {
            Text(
                stringResource(kind.title),
                color = AppColors.Text,
                fontWeight = if (prompt) FontWeight.Normal else FontWeight.SemiBold,
                fontSize = if (prompt) 18.sp else 20.sp
            )
            Text(
                stringResource(kind.message),
                Modifier.padding(top = if (prompt) 16.dp else 14.dp, bottom = if (prompt) 16.dp else 24.dp),
                color = if (prompt) AppColors.Text else AppColors.Secondary,
                fontSize = 14.sp
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.End)
            ) {
                secondary?.let {
                    DialogActionButton(it.onClick, it.label, it.tag, it.style, Modifier.weight(1f))
                }
                DialogActionButton(
                    primary.onClick,
                    primary.label,
                    primary.tag,
                    primary.style,
                    if (secondary == null) Modifier.width(108.dp) else Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
internal fun DialogActionButton(onClick: () -> Unit, label: Int, tag: String, style: ActionStyle, modifier: Modifier) {
    val filled = style == ActionStyle.PRIMARY || style == ActionStyle.DESTRUCTIVE_FILLED
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp).testTag(tag),
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(horizontal = 8.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = when (style) {
                ActionStyle.PRIMARY -> AppColors.Primary
                ActionStyle.DESTRUCTIVE_FILLED -> AppColors.Error
                ActionStyle.SECONDARY, ActionStyle.DESTRUCTIVE -> AppColors.Gray
            }
        )
    ) {
        Text(
            stringResource(label),
            color = when (style) {
                ActionStyle.PRIMARY, ActionStyle.DESTRUCTIVE_FILLED -> AppColors.OnPrimary
                ActionStyle.SECONDARY -> AppColors.Text
                ActionStyle.DESTRUCTIVE -> AppColors.Error
            },
            fontWeight = if (filled) FontWeight.Bold else FontWeight.Normal,
            fontSize = 14.sp,
            textAlign = TextAlign.Center
        )
    }
}

// The conflicting draft: selectable and copyable, never edited here.
@Composable
internal fun ConflictDraft(
    conflict: ConflictUi,
    recover: (EditorRecovery) -> Unit,
    formulaRender: suspend (String, Float) -> FormulaImage?,
    modifier: Modifier,
    openLink: (String) -> Unit = {},
    cards: DraftCards = DraftCards()
) {
    val spaced = rememberSpacedFont(LineSpacing.RECOVERY)
    val clipboard = LocalClipboardManager.current
    val copied = remember(clipboard) { DraftClipboard(clipboard) }
    val density = LocalDensity.current
    // A formula the app can draw reads as its source here; only the others are marked unavailable.
    val fontSizePx = with(density) { 14.sp.toPx() }
    val supported by produceState(emptySet<Int>(), conflict.draftBody, fontSizePx) {
        value = conflict.draftBody.formulas
            .filter { formulaRender(it.source, fontSizePx) != null }
            .map { it.offset }
            .toSet()
    }
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(stringResource(R.string.editor_your_draft), color = AppColors.Secondary, fontSize = 14.sp)
        val drawn = DraftDrawing(spaced, supported, openLink) { clipboard.setText(AnnotatedString(it)) }
        CompositionLocalProvider(LocalClipboardManager provides copied) {
            val title: @Composable () -> Unit = {
                Text(conflict.draftTitle, color = AppColors.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            }
            if (conflict.draftBody.codes.isEmpty()) {
                SelectionContainer {
                    Column(Modifier.testTag("editor_conflict_draft"), Arrangement.spacedBy(12.dp)) {
                        title()
                        DraftText(conflict.draftBody, drawn)
                    }
                }
            } else {
                // Each text run and each block has its own selection.
                Column(Modifier.testTag("editor_conflict_draft"), Arrangement.spacedBy(12.dp)) {
                    SelectionContainer { title() }
                    DraftParts(conflict.draftBody, drawn, cards)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            DialogActionButton(
                { clipboard.setText(AnnotatedString(conflict.copyText)) },
                R.string.editor_copy_draft,
                "editor_copy_draft",
                ActionStyle.PRIMARY,
                Modifier.weight(1f)
            )
            DialogActionButton(
                { recover(EditorRecovery.VIEW_LATEST) },
                R.string.editor_view_latest,
                "editor_view_latest",
                ActionStyle.SECONDARY,
                Modifier.weight(1f)
            )
        }
    }
}

/** The cards of a kept draft: the one that says Copied, and how one opens its options. */
internal class DraftCards(
    val copied: String? = null,
    val highlights: Map<String, CodeHighlight> = emptyMap(),
    val showOptions: (String) -> Unit = {},
    val onCopied: (String) -> Unit = {},
    val openBookmark: (String) -> Unit = {}
)

private class DraftDrawing(
    val spaced: SpacedFont,
    val supported: Set<Int>,
    val openLink: (String) -> Unit,
    // Puts the exact source of a diagram on the clipboard.
    val copy: (String) -> Unit = {}
)

@Composable
private fun DraftParts(draft: StyledText, drawn: DraftDrawing, cards: DraftCards) {
    draft.parts.forEach { part ->
        val block = part.code
        if (block == null) {
            val text = remember(draft, part) { draft.slice(part) }
            // A formula keeps reading as its source when the part before it has moved it.
            val supported = drawn.supported.map { it - part.start }.toSet()
            SelectionContainer { DraftText(text, DraftDrawing(drawn.spaced, supported, drawn.openLink)) }
        } else {
            val code = draft.codeText(block)
            val bookmark = block.bookmark
            if (bookmark != null) {
                BookmarkCard(bookmark, code, BookmarkCardActions({ cards.openBookmark(block.id) }))
                return@forEach
            }
            if (block.diagram) {
                MermaidDraftCard(code, cards.copied == block.id) {
                    drawn.copy(code)
                    cards.onCopied(block.id)
                }
                return@forEach
            }
            val header = CodeCardHeader(
                CodeLanguage.of(block.language),
                cards.copied == block.id,
                { cards.showOptions(block.id) }
            )
            CodeCard(code, header) {
                var field by remember(code) { mutableStateOf(TextFieldValue(code)) }
                val tokens = cards.highlights[block.id]?.tokensFor(code).orEmpty()
                CodeInput(field, { field = it }, editable = false, tokens = tokens)
            }
        }
    }
}

@Composable
private fun DraftText(draft: StyledText, drawn: DraftDrawing) {
    val density = LocalDensity.current
    val fontSizePx = with(density) { 14.sp.toPx() }
    val unavailable = stringResource(R.string.editor_formula_unavailable)
    var widthPx by remember { mutableStateOf(0) }
    val style = LocalTextStyle.current.merge(
        TextStyle(color = AppColors.Text, fontSize = 14.sp, fontFamily = drawn.spaced.family())
    )
    val room = rememberBlockRoom(style, widthPx)
    // Toggles open and close here too, so that hidden lines can be read and copied.
    var body by remember(draft) { mutableStateOf(draft) }
    val shown = remember(body, unavailable, drawn.supported, room, AppColors.isDark) {
        StyledTextTransformation(
            body,
            unavailable,
            fontSizePx = fontSizePx,
            pxToSp = { px -> with(density) { px.toSp().value } },
            lineSpacingEm = LineSpacing.RECOVERY.extraEm,
            sourceOnly = drawn.supported,
            spaced = drawn.spaced,
            room = room
        )
    }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Box(Modifier.fillMaxWidth().onSizeChanged { widthPx = it.width }) {
        Text(
            shown.filter(AnnotatedString(body.text)).text,
            Modifier.pointerInput(shown) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val up = waitForUpOrCancellation(PointerEventPass.Initial)
                    val slop = viewConfiguration.touchSlop
                    if (up != null && (up.position - down.position).getDistance() < slop) {
                        layout?.let { shown.linkUnder(it, up.position) }?.let { drawn.openLink(it.targetId) }
                    }
                }
            },
            style = style,
            onTextLayout = { layout = it }
        )
        BlockDecorations(body, shown, layout, widthPx)
        ChecklistBoxes(body, shown, layout, enabled = false, onTick = {})
        ToggleArrows(body, shown, layout) { body = body.toggleOpen(it) }
        LinkAccessibilityNodes(body, shown, layout, drawn.openLink)
    }
}

@Composable
internal fun LatestHeading() {
    Text(stringResource(R.string.editor_latest_version), color = AppColors.Secondary, fontSize = 14.sp)
}

@Composable
internal fun ViewDraftButton(onClick: () -> Unit) {
    DialogActionButton(
        onClick,
        R.string.editor_view_draft,
        "editor_view_draft",
        ActionStyle.PRIMARY,
        Modifier.fillMaxWidth()
    )
}
