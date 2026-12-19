package com.example.notesapp.ui.editor.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.ui.editor.viewmodel.EditorUiState
import com.example.notesapp.ui.theme.AppColors

// Disabled content opacity of the design system.
internal const val DISABLED_CONTENT_ALPHA = 0.38f

internal const val FORMAT_TOOL_TAG = "editor_tool_format"

// The bottom bar: the nine-tool rail, or the text-format row in its place when it is open. Both sit on the screen
// background in a 16 dp inset, each a white rail with 16 dp corners, and are one bar the screen keeps above the keyboard.
@Composable
internal fun EditorToolbar(state: EditorUiState, callbacks: EditorCallbacks) {
    Box(Modifier.fillMaxWidth().background(AppColors.Background).padding(horizontal = 16.dp, vertical = 6.dp)) {
        if (state.formatRowOpen) {
            EditorFormatRow(state, callbacks)
        } else {
            ToolRail(state, callbacks)
        }
    }
}

// One tool or format control: an equal share of the rail, the full height of the row, a button that never takes
// focus, dimmed to the disabled opacity when it cannot act, and named for the screen reader.
internal fun Modifier.toolTarget(tag: String, description: String, enabled: Boolean, onClick: () -> Unit): Modifier =
    fillMaxHeight().alpha(if (enabled) 1f else DISABLED_CONTENT_ALPHA).testTag(tag)
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .semantics { contentDescription = description }

// Nine tools share the rail equally. Only Format acts: it opens the format row on an editable note. The other six and
// Undo and Redo are visible and disabled until their own slices.
@Composable
private fun ToolRail(state: EditorUiState, callbacks: EditorCallbacks) {
    Row(
        Modifier.fillMaxWidth().height(48.dp).background(AppColors.Surface, RoundedCornerShape(16.dp)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        EditorActions.toolbar.forEach { action ->
            val format = action.tag == FORMAT_TOOL_TAG
            ToolTile(action, format && state.formatEnabled) { callbacks.formatRow(true) }
        }
    }
}

@Composable
private fun RowScope.ToolTile(action: EditorAction, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.weight(1f).toolTarget(action.tag, stringResource(action.label), enabled, onClick),
        contentAlignment = Alignment.Center
    ) {
        if (action.tag == FORMAT_TOOL_TAG) {
            Text(
                stringResource(R.string.editor_format_text_style),
                color = AppColors.Text,
                fontSize = 16.sp,
                fontWeight = FontWeight.Normal,
                maxLines = 1
            )
        } else {
            Icon(action.icon, contentDescription = null, modifier = Modifier.size(21.dp), tint = AppColors.Text)
        }
    }
}
