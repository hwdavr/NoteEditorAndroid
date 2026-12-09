package com.example.notesapp.ui.folders.screen

import androidx.annotation.DrawableRes
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.domain.notes.model.CollectionKind
import com.example.notesapp.ui.folders.viewmodel.CollectionsUiState
import com.example.notesapp.ui.tabs.screen.AppCard
import com.example.notesapp.ui.tabs.screen.AppIcon
import com.example.notesapp.ui.tabs.screen.AppText
import com.example.notesapp.ui.theme.AppColors

private data class TileSpec(
    val kind: CollectionKind,
    @StringRes val title: Int,
    @PluralsRes val count: Int,
    @DrawableRes val icon: Int,
    val tint: Color,
    val fill: Color,
    val tag: String
)

private val tiles = listOf(
    TileSpec(
        CollectionKind.ALL_NOTES,
        R.string.sample_all,
        R.plurals.folders_collection_notes_count,
        R.drawable.ic_notebook,
        AppColors.IconNotebook,
        AppColors.Gray,
        "folders_collection_all_notes"
    ),
    TileSpec(
        CollectionKind.FAVORITES,
        R.string.sample_favorites,
        R.plurals.folders_collection_items_count,
        R.drawable.ic_star,
        AppColors.IconStar,
        AppColors.Yellow,
        "folders_collection_favorites"
    ),
    TileSpec(
        CollectionKind.ARCHIVE,
        R.string.sample_archive,
        R.plurals.folders_collection_items_count,
        R.drawable.ic_archive,
        AppColors.IconFolder,
        AppColors.Purple,
        "folders_collection_archive"
    )
)

// The three collection tiles. They show counts and open only when the items are loaded.
@Composable
fun CollectionTiles(state: CollectionsUiState, onOpen: (CollectionKind) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.forEach { tile ->
            val loaded = state as? CollectionsUiState.Loaded
            AppCard(
                tile.fill,
                Modifier.weight(1f)
                    .heightIn(min = 98.dp)
                    .testTag(tile.tag)
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(enabled = loaded != null, role = Role.Button) { onOpen(tile.kind) },
                padding = PaddingValues(11.dp),
                spacing = 7.dp
            ) {
                Box(
                    Modifier.size(33.dp).background(AppColors.Surface, RoundedCornerShape(11.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    AppIcon(tile.icon, tile.tint)
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    AppText(tile.title, 14, bold = false)
                    TileCount(state, tile)
                }
            }
        }
    }
}

// The line keeps its height in every state, so the content below never moves.
@Composable
private fun TileCount(state: CollectionsUiState, tile: TileSpec) {
    val text = when (state) {
        is CollectionsUiState.Loaded -> {
            val count = state.items(tile.kind).size
            pluralStringResource(tile.count, count, count)
        }
        CollectionsUiState.Loading -> " "
        CollectionsUiState.Error -> stringResource(R.string.folders_count_unavailable)
    }
    Box(contentAlignment = Alignment.CenterStart) {
        Text(text, color = AppColors.Secondary, fontSize = 11.sp)
        if (state == CollectionsUiState.Loading) {
            val loading = stringResource(R.string.folders_collections_loading)
            CircularProgressIndicator(
                Modifier.size(12.dp).testTag("folders_collections_progress")
                    .semantics { contentDescription = loading },
                color = AppColors.Secondary,
                strokeWidth = 1.5.dp
            )
        }
    }
}

@Composable
fun CollectionsError(onRetry: () -> Unit) {
    Column(Modifier.testTag("folders_collections_error")) {
        AppText(R.string.folders_collections_error, 13, AppColors.Secondary)
        Box(
            Modifier.heightIn(min = 48.dp).testTag("folders_collections_retry")
                .clickable(role = Role.Button, onClick = onRetry),
            contentAlignment = Alignment.CenterStart
        ) {
            AppText(R.string.folders_collections_retry, 14, AppColors.Primary, bold = true)
        }
    }
}
