package com.example.notesapp.ui.editor.screen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.ui.theme.AppColors

private data class LinkButtonLook(val container: Color, val content: Color, val border: BorderStroke? = null)

// The two actions on the link the cursor is in, above the toolbar.
@Composable
internal fun EditorLinkBar(open: () -> Unit, remove: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(AppColors.Background)
            .padding(start = 16.dp, end = 16.dp, top = 6.dp).testTag("editor_link_bar"),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        LinkButton(
            R.string.note_link_picker_remove_link,
            Icons.Outlined.LinkOff,
            "editor_link_remove",
            LinkButtonLook(AppColors.Surface, AppColors.Error, BorderStroke(1.dp, AppColors.Error.copy(alpha = 0.35f))),
            remove
        )
        LinkButton(
            R.string.editor_link_open,
            Icons.Outlined.OpenInNew,
            "editor_link_open",
            LinkButtonLook(AppColors.Primary, AppColors.Surface),
            open
        )
    }
}

@Composable
private fun RowScope.LinkButton(label: Int, icon: ImageVector, tag: String, look: LinkButtonLook, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.weight(1f).height(48.dp).testTag(tag),
        shape = RoundedCornerShape(12.dp),
        border = look.border,
        contentPadding = PaddingValues(horizontal = 8.dp),
        colors = ButtonDefaults.buttonColors(containerColor = look.container, contentColor = look.content)
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(label), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}
