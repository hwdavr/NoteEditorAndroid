package com.example.notesapp.domain.notes.editor.diagram

/** Answers with [answer] and records each source it was asked to draw. */
class FakeDiagramRenderer(
    var answer: suspend (String) -> DiagramRender = { DiagramRender.Ready(sampleDiagram()) }
) : DiagramRenderer {
    val requests = mutableListOf<String>()

    override suspend fun render(source: String, palette: DiagramPalette): DiagramRender {
        requests += source
        return answer(source)
    }
}

fun sampleDiagram(svg: String = "<svg/>"): Diagram = Diagram(
    width = 140f,
    height = 128f,
    shapes = listOf(DiagramShape.Label(70f, 26f, "Start", 14f, false, false, DiagramAnchor.MIDDLE, DiagramRole.TEXT)),
    svg = svg
)
