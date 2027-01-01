package com.example.notesapp.data.diagram

import com.example.notesapp.domain.notes.editor.diagram.DiagramAnchor
import com.example.notesapp.domain.notes.editor.diagram.DiagramRender
import com.example.notesapp.domain.notes.editor.diagram.DiagramRole
import com.example.notesapp.domain.notes.editor.diagram.DiagramShape
import com.example.notesapp.domain.notes.editor.diagram.DiagramStep
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private const val PATH = """{"type":"path","commands":[["M",1,2],["L",3,4],["C",1,2,3,4,5,6],["Z"]],
    "fill":"node","stroke":null,"width":2,"dashes":[4,2]}"""
private const val TEXT = """{"type":"text","x":5,"y":6,"text":"Start","size":14,"bold":true,"italic":false,
    "anchor":"middle","fill":"text"}"""

@RunWith(RobolectricTestRunner::class)
class DiagramJsonTest {
    private fun ready(shapes: String, width: Int = 10) =
        """{"status":"ready","width":$width,"height":20,"shapes":[$shapes],"svg":"<svg/>"}"""

    // mermaid-diagrams#AC-029
    @Test
    fun aReadyAnswerBecomesShapes() {
        val diagram = (parseDiagram(ready("$PATH,$TEXT")) as DiagramRender.Ready).diagram

        val path = diagram.shapes.first() as DiagramShape.Path
        assertEquals(DiagramRole.NODE, path.fill)
        assertEquals(null, path.stroke)
        assertEquals(listOf(4f, 2f), path.dashes)
        assertEquals(DiagramStep.Curve(1f, 2f, 3f, 4f, 5f, 6f), path.steps[2])
        assertEquals(DiagramStep.Close, path.steps.last())
        val label = diagram.shapes.last() as DiagramShape.Label
        assertEquals("Start", label.text)
        assertEquals(DiagramAnchor.MIDDLE, label.anchor)
        assertEquals("<svg/>", diagram.svg)
    }

    // mermaid-diagrams#AC-023 mermaid-diagrams#AC-028
    @Test
    fun eachOtherStatusKeepsItsMeaning() {
        fun of(status: String) = parseDiagram("""{"status":"$status"}""")

        assertEquals(DiagramRender.Empty, of("empty"))
        assertEquals(DiagramRender.Invalid, of("invalid"))
        assertEquals(DiagramRender.Unsupported, of("unsupported"))
        assertEquals(DiagramRender.Failed, of("failed"))
    }

    // mermaid-diagrams#AC-012
    @Test
    fun anAnswerThatCannotBeDrawnAsGivenFails() {
        val broken = listOf(
            "not json",
            ready(TEXT, width = 0),
            ready("""{"type":"image"}"""),
            ready("""{"type":"path","commands":[["A",1]],"fill":null,"stroke":null}"""),
            ready(PATH.replace("\"node\"", "\"gold\""))
        )

        broken.forEach { assertEquals(DiagramRender.Failed, parseDiagram(it)) }
    }
}
