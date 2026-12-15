package com.example.notesapp.ui.folders.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.domain.notes.model.CollectionItemType
import com.example.notesapp.ui.folders.viewmodel.CollectionsUiState
import com.example.notesapp.ui.folders.viewmodel.FoldersUiState
import com.example.notesapp.ui.folders.viewmodel.TreeRowUi
import com.example.notesapp.ui.tabs.screen.AppIcon
import com.example.notesapp.ui.tabs.screen.AppSectionTitle
import com.example.notesapp.ui.tabs.screen.AppText
import com.example.notesapp.ui.theme.AppColors

private val ROW_HEIGHT = 37.dp
private val INDENT = 24.dp
private val HEADING_HEIGHT = 30.dp

// The design's more and add icons are centred 37 and 11.5 dp from the row end; these slots put them there in every row.
internal val MORE_SLOT_WIDTH = 26.dp
internal val ADD_SLOT_WIDTH = 24.dp

// What the tree reports: expanding a folder, opening the add sheet for a folder (null is the top level) and opening
// an item's actions sheet.
class TreeActions(
    val onToggle: (String) -> Unit = {},
    val onAdd: (String?) -> Unit = {},
    val onOptions: (String) -> Unit = {},
    val onOpenNote: (String) -> Unit = {}
)

// The My Notes section: heading with its add button, then the account's folders and notes. Its buttons work only on
// a loaded tree, and no rows show before that.
@Composable
fun MyNotesTree(state: FoldersUiState, actions: TreeActions) {
    val loaded = state.collections is CollectionsUiState.Loaded
    Column(Modifier.fillMaxWidth()) {
        MyNotesHeading(loaded, actions)
        if (loaded && state.treeRows.isEmpty()) {
            AppText(R.string.folders_tree_empty, 14, AppColors.Secondary, bold = true, Modifier.padding(top = 12.dp))
        }
        // The design puts the first row 3 dp under the heading and the rows edge to edge.
        Column(Modifier.padding(top = 3.dp)) {
            state.treeRows.forEachIndexed { index, row ->
                // The first row keeps the stable ID of the former sample row, on a wrapper so the row keeps its own tag.
                Box(if (index == 0) Modifier.testTag("sample_folders_item") else Modifier) { TreeRow(row, actions) }
            }
        }
    }
}

@Composable
fun MyNotesHeading(enabled: Boolean, actions: TreeActions) {
    Row(Modifier.fillMaxWidth().height(HEADING_HEIGHT), verticalAlignment = Alignment.CenterVertically) {
        AppSectionTitle(R.string.sample_my_notes)
        Spacer(Modifier.weight(1f))
        AddChip(
            stringResource(R.string.folders_add_to_parent_description, stringResource(R.string.sample_my_notes)),
            "folders_tree_add_root",
            enabled
        ) { actions.onAdd(null) }
    }
}

@Composable
fun TreeRow(row: TreeRowUi, actions: TreeActions) {
    val folder = row.type == CollectionItemType.FOLDER
    val untitled = if (folder) R.string.folders_untitled_folder else R.string.folders_untitled_note
    val name = row.name ?: stringResource(untitled)
    val tag = "folders_tree_row_${row.id}"
    Row(
        Modifier.fillMaxWidth().height(ROW_HEIGHT).padding(start = INDENT * row.depth)
            .clip(RoundedCornerShape(8.dp)).testTag(tag).then(
                when {
                    row.expandable -> Modifier.clickable(role = Role.Button) { actions.onToggle(row.id) }
                    !folder -> Modifier.clickable(role = Role.Button) { actions.onOpenNote(row.id) }
                    else -> Modifier
                }
            ),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Every row reserves the chevron slot so folder and note icons of one level line up.
        Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) {
            if (row.expandable) {
                AppIcon(
                    R.drawable.ic_chevron_right,
                    AppColors.Secondary,
                    Modifier.rotate(if (row.expanded) 90f else 0f)
                )
            }
        }
        AppIcon(if (folder) R.drawable.ic_folder else R.drawable.ic_file_text, AppColors.IconFolder)
        Text(
            name,
            color = AppColors.Text,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        // No gap between the two slots: their icons sit 25.5 dp apart, as in the design.
        Row {
            TreeButton(
                R.drawable.ic_more_horizontal,
                stringResource(R.string.folders_options_description, name),
                "folders_tree_more_${row.id}",
                true,
                MORE_SLOT_WIDTH,
                AppColors.Secondary
            ) { actions.onOptions(row.id) }
            if (folder) {
                TreeButton(
                    R.drawable.ic_plus,
                    stringResource(R.string.folders_add_to_parent_description, name),
                    "folders_tree_add_${row.id}",
                    row.canAdd,
                    ADD_SLOT_WIDTH
                ) { actions.onAdd(row.id) }
            } else {
                // A note has no add button; its slot keeps the more buttons in one column.
                Spacer(Modifier.width(ADD_SLOT_WIDTH))
            }
        }
    }
}

// The design's small icon in a slot as tall as its 37 dp row; Compose widens the touch target to 48 dp.
@Composable
private fun TreeButton(
    icon: Int,
    description: String,
    tag: String,
    enabled: Boolean,
    width: Dp,
    tint: Color = AppColors.Accent,
    onClick: () -> Unit
) {
    Box(
        Modifier.width(width).height(ROW_HEIGHT).clip(RoundedCornerShape(8.dp)).alpha(if (enabled) 1f else 0.45f)
            .testTag(tag)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        AppIcon(icon, tint)
    }
}

// The white 30 dp chip with a plus that ends a section heading. Without an onClick it is an inactive illustration.
@Composable
fun AddChip(description: String, tag: String, enabled: Boolean = true, onClick: (() -> Unit)? = null) {
    Box(
        Modifier.size(HEADING_HEIGHT).clip(CircleShape).background(AppColors.Surface).alpha(if (enabled) 1f else 0.45f)
            .testTag(tag)
            .then(
                if (onClick == null) {
                    Modifier
                } else {
                    Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                }
            )
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        AppIcon(R.drawable.ic_plus, AppColors.Accent)
    }
}
