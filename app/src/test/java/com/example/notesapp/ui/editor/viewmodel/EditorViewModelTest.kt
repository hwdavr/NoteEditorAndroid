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
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
class EditorViewModelTest {
    private val identity = DraftAccountIdentity("account", 1)
    private val changedIdentity = DraftAccountIdentity("another-account", 2)
    private val identityChanges = MutableStateFlow<DraftAccountIdentity?>(identity)
    private val account = mockk<VerifiedDraftAccount>()
    private val store = mockk<DraftStore>()
    private val repository = mockk<EditorNoteRepository>()
    private var currentIdentity: DraftAccountIdentity? = identity

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { account.currentIdentity() } answers { currentIdentity }
        every { account.identityChanges } returns identityChanges
        coEvery { store.load(identity, NOTE_ID) } returns null
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun editingNewNotePersistsDraft() {
        coEvery { store.persist(identity, NOTE_ID, any()) } returns Unit

        val model = viewModel(EditorInitialNote(NOTE_ID, access = EditorAccess.EDITABLE, isNew = true))

        model.titleChanged("A title")

        assertEquals(DraftStatus.SAVED, model.state.value.status)
        coVerify {
            store.persist(identity, NOTE_ID, match<EditorDraft> { it.title == "A title" && it.generation == 1L })
        }
    }

    @Test
    fun loadedDraftOverridesRemoteNoteAndRetainsReadOnlyAccess() {
        coEvery { store.load(identity, NOTE_ID) } returns EditorDraft("Draft title", "Draft body", 4)
        coEvery { repository.load(NOTE_ID, identity.generation) } returns
            EditorNote(NOTE_ID, "Server title", "Server body", EditorContentAccess.READ_ONLY)

        val model = viewModel(EditorInitialNote(NOTE_ID, access = EditorAccess.EDITABLE, isNew = false))

        assertEquals("Draft title", model.state.value.title)
        assertEquals("Draft body", model.state.value.body.text)
        assertEquals(EditorAccess.READ_ONLY, model.state.value.access)
        assertEquals(DraftStatus.SAVED, model.state.value.status)

        model.typed("Attempted change")

        assertEquals("Draft body", model.state.value.body.text)
    }

    @Test
    fun failedRemoteLoadCanBeRetriedSuccessfully() {
        coEvery { repository.load(NOTE_ID, identity.generation) } throws
            EditorNoteLoadException(EditorNoteLoadFailure.UNAVAILABLE) andThen
            EditorNote(NOTE_ID, "Recovered", "Recovered body", EditorContentAccess.UNSUPPORTED)

        val model = viewModel(EditorInitialNote(NOTE_ID, access = EditorAccess.EDITABLE, isNew = false))

        assertTrue(model.state.value.loadError)
        assertFalse(model.state.value.loading)

        model.load()

        assertFalse(model.state.value.loadError)
        assertEquals("Recovered", model.state.value.title)
        assertEquals(EditorAccess.UNSUPPORTED, model.state.value.access)
    }

    @Test
    fun failedDraftLoadCanBeRetriedWithoutLosingInitialText() {
        coEvery { store.load(identity, NOTE_ID) } throws DraftStoreException(DraftFailure.STORAGE) andThen null
        val initial = EditorInitialNote(
            NOTE_ID,
            title = "Initial title",
            body = "Initial body",
            access = EditorAccess.EDITABLE,
            isNew = true
        )

        val model = viewModel(initial)

        assertTrue(model.state.value.loadError)

        model.load()

        assertFalse(model.state.value.loadError)
        assertEquals("Initial title", model.state.value.title)
        assertEquals("Initial body", model.state.value.body.text)
    }

    @Test
    fun draftLoadFailureAfterSessionChangeClearsInitialContent() {
        coEvery { store.load(identity, NOTE_ID) } coAnswers {
            currentIdentity = changedIdentity
            throw DraftStoreException(DraftFailure.STORAGE)
        }
        val initial = EditorInitialNote(
            NOTE_ID,
            title = "Private title",
            body = "Private body",
            access = EditorAccess.EDITABLE,
            isNew = true
        )

        val model = viewModel(initial)

        assertTrue(model.state.value.sessionEnded)
        assertEquals("", model.state.value.title)
        assertEquals("", model.state.value.body.text)
        assertFalse(model.state.value.loadError)
    }

    @Test
    fun persistenceFailureKeepsEditedTextAndRetryLeaveEmitsBackEvent() = runBlocking {
        coEvery { store.persist(identity, NOTE_ID, any()) } throws
            DraftStoreException(DraftFailure.STORAGE) andThenThrows
            DraftStoreException(DraftFailure.STORAGE) andThen Unit
        val model = viewModel(EditorInitialNote(NOTE_ID, access = EditorAccess.EDITABLE, isNew = true))

        model.typed("Unsaved text")

        assertEquals("Unsaved text", model.state.value.body.text)
        assertEquals(DraftStatus.ERROR, model.state.value.status)

        model.back()

        assertTrue(model.state.value.leaveError)
        model.retryLeave()

        assertEquals(Unit, model.backEvents.first())
        assertEquals(DraftStatus.SAVED, model.state.value.status)
    }

    @Test
    fun clearingExistingDraftDeletesOnlyItsCurrentGeneration() {
        storeKeepsWhatIsPersisted(EditorDraft("Saved", "Body", 7))
        coEvery { store.delete(identity, NOTE_ID, 8L) } returns true
        val model = viewModel(EditorInitialNote(NOTE_ID, access = EditorAccess.EDITABLE, isNew = true))

        model.titleChanged("")
        model.typed("")

        coVerify(exactly = 1) { store.delete(identity, NOTE_ID, 8L) }
        assertEquals(DraftStatus.NONE, model.state.value.status)
    }

    @Test
    fun staleDraftGenerationRefusalSurfacesDiscardFailure() {
        storeKeepsWhatIsPersisted(EditorDraft("Saved", "Body", 7))
        coEvery { store.delete(identity, NOTE_ID, 8L) } returns false
        val model = viewModel(EditorInitialNote(NOTE_ID, access = EditorAccess.EDITABLE, isNew = true))

        model.titleChanged("")
        model.typed("")

        coVerify(exactly = 1) { store.delete(identity, NOTE_ID, 8L) }
        assertEquals(DraftStatus.ERROR, model.state.value.status)
        assertEquals("", model.state.value.title)
        assertEquals("", model.state.value.body.text)
    }

    @Test
    fun sessionChangeClearsEditorAndAllowsBackNavigation() = runBlocking {
        val model = viewModel(
            EditorInitialNote(
                NOTE_ID,
                title = "Private title",
                body = "Private body",
                access = EditorAccess.EDITABLE,
                isNew = true
            )
        )
        currentIdentity = changedIdentity
        identityChanges.value = changedIdentity

        assertTrue(model.state.value.sessionEnded)
        assertEquals("", model.state.value.title)
        assertEquals("", model.state.value.body.text)

        model.titleChanged("Should be ignored")
        model.back()

        assertEquals(Unit, model.backEvents.first())
        assertEquals("", model.state.value.title)
    }

    @Test
    fun persistenceFailureCanBeExplicitlyDiscardedBeforeLeaving() = runBlocking {
        coEvery { store.persist(identity, NOTE_ID, any()) } throws DraftStoreException(DraftFailure.STORAGE)
        val model = viewModel(EditorInitialNote(NOTE_ID, access = EditorAccess.EDITABLE, isNew = true))
        model.typed("Unsaved text")

        model.back()
        assertTrue(model.state.value.leaveError)

        model.discardAndLeave()

        assertEquals(Unit, model.backEvents.first())
        assertFalse(model.state.value.leaveError)
        assertEquals("Unsaved text", model.state.value.body.text)
    }

    @Test
    fun moreSheetCanBeShownAndDismissed() {
        val model = viewModel(EditorInitialNote(NOTE_ID, access = EditorAccess.READ_ONLY, isNew = true))

        model.setMore(true)
        assertTrue(model.state.value.more)

        model.setMore(false)
        assertFalse(model.state.value.more)
    }

    @Test
    fun draftAndRemoteNoteDiagnosticsHideTheirContent() {
        val draft = EditorDraft("Private title", "Private body", 9)
        val entry = DraftEntry(NOTE_ID, draft)
        val remote = EditorNote(NOTE_ID, "Remote title", "Remote body", EditorContentAccess.UNSUPPORTED)

        assertEquals("DraftEntry(draft=EditorDraft(generation=9))", entry.toString())
        assertEquals("EditorNote(access=UNSUPPORTED)", remote.toString())
        assertFalse(entry.toString().contains("Private title"))
        assertFalse(entry.toString().contains("Private body"))
        assertFalse(remote.toString().contains("Remote title"))
        assertFalse(remote.toString().contains("Remote body"))
    }

    private fun storeKeepsWhatIsPersisted(first: EditorDraft) {
        var current = first
        coEvery { store.load(identity, NOTE_ID) } answers { current }
        coEvery { store.persist(identity, NOTE_ID, any()) } answers { current = thirdArg() }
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

    private companion object {
        const val NOTE_ID = "note"
    }
}
