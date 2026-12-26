package com.example.notesapp.ui.editor.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.ui.editor.viewmodel.EditorStatus
import com.example.notesapp.ui.tabs.screen.AppIcon
import com.example.notesapp.ui.theme.AppColors

private data class StatusLook(val icon: Int, val text: Int, val description: Int, val announced: Boolean)

private fun lookOf(status: EditorStatus): StatusLook? = when (status) {
    EditorStatus.NONE -> null
    // Saving is not announced: it lasts a moment and the settled state follows.
    EditorStatus.SAVING -> StatusLook(
        R.drawable.ic_status_sync,
        R.string.editor_status_saving,
        R.string.editor_status_saving,
        false
    )
    EditorStatus.PENDING_SYNC -> StatusLook(
        R.drawable.ic_status_clock,
        R.string.editor_status_pending_sync,
        R.string.editor_status_pending_sync_description,
        true
    )
    EditorStatus.READ_ONLY -> StatusLook(
        R.drawable.ic_status_lock,
        R.string.editor_read_only,
        R.string.editor_read_only,
        true
    )
    EditorStatus.EDITING_UNAVAILABLE -> StatusLook(
        R.drawable.ic_status_circle_slash,
        R.string.editor_status_editing_unavailable,
        R.string.editor_unsupported,
        true
    )
}

// Plain text with an icon between Back and More: one line cut with an ellipsis, named by its full wording, and
// announced politely only once it has settled.
@Composable
internal fun EditorSyncStatus(status: EditorStatus, modifier: Modifier = Modifier) {
    val look = lookOf(status) ?: return
    val description = stringResource(look.description)
    Row(
        modifier.fillMaxHeight().padding(start = 4.dp, end = 8.dp).testTag("editor_sync_status")
            .semantics(mergeDescendants = true) {
                contentDescription = description
                if (look.announced) liveRegion = LiveRegionMode.Polite
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        AppIcon(look.icon, AppColors.Secondary, Modifier.size(16.dp))
        Text(
            stringResource(look.text),
            color = AppColors.Secondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// Fixed directly below the top bar; announced assertively once per failure and never takes focus.
@Composable
internal fun DraftBanner(retry: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().background(AppColors.Surface).padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp).background(AppColors.Background, RoundedCornerShape(12.dp))
                .padding(start = 12.dp, end = 6.dp).testTag("editor_draft_banner")
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Assertive },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AppIcon(R.drawable.ic_alert_circle, AppColors.Error, Modifier.size(20.dp))
            Column(Modifier.weight(1f).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(R.string.editor_draft_error_title),
                    color = AppColors.Text,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    stringResource(R.string.editor_draft_error_message),
                    color = AppColors.Secondary,
                    fontSize = 12.sp
                )
            }
            Button(
                onClick = retry,
                modifier = Modifier.width(72.dp).heightIn(min = 48.dp).testTag("editor_retry"),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(0.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AppColors.Primary)
            ) {
                Text(
                    stringResource(R.string.editor_retry_label),
                    color = AppColors.OnPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }
        }
    }
}
