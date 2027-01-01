package com.example.notesapp.data.diagram

import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.javascriptengine.JavaScriptSandbox
import com.example.notesapp.data.script.SandboxEngine
import com.example.notesapp.data.script.SandboxLimits
import com.example.notesapp.data.script.SandboxScript
import com.example.notesapp.domain.notes.editor.diagram.DiagramPalette
import com.example.notesapp.domain.notes.editor.diagram.DiagramRender
import com.example.notesapp.domain.notes.editor.diagram.DiagramRenderer
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import org.json.JSONObject

private const val MAX_SOURCE_LENGTH = 16 * 1024

// The process's one isolate for diagrams. The script is too large to be sent to an older WebView.
private val Mermaid = SandboxScript(
    "NotesApp/Diagram",
    listOf("mermaid/mermaid-render.js"),
    listOf(
        JavaScriptSandbox.JS_FEATURE_PROMISE_RETURN,
        JavaScriptSandbox.JS_FEATURE_PROVIDE_CONSUME_ARRAY_BUFFER,
        JavaScriptSandbox.JS_FEATURE_EVALUATE_WITHOUT_TRANSACTION_LIMIT
    )
)

/** The bundled Mermaid script in the JavaScript sandbox. The source goes in as named bytes, never as script. */
@Singleton
class SandboxDiagramRenderer @VisibleForTesting internal constructor(context: Context, limits: SandboxLimits) :
    SandboxEngine(Mermaid, context, limits),
    DiagramRenderer {
    @Inject
    constructor(@ApplicationContext context: Context) : this(context, SandboxLimits())

    override suspend fun render(source: String, palette: DiagramPalette): DiagramRender {
        if (source.isBlank()) return DiagramRender.Empty
        if (source.length > MAX_SOURCE_LENGTH) return DiagramRender.Unsupported
        if (!supported) return DiagramRender.Failed
        val colors = JSONObject.quote(palette.json())
        val output = ask(source, "renderMermaidFromUtf16(bytes, $colors)")
        return output?.let(::parseDiagram) ?: DiagramRender.Failed
    }

    private fun DiagramPalette.json(): String = JSONObject()
        .put("background", background).put("node", node).put("border", border).put("line", line).put("text", text)
        .toString()
}
