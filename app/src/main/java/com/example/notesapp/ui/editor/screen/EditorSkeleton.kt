package com.example.notesapp.ui.editor.screen

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.notesapp.R
import com.example.notesapp.ui.components.Shimmer
import com.example.notesapp.ui.components.ShimmerBlock
import com.example.notesapp.ui.theme.AppColors

// Geometry of the approved frame (editor-skeleton-shimmer): inset, gap below the top bar, then block sizes.
private val CONTENT_INSET = 16.dp
private val TITLE_TOP_GAP = 28.dp
private val SKELETON_HEIGHT = 288.dp
private val TITLE_BAR = ShimmerBlock(top = 0.dp, height = 28.dp, cornerRadius = 8.dp, width = 150.dp)
private val LINE_SIZE = 14.dp to 7.dp
private val LINE_PITCH = 28.dp

private val FIRST_PARAGRAPH = listOf(1f, 0.90f, 0.95f, 0.58f)
private val SECOND_PARAGRAPH = listOf(0.79f, 1f, 0.69f)

private fun lines(top: Dp, fractions: List<Float>) = fractions.mapIndexed { index, fraction ->
    ShimmerBlock(top + LINE_PITCH * index, LINE_SIZE.first, LINE_SIZE.second, widthFraction = fraction)
}

// The title bar and seven body lines of the approved skeleton, as blocks of one surface.
private val SKELETON_BLOCKS = listOf(TITLE_BAR) + lines(76.dp, FIRST_PARAGRAPH) + lines(218.dp, SECOND_PARAGRAPH)

// Shown while a note loads: no text, no ring. One surface, so the title bar and lines share one sweep; the surface is
// the only node, announced once as "Loading note…", and the blocks are not exposed to the reader.
@Composable
internal fun EditorSkeleton(modifier: Modifier = Modifier) {
    val label = stringResource(R.string.editor_loading)
    Shimmer(
        SKELETON_BLOCKS,
        AppColors.Gray,
        AppColors.Surface,
        modifier.fillMaxWidth().padding(start = CONTENT_INSET, end = CONTENT_INSET, top = TITLE_TOP_GAP)
            .height(SKELETON_HEIGHT).testTag("editor_loading_skeleton")
            .semantics {
                contentDescription = label
                liveRegion = LiveRegionMode.Polite
            }
    )
}
