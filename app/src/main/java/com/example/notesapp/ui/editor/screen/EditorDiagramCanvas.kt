package com.example.notesapp.ui.editor.screen

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint as ComposePaint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import com.example.notesapp.domain.notes.editor.diagram.Diagram
import com.example.notesapp.domain.notes.editor.diagram.DiagramAnchor
import com.example.notesapp.domain.notes.editor.diagram.DiagramRole
import com.example.notesapp.domain.notes.editor.diagram.DiagramShape
import com.example.notesapp.domain.notes.editor.diagram.DiagramStep
import com.example.notesapp.ui.theme.AppColors

private const val NODE_CORNER = 8f

/** What a screen reader is told a chart holds: its labels in drawing order. */
internal val Diagram.labels: String
    get() = shapes.filterIsInstance<DiagramShape.Label>().joinToString { it.text }

private val DiagramRole.color: Color
    get() = when (this) {
        DiagramRole.NODE -> AppColors.Purple
        DiagramRole.BORDER -> AppColors.SheetGrabber
        DiagramRole.LINE -> AppColors.Secondary
        DiagramRole.TEXT -> AppColors.Text
    }

private val DiagramShape.Path.path: Path
    get() = Path().also { path ->
        steps.forEach { step ->
            when (step) {
                is DiagramStep.Move -> path.moveTo(step.x, step.y)
                is DiagramStep.Line -> path.lineTo(step.x, step.y)
                is DiagramStep.Curve -> path.cubicTo(step.x1, step.y1, step.x2, step.y2, step.x, step.y)
                DiagramStep.Close -> path.close()
            }
        }
    }

/** Draws the diagram in its own units, colored for the theme in effect; the caller scales and places it. */
internal fun DrawScope.drawDiagram(diagram: Diagram) {
    diagram.shapes.forEach { shape ->
        when (shape) {
            is DiagramShape.Path -> drawShape(shape)
            is DiagramShape.Label -> drawLabel(shape)
        }
    }
}

private fun DrawScope.drawShape(shape: DiagramShape.Path) {
    val path = shape.path
    // Nodes are the design's rounded, borderless boxes; the shared file keeps its own outlines.
    val node = shape.fill == DiagramRole.NODE
    shape.fill?.let { role ->
        if (node) drawRounded(path, role.color) else drawPath(path, role.color)
    }
    shape.stroke?.takeUnless { node }?.let { role ->
        // A dash pattern takes pairs, so an odd one is repeated as SVG does.
        val dashes = shape.dashes.let { if (it.size % 2 == 0) it else it + it }
        val effect = if (dashes.isEmpty()) null else PathEffect.dashPathEffect(dashes.toFloatArray())
        drawPath(path, role.color, style = Stroke(shape.strokeWidth, pathEffect = effect))
    }
}

private fun DrawScope.drawRounded(path: Path, color: Color) {
    val paint = ComposePaint().also {
        it.color = color
        it.pathEffect = PathEffect.cornerPathEffect(NODE_CORNER)
    }
    drawIntoCanvas { it.drawPath(path, paint) }
}

private fun DrawScope.drawLabel(label: DiagramShape.Label) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = label.fill.color.toArgb()
        textSize = label.size
        val style = when {
            label.bold && label.italic -> Typeface.BOLD_ITALIC
            label.bold -> Typeface.BOLD
            label.italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        typeface = Typeface.create(Typeface.DEFAULT, style)
        textAlign = when (label.anchor) {
            DiagramAnchor.START -> Paint.Align.LEFT
            DiagramAnchor.MIDDLE -> Paint.Align.CENTER
            DiagramAnchor.END -> Paint.Align.RIGHT
        }
    }
    drawIntoCanvas { it.nativeCanvas.drawText(label.text, label.x, label.y, paint) }
}
