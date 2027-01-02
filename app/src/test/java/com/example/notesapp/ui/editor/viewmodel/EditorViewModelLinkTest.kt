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
import com.example.notesapp.domain.notes.editor.EditorNoteLoadException
import com.example.notesapp.domain.notes.editor.EditorNoteLoadFailure
import com.example.notesapp.domain.notes.editor.NoteParagraph
import com.example.notesapp.domain.notes.editor.bookmark.FakePageDetailsLookup
import com.example.notesapp.domain.notes.editor.diagram.FakeDiagramFiles
import com.example.notesapp.domain.notes.editor.diagram.FakeDiagramRenderer
import com.example.notesapp.domain.notes.editor.highlight.FakeCodeHighlighter
import com.example.notesapp.domain.notes.editor.richtext.LinkSpan
import com.example.notesapp.domain.notes.editor.richtext.TextSelection
import com.example.notesapp.domain.notes.repository.EditorNoteRepository
import com.example.notesapp.domain.notes.repository.RemoteWrite
import com.example.notesapp.domain.notes.usecase.LoadEditorNoteUseCase
import com.example.notesapp.domain.notes.usecase.NoteSyncUseCase
import com.example.notesapp.moveTo
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class EditorViewModelLinkTest {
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

    private fun note(id: String, access: EditorContentAccess) = EditorNote(
        id,
        "Plan",
        "Saved body\nNext",
        access,
        version = 1,
        paragraphs = listOf(NoteParagraph("p1", "Saved body"), NoteParagraph("p2", "Next"))
    )

    private fun open(access: EditorContentAccess = EditorContentAccess.EDITABLE): EditorViewModel {
        coEvery { repository.load(ID, 1) } returns note(ID, access)
        return EditorViewModel(
            EditorInitialNote(ID, access = EditorAccess.EDITABLE, isNew = false),
            store.bound(FakeDraftAccount()),
            LoadEditorNoteUseCase(repository),
            NoteSyncUseCase(remote, NoteContentJsonCodec(), ItemChangeBus()),
            NativeFormulaValidator,
            BlockEngines(FakeCodeHighlighter(), FakeDiagramRenderer(), FakeDiagramFiles(), FakePageDetailsLookup())
        )
    }

    // note-editor#AC-007
    @Test
    fun pickingANoteLinksTheSelectedTextAndSavesIt() {
        val model = open()
        model.moveTo(TextSelection(6, 10))

        model.linkActions.insert("other", "Release plan")

        val state = model.state.value
        assertEquals("Saved body\nNext", state.body.text)
        assertEquals(listOf(LinkSpan(6, 10, "other")), state.body.links)
        assertEquals(state.body.links, store.records.getValue(ID).style.links)
    }

    // note-editor#AC-008 note-editor#AC-132
    @Test
    fun pickingANoteAtACursorInsertsItsTitleAsOneUndoStep() {
        val model = open()
        model.moveTo(TextSelection.cursor(10))

        model.linkActions.insert("other", "Release plan")

        assertEquals("Saved bodyRelease plan\nNext", model.state.value.body.text)
        assertEquals(TextSelection.cursor(22), model.state.value.selection)
        model.replayHistory(false)
        assertEquals("Saved body\nNext", model.state.value.body.text)
        assertTrue(model.state.value.body.links.isEmpty())
        model.replayHistory(true)
        assertEquals(listOf(LinkSpan(10, 22, "other")), model.state.value.body.links)
    }

    // note-editor#AC-137
    @Test
    fun removingALinkKeepsItsTextAndCanBeUndone() {
        val model = open()
        model.moveTo(TextSelection(0, 5))
        model.linkActions.insert("other", "Release plan")
        model.moveTo(TextSelection.cursor(2))
        assertEquals(LinkSpan(0, 5, "other"), model.state.value.linkAtCursor)

        model.linkActions.remove()

        assertEquals("Saved body\nNext", model.state.value.body.text)
        assertTrue(model.state.value.body.links.isEmpty())
        assertTrue(store.records.getValue(ID).style.links.isEmpty())
        model.replayHistory(false)
        assertEquals(listOf(LinkSpan(0, 5, "other")), model.state.value.body.links)
    }

    // note-editor#AC-136
    @Test
    fun aTargetThatLoadsIsOpened() = runTest {
        val model = open()
        coEvery { repository.load("other", 1) } returns note("other", EditorContentAccess.EDITABLE)

        model.linkActions.open("other")

        assertEquals("other", model.linkActions.opened.first())
        assertNull(model.state.value.linkNotice)
    }

    // note-editor#AC-139 note-editor#AC-140
    @Test
    fun aTargetThatDoesNotLoadStaysOnTheNoteAndSaysWhy() {
        val model = open()
        val before = model.state.value.body
        coEvery { repository.load("gone", 1) } throws EditorNoteLoadException(EditorNoteLoadFailure.NOT_FOUND)
        coEvery { repository.load("far", 1) } throws EditorNoteLoadException(EditorNoteLoadFailure.UNAVAILABLE)

        model.linkActions.open("gone")
        assertEquals(LinkNotice.UNAVAILABLE, model.state.value.linkNotice)
        model.linkActions.dismissNotice()
        assertNull(model.state.value.linkNotice)
        model.linkActions.open("far")

        assertEquals(LinkNotice.UNREACHABLE, model.state.value.linkNotice)
        assertEquals(before, model.state.value.body)
    }

    // note-editor#AC-128
    @Test
    fun linkIsDisabledAcrossLinesAndOverAnotherLink() {
        val model = open()
        model.moveTo(TextSelection(6, 13))
        assertFalse(model.state.value.linkEnabled)
        model.moveTo(TextSelection(0, 5))
        assertTrue(model.state.value.linkEnabled)
        model.linkActions.insert("other", "Release plan")

        model.moveTo(TextSelection(3, 8))

        assertFalse(model.state.value.linkEnabled)
    }

    // note-editor#AC-128
    @Test
    fun aReadOnlyNoteOffersNoLinkAndCannotGetOne() {
        val model = open(EditorContentAccess.READ_ONLY)
        model.moveTo(TextSelection(0, 5))

        model.linkActions.insert("other", "Release plan")

        assertFalse(model.state.value.linkEnabled)
        assertTrue(model.state.value.body.links.isEmpty())
        assertTrue(store.records.isEmpty())
    }
}
