package com.example.notesapp.ui.tabs.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.notesapp.R
import com.example.notesapp.domain.notes.model.CollectionKind
import com.example.notesapp.ui.folders.screen.CollectionListScreen
import com.example.notesapp.ui.folders.screen.CollectionTiles
import com.example.notesapp.ui.folders.screen.CollectionsError
import com.example.notesapp.ui.folders.viewmodel.CollectionsUiState
import com.example.notesapp.ui.folders.viewmodel.FoldersUiState
import com.example.notesapp.ui.theme.AppColors

// The Collections tiles are the account's own; search, the folder tree and Shared are still sample content.
@Composable
fun FoldersScreen(
    parentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    state: FoldersUiState = FoldersUiState(),
    onOpenCollection: (CollectionKind) -> Unit = {},
    onCloseCollection: () -> Unit = {},
    onRetry: () -> Unit = {}
) {
    val loaded = state.collections as? CollectionsUiState.Loaded
    if (loaded != null && state.open != null) {
        CollectionListScreen(
            parentPadding,
            state.open,
            loaded.items(state.open),
            onCloseCollection,
            modifier
        )
        return
    }
    // The approved frame's content column is 350 dp wide, 15 dp from the left.
    Column(
        modifier.padding(parentPadding).verticalScroll(rememberScrollState())
            .padding(start = 15.dp, top = 9.dp, end = 25.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AppSearch()
        AppSectionTitle(R.string.sample_collections)
        CollectionTiles(state.collections, onOpenCollection)
        if (state.collections == CollectionsUiState.Error) CollectionsError(onRetry)
        FolderSection(R.string.sample_my_notes)
        listOf(
            R.string.sample_personal,
            R.string.sample_travel_plans,
            R.string.sample_hong_kong,
            R.string.sample_health,
            R.string.sample_work,
            R.string.sample_ideas
        ).forEachIndexed { index, title ->
            FolderRow(title, index in 1..3, index == 2)
        }
        FolderSection(R.string.sample_shared)
        listOf(R.string.sample_alex, R.string.sample_client, R.string.sample_roadmap).forEach {
            FolderRow(it, false, true)
        }
    }
}

@Composable
private fun FolderRow(title: Int, nested: Boolean, note: Boolean) {
    // Every design row is 37 dp tall with its label centred.
    Row(
        Modifier.fillMaxWidth().height(
            37.dp
        ).then(
            if (title == R.string.sample_personal) Modifier.testTag("sample_folders_item") else Modifier
        ).padding(start = if (nested) 24.dp else 0.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!note) AppIcon(R.drawable.ic_chevron_right, AppColors.Secondary)
        AppIcon(
            if (note) R.drawable.ic_file_text else R.drawable.ic_folder,
            AppColors.IconFolder
        )
        AppText(title)
        Spacer(Modifier.weight(1f))
        AppIcon(R.drawable.ic_more_horizontal, AppColors.Secondary)
        AppIcon(R.drawable.ic_plus, AppColors.Accent)
    }
}

@Composable
private fun FolderSection(title: Int) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        AppSectionTitle(title)
        Spacer(Modifier.weight(1f))
        AppIcon(R.drawable.ic_plus, AppColors.Accent)
    }
}
