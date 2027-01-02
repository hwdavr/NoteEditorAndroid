package com.example.notesapp.ui.editor.viewmodel

import com.example.notesapp.FakeDraftAccount
import com.example.notesapp.InMemoryDraftStore
import com.example.notesapp.ScriptedSyncRepository
import com.example.notesapp.bound
import com.example.notesapp.data.notes.formula.NativeFormulaValidator
import com.example.notesapp.data.notes.mapper.NoteContentJsonCodec
import com.example.notesapp.domain.notes.ItemChangeBus
import com.example.notesapp.domain.notes.editor.BlockEngines
import com.example.notesapp.domain.notes.editor.DraftFailure
import com.example.notesapp.domain.notes.editor.DraftSync
import com.example.notesapp.domain.notes.editor.EditorContentAccess
import com.example.notesapp.domain.notes.editor.EditorDraft
import com.example.notesapp.domain.notes.editor.EditorNote
import com.example.notesapp.domain.notes.editor.EditorNoteLoadException
import com.example.notesapp.domain.notes.editor.EditorNoteLoadFailure
import com.example.notesapp.domain.notes.editor.KeptDraft
import com.example.notesapp.domain.notes.editor.NoteParagraph
import com.example.notesapp.domain.notes.editor.bookmark.FakePageDetailsLookup
import com.example.notesapp.domain.notes.editor.diagram.FakeDiagramFiles
import com.example.notesapp.domain.notes.editor.diagram.FakeDiagramRenderer
import com.example.notesapp.domain.notes.editor.highlight.FakeCodeHighlighter
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.domain.notes.repository.EditorNoteRepository
import com.example.notesapp.domain.notes.repository.RemoteNote
import com.example.notesapp.domain.notes.repository.RemoteRead
import com.example.notesapp.domain.notes.repository.RemoteWrite
import com.example.notesapp.domain.notes.usecase.LoadEditorNoteUseCase
import com.example.notesapp.domain.notes.usecase.NoteSyncUseCase
import com.example.notesapp.typed
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class EditorViewModelSyncTest {
    private val account = FakeDraftAccount()
    private val store = InMemoryDraftStore()
    private val remote = ScriptedSyncRepository()
    private val repository = mockk<EditorNoteRepository>()
    private val latest = RemoteNote("Theirs", "Their body", 5)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { repository.load(ID, 1) } returns note(1)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun savedEditPublishesASyncedNoteForMoreActions() {
        val model = open()

        model.titleChanged("Renamed")

        val state = model.state.value
        assertTrue(state.synced)
        assertEquals(DraftStatus.NONE, state.status)
        assertEquals("Renamed", state.actionTarget?.name)
        assertEquals(2L, state.actionTarget?.version)
        assertTrue(store.records.isEmpty())
    }

    @Test
    fun failedSaveShowsAnErrorUntilRetrySucceeds() {
        remote.onSave = { RemoteWrite.Unknown }
        val model = open()

        model.typed("Edited")

        assertTrue(model.state.value.saveError)
        assertFalse(model.state.value.synced)
        assertNull(model.state.value.actionTarget)

        model.typed("Edited more")
        assertEquals(1, remote.saves.size)

        remote.onSave = { remote.saved(it, checkNotNull(it.expectedVersion) + 1) }
        remote.onRead = { RemoteRead.Found(RemoteNote("Plan", "Saved body", 1)) }
        model.retrySave()

        assertFalse(model.state.value.saveError)
        assertTrue(model.state.value.synced)
        assertEquals("Edited more", remote.saves.last().body)
    }

    @Test
    fun blankTitleStaysLocalWithoutAnError() {
        val model = open()

        model.titleChanged("")

        assertFalse(model.state.value.saveError)
        assertFalse(model.state.value.synced)
        assertEquals(DraftStatus.SAVED, model.state.value.status)
        assertTrue(remote.saves.isEmpty())
    }

    @Test
    fun unsentDraftIsSentWhenTheNoteIsReopened() {
        store.records[ID] = EditorDraft("Plan", "Unsent", 3, DraftSync(1))

        val model = open()

        assertEquals("Unsent", remote.saves.single().body)
        assertTrue(model.state.value.synced)
    }

    @Test
    fun conflictKeepsBothVersionsUntilTheLatestIsSaved() {
        remote.onSave = { RemoteWrite.Conflict }
        val model = open()

        model.typed("Mine")

        assertEquals(ConflictUi(ConflictView.PROMPT, "Plan", StyledText.plain("Mine")), model.state.value.conflict)
        assertNull(model.state.value.actionTarget)

        model.viewDraft()
        assertEquals(ConflictView.DRAFT, model.state.value.conflict?.view)
        model.typed("Ignored while viewing the draft")
        assertEquals("Mine", model.state.value.body.text)

        model.viewLatest()
        assertEquals(ConflictView.ERROR, model.state.value.conflict?.view)
        assertEquals("Mine", model.state.value.conflict?.draftBody?.text)

        remote.onRead = { RemoteRead.Found(latest) }
        model.viewLatest()
        assertEquals(ConflictView.LATEST, model.state.value.conflict?.view)
        assertEquals("Their body", model.state.value.body.text)
        assertEquals("Theirs", model.state.value.title)
        assertEquals(EditorAccess.EDITABLE, model.state.value.access)
        assertEquals(1, remote.saves.size)

        remote.onSave = { remote.saved(it, 6) }
        model.typed("Their body and mine")

        assertNull(model.state.value.conflict)
        assertEquals("Mine", store.history.single().body)
        assertEquals(5L, remote.saves.last().expectedVersion)
        assertNotNull(model.state.value.actionTarget)
    }

    @Test
    fun editedLatestVersionIsShownAgainAfterLookingAtTheDraft() {
        remote.onSave = { RemoteWrite.Conflict }
        remote.onRead = { RemoteRead.Found(latest) }
        val model = open()
        model.typed("Mine")
        model.viewLatest()
        remote.onSave = { RemoteWrite.Unknown }
        model.typed("Combined")

        model.viewDraft()
        assertEquals("Mine", model.state.value.conflict?.draftBody?.text)
        model.viewLatest()

        assertEquals(ConflictView.LATEST, model.state.value.conflict?.view)
        assertEquals("Combined", model.state.value.body.text)
    }

    @Test
    fun reopenedConflictAsksAgain() {
        store.records[ID] = EditorDraft("Plan", "Mine", 2, DraftSync(1, conflict = true))

        val model = open()

        assertEquals(ConflictUi(ConflictView.PROMPT, "Plan", StyledText.plain("Mine")), model.state.value.conflict)
        assertTrue(remote.saves.isEmpty())
    }

    @Test
    fun reopenedKeptDraftStaysAvailableBesideTheLatestVersion() {
        val kept = KeptDraft("Plan", "Mine")
        store.records[ID] = EditorDraft("Theirs", "Edit", 2, DraftSync(1, kept = kept, dirty = false))

        val model = open()

        assertEquals(ConflictUi(ConflictView.LATEST, "Plan", StyledText.plain("Mine")), model.state.value.conflict)
    }

    @Test
    fun unsupportedLatestVersionCannotBeEdited() {
        remote.onSave = { RemoteWrite.Conflict }
        remote.onRead = { RemoteRead.Found(RemoteNote("Theirs", "{broken", 5)) }
        val model = open()
        model.typed("Mine")

        model.viewLatest()
        model.typed("Overwrite")

        assertEquals(EditorAccess.UNSUPPORTED, model.state.value.access)
        assertEquals("{broken", model.state.value.body.text)
        assertEquals("Mine", store.records.getValue(ID).body)
    }

    @Test
    fun unreadableDraftDuringRecoveryShowsAnError() {
        remote.onSave = {
            store.loadFailure = null
            RemoteWrite.Conflict
        }
        val model = open()
        model.typed("Mine")

        store.loadFailure = DraftFailure.STORAGE
        model.viewLatest()

        assertEquals(ConflictView.ERROR, model.state.value.conflict?.view)
        assertEquals("Mine", model.state.value.conflict?.draftBody?.text)
    }

    @Test
    fun sessionEndingWhileReadingTheLatestVersionClearsTheEditor() {
        remote.onSave = { RemoteWrite.Conflict }
        remote.onRead = { RemoteRead.SessionEnded }
        val model = open()
        model.typed("Mine")

        model.viewLatest()

        assertTrue(model.state.value.sessionEnded)
        assertEquals("", model.state.value.body.text)
        assertNull(model.state.value.conflict)
    }

    @Test
    fun sessionEndingDuringASaveClearsTheEditor() {
        remote.onSave = { RemoteWrite.SessionEnded }
        val model = open()

        model.typed("Mine")

        assertTrue(model.state.value.sessionEnded)
        assertEquals("", model.state.value.title)
    }

    @Test
    fun appliedActionReloadsTheNoteBeforeAnythingElseIsSent() {
        val model = open()
        model.setMore(true)
        model.actionRunning(true)
        model.typed("Ignored while an action runs")
        assertEquals("Saved body", model.state.value.body.text)
        coEvery { repository.load(ID, 1) } returns note(9, favorite = true)

        model.actionApplied()

        val state = model.state.value
        assertFalse(state.actionRunning)
        assertFalse(state.more)
        assertTrue(state.isFavorite)
        assertEquals(9L, state.actionTarget?.version)
    }

    @Test
    fun failedReloadAfterAnActionOffersRetry() {
        val model = open()
        coEvery { repository.load(ID, 1) } throws EditorNoteLoadException(EditorNoteLoadFailure.UNAVAILABLE)

        model.actionApplied()
        assertTrue(model.state.value.loadError)
        assertFalse(model.state.value.actionRunning)

        store.loadFailure = DraftFailure.STORAGE
        coEvery { repository.load(ID, 1) } returns note(2)
        model.actionApplied()
        assertTrue(model.state.value.loadError)
    }

    @Test
    fun leavingWithAFailingStoreKeepsTheEditorOpen() = runBlocking {
        val model = open()
        store.writeFailure = DraftFailure.STORAGE
        model.typed("Unsaved")

        model.retryLeave()

        assertTrue(model.state.value.leaveError)
        store.writeFailure = null
        model.retryLeave()
        assertEquals(Unit, model.backEvents.first())
    }

    private fun open() = EditorViewModel(
        EditorInitialNote(ID, access = EditorAccess.EDITABLE, isNew = false),
        store.bound(account),
        LoadEditorNoteUseCase(repository),
        NoteSyncUseCase(remote, NoteContentJsonCodec(), ItemChangeBus()),
        NativeFormulaValidator,
        BlockEngines(FakeCodeHighlighter(), FakeDiagramRenderer(), FakeDiagramFiles(), FakePageDetailsLookup())
    )

    private fun note(version: Long, favorite: Boolean = false) = EditorNote(
        ID,
        "Plan",
        "Saved body",
        EditorContentAccess.EDITABLE,
        version = version,
        isFavorite = favorite,
        paragraphs = listOf(NoteParagraph("p1", "Saved body"))
    )

    private companion object {
        const val ID = "note"
    }
}
