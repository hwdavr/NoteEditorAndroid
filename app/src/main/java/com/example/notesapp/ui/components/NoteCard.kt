package com.example.notesapp.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.ui.tabs.screen.AppIcon
import com.example.notesapp.ui.theme.AppColors

private val cardShape = RoundedCornerShape(18.dp)

// A note as the All Notes collection shows it: title and, when the note has text, a two-line preview. Shared with
// the link picker. A card without an action is not clickable.
@Composable
fun NoteCard(title: String?, preview: String?, tag: String, previewTag: String, onClick: (() -> Unit)?) {
    Column(
        Modifier.fillMaxWidth().testTag(tag)
            .background(AppColors.Surface, cardShape)
            .border(1.dp, AppColors.Border, cardShape)
            .heightIn(min = 48.dp)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(start = 14.dp, top = 14.dp, end = 14.dp, bottom = if (preview == null) 14.dp else 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        ItemTitle(title ?: stringResource(R.string.home_untitled_note), R.drawable.ic_file_text)
        preview?.let {
            Text(
                it,
                modifier = Modifier.padding(start = 28.dp).testTag(previewTag),
                color = AppColors.Secondary,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun ItemTitle(name: String, icon: Int) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppIcon(icon, AppColors.IconFolder)
        Text(
            name,
            color = AppColors.Text,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
