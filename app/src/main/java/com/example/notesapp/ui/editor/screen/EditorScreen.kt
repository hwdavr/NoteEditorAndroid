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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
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
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.ui.editor.viewmodel.ConflictView
import com.example.notesapp.ui.editor.viewmodel.DraftStatus
import com.example.notesapp.ui.editor.viewmodel.EditorAccess
import com.example.notesapp.ui.editor.viewmodel.EditorUiState
import com.example.notesapp.ui.items.screen.ProgressWithCaption
import com.example.notesapp.ui.items.viewmodel.BusyAction
import com.example.notesapp.ui.tabs.screen.AppIcon
import com.example.notesapp.ui.tabs.screen.isKeyboardShown
import com.example.notesapp.ui.theme.AppColors

@Composable
internal fun EditorScreenContent(state: EditorUiState, callbacks: EditorCallbacks, busy: BusyAction? = null) {
    Column(Modifier.fillMaxSize().background(AppColors.Background).statusBarsPadding().testTag("editor_screen")) {
        EditorTopBar(state.sessionEnded, callbacks)
        Column(Modifier.weight(1f).fillMaxWidth().background(AppColors.Surface)) {
            EditorBody(state, callbacks)
        }
    }
    if (state.more && !state.sessionEnded) MoreSheet(state, busy, callbacks)
    if (!state.sessionEnded) EditorDialogs(state, callbacks)
}

@Composable
private fun EditorTopBar(sessionEnded: Boolean, callbacks: EditorCallbacks) {
    Row(
        Modifier.fillMaxWidth().padding(start = 3.dp, end = 3.dp, top = 4.dp, bottom = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween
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
        if (!sessionEnded) {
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
}

@Composable
private fun ColumnScope.EditorBody(state: EditorUiState, callbacks: EditorCallbacks) {
    when {
        state.sessionEnded -> Text(
            stringResource(R.string.editor_session_ended),
            Modifier.padding(24.dp),
            color = AppColors.Text
        )
        state.loading -> LoadingContent(Modifier.weight(1f))
        state.loadError -> LoadErrorContent(callbacks.retryLoad, Modifier.weight(1f))
        state.conflict?.view == ConflictView.DRAFT -> ConflictDraft(
            state.conflict,
            callbacks.recover,
            Modifier.weight(1f)
        )
        else -> {
            NotePage(state, callbacks, Modifier.weight(1f))
            if (!isKeyboardShown() && state.conflict?.view != ConflictView.ERROR) EditorToolbar()
        }
    }
}

// The 15 and 22 dp bottom paddings place the centred groups where the approved frames draw them.
@Composable
private fun LoadingContent(modifier: Modifier) {
    ProgressWithCaption(
        stringResource(R.string.editor_loading),
        16.dp,
        14.sp,
        modifier.fillMaxWidth().padding(bottom = 22.dp).semantics { liveRegion = LiveRegionMode.Polite }
    )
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
private fun NotePage(state: EditorUiState, callbacks: EditorCallbacks, modifier: Modifier) {
    val latest = state.conflict?.view == ConflictView.LATEST
    val status = when {
        state.access != EditorAccess.EDITABLE -> null
        state.status == DraftStatus.WRITING -> R.string.editor_local_writing
        state.status == DraftStatus.SAVED -> R.string.editor_local_saved
        state.status == DraftStatus.ERROR -> R.string.editor_local_error
        else -> null
    }
    val headed = latest || status != null || state.access != EditorAccess.EDITABLE
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = if (headed) 20.dp else 10.dp, bottom = 24.dp)
    ) {
        if (latest) LatestHeading()
        if (latest && status != null) Spacer(Modifier.height(12.dp))
        PageHeader(state.access, status)
        if (headed) Spacer(Modifier.height(3.dp))
        val editable = state.access == EditorAccess.EDITABLE && !state.actionRunning &&
            state.conflict?.view.let { it == null || it == ConflictView.LATEST }
        EditorField(
            state.title,
            callbacks.title,
            R.string.editor_title_placeholder,
            "editor_title",
            editable,
            TextStyle(color = AppColors.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold),
            true
        )
        Spacer(Modifier.height(3.dp))
        if (state.access == EditorAccess.UNSUPPORTED) {
            DocumentOutline()
            Spacer(Modifier.height(12.dp))
        }
        EditorField(
            state.body,
            callbacks.body,
            R.string.editor_start_writing,
            "editor_body",
            editable,
            TextStyle(color = AppColors.Text, fontSize = 14.sp),
            false
        )
        if (latest) {
            Spacer(Modifier.height(12.dp))
            ViewDraftButton { callbacks.recover(EditorRecovery.VIEW_DRAFT) }
        }
    }
}

// The read-only badge, the unsupported-content notice, or the local draft status above the title.
@Composable
private fun PageHeader(access: EditorAccess, status: Int?) {
    val announced = Modifier.testTag("editor_sync_status").semantics { liveRegion = LiveRegionMode.Polite }
    when {
        access == EditorAccess.READ_ONLY -> Text(
            stringResource(R.string.editor_read_only),
            Modifier.background(AppColors.Gray, RoundedCornerShape(8.dp))
                .padding(horizontal = 12.dp, vertical = 6.dp).then(announced),
            color = AppColors.Secondary,
            fontSize = 12.sp
        )
        access == EditorAccess.UNSUPPORTED -> Column(
            Modifier.fillMaxWidth().heightIn(min = 82.dp)
                .background(AppColors.Background, RoundedCornerShape(8.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(stringResource(R.string.editor_read_only), color = AppColors.Text, fontSize = 14.sp)
            Text(
                stringResource(R.string.editor_unsupported),
                announced,
                color = AppColors.Secondary,
                fontSize = 13.sp
            )
        }
        status != null -> Text(stringResource(status), announced, color = AppColors.Secondary, fontSize = 12.sp)
    }
}

@Composable
private fun DocumentOutline() {
    Row(
        Modifier.fillMaxWidth().alpha(DISABLED_CONTENT_ALPHA).heightIn(min = 36.dp)
            .background(AppColors.Background, RoundedCornerShape(8.dp))
            .testTag("editor_document_outline").semantics(mergeDescendants = true) { disabled() }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AppIcon(R.drawable.ic_list_tree, AppColors.Text, Modifier.size(16.dp))
        Text(stringResource(R.string.editor_document_outline), color = AppColors.Text, fontSize = 13.sp)
    }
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
            Box(Modifier.heightIn(min = 48.dp), if (singleLine) Alignment.CenterStart else Alignment.TopStart) {
                if (value.isEmpty()) Text(stringResource(hint), style = style.copy(color = AppColors.Secondary))
                inner()
            }
        }
    )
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
