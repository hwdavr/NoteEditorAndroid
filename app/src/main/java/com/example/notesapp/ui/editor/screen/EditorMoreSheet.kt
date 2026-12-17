package com.example.notesapp.ui.editor.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.ui.components.SheetHeading
import com.example.notesapp.ui.editor.viewmodel.EditorUiState
import com.example.notesapp.ui.items.screen.OptionsBottomSheet
import com.example.notesapp.ui.items.viewmodel.BusyAction
import com.example.notesapp.ui.theme.AppColors

private const val ARCHIVE_INDEX = 7

// The eight rows in their approved order, in the item-sheet style of the Home and Folders tabs. Favorite, Move to,
// Rename and Archive work when the note is eligible.
@Composable
internal fun MoreSheet(state: EditorUiState, busy: BusyAction?, callbacks: EditorCallbacks) {
    OptionsBottomSheet(busy != null, "editor_more_sheet", callbacks.dismissMore) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            SheetHeading(
                state.title.ifBlank { stringResource(R.string.editor_untitled_note) },
                stringResource(R.string.folders_note_options_subtitle),
                "editor_more_heading"
            )
            val handlers = mapOf(
                0 to EditorManage.FAVORITE,
                4 to EditorManage.MOVE,
                5 to EditorManage.RENAME,
                ARCHIVE_INDEX to EditorManage.ARCHIVE
            )
            EditorActions.more.forEachIndexed { index, action ->
                val running = busy == BusyAction.FAVORITE && index == 0 ||
                    busy == BusyAction.ARCHIVE && index == ARCHIVE_INDEX
                val label = if (index == 0 && state.isFavorite) {
                    R.string.folders_sheet_remove_from_favorites
                } else {
                    action.label
                }
                val handler = handlers[index]?.takeIf { state.actionTarget != null && busy == null }
                    ?.let { choice -> { callbacks.manage(choice) } }
                MoreRow(action, label, handler, running, index == ARCHIVE_INDEX)
            }
        }
    }
}

// A running row shows its progress ring in place of the icon and dims its label like the other rows.
@Composable
private fun MoreRow(action: EditorAction, label: Int, onClick: (() -> Unit)?, running: Boolean, destructive: Boolean) {
    val enabled = onClick != null || running
    val color = if (destructive) AppColors.Error else AppColors.Text
    val inProgress = stringResource(R.string.item_action_in_progress)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).alpha(if (enabled) 1f else DISABLED_CONTENT_ALPHA)
            .testTag(action.tag)
            .clickable(enabled = onClick != null, role = Role.Button) { onClick?.invoke() }
            .semantics { if (!enabled) disabled() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (running) {
            CircularProgressIndicator(
                Modifier.size(20.dp).semantics { contentDescription = inProgress },
                color = AppColors.Primary,
                strokeWidth = 2.dp
            )
        } else {
            Icon(
                action.icon,
                contentDescription = null,
                tint = if (destructive) AppColors.Error else AppColors.Secondary,
                modifier = Modifier.size(if (destructive) 18.dp else 20.dp)
            )
        }
        Text(
            stringResource(label),
            Modifier.alpha(if (running) DISABLED_CONTENT_ALPHA else 1f),
            color = color,
            fontSize = 16.sp
        )
    }
}
