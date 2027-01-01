package com.example.notesapp.ui.editor.screen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.domain.notes.editor.diagram.Diagram
import com.example.notesapp.domain.notes.editor.diagram.DiagramRender
import com.example.notesapp.ui.theme.AppColors

private val SURFACE = RoundedCornerShape(12.dp)
private val PADDING = 16.dp
private val TALLEST = 360.dp
private val STATUS_HEIGHT = 132.dp

/** The chart of one diagram, or why there is none (mermaid-diagrams#AC-003, AC-028). [render] is null meanwhile. */
@Composable
internal fun MermaidChart(render: DiagramRender?, onFullScreen: () -> Unit) {
    when (render) {
        is DiagramRender.Ready -> Chart(render.diagram, onFullScreen)
        DiagramRender.Empty ->
            Status(R.drawable.ic_code, R.string.editor_mermaid_empty_chart, AppColors.Secondary)
        DiagramRender.Unsupported ->
            Status(R.drawable.ic_info_square, R.string.editor_mermaid_unsupported, AppColors.Secondary)
        DiagramRender.Invalid, DiagramRender.Failed ->
            Status(R.drawable.ic_warning, R.string.editor_mermaid_error, AppColors.Error)
        null -> Rendering()
    }
}

// A chart is fitted to the card and never enlarged; the viewer is where it is zoomed.
@Composable
private fun Chart(diagram: Diagram, onFullScreen: () -> Unit) {
    val description = stringResource(R.string.editor_mermaid_chart_description, diagram.labels)
    BoxWithConstraints(Modifier.fillMaxWidth().background(AppColors.Background, SURFACE)) {
        val wide = (maxWidth - PADDING * 2).value / diagram.width
        val fit = minOf(1f, wide, TALLEST.value / diagram.height)
        Canvas(
            Modifier.fillMaxWidth().height((diagram.height * fit).dp + PADDING * 2)
                .semantics { contentDescription = description }
                .testTag("mermaid_chart_canvas")
        ) {
            val unit = fit.dp.toPx()
            translate((size.width - diagram.width * unit) / 2, PADDING.toPx()) {
                scale(unit, unit, pivot = Offset.Zero) { drawDiagram(diagram) }
            }
        }
    }
    Box(Modifier.fillMaxWidth(), Alignment.CenterEnd) {
        Row(
            Modifier.heightIn(min = 48.dp).testTag("mermaid_fullscreen")
                .clickable(role = Role.Button, onClick = onFullScreen)
                .padding(horizontal = 12.dp),
            Arrangement.spacedBy(8.dp),
            Alignment.CenterVertically
        ) {
            IconLabel(R.drawable.ic_expand, R.string.editor_mermaid_full_screen)
        }
    }
}

// The icon and the words say which outcome this is without relying on color.
@Composable
private fun Status(icon: Int, message: Int, color: Color) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = STATUS_HEIGHT).background(AppColors.Background, SURFACE)
            .padding(PADDING)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .testTag("mermaid_chart_status"),
        Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(36.dp).background(AppColors.Surface, SURFACE), Alignment.Center) {
            Icon(painterResource(icon), null, Modifier.size(20.dp), tint = color)
        }
        Text(
            stringResource(message),
            color = color,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun Rendering() {
    val label = stringResource(R.string.editor_mermaid_rendering)
    Box(
        Modifier.fillMaxWidth().height(STATUS_HEIGHT).background(AppColors.Background, SURFACE),
        Alignment.Center
    ) {
        CircularProgressIndicator(
            Modifier.width(24.dp).height(24.dp).semantics { contentDescription = label }
                .testTag("mermaid_rendering"),
            color = AppColors.Primary
        )
    }
}

/** The icon and words of a diagram action. */
@Composable
internal fun IconLabel(icon: Int, name: Int) {
    Icon(painterResource(icon), null, Modifier.size(20.dp), tint = AppColors.Text)
    Text(stringResource(name), color = AppColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
}
