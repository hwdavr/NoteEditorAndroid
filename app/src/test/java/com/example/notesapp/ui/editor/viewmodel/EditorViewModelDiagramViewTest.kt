package com.example.notesapp.ui.editor.viewmodel

import com.example.notesapp.FakeDraftAccount
import com.example.notesapp.InMemoryDraftStore
import com.example.notesapp.ScriptedSyncRepository
import com.example.notesapp.bound
import com.example.notesapp.data.notes.formula.NativeFormulaValidator
import com.example.notesapp.data.notes.mapper.NoteContentJsonCodec
import com.example.notesapp.domain.notes.ItemChangeBus
import com.example.notesapp.domain.notes.editor.BlockEngines
import com.example.notesapp.domain.notes.editor.EditorContentAccess
import com.example.notesapp.domain.notes.editor.EditorNote
import com.example.notesapp.domain.notes.editor.NoteParagraph
import com.example.notesapp.domain.notes.editor.ParagraphCode
import com.example.notesapp.domain.notes.editor.bookmark.FakePageDetailsLookup
import com.example.notesapp.domain.notes.editor.diagram.DiagramRender
import com.example.notesapp.domain.notes.editor.diagram.FakeDiagramFiles
import com.example.notesapp.domain.notes.editor.diagram.FakeDiagramRenderer
import com.example.notesapp.domain.notes.editor.diagram.sampleDiagram
import com.example.notesapp.domain.notes.editor.highlight.FakeCodeHighlighter
import com.example.notesapp.domain.notes.editor.richtext.TextSelection
import com.example.notesapp.domain.notes.repository.EditorNoteRepository
import com.example.notesapp.domain.notes.repository.RemoteWrite
import com.example.notesapp.domain.notes.usecase.LoadEditorNoteUseCase
import com.example.notesapp.domain.notes.usecase.NoteSyncUseCase
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private const val ID = "note"
private const val BLOCK = "d1"
private const val SOURCE = "flowchart TD\nA[Start]"

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class EditorViewModelDiagramViewTest {
    private val remote = ScriptedSyncRepository()
    private val repository = mockk<EditorNoteRepository>()
    private val renderer = FakeDiagramRenderer()
    private val files = FakeDiagramFiles()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        remote.onSave = { RemoteWrite.Unknown }
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun open(
        access: EditorContentAccess = EditorContentAccess.EDITABLE,
        source: String = SOURCE
    ): EditorViewModel {
        val diagram = NoteParagraph(BLOCK, source, code = ParagraphCode(null, diagram = true))
        val paragraphs = listOf(NoteParagraph("p1", "One"), diagram)
        coEvery { repository.load(ID, 1) } returns
            EditorNote(ID, "Plan", "One\n$source", access, version = 1, paragraphs = paragraphs)
        return EditorViewModel(
            EditorInitialNote(ID, access = EditorAccess.EDITABLE, isNew = false),
            InMemoryDraftStore().bound(FakeDraftAccount()),
            LoadEditorNoteUseCase(repository),
            NoteSyncUseCase(remote, NoteContentJsonCodec(), ItemChangeBus()),
            NativeFormulaValidator,
            BlockEngines(FakeCodeHighlighter(), renderer, files, FakePageDetailsLookup())
        )
    }

    private val EditorViewModel.block: String get() = state.value.body.codes.single().id

    // mermaid-diagrams#AC-003 mermaid-diagrams#AC-011 mermaid-diagrams#AC-033
    @Test
    fun viewChartDrawsTheSourceWithoutWritingTheNote() {
        val model = open()
        assertFalse(model.state.value.showsChart(model.block))
        assertTrue(renderer.requests.isEmpty())
        val before = model.state.value.body

        model.diagramActions.show(model.block, true)

        assertEquals(listOf(SOURCE), renderer.requests)
        assertTrue(model.state.value.renderOf(model.block) is DiagramRender.Ready)
        assertEquals(before, model.state.value.body)
        assertTrue(remote.saves.isEmpty())
        model.diagramActions.show(model.block, false)
        model.diagramActions.show(model.block, true)
        assertEquals(1, renderer.requests.size)
    }

    // mermaid-diagrams#AC-012
    @Test
    fun askingForAFailedChartAgainDrawsItOnceMore() {
        renderer.answer = { DiagramRender.Failed }
        val model = open()
        model.diagramActions.show(model.block, true)
        assertEquals(DiagramRender.Failed, model.state.value.renderOf(model.block))

        renderer.answer = { DiagramRender.Ready(sampleDiagram()) }
        model.diagramActions.show(model.block, true)

        assertEquals(2, renderer.requests.size)
        assertTrue(model.state.value.renderOf(model.block) is DiagramRender.Ready)
    }

    // mermaid-diagrams#AC-003
    @Test
    fun aResultForAnEarlierSourceIsNotShown() {
        val held = CompletableDeferred<DiagramRender>()
        renderer.answer = { if (it == SOURCE) held.await() else DiagramRender.Invalid }
        val model = open()
        model.diagramActions.show(model.block, true)
        val id = model.block

        model.diagramActions.show(id, false)
        model.codeActions.partChanged(id, "edited", TextSelection.cursor(6), false)
        model.diagramActions.show(id, true)
        held.complete(DiagramRender.Ready(sampleDiagram()))

        assertEquals(DiagramRender.Invalid, model.state.value.renderOf(id))
        assertEquals(listOf(SOURCE, "edited"), renderer.requests)
    }

    // mermaid-diagrams#AC-006 state:mermaid-readonly
    @Test
    fun aReadOnlyNoteShowsTheChartAndKeepsItsSourceClosed() {
        val model = open(EditorContentAccess.READ_ONLY)
        val id = model.block

        assertTrue(model.state.value.showsChart(id))
        assertFalse(model.state.value.sourceReachable(id))
        model.diagramActions.show(id, false)
        assertTrue(model.state.value.showsChart(id))
        model.diagramActions.openViewer(id)
        assertEquals(id, model.state.value.diagrams.viewer)
    }

    // mermaid-diagrams#AC-038
    @Test
    fun aReadOnlyDiagramThatCannotBeDrawnOpensItsSource() {
        renderer.answer = { DiagramRender.Unsupported }
        val model = open(EditorContentAccess.READ_ONLY)
        val id = model.block
        assertTrue(model.state.value.showsChart(id))
        val before = model.state.value.body

        model.diagramActions.show(id, false)

        assertFalse(model.state.value.showsChart(id))
        model.codeActions.partChanged(id, "changed", TextSelection.cursor(7), false)
        assertEquals(before, model.state.value.body)
        model.diagramActions.openViewer(id)
        assertNull(model.state.value.diagrams.viewer)
    }

    // mermaid-diagrams#AC-004
    @Test
    fun theViewerOpensForADrawnChartAndClosesBackToTheNote() {
        val model = open()
        model.diagramActions.openViewer(model.block)
        assertNull(model.state.value.diagrams.viewer)
        model.diagramActions.show(model.block, true)
        val before = model.state.value

        model.diagramActions.openViewer(model.block)
        assertEquals(model.block, model.state.value.diagrams.viewer)
        model.diagramActions.closeViewer()

        assertEquals(before, model.state.value)
    }

    // mermaid-diagrams#AC-005 mermaid-diagrams#AC-012 state:mermaid-share-error
    @Test
    fun shareWritesTheSvgAndAFailureLeavesTheSourceAndSaysSo() {
        val model = open()
        val id = model.block
        model.diagramActions.share(id)
        assertTrue(files.exported.isEmpty())
        model.diagramActions.show(id, true)
        model.diagramActions.openViewer(id)
        val before = model.state.value.body

        model.diagramActions.share(id)
        assertEquals(listOf("<svg/>"), files.exported)
        assertNotNull(model.state.value.diagrams.share)
        model.diagramActions.shared(true)
        assertNull(model.state.value.diagrams.share)
        assertFalse(model.state.value.diagrams.shareFailed)

        model.diagramActions.share(id)
        model.diagramActions.shared(false)
        assertTrue(model.state.value.diagrams.shareFailed)
        model.diagramActions.dismissShareError()
        files.fails = true
        model.diagramActions.share(id)

        assertTrue(model.state.value.diagrams.shareFailed)
        assertNull(model.state.value.diagrams.share)
        assertEquals(id, model.state.value.diagrams.viewer)
        assertEquals(before, model.state.value.body)
    }
}
