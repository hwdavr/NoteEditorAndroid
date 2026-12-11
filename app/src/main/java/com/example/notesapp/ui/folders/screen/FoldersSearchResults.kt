package com.example.notesapp.ui.folders.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.ui.folders.viewmodel.CollectionsUiState
import com.example.notesapp.ui.folders.viewmodel.FoldersSearchUi
import com.example.notesapp.ui.folders.viewmodel.FoldersUiState
import com.example.notesapp.ui.tabs.screen.AppSectionTitle
import com.example.notesapp.ui.theme.AppColors

// The design centres progress and the empty message this far below the 12 dp section gap under the tiles.
private val MESSAGE_TOP = 32.dp

// What replaces the tree and Shared while a query is not blank. A failed load shows nothing here: the screen already
// shows its one error with Retry under the tiles.
@Composable
fun FoldersSearchArea(state: FoldersUiState, actions: TreeActions) {
    val results = state.search
    when {
        state.collections == CollectionsUiState.Loading -> SearchProgress()
        results == null -> Unit
        results.isEmpty -> Text(
            stringResource(R.string.folders_search_empty_state),
            modifier = Modifier.fillMaxWidth().padding(top = MESSAGE_TOP).testTag("folders_search_empty"),
            color = AppColors.Secondary,
            fontSize = 14.sp,
            textAlign = TextAlign.Center
        )
        else -> SearchResults(results, actions)
    }
}

@Composable
private fun SearchProgress() {
    val loading = stringResource(R.string.folders_collections_loading)
    Box(Modifier.fillMaxWidth().padding(top = MESSAGE_TOP), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            Modifier.size(24.dp).testTag("folders_search_progress").semantics { contentDescription = loading },
            color = AppColors.Primary,
            strokeWidth = 3.dp
        )
    }
}

// My Notes keeps its heading and add button when only shared items match; Shared shows only with a match.
@Composable
private fun SearchResults(results: FoldersSearchUi, actions: TreeActions) {
    Column(
        Modifier.fillMaxWidth().testTag("folders_search_results"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column {
            MyNotesHeading(true, actions)
            Column(Modifier.padding(top = 3.dp)) { results.ownedRows.forEach { TreeRow(it, actions) } }
        }
        if (results.sharedRows.isNotEmpty()) {
            Column {
                AppSectionTitle(R.string.sample_shared)
                results.sharedRows.forEach { TreeRow(it, actions) }
            }
        }
    }
}
