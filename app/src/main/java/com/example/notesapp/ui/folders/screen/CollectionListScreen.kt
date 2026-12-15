package com.example.notesapp.ui.folders.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.domain.notes.model.CollectionKind
import com.example.notesapp.ui.folders.viewmodel.CollectionRowUi
import com.example.notesapp.ui.tabs.screen.AppIcon
import com.example.notesapp.ui.theme.AppColors

private val itemShape = RoundedCornerShape(18.dp)

// Read-only list of one collection. Rows have no action; back is the only control.
@Composable
fun CollectionListScreen(
    parentPadding: PaddingValues,
    kind: CollectionKind,
    items: List<CollectionRowUi>,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenNote: (String) -> Unit = {}
) {
    BackHandler(onBack = onBack)
    Column(modifier.padding(parentPadding).padding(start = 15.dp, end = 25.dp)) {
        CollectionHeader(kind, onBack)
        if (items.isEmpty()) {
            // The design places the message above the middle of the space under the header.
            Box(
                Modifier.weight(1f).fillMaxWidth().padding(start = 10.dp, bottom = 96.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    stringResource(R.string.folders_collection_empty),
                    modifier = Modifier.testTag("collection_empty"),
                    color = AppColors.Secondary,
                    fontSize = 14.sp
                )
            }
        } else {
            LazyColumn(
                Modifier.weight(1f).testTag("collection_list"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(items, key = { it.id }) { item ->
                    when (item) {
                        is CollectionRowUi.Note -> NoteItem(
                            item,
                            if (kind == CollectionKind.ARCHIVE) null else onOpenNote
                        )
                        is CollectionRowUi.Folder -> FolderItem(item)
                    }
                }
            }
        }
    }
}

@Composable
private fun CollectionHeader(kind: CollectionKind, onBack: () -> Unit) {
    val title = when (kind) {
        CollectionKind.ALL_NOTES -> R.string.sample_all
        CollectionKind.FAVORITES -> R.string.sample_favorites
        CollectionKind.ARCHIVE -> R.string.sample_archive
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        // The 48 dp target extends into the margin so the chevron starts at the design's 15 dp inset.
        IconButton(onClick = onBack, modifier = Modifier.offset(x = (-13).dp).testTag("collection_back")) {
            Icon(
                painterResource(R.drawable.ic_chevron_left),
                contentDescription = stringResource(R.string.folders_collection_back),
                tint = AppColors.Text
            )
        }
        Text(
            stringResource(title),
            modifier = Modifier.offset(x = (-13).dp).testTag("collection_title"),
            color = AppColors.Text,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun NoteItem(item: CollectionRowUi.Note, onOpenNote: ((String) -> Unit)?) {
    Column(
        Modifier.fillMaxWidth().testTag("collection_note_card")
            .background(AppColors.Surface, itemShape)
            .border(1.dp, AppColors.Border, itemShape)
            .heightIn(min = 48.dp)
            .then(if (onOpenNote != null) Modifier.clickable { onOpenNote(item.id) } else Modifier)
            .padding(start = 14.dp, top = 14.dp, end = 14.dp, bottom = if (item.preview == null) 14.dp else 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        ItemTitle(item.name ?: stringResource(R.string.home_untitled_note), R.drawable.ic_file_text)
        item.preview?.let {
            Text(
                it,
                modifier = Modifier.padding(start = 28.dp).testTag("collection_note_preview"),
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
private fun FolderItem(item: CollectionRowUi.Folder) {
    Box(
        Modifier.fillMaxWidth().testTag("collection_folder_row")
            .background(AppColors.Purple, itemShape)
            .heightIn(min = 48.dp)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        ItemTitle(item.name ?: stringResource(R.string.folders_untitled_folder), R.drawable.ic_folder)
    }
}

@Composable
private fun ItemTitle(name: String, icon: Int) {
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
