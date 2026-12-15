package com.example.notesapp.ui.tabs.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.notesapp.R
import com.example.notesapp.ui.folders.screen.ADD_SLOT_WIDTH
import com.example.notesapp.ui.folders.screen.AddChip
import com.example.notesapp.ui.folders.screen.CollectionListScreen
import com.example.notesapp.ui.folders.screen.CollectionTiles
import com.example.notesapp.ui.folders.screen.CollectionsError
import com.example.notesapp.ui.folders.screen.FoldersSearchArea
import com.example.notesapp.ui.folders.screen.FoldersSheet
import com.example.notesapp.ui.folders.screen.MORE_SLOT_WIDTH
import com.example.notesapp.ui.folders.screen.MyNotesTree
import com.example.notesapp.ui.folders.screen.SheetActions
import com.example.notesapp.ui.folders.screen.TreeActions
import com.example.notesapp.ui.folders.viewmodel.CollectionsUiState
import com.example.notesapp.ui.folders.viewmodel.FoldersUiState
import com.example.notesapp.ui.theme.AppColors

// The Collections tiles, the My Notes tree and the search are the account's own; the Shared section outside a search is
// still sample content.
@Composable
fun FoldersScreen(
    parentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    state: FoldersUiState = FoldersUiState(),
    actions: FoldersActions = FoldersActions()
) {
    val loaded = state.collections as? CollectionsUiState.Loaded
    if (loaded != null && state.open != null) {
        CollectionListScreen(
            parentPadding,
            state.open,
            loaded.items(state.open),
            actions.onCloseCollection,
            modifier,
            onOpenNote = actions.onOpenNote
        )
        return
    }
    val focusManager = LocalFocusManager.current
    // Opening a sheet or a collection closes the search keyboard first.
    val treeActions = TreeActions(
        actions.onToggle,
        { parentId ->
            focusManager.clearFocus()
            actions.onAdd(parentId)
        },
        { itemId ->
            focusManager.clearFocus()
            actions.onOptions(itemId)
        },
        { noteId ->
            focusManager.clearFocus()
            actions.onOpenNote(noteId)
        }
    )
    // The approved frame's content column is 350 dp wide, 15 dp from the left.
    Column(
        modifier.padding(parentPadding).nestedScroll(rememberKeyboardDismissOnDrag())
            .verticalScroll(rememberScrollState())
            .padding(start = 15.dp, top = 9.dp, end = 25.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AppSearch(
            input = SearchInput(
                state.searchQuery,
                actions.onSearchQueryChange,
                "folders_search_field",
                "folders_search_clear"
            )
        )
        AppSectionTitle(R.string.sample_collections)
        CollectionTiles(state.collections) { kind ->
            focusManager.clearFocus()
            actions.onOpenCollection(kind)
        }
        if (state.collections == CollectionsUiState.Error) CollectionsError(actions.onRetry)
        if (state.isSearching) {
            FoldersSearchArea(state, treeActions)
        } else {
            MyNotesTree(state, treeActions)
            // The design stacks the heading and its rows edge to edge, 37 dp per row.
            Column(Modifier.fillMaxWidth()) {
                FolderSection(R.string.sample_shared)
                listOf(R.string.sample_alex, R.string.sample_client, R.string.sample_roadmap).forEach {
                    FolderRow(it, false, true)
                }
            }
        }
    }
    state.sheet?.let {
        FoldersSheet(
            it,
            SheetActions(actions.onChooseKind, actions.onNameChange, actions.onCreate, actions.onDismissSheet)
        )
    }
}

@Composable
private fun FolderRow(title: Int, nested: Boolean, note: Boolean) {
    // Every design row is 37 dp tall with its label centred.
    Row(
        Modifier.fillMaxWidth().height(
            37.dp
        ).then(
            Modifier
        ).padding(start = if (nested) 24.dp else 0.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Every row reserves the chevron slot, as the tree does, so note and folder icons line up.
        Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) {
            if (!note) AppIcon(R.drawable.ic_chevron_right, AppColors.Secondary)
        }
        AppIcon(
            if (note) R.drawable.ic_file_text else R.drawable.ic_folder,
            AppColors.IconFolder
        )
        AppText(title)
        Spacer(Modifier.weight(1f))
        // The design's more and add columns, the same slots the tree rows use.
        Row {
            Box(Modifier.width(MORE_SLOT_WIDTH), contentAlignment = Alignment.Center) {
                AppIcon(R.drawable.ic_more_horizontal, AppColors.Secondary)
            }
            Box(Modifier.width(ADD_SLOT_WIDTH), contentAlignment = Alignment.Center) {
                AppIcon(R.drawable.ic_plus, AppColors.Accent)
            }
        }
    }
}

@Composable
private fun FolderSection(title: Int) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        AppSectionTitle(title)
        Spacer(Modifier.weight(1f))
        AddChip(stringResource(R.string.folders_add_subfolder_description), "folders_shared_add")
    }
}
