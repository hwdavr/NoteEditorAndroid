package com.example.notesapp

import com.example.notesapp.data.diagram.parseDiagram
import com.example.notesapp.domain.notes.editor.MermaidTemplate
import com.example.notesapp.domain.notes.editor.diagram.DiagramRender
import com.example.notesapp.domain.notes.editor.richtext.CodeRange
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.domain.notes.editor.richtext.TextSelection
import com.example.notesapp.ui.editor.viewmodel.ConflictUi
import com.example.notesapp.ui.editor.viewmodel.ConflictView
import com.example.notesapp.ui.editor.viewmodel.DiagramsState
import com.example.notesapp.ui.editor.viewmodel.DraftStatus
import com.example.notesapp.ui.editor.viewmodel.EditorAccess
import com.example.notesapp.ui.editor.viewmodel.EditorUiState
import com.example.notesapp.ui.editor.viewmodel.PendingTemplate
import com.example.notesapp.ui.editor.viewmodel.RenderedDiagram

private const val OVERVIEW = "Diagram overview"
private const val TRAILING = "Continue your notes here."
private const val MEETING =
    "Discuss roadmap for the next release.\nConfirm priorities and share the updated timeline."
private val FLOWCHART = MermaidTemplate.FLOWCHART.source

/** The shared script's real answer for the flowchart; its JavaScript sandbox does not run on the JVM. */
private fun flowchartRender(): DiagramRender {
    val loader = checkNotNull(Thread.currentThread().contextClassLoader)
    val json = checkNotNull(loader.getResourceAsStream("mermaid/review-chart.json")).bufferedReader().readText()
    return parseDiagram(json)
}

private fun diagramNote(source: String, before: String = OVERVIEW, after: String? = TRAILING): EditorUiState {
    val start = before.length + 1
    val text = listOfNotNull(before, source, after).joinToString("\n")
    return EditorUiState(
        loading = false,
        access = EditorAccess.EDITABLE,
        title = "Build notes",
        body = StyledText.of(text, emptyList(), codes = listOf(diagramPart(start, source))),
        selection = TextSelection.cursor(0),
        status = DraftStatus.SAVED,
        canUndo = true
    )
}

private fun diagramPart(start: Int, source: String) =
    CodeRange("m1", start, start + source.length, null, diagram = true)

/** The cursor is in the diagram, so the toolbar offers only what works there. */
private fun EditorUiState.inDiagram() = copy(selection = TextSelection.cursor(body.codes.single().end))

private fun chart(source: String, result: DiagramRender): EditorUiState = diagramNote(source).copy(
    diagrams = DiagramsState(chosen = mapOf("m1" to true), renders = mapOf("m1" to RenderedDiagram(source, result)))
)

private fun viewer(shareFailed: Boolean): EditorUiState {
    val state = chart(FLOWCHART, flowchartRender())
    return state.copy(diagrams = state.diagrams.copy(viewer = "m1", shareFailed = shareFailed))
}

/** The states of UI_contract.md of mermaid-diagrams, by State ID; the keyboard states are typed into. */
internal fun mermaidReviewState(id: String): EditorUiState = when (id) {
    "mermaid-panel" -> blocksReady().copy(blocksPanelOpen = true)
    "mermaid-source-empty" -> diagramNote("")
    "mermaid-source-empty-keyboard" -> diagramNote("").inDiagram()
    "mermaid-source-ready" -> diagramNote(FLOWCHART)
    "mermaid-source-keyboard" -> diagramNote(FLOWCHART).inDiagram()
    "mermaid-body-keyboard", "mermaid-title-keyboard" -> diagramNote(FLOWCHART)
    "mermaid-template-confirm" -> diagramNote(FLOWCHART.replace("A[Start]", "A[Begin]"))
        .copy(pendingTemplate = PendingTemplate("m1", MermaidTemplate.SEQUENCE))
    "mermaid-chart" -> chart(FLOWCHART, flowchartRender())
    "mermaid-error" -> chart("flowchart TD\nA -->", DiagramRender.Invalid)
    "mermaid-unsupported" -> chart("pie title Pets", DiagramRender.Unsupported)
    "mermaid-empty-chart" -> chart("", DiagramRender.Empty)
    "mermaid-options" -> diagramNote(FLOWCHART).copy(codeSheet = "m1")
    "mermaid-options-empty" -> diagramNote("").copy(codeSheet = "m1")
    "mermaid-readonly" -> chart(FLOWCHART, flowchartRender()).let {
        it.readOnly().copy(diagrams = it.diagrams.copy(chosen = emptyMap()))
    }
    "mermaid-viewer" -> viewer(shareFailed = false)
    "mermaid-share-error" -> viewer(shareFailed = true)
    "mermaid-document-unsupported" -> EditorUiState(
        loading = false,
        access = EditorAccess.UNSUPPORTED,
        title = "Meeting notes",
        body = StyledText.plain(MEETING)
    )
    "mermaid-conflict-draft" -> {
        val draft = diagramNote(FLOWCHART, before = "Check the tag before release.", after = null)
        draft.copy(
            conflict = ConflictUi(ConflictView.DRAFT, "Meeting notes", draft.body),
            status = DraftStatus.NONE
        )
    }
    else -> error("Unknown mermaid review state $id")
}
