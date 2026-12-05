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
import com.example.notesapp.ui.theme.AppColors

@Composable
fun FoldersScreen(parentPadding: PaddingValues, modifier: Modifier = Modifier) {
    Column(
        modifier.padding(parentPadding).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AppSearch()
        AppSectionTitle(R.string.sample_collections)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                Triple(R.string.sample_all, R.string.sample_12, R.drawable.ic_notebook),
                Triple(R.string.sample_favorites, R.string.sample_3, R.drawable.ic_star),
                Triple(R.string.sample_archive, R.string.sample_0, R.drawable.ic_archive)
            ).forEachIndexed { index, (title, count, icon) ->
                val tint = listOf(AppColors.IconNotebook, AppColors.IconStar, AppColors.IconFolder)[index]
                val color = listOf(AppColors.Gray, AppColors.Yellow, AppColors.Purple)[index]
                AppCard(color, Modifier.weight(1f)) {
                    AppIcon(icon, tint)
                    AppText(title)
                    AppText(count, 12, AppColors.Secondary)
                }
            }
        }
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
            if (note) AppColors.IconNote else AppColors.IconFolder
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
