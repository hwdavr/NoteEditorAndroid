package com.example.notesapp.ui.editor.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Mood
import androidx.compose.material.icons.outlined.Redo
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.domain.notes.editor.richtext.TextSelection
import com.example.notesapp.ui.editor.viewmodel.ConflictView
import com.example.notesapp.ui.editor.viewmodel.EditorAccess
import com.example.notesapp.ui.editor.viewmodel.EditorStatus
import com.example.notesapp.ui.editor.viewmodel.EditorUiState
import com.example.notesapp.ui.items.viewmodel.BusyAction
import com.example.notesapp.ui.tabs.screen.AppIcon
import com.example.notesapp.ui.tabs.screen.isKeyboardShown
import com.example.notesapp.ui.theme.AppColors

@Composable
internal fun EditorScreenContent(state: EditorUiState, callbacks: EditorCallbacks, busy: BusyAction? = null) {
    val display = state.display
    // The toolbar follows the body's focus while the keyboard is open: the body keeps it, the title dismisses it.
    var bodyFocused by remember { mutableStateOf(false) }
    // The insets keep the whole screen, and so the toolbar at its bottom, directly above the keyboard.
    Column(
        Modifier.fillMaxSize().background(AppColors.Background).statusBarsPadding().navigationBarsPadding()
            .imePadding().testTag("editor_screen")
    ) {
        EditorTopBar(state, display.status, callbacks)
        if (display.showBanner) DraftBanner({ callbacks.recover(EditorRecovery.RETRY_SAVE) })
        // The skeleton sits on the screen background; the note page on the surface.
        val pageColor = if (state.loading) AppColors.Background else AppColors.Surface
        Column(Modifier.weight(1f).fillMaxWidth().background(pageColor)) {
            EditorBody(state, callbacks, bodyFocused) { bodyFocused = it }
        }
    }
    if (state.more && !state.sessionEnded) MoreSheet(state, busy, callbacks)
    if (!state.sessionEnded) EditorDialogs(state, callbacks)
}

// Back and More keep their 48 dp boxes at the edges; the status takes the space between and may be empty.
@Composable
private fun EditorTopBar(state: EditorUiState, status: EditorStatus, callbacks: EditorCallbacks) {
    Row(
        Modifier.fillMaxWidth().padding(start = 3.dp, end = 3.dp, top = 4.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val backLabel = stringResource(R.string.editor_back_description)
        IconButton(onClick = callbacks.back, modifier = Modifier.size(48.dp).testTag("editor_back")) {
            AppIcon(
                R.drawable.ic_chevron_left,
                AppColors.Text,
                Modifier.size(22.dp).semantics {
                    contentDescription = backLabel
                }
            )
        }
        Box(Modifier.weight(1f).height(48.dp)) { EditorSyncStatus(status) }
        if (!state.sessionEnded) {
            // More is visible but inert while the note loads.
            IconButton(
                onClick = callbacks.more,
                modifier = Modifier.size(48.dp).testTag("editor_more"),
                enabled = !state.loading
            ) {
                val moreLabel = stringResource(R.string.editor_more_description)
                AppIcon(
                    R.drawable.ic_more_horizontal,
                    AppColors.Text,
                    Modifier.semantics { contentDescription = moreLabel }
                )
            }
        }
    }
}

@Composable
private fun ColumnScope.EditorBody(
    state: EditorUiState,
    callbacks: EditorCallbacks,
    bodyFocused: Boolean,
    onBodyFocus: (Boolean) -> Unit
) {
    when {
        state.sessionEnded -> Text(
            stringResource(R.string.editor_session_ended),
            Modifier.padding(24.dp),
            color = AppColors.Text
        )
        state.loading -> EditorSkeleton()
        state.loadError -> LoadErrorContent(callbacks.retryLoad, Modifier.weight(1f))
        state.conflict?.view == ConflictView.DRAFT -> ConflictDraft(
            state.conflict,
            callbacks.recover,
            Modifier.weight(1f)
        )
        else -> {
            NotePage(state, callbacks, onBodyFocus, Modifier.weight(1f))
            if (state.conflict?.view != ConflictView.ERROR && (!isKeyboardShown() || bodyFocused)) {
                EditorToolbar(state, callbacks)
            }
        }
    }
}

@Composable
private fun LoadErrorContent(retry: () -> Unit, modifier: Modifier) {
    Column(
        modifier.fillMaxWidth().padding(bottom = 15.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(stringResource(R.string.editor_load_error), color = AppColors.Text, fontSize = 16.sp)
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.editor_load_error_help), color = AppColors.Secondary, fontSize = 14.sp)
        Spacer(Modifier.height(12.dp))
        DialogActionButton(
            retry,
            R.string.editor_retry_label,
            "editor_retry",
            ActionStyle.PRIMARY,
            Modifier.width(96.dp)
        )
    }
}

// The title box is 48 dp with its 29 dp line centred, so the 3 dp gaps draw the approved 12 dp between texts.
@Composable
private fun NotePage(
    state: EditorUiState,
    callbacks: EditorCallbacks,
    onBodyFocus: (Boolean) -> Unit,
    modifier: Modifier
) {
    val latest = state.conflict?.view == ConflictView.LATEST
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = if (latest) 20.dp else 10.dp, bottom = 24.dp)
    ) {
        if (latest) {
            LatestHeading()
            Spacer(Modifier.height(3.dp))
        }
        val editable = state.access == EditorAccess.EDITABLE && !state.actionRunning &&
            state.conflict?.view.let { it == null || it == ConflictView.LATEST }
        TitleField(state.title, callbacks.title, editable)
        Spacer(Modifier.height(3.dp))
        BodyField(state, callbacks, editable, onBodyFocus)
        if (latest) {
            Spacer(Modifier.height(12.dp))
            ViewDraftButton { callbacks.recover(EditorRecovery.VIEW_DRAFT) }
        }
    }
}

@Composable
private fun TitleField(value: String, onChange: (String) -> Unit, editable: Boolean) {
    val style = TextStyle(color = AppColors.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
    BasicTextField(
        value = value, onValueChange = onChange, readOnly = !editable, singleLine = true,
        textStyle = style, cursorBrush = SolidColor(AppColors.Primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("editor_title"),
        decorationBox = { inner ->
            Box(Modifier.heightIn(min = 48.dp), Alignment.CenterStart) {
                if (value.isEmpty()) {
                    Text(
                        stringResource(R.string.editor_title_placeholder),
                        style = style.copy(color = AppColors.Secondary)
                    )
                }
                inner()
            }
        }
    )
}

// The body is edited through the platform's own text input. The field holds the text, the selection and the input
// method's composing range; the model owns the marks, which a visual transformation draws over the same text without
// moving a character. A change from the user is reported with its text and selection, and the field is reset only when
// the model replaces the text itself (replaceToken). Pasted text arrives as plain text: only its characters are kept.
@Composable
private fun BodyField(state: EditorUiState, callbacks: EditorCallbacks, editable: Boolean, onFocus: (Boolean) -> Unit) {
    val style = TextStyle(color = AppColors.Text, fontSize = 14.sp)
    var field by remember(state.replaceToken) {
        mutableStateOf(TextFieldValue(state.body.text, TextRange(state.selection.start, state.selection.end)))
    }
    val marks = remember(state.body) { StyledTextTransformation(state.body) }
    val clipboard = LocalClipboardManager.current
    val pasteTracker = remember(clipboard) { EditorPasteTracker(clipboard) }
    CompositionLocalProvider(LocalClipboardManager provides pasteTracker) {
        BasicTextField(
            value = field,
            onValueChange = { next ->
                field = if (next.annotatedString.spanStyles.isEmpty()) next else next.copy(AnnotatedString(next.text))
                // A change of only the composing range is neither a text change nor a selection change.
                val pasted = pasteTracker.consume()
                val modelSelection = TextRange(state.selection.start, state.selection.end)
                if (next.composition == null && (next.text != state.body.text || next.selection != modelSelection)) {
                    val selection = TextSelection(next.selection.start, next.selection.end)
                    if (pasted) callbacks.paste(next.text, selection) else callbacks.body(next.text, selection)
                }
            },
            readOnly = !editable, singleLine = false, textStyle = style, cursorBrush = SolidColor(AppColors.Primary),
            visualTransformation = marks,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("editor_body")
                .onFocusChanged { onFocus(it.isFocused) }
                .onPreviewKeyEvent { handleEditorHistoryKey(it, callbacks, editable && field.composition == null) },
            decorationBox = { inner ->
                Box(Modifier.heightIn(min = 48.dp), Alignment.TopStart) {
                    if (field.text.isEmpty()) {
                        Text(
                            stringResource(R.string.editor_start_writing),
                            style = style.copy(color = AppColors.Secondary)
                        )
                    }
                    inner()
                }
            }
        )
    }
}

internal data class EditorAction(val icon: ImageVector, val label: Int, val tag: String)

internal object EditorActions {
    private val icons = with(Icons.Outlined) {
        listOf(
            Add, FormatSize, Checklist, Link, AlternateEmail, ChatBubbleOutline, Mood, Undo, Redo,
            StarBorder, Share, AddComment, Forum, DriveFileMove, Edit, Download, Archive
        )
    }
    private val labels = listOf(
        R.string.editor_tool_add, R.string.editor_tool_format, R.string.editor_tool_checklist,
        R.string.editor_link_description, R.string.editor_mention_description, R.string.editor_add_comment_action,
        R.string.editor_emoticon_description, R.string.editor_undo_description, R.string.editor_redo_description,
        R.string.folders_sheet_add_to_favorites, R.string.editor_share_action, R.string.editor_add_comment_action,
        R.string.editor_view_comments, R.string.folders_move_to_action, R.string.folders_rename_action,
        R.string.editor_export_action, R.string.folders_sheet_archive
    )
    private val tags = listOf(
        "editor_tool_add", "editor_tool_format", "editor_tool_checklist", "editor_tool_link",
        "editor_tool_mention", "editor_tool_comment", "editor_tool_smile", "editor_tool_undo", "editor_tool_redo",
        "editor_more_favorite", "editor_more_share", "editor_more_comment", "editor_more_comments",
        "editor_more_move", "editor_more_rename", "editor_more_export", "editor_more_archive"
    )
    private val all = icons.zip(labels).zip(tags).map { (iconAndLabel, tag) ->
        EditorAction(iconAndLabel.first, iconAndLabel.second, tag)
    }
    val toolbar = all.take(9)
    val more = all.drop(9)
}
