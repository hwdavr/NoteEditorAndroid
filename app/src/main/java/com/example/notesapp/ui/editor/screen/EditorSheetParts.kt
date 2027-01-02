package com.example.notesapp.ui.editor.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.ui.items.screen.SheetPrimaryButton
import com.example.notesapp.ui.tabs.screen.SheetActionRow
import com.example.notesapp.ui.theme.AppColors

/** The row that ends an editor sheet: Cancel beside the one action that applies what the sheet holds. */
@Composable
internal fun EditorSheetButtons(
    cancelTag: String,
    onCancel: () -> Unit,
    confirm: SheetConfirm,
    label: @Composable RowScope.() -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        SheetActionRow(topPadding = 16.dp, onCancel = onCancel, cancelEnabled = true, cancelTag = cancelTag) {
            SheetPrimaryButton(confirm.onClick, confirm.enabled, Modifier.weight(1f).testTag(confirm.tag), label)
        }
    }
}

internal class SheetConfirm(val onClick: () -> Unit, val enabled: Boolean, val tag: String)

/** One action of a block's sheet; with no [onClick] it is shown as unavailable. */
@Composable
internal fun EditorSheetOption(
    icon: ImageVector,
    label: Int,
    modifier: Modifier,
    color: Color,
    onClick: (() -> Unit)?
) {
    val enabled = onClick != null
    Row(
        modifier.fillMaxWidth().heightIn(min = 52.dp).alpha(if (enabled) 1f else DISABLED_CONTENT_ALPHA)
            .clickable(enabled = enabled, role = Role.Button) { onClick?.invoke() }
            .semantics { if (!enabled) disabled() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        val tint = if (color == AppColors.Error) color else AppColors.Secondary
        Icon(icon, contentDescription = null, Modifier.size(20.dp), tint = tint)
        Text(stringResource(label), color = color, fontSize = 16.sp)
    }
}

internal class NoteStyle(val color: Color, val iconSize: Dp, val fontSize: TextUnit, val weight: FontWeight? = null)

/** A short message with its icon, read out once when it appears without moving the screen reader's focus. */
@Composable
internal fun EditorIconNote(icon: ImageVector, message: Int, style: NoteStyle, modifier: Modifier) {
    Row(
        modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, Modifier.size(style.iconSize), tint = style.color)
        Text(stringResource(message), color = style.color, fontSize = style.fontSize, fontWeight = style.weight)
    }
}
