package com.example.notesapp.ui.editor.viewmodel

import com.example.notesapp.domain.notes.editor.diagram.DiagramFiles
import com.example.notesapp.domain.notes.editor.diagram.DiagramPalette
import com.example.notesapp.domain.notes.editor.diagram.DiagramRender
import com.example.notesapp.domain.notes.editor.diagram.DiagramRenderer
import com.example.notesapp.domain.notes.editor.richtext.codeText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// The shared file is drawn in the light colors on white, whatever the theme (approved with the plan).
internal val SHARED_DIAGRAM_PALETTE = DiagramPalette(
    background = "#ffffff",
    node = "#e7e4ff",
    border = "#c7ccd9",
    line = "#686380",
    text = "#191627"
)

/** What became of [source]; it stands only while the block still holds that source. */
data class RenderedDiagram(val source: String, val result: DiagramRender) {
    // The source is the user's text and stays out of logs.
    override fun toString(): String = "RenderedDiagram(${result.javaClass.simpleName})"
}

/** How the diagram blocks of the open note are shown. None of it is stored with the note. */
data class DiagramsState(
    // The view the user chose, true for the chart; a block with no entry follows the note's access.
    val chosen: Map<String, Boolean> = emptyMap(),
    val renders: Map<String, RenderedDiagram> = emptyMap(),
    // The block shown full screen.
    val viewer: String? = null,
    // The written SVG waiting to be handed to the system, and whether the last share failed.
    val share: String? = null,
    val shareFailed: Boolean = false
)

// A note that cannot be changed here shows its charts first (mermaid-diagrams#AC-006).
internal val EditorUiState.chartsOnly: Boolean
    get() = access != EditorAccess.EDITABLE

/** The block's render for what it holds now; null while there is none yet. */
internal fun EditorUiState.renderOf(id: String): DiagramRender? {
    val block = shownBody.codes.firstOrNull { it.id == id && it.diagram } ?: return null
    return diagrams.renders[id]?.takeIf { it.source == shownBody.codeText(block) }?.result
}

// A chart that cannot be drawn leaves the source reachable, even where nothing can be changed (AC-038).
internal fun EditorUiState.sourceReachable(id: String): Boolean = !chartsOnly || when (renderOf(id)) {
    DiagramRender.Invalid, DiagramRender.Unsupported, DiagramRender.Failed -> true
    else -> false
}

internal fun EditorUiState.showsChart(id: String): Boolean = !sourceReachable(id) || (diagrams.chosen[id] ?: chartsOnly)

// [drawn] is part of what is wanted, so that forgetting a failed result asks for it to be drawn again.
private data class WantedChart(val id: String, val source: String, val drawn: Boolean)

private val EditorUiState.wantedCharts: List<WantedChart>
    get() = shownBody.let { body ->
        body.codes.filter { it.diagram && (showsChart(it.id) || diagrams.viewer == it.id) }
            .map {
                val source = body.codeText(it)
                WantedChart(it.id, source, diagrams.renders[it.id]?.source == source)
            }
    }

/**
 * Draws the charts on screen. A change made while one is being drawn is merged into one more pass, and a result is
 * shown only while its block holds the source it was drawn from.
 */
internal suspend fun MutableStateFlow<EditorUiState>.renderDiagrams(renderer: DiagramRenderer) {
    map { it.wantedCharts }.distinctUntilChanged().conflate().collect { charts ->
        charts.forEach { chart ->
            if (value.diagrams.renders[chart.id]?.source != chart.source) {
                val made = RenderedDiagram(chart.source, renderer.render(chart.source, SHARED_DIAGRAM_PALETTE))
                update { it.copy(diagrams = it.diagrams.copy(renders = it.diagrams.renders + (chart.id to made))) }
            }
        }
    }
}

/** The view switch and the full-screen viewer. */
internal class EditorDiagramActions(
    private val current: () -> EditorUiState,
    private val update: (EditorUiState) -> Unit,
    private val files: DiagramFiles,
    private val scope: CoroutineScope
) {
    private var sharing: Job? = null

    /** Edit Code or View Chart. Asking for the chart again draws one that had failed once more. */
    fun show(id: String, chart: Boolean) {
        val state = current()
        if (!chart && !state.sourceReachable(id)) return
        val retry = chart && state.renderOf(id) == DiagramRender.Failed
        val renders = if (retry) state.diagrams.renders - id else state.diagrams.renders
        val chosen = state.diagrams.chosen + (id to chart)
        update(state.copy(diagrams = state.diagrams.copy(chosen = chosen, renders = renders)))
    }

    fun openViewer(id: String) {
        val state = current()
        if (state.renderOf(id) !is DiagramRender.Ready) return
        update(state.copy(diagrams = state.diagrams.copy(viewer = id)))
    }

    fun closeViewer() {
        sharing?.cancel()
        val state = current()
        update(state.copy(diagrams = state.diagrams.copy(viewer = null, share = null, shareFailed = false)))
    }

    /** Writes the shown diagram's SVG for the system to share; one at a time. */
    fun share(id: String) {
        val render = current().renderOf(id) as? DiagramRender.Ready ?: return
        if (sharing?.isActive == true) return
        sharing = scope.launch {
            val file = files.export(render.diagram.svg)
            val state = current()
            update(state.copy(diagrams = state.diagrams.copy(share = file, shareFailed = file == null)))
        }
    }

    /** The system was asked to share the file; [taken] is false when nothing could. */
    fun shared(taken: Boolean) {
        val state = current()
        update(state.copy(diagrams = state.diagrams.copy(share = null, shareFailed = !taken)))
    }

    fun dismissShareError() {
        val state = current()
        update(state.copy(diagrams = state.diagrams.copy(shareFailed = false)))
    }
}
