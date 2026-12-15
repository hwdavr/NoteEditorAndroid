package com.example.notesapp.ui.editor.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.notesapp.R
import com.example.notesapp.ui.components.SheetCancelButton
import com.example.notesapp.ui.components.SheetHeading
import com.example.notesapp.ui.editor.viewmodel.DraftStatus
import com.example.notesapp.ui.editor.viewmodel.EditorAccess
import com.example.notesapp.ui.editor.viewmodel.EditorUiState
import com.example.notesapp.ui.tabs.screen.AppIcon
import com.example.notesapp.ui.tabs.screen.isKeyboardShown
import com.example.notesapp.ui.theme.AppColors

@Composable
internal fun EditorContent(state: EditorUiState, callbacks: EditorCallbacks) {
    Column(Modifier.fillMaxSize().background(AppColors.Surface).statusBarsPadding().testTag("editor_screen")) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val backLabel = stringResource(R.string.editor_back_description)
            IconButton(onClick = callbacks.back, modifier = Modifier.size(48.dp).testTag("editor_back")) {
                AppIcon(
                    R.drawable.ic_chevron_left,
                    AppColors.Text,
                    Modifier.semantics {
                        contentDescription = backLabel
                    }
                )
            }
            if (!state.sessionEnded) {
                IconButton(onClick = callbacks.more, modifier = Modifier.size(48.dp).testTag("editor_more")) {
                    val moreLabel = stringResource(R.string.editor_more_description)
                    AppIcon(
                        R.drawable.ic_more_horizontal,
                        AppColors.Text,
                        Modifier.semantics { contentDescription = moreLabel }
                    )
                }
            }
        }
        when {
            state.sessionEnded -> Text(stringResource(R.string.editor_session_ended), Modifier.padding(24.dp))
            state.loading -> Column(
                Modifier.weight(1f).fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                CircularProgressIndicator(Modifier.size(24.dp))
                Spacer(Modifier.height(16.dp))
                Text(stringResource(R.string.editor_loading))
            }
            state.loadError -> Column(
                Modifier.weight(1f).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(stringResource(R.string.editor_load_error))
                Button(onClick = callbacks.retryLoad, modifier = Modifier.height(48.dp).testTag("editor_retry")) {
                    Text(stringResource(R.string.editor_retry_label))
                }
            }
            else -> {
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp)) {
                    val status = when {
                        state.access == EditorAccess.READ_ONLY -> R.string.editor_read_only
                        state.access == EditorAccess.UNSUPPORTED -> R.string.editor_unsupported
                        state.status == DraftStatus.WRITING -> R.string.editor_local_writing
                        state.status == DraftStatus.SAVED -> R.string.editor_local_saved
                        state.status == DraftStatus.ERROR -> R.string.editor_local_error
                        else -> null
                    }
                    if (status != null) {
                        Text(
                            stringResource(status),
                            Modifier.testTag("editor_sync_status").semantics {
                                liveRegion = LiveRegionMode.Polite
                            },
                            color = AppColors.Secondary,
                            fontSize = 12.sp
                        )
                        Spacer(Modifier.height(12.dp))
                    }
                    if (state.access == EditorAccess.UNSUPPORTED) {
                        Text(
                            stringResource(R.string.editor_document_outline),
                            Modifier.testTag("editor_document_outline")
                                .semantics { disabled() },
                            color = AppColors.Secondary
                        )
                        Spacer(Modifier.height(12.dp))
                    }
                    val editable = state.access == EditorAccess.EDITABLE
                    EditorField(
                        state.title,
                        callbacks.title,
                        R.string.editor_title_placeholder,
                        "editor_title",
                        editable,
                        TextStyle(color = AppColors.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold),
                        true
                    )
                    Spacer(Modifier.height(12.dp))
                    EditorField(
                        state.body,
                        callbacks.body,
                        R.string.editor_start_writing,
                        "editor_body",
                        editable,
                        TextStyle(color = AppColors.Text, fontSize = 14.sp),
                        false
                    )
                }
                if (!isKeyboardShown()) EditorToolbar()
            }
        }
    }
    if (state.more && !state.sessionEnded) MoreSheet(state.title, callbacks.dismissMore)
    if (state.leaveError && !state.sessionEnded) DraftFailureDialog(callbacks.retryLeave, callbacks.discard)
}

@Composable
private fun EditorField(
    value: String,
    onChange: (String) -> Unit,
    hint: Int,
    tag: String,
    editable: Boolean,
    style: TextStyle,
    singleLine: Boolean
) {
    BasicTextField(
        value = value, onValueChange = onChange, readOnly = !editable, singleLine = singleLine,
        textStyle = style, cursorBrush = SolidColor(AppColors.Primary),
        keyboardOptions = KeyboardOptions(imeAction = if (singleLine) ImeAction.Next else ImeAction.Default),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(tag),
        decorationBox = { inner ->
            Box {
                if (value.isEmpty()) Text(stringResource(hint), style = style.copy(color = AppColors.Secondary))
                inner()
            }
        }
    )
}

private data class EditorAction(val icon: ImageVector, val label: Int, val tag: String)

private object EditorActions {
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

@Composable
private fun EditorToolbar() {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        EditorActions.toolbar.forEach { (icon, label, tag) ->
            val description = stringResource(label)
            Box(
                Modifier.size(48.dp).testTag(tag).semantics {
                    disabled()
                    contentDescription = description
                },
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = AppColors.Secondary)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoreSheet(title: String, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = AppColors.Surface,
        modifier = Modifier.testTag("editor_more_sheet")
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
            SheetHeading(
                title.ifBlank { stringResource(R.string.editor_untitled_note) },
                stringResource(R.string.folders_note_options_subtitle),
                "editor_more_heading"
            )
            EditorActions.more.forEachIndexed { index, (icon, label, tag) ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag(tag).semantics { disabled() },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    val color = if (index == 7) AppColors.Error else AppColors.Secondary
                    Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
                    Text(stringResource(label), color = color, fontSize = 16.sp)
                }
            }
            SheetCancelButton(onDismiss, true, Modifier.fillMaxWidth().height(50.dp).testTag("editor_more_cancel"))
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun DraftFailureDialog(onRetry: () -> Unit, onDiscard: () -> Unit) {
    Dialog(onDismissRequest = {}) {
        Column(
            Modifier.fillMaxWidth().background(AppColors.Surface, RoundedCornerShape(12.dp)).padding(24.dp)
                .testTag("editor_draft_failure_dialog"),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                stringResource(R.string.editor_draft_error_title),
                color = AppColors.Text,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                textAlign = TextAlign.Center
            )
            Text(
                stringResource(R.string.editor_draft_error_message),
                Modifier.padding(top = 12.dp, bottom = 24.dp),
                color = AppColors.Secondary,
                fontSize = 14.sp,
                textAlign = TextAlign.Center
            )
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                DraftDialogButton(onRetry, R.string.editor_retry_label, "editor_draft_retry", true, Modifier.weight(1f))
                DraftDialogButton(
                    onDiscard,
                    R.string.editor_discard_label,
                    "editor_draft_discard",
                    false,
                    Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun DraftDialogButton(onClick: () -> Unit, label: Int, tag: String, primary: Boolean, modifier: Modifier) {
    val background = if (primary) AppColors.Primary else AppColors.Gray
    val foreground = if (primary) AppColors.Surface else AppColors.Error
    Button(
        onClick = onClick,
        modifier = modifier.height(48.dp).testTag(tag),
        shape = RoundedCornerShape(8.dp),
        colors = ButtonDefaults.buttonColors(containerColor = background)
    ) {
        Text(stringResource(label), color = foreground, fontWeight = FontWeight.Bold)
    }
}
