package com.example.notesapp.ui.sample.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.notesapp.R
import com.example.notesapp.ui.theme.SampleColors

@Composable
fun SampleHomeScreen(modifier: Modifier = Modifier) {
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SampleSearch()
        SampleSectionTitle(R.string.sample_recent)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                Triple(R.string.sample_all, R.string.sample_76, SampleColors.Gray),
                Triple(R.string.sample_ideas, R.string.sample_24, SampleColors.Mint),
                Triple(R.string.sample_favorites, R.string.sample_12, SampleColors.Yellow),
                Triple(R.string.sample_personal, R.string.sample_9, SampleColors.Purple)
            ).forEachIndexed { index, (title, count, color) ->
                val icon = listOf(
                    Icons.Outlined.StickyNote2,
                    Icons.Outlined.Lightbulb,
                    Icons.Outlined.StarBorder,
                    Icons.Outlined.FavoriteBorder
                )[index]
                SampleCard(color, Modifier.width(104.dp)) {
                    SampleIcon(
                        icon,
                        modifier = Modifier.background(SampleColors.Surface, RoundedCornerShape(12.dp)).padding(8.dp)
                    )
                    SampleText(title)
                    SampleText(count, 12, SampleColors.Secondary)
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            SampleSectionTitle(R.string.sample_notes_ideas)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SampleCard(
                    SampleColors.Purple,
                    Modifier.testTag("sample_home_note").heightIn(min = 187.dp),
                    spacing = 8.dp
                ) {
                    SampleText(R.string.sample_project, modifier = Modifier.heightIn(min = 40.dp))
                    SampleText(
                        R.string.sample_project_body,
                        13,
                        SampleColors.Secondary,
                        modifier = Modifier.heightIn(min = 90.dp)
                    )
                    SampleText(R.string.sample_project_meta, 11, SampleColors.Primary)
                }
                SampleCard(SampleColors.Mint) {
                    SampleText(R.string.sample_palette)
                    SampleText(R.string.sample_palette_body, 12, SampleColors.Secondary)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SampleCard(SampleColors.Surface) {
                    SampleText(R.string.sample_brutalist)
                    SampleText(R.string.sample_brutalist_body, 13, SampleColors.Secondary)
                    SampleText(R.string.sample_brutalist_meta, 11, SampleColors.Secondary)
                }
                SampleCard(SampleColors.Yellow) {
                    SampleText(R.string.sample_travel_ideas)
                    SampleText(R.string.sample_travel_body, 13, SampleColors.Secondary)
                    SampleText(R.string.sample_travel_meta, 11, SampleColors.Secondary)
                }
            }
        }
    }
}
