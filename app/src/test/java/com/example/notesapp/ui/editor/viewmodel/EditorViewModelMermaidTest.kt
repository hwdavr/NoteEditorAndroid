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
import com.example.notesapp.domain.notes.editor.MermaidTemplate
import com.example.notesapp.domain.notes.editor.NoteParagraph
import com.example.notesapp.domain.notes.editor.ParagraphCode
import com.example.notesapp.domain.notes.editor.bookmark.FakePageDetailsLookup
import com.example.notesapp.domain.notes.editor.diagram.FakeDiagramFiles
import com.example.notesapp.domain.notes.editor.diagram.FakeDiagramRenderer
import com.example.notesapp.domain.notes.editor.highlight.FakeCodeHighlighter
import com.example.notesapp.domain.notes.editor.richtext.BlockType
import com.example.notesapp.domain.notes.editor.richtext.LineBlock
import com.example.notesapp.domain.notes.editor.richtext.TextSelection
import com.example.notesapp.domain.notes.editor.richtext.codeText
import com.example.notesapp.domain.notes.repository.EditorNoteRepository
import com.example.notesapp.domain.notes.repository.RemoteWrite
import com.example.notesapp.domain.notes.usecase.LoadEditorNoteUseCase
import com.example.notesapp.domain.notes.usecase.NoteSyncUseCase
import com.example.notesapp.moveTo
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private const val ID = "note"
private const val SOURCE = "flowchart TD\nA[Begin]"

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class EditorViewModelMermaidTest {
    private val store = InMemoryDraftStore()
    private val remote = ScriptedSyncRepository()
    private val repository = mockk<EditorNoteRepository>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        remote.onSave = { RemoteWrite.Unknown }
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun open(
        access: EditorContentAccess = EditorContentAccess.EDITABLE,
        paragraphs: List<NoteParagraph> = listOf(NoteParagraph("p1", "One"), NoteParagraph("p2", "Two"))
    ): EditorViewModel {
        val text = paragraphs.joinToString("\n") { it.text }
        coEvery { repository.load(ID, 1) } returns
            EditorNote(ID, "Plan", text, access, version = 1, paragraphs = paragraphs)
        return EditorViewModel(
            EditorInitialNote(ID, access = EditorAccess.EDITABLE, isNew = false),
            store.bound(FakeDraftAccount()),
            LoadEditorNoteUseCase(repository),
            NoteSyncUseCase(remote, NoteContentJsonCodec(), ItemChangeBus()),
            NativeFormulaValidator,
            BlockEngines(FakeCodeHighlighter(), FakeDiagramRenderer(), FakeDiagramFiles(), FakePageDetailsLookup())
        )
    }

    private fun insert(model: EditorViewModel, at: TextSelection = TextSelection.cursor(3)): String {
        model.moveTo(at)
        model.codeActions.insert(true)
        return model.state.value.body.codes.single().id
    }

    private fun EditorViewModel.type(id: String, source: String) =
        codeActions.partChanged(id, source, TextSelection.cursor(source.length), false)

    private val EditorViewModel.source: String
        get() = state.value.body.let { it.codeText(it.codes.single()) }

    // mermaid-diagrams#AC-001 mermaid-diagrams#AC-014 mermaid-diagrams#AC-020 document-blocks#AC-001
    @Test
    fun theMermaidTileAddsAnEmptyDiagramAfterTheLineAsOneHistoryStep() {
        val model = open()
        model.checklistActions.showPanel(true)

        val id = insert(model)

        val state = model.state.value
        assertEquals("One\n\nTwo", state.body.text)
        assertTrue(state.body.codes.single().diagram)
        assertNull(state.body.codes.single().language)
        assertEquals("", model.source)
        assertEquals(TextSelection.cursor(4), state.selection)
        assertFalse(state.blocksPanelShown)
        assertFalse(state.textToolsEnabled)
        assertEquals(FocusRequest(id, openKeyboard = true), state.focusRequest)
        model.replayHistory(false)
        assertEquals("One\nTwo", model.state.value.body.text)
        assertTrue(model.state.value.body.codes.isEmpty())
    }

    // mermaid-diagrams#AC-015
    @Test
    fun aBlankLineIsReplacedByTheDiagram() {
        val model = open(paragraphs = listOf(NoteParagraph("p1", "One"), NoteParagraph("p2", "")))

        insert(model, TextSelection.cursor(4))

        assertEquals("One\n", model.state.value.body.text)
        assertTrue(model.state.value.body.codes.single().diagram)
    }

    // mermaid-diagrams#AC-016
    @Test
    fun aSelectionStaysAsItIsAndTheDiagramFollowsItsLastLine() {
        val model = open()

        insert(model, TextSelection(1, 6))

        assertEquals("One\nTwo\n", model.state.value.body.text)
        assertEquals(8, model.state.value.body.codes.single().start)
    }

    // mermaid-diagrams#AC-017
    @Test
    fun aClosedToggleOpensAndTakesTheDiagramBelowItsLine() {
        val toggle = NoteParagraph("t", "Head", block = LineBlock(0, false, BlockType.TOGGLE, false))
        val model = open(paragraphs = listOf(toggle))

        insert(model, TextSelection.cursor(2))

        assertTrue(model.state.value.body.blocks.single().open)
        assertEquals("Head\n", model.state.value.body.text)
    }

    // mermaid-diagrams#AC-002
    @Test
    fun aStarterReplacesAnEmptyOrUnchangedSourceAtOnce() {
        val model = open()
        val id = insert(model)

        model.codeActions.chooseTemplate(id, MermaidTemplate.FLOWCHART)
        assertEquals(MermaidTemplate.FLOWCHART.source, model.source)
        model.codeActions.chooseTemplate(id, MermaidTemplate.STATE)

        assertEquals(MermaidTemplate.STATE.source, model.source)
        assertNull(model.state.value.pendingTemplate)
    }

    // mermaid-diagrams#AC-030 mermaid-diagrams#AC-031 mermaid-diagrams#AC-032
    @Test
    fun editedSourceIsReplacedOnlyOnceConfirmedAndOneUndoRestoresIt() {
        val model = open()
        val id = insert(model)
        model.type(id, SOURCE)

        model.codeActions.chooseTemplate(id, MermaidTemplate.CLASS)
        assertEquals(PendingTemplate(id, MermaidTemplate.CLASS), model.state.value.pendingTemplate)
        model.codeActions.cancelTemplate()
        assertEquals(SOURCE, model.source)
        assertNull(model.state.value.pendingTemplate)

        model.codeActions.chooseTemplate(id, MermaidTemplate.CLASS)
        model.codeActions.confirmTemplate()
        assertEquals(MermaidTemplate.CLASS.source, model.source)
        assertEquals("One\n${MermaidTemplate.CLASS.source}\nTwo", model.state.value.body.text)
        model.replayHistory(false)
        assertEquals(SOURCE, model.source)
        assertEquals("One\n$SOURCE\nTwo", model.state.value.body.text)
    }

    // mermaid-diagrams#AC-018
    @Test
    fun deletingADiagramKeepsTheTextAroundItAndUndoRestoresItInPlace() {
        val model = open()
        val id = insert(model)
        model.type(id, SOURCE)
        val before = model.state.value.body

        model.codeActions.showOptions(id)
        model.codeActions.remove(id)
        assertEquals("One\nTwo", model.state.value.body.text)
        model.replayHistory(false)
        assertEquals(before, model.state.value.body)
        model.replayHistory(true)
        assertEquals("One\nTwo", model.state.value.body.text)
    }

    // mermaid-diagrams#AC-019
    @Test
    fun backspaceAndForwardDeleteAtTheEdgesRemoveNoDiagram() {
        val model = open()
        val id = insert(model)
        model.moveTo(TextSelection.cursor(5))

        model.codeActions.backspaceAtStart("text:$id")
        model.moveTo(TextSelection.cursor(3))
        model.codeActions.deleteForwardAtEnd("text:head")

        assertEquals(id, model.state.value.body.codes.single().id)
    }

    // mermaid-diagrams#AC-008 mermaid-diagrams#AC-034
    @Test
    fun anUnconfirmedSaveKeepsTheDiagramInTheDraftAndDoesNotReportSuccess() {
        val model = open()
        val id = insert(model)

        model.type(id, SOURCE)

        assertTrue(model.state.value.saveError)
        assertFalse(model.state.value.synced)
        val kept = store.records.getValue(ID)
        assertEquals("One\n$SOURCE\nTwo", kept.body)
        assertEquals(id, kept.style.codes.single().id)
        assertTrue(kept.style.codes.single().diagram)
    }

    @Test
    fun aNoteWithoutDiagramsSavesAsBefore() {
        remote.onSave = { remote.saved(it, checkNotNull(it.expectedVersion) + 1) }
        val model = open()

        model.codeActions.partChanged("text:head", "One!\nTwo", TextSelection.cursor(4), false)

        val saved = checkNotNull(NoteContentJsonCodec().read(remote.saves.last().content))
        assertFalse(remote.saves.last().content.contains("mermaid"))
        assertEquals(listOf("p1" to "One!", "p2" to "Two"), saved.map { it.id to it.text })
    }

    // mermaid-diagrams#AC-007
    @Test
    fun aDiagramIsSavedAsAMermaidBlockWithItsExactSource() {
        remote.onSave = { remote.saved(it, checkNotNull(it.expectedVersion) + 1) }
        val model = open()
        val id = insert(model)

        model.type(id, SOURCE)

        val saved = checkNotNull(NoteContentJsonCodec().read(remote.saves.last().content))
        assertEquals(listOf("One", SOURCE, "Two"), saved.map { it.text })
        assertEquals(id, saved[1].id)
        assertEquals(ParagraphCode(null, diagram = true), saved[1].code)
        assertEquals(listOf("p1", "p2"), listOf(saved[0].id, saved[2].id))
    }

    // mermaid-diagrams#AC-010 note-editor#AC-163
    @Test
    fun aReadOnlyNoteTakesNoDiagramChange() {
        val model = open(EditorContentAccess.READ_ONLY)

        model.codeActions.insert(true)
        model.codeActions.chooseTemplate("p1", MermaidTemplate.FLOWCHART)

        assertTrue(model.state.value.body.codes.isEmpty())
        assertEquals("One\nTwo", model.state.value.body.text)
    }
}
