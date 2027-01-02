package com.example.notesapp.ui.editor.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.domain.notes.editor.bookmark.BookmarkDetails
import com.example.notesapp.ui.theme.AppColors

private val CARD = RoundedCornerShape(18.dp)

/** What a card offers; [actions] is null where the note cannot be changed. */
internal class BookmarkCardActions(val open: () -> Unit, val actions: (() -> Unit)? = null)

// Page text and addresses are data: each reads in its own direction and cannot reorder what is around it.
private fun isolated(text: String) = "\u2068$text\u2069"

/**
 * One bookmark: its title, description and saved address. A tap opens the address; the other actions are behind their
 * own button (web-bookmarks#AC-010). A bookmark that cannot be kept is a placeholder that opens nothing.
 */
@Composable
internal fun BookmarkCard(details: BookmarkDetails, address: String, actions: BookmarkCardActions) {
    if (!details.available) {
        BookmarkPlaceholder()
        return
    }
    val open = stringResource(R.string.bookmark_open_action)
    val description = details.description?.takeIf { it.isNotBlank() }
    val spoken = listOfNotNull(details.title, description, address).joinToString(", ", transform = ::isolated)
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp).border(1.dp, AppColors.Border, CARD),
        verticalAlignment = Alignment.Top
    ) {
        Row(
            Modifier.weight(1f)
                .clickable(onClickLabel = open, role = Role.Button, onClick = actions.open)
                .semantics(mergeDescendants = true) { contentDescription = spoken }
                .testTag("bookmark_block")
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            BookmarkBadge()
            BookmarkText(details.title, description, address)
        }
        actions.actions?.let { show ->
            val label = stringResource(R.string.bookmark_actions_label)
            IconButton(
                onClick = show,
                modifier = Modifier.padding(top = 12.dp, end = 12.dp).size(48.dp).testTag("bookmark_more")
            ) {
                Icon(Icons.Outlined.MoreHoriz, contentDescription = label, tint = AppColors.Text)
            }
        }
    }
}

@Composable
private fun BookmarkBadge(icon: ImageVector = Icons.Outlined.Language, tint: Color = AppColors.IconGlobe) {
    Box(
        Modifier.size(36.dp).background(AppColors.Purple, RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, Modifier.size(20.dp), tint = tint)
    }
}

@Composable
private fun BookmarkText(title: String, description: String?, address: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            title,
            color = AppColors.Text,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(textDirection = TextDirection.Content),
            modifier = Modifier.testTag("bookmark_title")
        )
        if (description != null) {
            Text(
                description,
                color = AppColors.Secondary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(textDirection = TextDirection.Content),
                modifier = Modifier.testTag("bookmark_description")
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            // The address takes only what it needs, so the arrow stays beside it and is never pushed out.
            Text(
                address,
                color = AppColors.Secondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(textDirection = TextDirection.Ltr),
                modifier = Modifier.weight(1f, fill = false).testTag("bookmark_saved_address")
            )
            Icon(
                Icons.AutoMirrored.Outlined.OpenInNew,
                contentDescription = null,
                Modifier.size(12.dp),
                tint = AppColors.Secondary
            )
        }
    }
}

@Composable
private fun BookmarkPlaceholder() {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp).border(1.dp, AppColors.Border, CARD).padding(12.dp)
            .semantics(mergeDescendants = true) {}.testTag("bookmark_unavailable"),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BookmarkBadge(Icons.Outlined.BookmarkBorder, AppColors.Secondary)
        Text(
            stringResource(R.string.bookmark_unavailable),
            color = AppColors.Text,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
