package com.example.notesapp.ui.editor.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.domain.notes.editor.richtext.BlockType
import com.example.notesapp.ui.theme.AppColors

private val PANEL_HEIGHT = 304.dp

private class BlockTile(val label: Int, val icon: ImageVector, val tag: String, val type: BlockType? = null)

private val BASIC = with(Icons.Outlined) {
    listOf(
        BlockTile(R.string.editor_block_text, Icons.AutoMirrored.Outlined.Notes, "editor_block_text"),
        BlockTile(R.string.editor_block_heading_1, Title, "editor_block_heading_1", BlockType.HEADING_1),
        BlockTile(R.string.editor_block_heading_2, Title, "editor_block_heading_2", BlockType.HEADING_2),
        BlockTile(R.string.editor_block_heading_3, Title, "editor_block_heading_3", BlockType.HEADING_3),
        BlockTile(R.string.editor_block_heading_4, Title, "editor_block_heading_4", BlockType.HEADING_4),
        BlockTile(
            R.string.editor_block_bulleted,
            Icons.AutoMirrored.Outlined.FormatListBulleted,
            "editor_block_bulleted",
            BlockType.BULLETED
        ),
        BlockTile(R.string.editor_block_numbered, FormatListNumbered, "editor_block_numbered", BlockType.NUMBERED),
        BlockTile(R.string.editor_block_todo, CheckBoxOutlineBlank, "editor_block_todo", BlockType.TODO),
        BlockTile(
            R.string.editor_block_toggle,
            Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            "editor_block_toggle",
            BlockType.TOGGLE
        ),
        BlockTile(R.string.editor_block_callout, Info, "editor_block_callout", BlockType.CALLOUT),
        BlockTile(R.string.editor_block_quote, FormatQuote, "editor_block_quote", BlockType.QUOTE)
    )
}

// Code, Web bookmark and Mermaid can be used; the charts are shown so the user knows of them.
private val ADVANCED = with(Icons.Outlined) {
    listOf(
        BlockTile(R.string.editor_block_code, Code, "editor_block_code"),
        BlockTile(R.string.editor_block_web_bookmark, Language, "editor_block_web_bookmark"),
        BlockTile(R.string.editor_block_mermaid, Dashboard, "editor_block_mermaid"),
        BlockTile(R.string.editor_block_bar_chart, BarChart, "editor_block_bar_chart"),
        BlockTile(R.string.editor_block_line_chart, Icons.AutoMirrored.Outlined.ShowChart, "editor_block_line_chart"),
        BlockTile(R.string.editor_block_pie_chart, PieChart, "editor_block_pie_chart")
    )
}

/** The block types the Add tool offers, below the toolbar in the keyboard's place. [onSource] is true for Mermaid. */
@Composable
internal fun EditorBlocksPanel(onPick: (BlockType?) -> Unit, onSource: (Boolean) -> Unit, onBookmark: () -> Unit = {}) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxWidth().height(PANEL_HEIGHT).background(AppColors.Surface)
            .testTag("basic_blocks_panel"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) { PanelHeading(R.string.editor_basic_blocks) }
        // The last basic tile, Quote, spans both columns.
        items(BASIC, span = { GridItemSpan(if (it === BASIC.last()) maxLineSpan else 1) }) { tile ->
            PanelTile(tile, enabled = true) { onPick(tile.type) }
        }
        item(span = { GridItemSpan(maxLineSpan) }) { PanelHeading(R.string.editor_advanced_blocks) }
        items(ADVANCED) { tile ->
            val diagram = tile.label == R.string.editor_block_mermaid
            val bookmark = tile.label == R.string.editor_block_web_bookmark
            val source = diagram || tile.label == R.string.editor_block_code
            PanelTile(tile, enabled = source || bookmark) {
                if (bookmark) onBookmark() else if (source) onSource(diagram)
            }
        }
    }
}

@Composable
private fun PanelHeading(label: Int) {
    Box(Modifier.height(29.dp), Alignment.CenterStart) {
        Text(
            stringResource(label),
            Modifier.semantics { heading() },
            color = AppColors.Text,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun PanelTile(tile: BlockTile, enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Row(
        Modifier.fillMaxWidth().height(48.dp).alpha(if (enabled) 1f else DISABLED_CONTENT_ALPHA)
            .border(1.dp, AppColors.Border, shape).testTag(tile.tag)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(tile.icon, contentDescription = null, Modifier.size(20.dp), tint = AppColors.Secondary)
        Text(
            stringResource(tile.label),
            color = AppColors.Text,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}
