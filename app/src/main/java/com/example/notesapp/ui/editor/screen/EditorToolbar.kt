package com.example.notesapp.ui.editor.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.notesapp.ui.theme.AppColors

// Disabled content opacity of the design system.
internal const val DISABLED_CONTENT_ALPHA = 0.38f

// Undo and Redo stay fixed at the end; the other tools scroll when the screen is narrower than the approved frame.
private const val FIXED_TOOLS = 2

@Composable
internal fun EditorToolbar() {
    val (scrolling, fixed) = EditorActions.toolbar.chunked(EditorActions.toolbar.size - FIXED_TOOLS)
    Row(
        Modifier.fillMaxWidth().alpha(DISABLED_CONTENT_ALPHA).background(AppColors.Background)
            .padding(horizontal = 16.dp, vertical = 6.dp).height(48.dp)
            .background(AppColors.Surface, RoundedCornerShape(16.dp)).padding(start = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            scrolling.forEach { ToolTile(it, Modifier.size(36.dp)) }
        }
        fixed.forEach { ToolTile(it, Modifier.width(28.dp).height(36.dp)) }
    }
}

@Composable
private fun ToolTile(action: EditorAction, modifier: Modifier) {
    val description = stringResource(action.label)
    Box(
        modifier.testTag(action.tag).semantics {
            disabled()
            contentDescription = description
        },
        contentAlignment = Alignment.Center
    ) {
        Icon(action.icon, contentDescription = null, modifier = Modifier.size(21.dp), tint = AppColors.Text)
    }
}
