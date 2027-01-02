package com.example.notesapp.ui.editor.viewmodel

import com.example.notesapp.data.notes.formula.NativeFormulaValidator
import com.example.notesapp.data.notes.mapper.NoteContentJsonCodec
import com.example.notesapp.domain.notes.ItemChangeBus
import com.example.notesapp.domain.notes.editor.BlockEngines
import com.example.notesapp.domain.notes.editor.DraftAccountIdentity
import com.example.notesapp.domain.notes.editor.DraftEntry
import com.example.notesapp.domain.notes.editor.DraftFailure
import com.example.notesapp.domain.notes.editor.DraftStore
import com.example.notesapp.domain.notes.editor.DraftStoreException
import com.example.notesapp.domain.notes.editor.EditorContentAccess
import com.example.notesapp.domain.notes.editor.EditorDraft
import com.example.notesapp.domain.notes.editor.EditorNote
import com.example.notesapp.domain.notes.editor.EditorNoteLoadException
import com.example.notesapp.domain.notes.editor.EditorNoteLoadFailure
import com.example.notesapp.domain.notes.editor.PendingSave
import com.example.notesapp.domain.notes.editor.VerifiedDraftAccount
import com.example.notesapp.domain.notes.editor.bookmark.FakePageDetailsLookup
import com.example.notesapp.domain.notes.editor.diagram.FakeDiagramFiles
import com.example.notesapp.domain.notes.editor.diagram.FakeDiagramRenderer
import com.example.notesapp.domain.notes.editor.highlight.FakeCodeHighlighter
import com.example.notesapp.domain.notes.repository.EditorNoteRepository
import com.example.notesapp.domain.notes.repository.NoteSyncRepository
import com.example.notesapp.domain.notes.repository.RemoteRead
import com.example.notesapp.domain.notes.repository.RemoteWrite
import com.example.notesapp.domain.notes.usecase.EditorDraftUseCase
import com.example.notesapp.domain.notes.usecase.LoadEditorNoteUseCase
import com.example.notesapp.domain.notes.usecase.NoteSyncUseCase
import com.example.notesapp.typed
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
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
class EditorStatusViewModelTest {
    private val identity = DraftAccountIdentity("account", 1)
    private val identityChanges = MutableStateFlow<DraftAccountIdentity?>(identity)
    private val account = mockk<VerifiedDraftAccount>()
    private val store = mockk<DraftStore>()
    private val repository = mockk<EditorNoteRepository>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { account.currentIdentity() } returns identity
        every { account.identityChanges } returns identityChanges
        coEvery { store.load(identity, NOTE_ID) } returns null
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // note-editor#AC-106 note-editor#AC-087
    @Test
    fun titleAndBodyStayEmptyWhileTheNoteLoadsAndArriveTogether() {
        val arrival = CompletableDeferred<EditorNote>()
        coEvery { repository.load(NOTE_ID, identity.generation) } coAnswers { arrival.await() }

        val model = viewModel(EditorInitialNote(NOTE_ID, access = EditorAccess.EDITABLE, isNew = false))

        assertTrue(model.state.value.loading)
        assertEquals("", model.state.value.title)
        assertEquals("", model.state.value.body.text)

        arrival.complete(EditorNote(NOTE_ID, "Meeting notes", "Discuss the roadmap", EditorContentAccess.EDITABLE))

        assertFalse(model.state.value.loading)
        assertEquals("Meeting notes", model.state.value.title)
        assertEquals("Discuss the roadmap", model.state.value.body.text)
    }

    // note-editor#AC-087
    @Test
    fun failedLoadReplacesTheSkeletonWithAnErrorAndNoTitle() {
        coEvery { repository.load(NOTE_ID, identity.generation) } throws
            EditorNoteLoadException(EditorNoteLoadFailure.UNAVAILABLE)

        val model = viewModel(EditorInitialNote(NOTE_ID, access = EditorAccess.EDITABLE, isNew = false))

        assertFalse(model.state.value.loading)
        assertTrue(model.state.value.loadError)
        assertEquals("", model.state.value.title)
        assertEquals("", model.state.value.body.text)
        assertEquals(EditorStatusDisplay(EditorStatus.NONE, false), model.state.value.display)
    }

    // note-editor#AC-014
    @Test
    fun readOnlyNoteShowsReadOnlyStatusWithoutABannerAndRejectsEdits() {
        coEvery { repository.load(NOTE_ID, identity.generation) } returns
            EditorNote(NOTE_ID, "Server title", "Server body", EditorContentAccess.READ_ONLY)

        val model = viewModel(EditorInitialNote(NOTE_ID, access = EditorAccess.READ_ONLY, isNew = false))
        model.typed("Attempted change")

        assertEquals(EditorStatusDisplay(EditorStatus.READ_ONLY, false), model.state.value.display)
        assertEquals("Server body", model.state.value.body.text)
    }

    // note-editor#AC-095
    @Test
    fun newNoteWithoutAnyEditShowsNoStatus() {
        val model = viewModel(EditorInitialNote(NOTE_ID, access = EditorAccess.EDITABLE, isNew = true))

        assertEquals(EditorStatusDisplay(EditorStatus.NONE, false), model.state.value.display)
    }

    // note-editor#AC-093 note-editor#AC-089
    @Test
    fun savingShowsWhileTheDraftWriteIsPendingThenPendingSyncOnceStored() {
        val release = CompletableDeferred<Unit>()
        coEvery { store.persist(identity, NOTE_ID, any()) } coAnswers { release.await() }
        val model = viewModel(EditorInitialNote(NOTE_ID, access = EditorAccess.EDITABLE, isNew = true))

        model.titleChanged("A title")

        assertEquals(EditorStatusDisplay(EditorStatus.SAVING, false), model.state.value.display)

        release.complete(Unit)

        assertEquals(EditorStatusDisplay(EditorStatus.PENDING_SYNC, false), model.state.value.display)
    }

    // note-editor#AC-089 note-editor#AC-100 note-editor#AC-098
    @Test
    fun draftThatIsNotStoredShowsTheBannerAndNoPendingSync() {
        coEvery { store.persist(identity, NOTE_ID, any()) } throws DraftStoreException(DraftFailure.STORAGE)
        val model = viewModel(EditorInitialNote(NOTE_ID, access = EditorAccess.EDITABLE, isNew = true))

        model.typed("Unsaved text")

        assertEquals(EditorStatusDisplay(EditorStatus.NONE, true), model.state.value.display)
        assertEquals("Unsaved text", model.state.value.body.text)
    }

    // note-editor#AC-024
    @Test
    fun discardingAStaleGenerationKeepsTheCurrentDraftAndTheExactOneIsRemoved() = runBlocking {
        val memory = MemoryDraftStore()
        val bound = requireNotNull(EditorDraftUseCase(memory, account).bindToCurrentSession())
        bound.persist(NOTE_ID, EditorDraft("Title", "Body", 2))

        assertFalse(bound.discard(NOTE_ID, 1))
        assertEquals(2L, bound.load(NOTE_ID)?.generation)

        assertTrue(bound.discard(NOTE_ID, 2))
        assertNull(bound.load(NOTE_ID))
    }

    private fun viewModel(initial: EditorInitialNote): EditorViewModel = EditorViewModel(
        initial,
        requireNotNull(EditorDraftUseCase(store, account).bindToCurrentSession()),
        LoadEditorNoteUseCase(repository),
        NoteSyncUseCase(UnreachableSyncRepository(), NoteContentJsonCodec(), ItemChangeBus()),
        NativeFormulaValidator,
        BlockEngines(FakeCodeHighlighter(), FakeDiagramRenderer(), FakeDiagramFiles(), FakePageDetailsLookup())
    )

    // The service never answers, so drafts stay on the device.
    private class UnreachableSyncRepository : NoteSyncRepository {
        override suspend fun create(generation: Long, noteId: String, request: PendingSave) = RemoteWrite.Unknown

        override suspend fun save(generation: Long, noteId: String, request: PendingSave) = RemoteWrite.Unknown

        override suspend fun read(generation: Long, noteId: String) = RemoteRead.Failed

        override suspend fun nextRootSortKey(generation: Long): String? = null
    }

    // An in-memory store with the real exact-generation rule of DraftStore.delete.
    private class MemoryDraftStore : DraftStore {
        private val drafts = mutableMapOf<String, EditorDraft>()

        override suspend fun list(identity: DraftAccountIdentity) = drafts.map { DraftEntry(it.key, it.value) }

        override suspend fun load(identity: DraftAccountIdentity, recordId: String) = drafts[recordId]

        override suspend fun persist(identity: DraftAccountIdentity, recordId: String, draft: EditorDraft) {
            drafts[recordId] = draft
        }

        override suspend fun archiveKept(identity: DraftAccountIdentity, recordId: String) {
            error("archiveKept is not exercised by the cleanup test")
        }

        override suspend fun delete(identity: DraftAccountIdentity, recordId: String, generation: Long): Boolean {
            if (drafts[recordId]?.generation != generation) return false
            drafts.remove(recordId)
            return true
        }
    }

    private companion object {
        const val NOTE_ID = "note"
    }
}
