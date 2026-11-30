package com.example.notesapp.ui.sample.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.ui.theme.SampleColors

@Composable
fun SampleText(
    id: Int,
    size: Int = 14,
    color: Color = SampleColors.Text,
    bold: Boolean = false,
    modifier: Modifier = Modifier
) {
    Text(
        stringResource(id),
        modifier = modifier,
        color = color,
        fontSize = size.sp,
        fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal
    )
}

// Cards take the design's padding and item spacing; minimum heights come from the design frames
// (they grow with text scale instead of clipping).
@Composable
fun SampleCard(
    color: Color,
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(14.dp),
    spacing: Dp = 5.dp,
    content: @Composable () -> Unit
) {
    Column(
        modifier.background(color, RoundedCornerShape(18.dp)).padding(padding),
        verticalArrangement = Arrangement.spacedBy(spacing)
    ) {
        content()
    }
}

@Composable
fun SampleSectionTitle(id: Int) {
    SampleText(id, 18, bold = true)
}

@Composable
fun SampleIcon(icon: ImageVector, tint: Color = SampleColors.Primary, modifier: Modifier = Modifier) {
    Icon(icon, contentDescription = null, tint = tint, modifier = modifier.size(20.dp))
}

@Composable
fun SampleSearch() {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            Modifier.weight(1f).background(SampleColors.Search, RoundedCornerShape(8.dp)).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SampleIcon(Icons.Outlined.Search, SampleColors.Secondary)
            SampleText(R.string.sample_search, color = SampleColors.Secondary)
        }
        Box(
            Modifier.size(38.dp).background(SampleColors.Yellow, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            SampleIcon(Icons.Outlined.PersonOutline, SampleColors.Text)
        }
    }
}
