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
import com.example.notesapp.domain.notes.editor.bookmark.FakePageDetailsLookup
import com.example.notesapp.domain.notes.editor.diagram.FakeDiagramFiles
import com.example.notesapp.domain.notes.editor.diagram.FakeDiagramRenderer
import com.example.notesapp.domain.notes.editor.highlight.FakeCodeHighlighter
import com.example.notesapp.domain.notes.editor.richtext.Mark
import com.example.notesapp.domain.notes.editor.richtext.MarkSet
import com.example.notesapp.domain.notes.editor.richtext.MarkSpan
import com.example.notesapp.domain.notes.editor.richtext.TextSelection
import com.example.notesapp.domain.notes.repository.EditorNoteRepository
import com.example.notesapp.domain.notes.repository.RemoteNote
import com.example.notesapp.domain.notes.repository.RemoteRead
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class EditorViewModelFormatGuardTest {
    private val account = FakeDraftAccount()
    private val store = InMemoryDraftStore()
    private val remote = ScriptedSyncRepository()
    private val repository = mockk<EditorNoteRepository>()
    private val bold = MarkSet.of(Mark.BOLD)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { repository.load(ID, 1) } returns note(EditorContentAccess.EDITABLE)
        remote.onSave = { RemoteWrite.Unknown }
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    // note-editor#AC-065
    @Test
    fun activeStatesUpdateAtOnceWhenTheSelectionMovesAMarkIsToggledOrBodyIsApplied() {
        val model = open(EditorAccess.EDITABLE)
        model.moveTo(TextSelection(0, 5))
        assertTrue(model.state.value.activeMarks.isEmpty)

        model.toggleMark(Mark.BOLD)
        assertEquals(bold, model.state.value.activeMarks)

        model.moveTo(TextSelection(6, 10))
        assertTrue(model.state.value.activeMarks.isEmpty)

        model.moveTo(TextSelection(1, 3))
        assertEquals(bold, model.state.value.activeMarks)

        model.clearFormatting()
        assertTrue(model.state.value.activeMarks.isEmpty)
    }

    // note-editor#AC-011
    @Test
    fun aReadOnlyNoteCannotBeChangedByTheFormattingIntents() {
        coEvery { repository.load(ID, 1) } returns note(EditorContentAccess.READ_ONLY)
        val model = open(EditorAccess.READ_ONLY)

        model.moveTo(TextSelection(0, 5))
        model.toggleMark(Mark.BOLD)
        model.clearFormatting()

        val state = model.state.value
        assertFalse(state.formatEnabled)
        assertTrue(state.body.spans.isEmpty())
        assertEquals("Saved body", state.body.text)
        assertTrue(store.records.isEmpty())
        assertTrue(remote.saves.isEmpty())
    }

    // note-editor#AC-062 note-editor#AC-057
    @Test
    fun theFormatRowDisablesAndNothingChangesWhenConflictRecoveryBeginsWhileItIsOpen() {
        remote.onSave = { RemoteWrite.Conflict }
        remote.onRead = { RemoteRead.Found(RemoteNote("Theirs", "Their body", 5)) }
        val model = open(EditorAccess.EDITABLE)
        model.setFormatRowOpen(true)
        model.moveTo(TextSelection(0, 5))
        assertTrue(model.state.value.formatEnabled)
        model.toggleMark(Mark.BOLD)
        assertEquals(ConflictView.PROMPT, model.state.value.conflict?.view)
        val draft = model.state.value.conflict
        val before = model.state.value.body
        val saves = remote.saves.size

        assertFalse(model.state.value.formatEnabled)
        model.toggleMark(Mark.ITALIC)
        model.clearFormatting()
        model.moveTo(TextSelection(0, 3))
        model.toggleMark(Mark.UNDERLINE)

        assertEquals(before, model.state.value.body)
        assertEquals(draft, model.state.value.conflict)
        assertEquals(saves, remote.saves.size)
        assertTrue(model.state.value.formatRowOpen)
    }

    // note-editor#AC-083
    @Test
    fun historyIsDisabledAndInertForReadOnlyNotesAndDuringRecovery() {
        coEvery { repository.load(ID, 1) } returns note(EditorContentAccess.READ_ONLY)
        val readOnly = open(EditorAccess.READ_ONLY)
        readOnly.bodyEdited("Attempt", TextSelection.cursor(7))
        readOnly.replayHistory(forward = false)
        readOnly.replayHistory(forward = true)
        assertEquals("Saved body", readOnly.state.value.body.text)
        assertFalse(readOnly.state.value.canUndo)
        assertFalse(readOnly.state.value.canRedo)
        assertTrue(store.records.isEmpty())

        coEvery { repository.load(ID, 1) } returns note(EditorContentAccess.EDITABLE)
        remote.onSave = { RemoteWrite.Conflict }
        remote.onRead = { RemoteRead.Found(RemoteNote("Theirs", "Their body", 5)) }
        val model = open(EditorAccess.EDITABLE)
        model.bodyEdited("First", TextSelection.cursor(5))
        assertEquals(ConflictView.PROMPT, model.state.value.conflict?.view)
        val saves = remote.saves.size

        model.replayHistory(forward = false)
        model.replayHistory(forward = true)

        assertEquals("First", model.state.value.body.text)
        assertFalse(model.state.value.formatEnabled)
        assertEquals(saves, remote.saves.size)
    }

    // note-editor#AC-078 note-editor#AC-077
    @Test
    fun theConflictingDraftKeepsItsMarksAndCopyDraftCopiesPlainText() {
        remote.onSave = { RemoteWrite.Conflict }
        remote.onRead = { RemoteRead.Found(RemoteNote("Theirs", "Their body", 5)) }
        val model = open(EditorAccess.EDITABLE)
        model.moveTo(TextSelection(0, 5))
        model.toggleMark(Mark.BOLD)
        model.viewDraft()

        val conflict = model.state.value.conflict
        assertEquals(ConflictView.DRAFT, conflict?.view)
        assertEquals(listOf(MarkSpan(0, 5, bold)), conflict?.draftBody?.spans)
        assertEquals("Plan\nSaved body", conflict?.copyText)
        assertFalse(model.state.value.formatEnabled)
    }

    private fun open(access: EditorAccess) = EditorViewModel(
        EditorInitialNote(ID, access = access, isNew = false),
        store.bound(account),
        LoadEditorNoteUseCase(repository),
        NoteSyncUseCase(remote, NoteContentJsonCodec(), ItemChangeBus()),
        NativeFormulaValidator,
        BlockEngines(FakeCodeHighlighter(), FakeDiagramRenderer(), FakeDiagramFiles(), FakePageDetailsLookup())
    )

    private fun note(access: EditorContentAccess) = EditorNote(
        ID,
        "Plan",
        "Saved body",
        access,
        version = 1,
        paragraphs = listOf(NoteParagraph("p1", "Saved body"))
    )

    private companion object {
        const val ID = "note"
    }
}
