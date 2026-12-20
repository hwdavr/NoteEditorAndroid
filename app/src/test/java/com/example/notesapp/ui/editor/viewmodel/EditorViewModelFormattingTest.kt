package com.example.notesapp.ui.editor.viewmodel

import com.example.notesapp.FakeDraftAccount
import com.example.notesapp.InMemoryDraftStore
import com.example.notesapp.ScriptedSyncRepository
import com.example.notesapp.bound
import com.example.notesapp.data.notes.mapper.NoteContentJsonCodec
import com.example.notesapp.domain.notes.ItemChangeBus
import com.example.notesapp.domain.notes.editor.DraftFailure
import com.example.notesapp.domain.notes.editor.DraftSync
import com.example.notesapp.domain.notes.editor.EditorContentAccess
import com.example.notesapp.domain.notes.editor.EditorDraft
import com.example.notesapp.domain.notes.editor.EditorNote
import com.example.notesapp.domain.notes.editor.KeptDraft
import com.example.notesapp.domain.notes.editor.NoteParagraph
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
import com.example.notesapp.typed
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class EditorViewModelFormattingTest {
    private val account = FakeDraftAccount()
    private val store = InMemoryDraftStore()
    private val remote = ScriptedSyncRepository()
    private val repository = mockk<EditorNoteRepository>()
    private val bold = MarkSet.of(Mark.BOLD)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { repository.load(ID, 1) } returns note(listOf(NoteParagraph("p1", "Saved body")))
        remote.onSave = { RemoteWrite.Unknown }
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    // note-editor#AC-052 note-editor#AC-053 note-editor#AC-054 note-editor#AC-082
    @Test
    fun undoAndRedoPersistBodyWithoutChangingTitleAndReopenResetsHistory() {
        val model = open()
        assertTrue(!model.state.value.canUndo && !model.state.value.canRedo)
        model.titleChanged("Renamed")
        assertTrue(!model.state.value.canUndo)
        model.bodyEdited("First", TextSelection.cursor(5))
        model.replayHistory(forward = false)
        assertEquals("Saved body", store.records.getValue(ID).body)
        assertEquals("Renamed", store.records.getValue(ID).title)
        assertTrue(model.state.value.canRedo)
        model.replayHistory(forward = true)
        assertEquals("First", store.records.getValue(ID).body)
        assertEquals("Renamed", store.records.getValue(ID).title)
        model.replayHistory(forward = false)
        model.bodyEdited("Other", TextSelection.cursor(5))
        assertTrue(!model.state.value.canRedo)
        val reopened = open()
        assertEquals("Other", reopened.state.value.body.text)
        assertTrue(!reopened.state.value.canUndo && !reopened.state.value.canRedo)
    }

    // note-editor#AC-082
    @Test
    fun historyResetsWhenTheLatestVersionIsShownAfterAConflict() {
        remote.onSave = { RemoteWrite.Conflict }
        remote.onRead = { RemoteRead.Found(RemoteNote("Theirs", "Their body", 5)) }
        val model = open()
        model.bodyEdited("First", TextSelection.cursor(5))
        assertTrue(model.state.value.canUndo)
        assertEquals(ConflictView.PROMPT, model.state.value.conflict?.view)

        model.viewLatest()

        assertEquals(ConflictView.LATEST, model.state.value.conflict?.view)
        assertEquals("Their body", model.state.value.body.text)
        assertFalse(model.state.value.canUndo)
        assertFalse(model.state.value.canRedo)
        model.replayHistory(forward = false)
        assertEquals("Their body", model.state.value.body.text)
    }

    // note-editor#AC-082
    @Test
    fun historyResetsWhenNewerSavedContentReplacesTheEditor() {
        remote.onSave = { remote.saved(it, 2) }
        val model = open()
        model.bodyEdited("First", TextSelection.cursor(5))
        assertTrue(model.state.value.canUndo)
        coEvery { repository.load(ID, 1) } returns note(
            listOf(NoteParagraph("p1", "Newer saved body"))
        )

        model.actionApplied()

        assertEquals("Newer saved body", model.state.value.body.text)
        assertFalse(model.state.value.canUndo)
        assertFalse(model.state.value.canRedo)
        model.replayHistory(forward = false)
        assertEquals("Newer saved body", model.state.value.body.text)
    }

    // note-editor#AC-073 note-editor#AC-002
    @Test
    fun aToggleAtACursorChoosesTypingMarksAndIsNotAnEdit() {
        val model = open()
        model.moveTo(TextSelection.cursor(10))

        model.toggleMark(Mark.BOLD)

        val state = model.state.value
        assertEquals(bold, state.activeMarks)
        assertEquals(DraftStatus.NONE, state.status)
        assertTrue(store.records.isEmpty())
        assertTrue(remote.saves.isEmpty())

        model.typed("Saved bodyX")

        assertEquals(listOf(MarkSpan(10, 11, bold)), model.state.value.body.spans)
        assertNull(model.state.value.typingOverride)
        assertEquals(listOf(MarkSpan(10, 11, bold)), store.records.getValue(ID).bodyMarks)
    }

    // note-editor#AC-048
    @Test
    fun movingTheCursorDiscardsAPendingToggle() {
        val model = open()
        model.moveTo(TextSelection.cursor(10))
        model.toggleMark(Mark.BOLD)

        model.moveTo(TextSelection.cursor(3))

        assertNull(model.state.value.typingOverride)
        assertEquals(MarkSet.EMPTY, model.state.value.activeMarks)
        assertTrue(store.records.isEmpty())
    }

    // note-editor#AC-050
    @Test
    fun bodyAtACursorClearsTypingMarksAndRecordsNoEdit() {
        val model = open()
        model.moveTo(TextSelection(0, 5))
        model.toggleMark(Mark.BOLD)
        model.moveTo(TextSelection.cursor(3))
        assertEquals(bold, model.state.value.activeMarks)
        val before = store.records.getValue(ID).generation

        model.clearFormatting()

        assertEquals(MarkSet.EMPTY, model.state.value.activeMarks)
        assertEquals(listOf(MarkSpan(0, 5, bold)), model.state.value.body.spans)
        assertEquals(before, store.records.getValue(ID).generation)
    }

    // note-editor#AC-072
    @Test
    fun bodyOnASelectionRemovesItsMarksAndIsSavedAsAnEdit() {
        val model = open()
        model.moveTo(TextSelection(0, 10))
        model.toggleMark(Mark.ITALIC)
        model.moveTo(TextSelection(2, 6))

        model.clearFormatting()

        assertEquals(
            listOf(MarkSpan(0, 2, MarkSet.of(Mark.ITALIC)), MarkSpan(6, 10, MarkSet.of(Mark.ITALIC))),
            store.records.getValue(ID).bodyMarks
        )
    }

    // note-editor#AC-072
    @Test
    fun aFormattingOnlyChangeIsSavedLikeAnyEditAndFollowsTheSameStates() {
        val model = open()
        model.moveTo(TextSelection(0, 5))

        model.toggleMark(Mark.BOLD)

        assertEquals("Saved body", store.records.getValue(ID).body)
        assertEquals(listOf(MarkSpan(0, 5, bold)), store.records.getValue(ID).bodyMarks)
        assertEquals(1, remote.saves.size)
        assertEquals(listOf(MarkSpan(0, 5, bold)), remote.saves.single().paragraphs.single().spans)
        assertEquals(listOf("p1"), remote.saves.single().paragraphs.map { it.id })
        assertTrue(remote.saves.single().content.contains("\"bold\""))
        assertTrue(model.state.value.saveError)
        assertEquals(EditorStatusDisplay(EditorStatus.NONE, false), model.state.value.display)
    }

    // note-editor#AC-072
    @Test
    fun aFormattingOnlyChangeShowsPendingSyncWhenOnlyTheDraftIsStored() {
        val model = open()
        model.titleChanged("")
        model.moveTo(TextSelection(0, 5))

        model.toggleMark(Mark.BOLD)

        assertEquals(EditorStatusDisplay(EditorStatus.PENDING_SYNC, false), model.state.value.display)
        assertEquals(listOf(MarkSpan(0, 5, bold)), store.records.getValue(ID).bodyMarks)
    }

    // note-editor#AC-072 note-editor#AC-076
    @Test
    fun aFailedDraftWriteForFormattingShowsTheBannerAndKeepsTextAndMarksVisible() {
        val model = open()
        store.writeFailure = DraftFailure.INVALID_INPUT
        model.moveTo(TextSelection(0, 5))

        model.toggleMark(Mark.BOLD)

        assertEquals(DraftStatus.ERROR, model.state.value.status)
        assertEquals(EditorStatusDisplay(EditorStatus.NONE, true), model.state.value.display)
        assertEquals("Saved body", model.state.value.body.text)
        assertEquals(listOf(MarkSpan(0, 5, bold)), model.state.value.body.spans)
        store.writeFailure = null
        model.retrySave()
        assertEquals(listOf(MarkSpan(0, 5, bold)), store.records.getValue(ID).bodyMarks)
    }

    // note-editor#AC-074
    @Test
    fun aFormattedUnsavedDraftReopensWithItsTextAndMarks() {
        val first = open()
        first.moveTo(TextSelection(6, 10))
        first.toggleMark(Mark.CODE)

        val reopened = open()

        assertEquals(listOf(MarkSpan(6, 10, MarkSet.of(Mark.CODE))), reopened.state.value.body.spans)
        assertEquals("Saved body", reopened.state.value.body.text)
    }

    // note-editor#AC-075
    @Test
    fun aDraftWrittenBeforeFormattingOpensUnformatted() {
        store.records[ID] = EditorDraft("Plan", "Old draft", 3)

        val model = open()

        assertEquals("Old draft", model.state.value.body.text)
        assertTrue(model.state.value.body.spans.isEmpty())
    }

    // note-editor#AC-079
    @Test
    fun aConflictingFormattedDraftAndItsKeptCopyRetainTheirFormatting() {
        remote.onSave = { RemoteWrite.Conflict }
        remote.onRead = { RemoteRead.Found(RemoteNote("Theirs", "Their body", 5)) }
        val model = open()
        model.moveTo(TextSelection(0, 5))
        model.toggleMark(Mark.BOLD)

        assertEquals(listOf(MarkSpan(0, 5, bold)), model.state.value.conflict?.draftBody?.spans)
        assertEquals("Plan\nSaved body", model.state.value.conflict?.copyText)

        model.viewLatest()
        remote.onSave = { remote.saved(it, 6) }
        model.typed("Their body and mine")

        assertEquals(listOf(MarkSpan(0, 5, bold)), store.history.single().bodyMarks)
    }

    @Test
    fun aKeptDraftShownBesideTheLatestVersionKeepsItsFormatting() {
        val kept = KeptDraft("Plan", "Mine", listOf(MarkSpan(0, 4, bold)))
        store.records[ID] = EditorDraft(
            "Theirs",
            "Edit",
            2,
            DraftSync(1, kept = kept, dirty = false)
        )

        val model = open()

        assertEquals(listOf(MarkSpan(0, 4, bold)), model.state.value.conflict?.draftBody?.spans)
    }

    // note-editor#AC-067
    @Test
    fun aNoteWithMarksOpensEditableAndShowsThem() {
        coEvery { repository.load(ID, 1) } returns note(
            listOf(NoteParagraph("p1", "One", listOf(MarkSpan(0, 3, bold))), NoteParagraph("p2", "Two"))
        )

        val model = open()

        assertEquals(EditorAccess.EDITABLE, model.state.value.access)
        assertEquals("One\nTwo", model.state.value.body.text)
        assertEquals(listOf(MarkSpan(0, 3, bold)), model.state.value.body.spans)
    }

    // note-editor#AC-011
    @Test
    fun formattingControlsAreInertWhenTheNoteIsNotEditable() {
        coEvery { repository.load(ID, 1) } returns
            EditorNote(ID, "Plan", "{}", EditorContentAccess.UNSUPPORTED, version = 1)
        val model = open()

        model.moveTo(TextSelection(0, 1))
        model.toggleMark(Mark.BOLD)
        model.clearFormatting()

        assertFalse(model.state.value.formatEnabled)
        assertTrue(store.records.isEmpty())
        assertTrue(model.state.value.body.spans.isEmpty())
    }

    @Test
    fun theFormatRowOpensAndCollapsesWithoutTouchingTheText() {
        val model = open()

        model.setFormatRowOpen(true)
        assertTrue(model.state.value.formatRowOpen)
        model.setFormatRowOpen(false)

        assertFalse(model.state.value.formatRowOpen)
        assertEquals("Saved body", model.state.value.body.text)
        assertTrue(store.records.isEmpty())
    }

    private fun open() = EditorViewModel(
        EditorInitialNote(ID, access = EditorAccess.EDITABLE, isNew = false),
        store.bound(account),
        LoadEditorNoteUseCase(repository),
        NoteSyncUseCase(remote, NoteContentJsonCodec(), ItemChangeBus())
    )

    private fun note(paragraphs: List<NoteParagraph>) =
        EditorNote(ID, "Plan", "Saved body", EditorContentAccess.EDITABLE, version = 1, paragraphs = paragraphs)

    private companion object {
        const val ID = "note"
    }
}
