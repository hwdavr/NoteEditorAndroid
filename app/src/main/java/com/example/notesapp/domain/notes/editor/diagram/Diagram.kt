package com.example.notesapp.domain.notes.editor.diagram

/** What a shape is painted as; the app's theme decides the color of each. */
enum class DiagramRole { NODE, BORDER, LINE, TEXT }

/** One step of a path, in the diagram's own units. */
sealed interface DiagramStep {
    data class Move(val x: Float, val y: Float) : DiagramStep
    data class Line(val x: Float, val y: Float) : DiagramStep
    data class Curve(
        val x1: Float,
        val y1: Float,
        val x2: Float,
        val y2: Float,
        val x: Float,
        val y: Float
    ) : DiagramStep

    data object Close : DiagramStep
}

/** Where a label's x is: at its start, its middle or its end. */
enum class DiagramAnchor { START, MIDDLE, END }

sealed interface DiagramShape {
    data class Path(
        val steps: List<DiagramStep>,
        val fill: DiagramRole?,
        val stroke: DiagramRole?,
        val strokeWidth: Float,
        val dashes: List<Float>
    ) : DiagramShape

    /** One line of text whose baseline is at [y]. */
    data class Label(
        val x: Float,
        val y: Float,
        val text: String,
        val size: Float,
        val bold: Boolean,
        val italic: Boolean,
        val anchor: DiagramAnchor,
        val fill: DiagramRole
    ) : DiagramShape
}

/** A drawn diagram, [width] by [height] units with its origin at the top left, and the [svg] that Share sends. */
data class Diagram(val width: Float, val height: Float, val shapes: List<DiagramShape>, val svg: String)

/** What became of a source. Only [Ready] has anything to draw; the source itself is never changed. */
sealed interface DiagramRender {
    data class Ready(val diagram: Diagram) : DiagramRender
    data object Empty : DiagramRender

    /** The source has a mistake. */
    data object Invalid : DiagramRender

    /** The source is outside the approved syntax or over the size limits (mermaid-diagrams#AC-023). */
    data object Unsupported : DiagramRender

    /** The engine is unavailable, took too long or answered with something unreadable. */
    data object Failed : DiagramRender
}

/** The colors of the shared file, each `#rrggbb` (the plan's light colors on a white background). */
data class DiagramPalette(
    val background: String,
    val node: String,
    val border: String,
    val line: String,
    val text: String
)
