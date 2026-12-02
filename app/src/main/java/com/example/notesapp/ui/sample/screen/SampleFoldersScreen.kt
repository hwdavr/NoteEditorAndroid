package com.example.notesapp.ui.sample.screen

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.notesapp.R
import com.example.notesapp.ui.theme.AppColors

@Composable
fun SampleFoldersScreen(parentPadding: PaddingValues, modifier: Modifier = Modifier) {
    Column(
        modifier.padding(parentPadding).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SampleSearch()
        SampleSectionTitle(R.string.sample_collections)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                Triple(R.string.sample_all, R.string.sample_12, Icons.Outlined.StickyNote2),
                Triple(R.string.sample_favorites, R.string.sample_3, Icons.Outlined.StarBorder),
                Triple(R.string.sample_archive, R.string.sample_0, Icons.Outlined.Archive)
            ).forEachIndexed { index, (title, count, icon) ->
                val color = listOf(AppColors.Gray, AppColors.Yellow, AppColors.Purple)[index]
                SampleCard(color, Modifier.weight(1f)) {
                    SampleIcon(icon)
                    SampleText(title)
                    SampleText(count, 12, AppColors.Secondary)
                }
            }
        }
        SampleFolderSection(R.string.sample_my_notes)
        listOf(
            R.string.sample_personal,
            R.string.sample_travel_plans,
            R.string.sample_hong_kong,
            R.string.sample_health,
            R.string.sample_work,
            R.string.sample_ideas
        ).forEachIndexed { index, title ->
            SampleFolderRow(title, index in 1..3, index == 2)
        }
        SampleFolderSection(R.string.sample_shared)
        listOf(R.string.sample_alex, R.string.sample_client, R.string.sample_roadmap).forEach {
            SampleFolderRow(it, false, true)
        }
    }
}

@Composable
private fun SampleFolderRow(title: Int, nested: Boolean, note: Boolean) {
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
        if (!note) SampleIcon(Icons.Outlined.ChevronRight, AppColors.Secondary)
        SampleIcon(if (note) Icons.Outlined.Description else Icons.Outlined.Folder)
        SampleText(title)
        Spacer(Modifier.weight(1f))
        SampleIcon(Icons.Outlined.MoreHoriz, AppColors.Secondary)
        SampleIcon(Icons.Outlined.Add)
    }
}

@Composable
private fun SampleFolderSection(title: Int) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SampleSectionTitle(title)
        Spacer(Modifier.weight(1f))
        SampleIcon(Icons.Outlined.Add)
    }
}
