package com.example.notesapp

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.notesapp.auth.Auth0Scenarios
import com.example.notesapp.data.diagram.SandboxDiagramRenderer
import com.example.notesapp.data.highlight.SandboxCodeHighlighter
import com.example.notesapp.data.script.SandboxLimits
import com.example.notesapp.domain.notes.editor.diagram.DiagramPalette
import com.example.notesapp.domain.notes.editor.diagram.DiagramRender
import com.example.notesapp.domain.notes.editor.diagram.DiagramShape
import com.example.notesapp.domain.notes.editor.highlight.CodeLanguage
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

private val LIGHT = DiagramPalette("#ffffff", "#ffffff", "#686380", "#686380", "#191627")

// The real boundary: the bundled Mermaid script in this device's JavaScript sandbox.
@RunWith(AndroidJUnit4::class)
class DiagramRendererPlatformTest {
    private val target = InstrumentationRegistry.getInstrumentation().targetContext
    private val renderer = SandboxDiagramRenderer(target)
    private val highlighter = SandboxCodeHighlighter(target)

    @Before
    fun dropTheEngines() = runBlocking {
        renderer.closeEngine()
        highlighter.closeEngine()
    }

    private fun render(source: String) = runBlocking { renderer.render(source, LIGHT) }

    private fun highlighted() = runBlocking { highlighter.highlight("val a = 1", CodeLanguage.KOTLIN) }

    private fun DiagramRender.labels(): List<String> =
        (this as DiagramRender.Ready).diagram.shapes.filterIsInstance<DiagramShape.Label>().map { it.text }

    // mermaid-diagrams#AC-024 mermaid-diagrams#AC-025 mermaid-diagrams#AC-026 mermaid-diagrams#AC-027 mermaid-diagrams#AC-028 mermaid-diagrams#AC-023 mermaid-diagrams#AC-029 mermaid-diagrams#AC-013
    @Test
    fun everySharedVectorRendersOnTheRealEngine() {
        val cases = Auth0Scenarios.load("note-editor-mermaid-render.json").getJSONArray("cases")
        List(cases.length()) { cases.getJSONObject(it) }.forEach { case ->
            val result = render(case.getString("source"))
            val status = if (result is DiagramRender.Ready) "ready" else result.toString().lowercase()
            assertEquals(case.getString("id"), case.getString("status"), status)
            case.optJSONArray("texts")?.let { texts ->
                assertEquals(case.getString("id"), List(texts.length()) { texts.getString(it) }, result.labels())
            }
        }
    }

    // mermaid-diagrams#AC-013
    @Test
    fun theLargestSupportedDiagramRendersWithinTheLimits() {
        val chain = (0 until 127).joinToString("\n", "flowchart TD\n") { "N$it --> N${it + 1}" }

        assertTrue(render(chain) is DiagramRender.Ready)
    }

    @Test
    fun theShippedScriptIsTheOneTheVectorsWereMadeWith() {
        val script = target.assets.open("mermaid/mermaid-render.js").use { it.readBytes() }
        val checksum = MessageDigest.getInstance("SHA-256").digest(script).joinToString("") { "%02x".format(it) }
        val notice = target.assets.open("mermaid/NOTICE.txt").bufferedReader().use { it.readText() }

        assertEquals(Auth0Scenarios.load("note-editor-mermaid-render.json").getString("scriptSha256"), checksum)
        assertTrue(notice.contains("MIT License"))
    }

    // mermaid-diagrams#AC-012
    @Test
    fun aDiagramThatRunsTooLongFailsAndLeavesHighlightingWorking() {
        assertNotNull(highlighted())
        val hurried = SandboxDiagramRenderer(target, SandboxLimits(1) { true })
        val chain = (0 until 127).joinToString("\n", "flowchart TD\n") { "N$it --> N${it + 1}" }

        assertEquals(DiagramRender.Failed, runBlocking { hurried.render(chain, LIGHT) })
        assertNotNull(highlighted())
        assertTrue(render("flowchart TD\nA --> B") is DiagramRender.Ready)
    }

    @Test
    fun aHighlightingRunOverItsLimitLeavesDiagramsWorking() {
        assertTrue(render("flowchart TD\nA --> B") is DiagramRender.Ready)
        val hurried = SandboxCodeHighlighter(target, SandboxLimits(1) { true })
        val largest = "val name = \"value\" // note\n".repeat(700)

        runBlocking { hurried.highlight(largest, CodeLanguage.KOTLIN) }

        assertTrue(render("flowchart TD\nA --> B") is DiagramRender.Ready)
    }

    // mermaid-diagrams#AC-012
    @Test
    fun aDeviceWithoutTheEngineReportsAFailedRender() {
        val unsupported = SandboxDiagramRenderer(target, SandboxLimits(2_000) { false })

        assertEquals(DiagramRender.Failed, runBlocking { unsupported.render("flowchart TD\nA --> B", LIGHT) })
    }
}
