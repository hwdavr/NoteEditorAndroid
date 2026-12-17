package com.example.notesapp

import com.example.notesapp.domain.auth.model.AccountProfile
import com.example.notesapp.domain.auth.model.SessionState
import com.example.notesapp.domain.auth.model.SignInResult
import com.example.notesapp.domain.auth.model.SignOutResult
import com.example.notesapp.domain.auth.repository.SessionRepository
import com.example.notesapp.domain.notes.ItemChangeBus
import com.example.notesapp.domain.notes.ItemsChanged
import com.example.notesapp.domain.notes.model.CollectionItem
import com.example.notesapp.domain.notes.model.CollectionItemType
import com.example.notesapp.domain.notes.model.CollectionKind
import com.example.notesapp.domain.notes.model.Collections
import com.example.notesapp.domain.notes.model.CollectionsResult
import com.example.notesapp.domain.notes.model.CreateItemResult
import com.example.notesapp.domain.notes.model.TreeItem
import com.example.notesapp.domain.notes.repository.CollectionsRepository
import com.example.notesapp.ui.folders.viewmodel.CollectionRowUi
import com.example.notesapp.ui.folders.viewmodel.CollectionsUiState
import com.example.notesapp.ui.folders.viewmodel.FoldersSheetUi
import com.example.notesapp.ui.folders.viewmodel.FoldersUiState
import com.example.notesapp.ui.folders.viewmodel.FoldersViewModel
import com.example.notesapp.ui.folders.viewmodel.TreeRowUi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FoldersViewModelTest {
    private class FakeSessions : SessionRepository {
        val flow = MutableStateFlow<SessionState>(SessionState.SignedIn(1, AccountProfile(null, null)))
        override val state: StateFlow<SessionState> = flow

        override suspend fun restore() = Unit

        override suspend fun signIn(): SignInResult = SignInResult.BUSY

        override suspend fun signOut(): SignOutResult = SignOutResult.NOT_SIGNED_IN

        override suspend fun expire(generation: Long) = Unit
    }

    private class FakeRepository : CollectionsRepository {
        val calls = mutableListOf<Long>()
        var next: suspend () -> CollectionsResult = { CollectionsResult.Loaded(sample) }

        val creates = mutableListOf<List<Any?>>()
        var createNext: suspend () -> CreateItemResult = { CreateItemResult.Created("new-id") }

        override suspend fun loadCollections(generation: Long): CollectionsResult {
            calls.add(generation)
            return next()
        }

        override suspend fun createItem(
            generation: Long,
            type: CollectionItemType,
            parentId: String?,
            name: String,
            sortKey: String,
            clientId: String
        ): CreateItemResult {
            creates.add(listOf(generation, type, parentId, name, sortKey))
            return createNext()
        }
    }

    private val sessions = FakeSessions()
    private val repository = FakeRepository()

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun tearDown() = Dispatchers.resetMain()

    private fun model() = FoldersViewModel(sessions, repository, ItemChangeBus())

    @Test
    fun countsPerCollection() {
        val model = model()
        model.onShown()

        val loaded = model.uiState.value.collections as CollectionsUiState.Loaded
        assertEquals(listOf(2, 1, 0), CollectionKind.entries.map { loaded.items(it).size })
        assertEquals(CollectionRowUi.Note("a", "A", null), loaded.items(CollectionKind.FAVORITES).single())
        model.open(CollectionKind.FAVORITES)
        assertEquals(CollectionKind.FAVORITES, model.uiState.value.open)
        model.close()
        assertEquals(null, model.uiState.value.open)
    }

    @Test
    fun loadingState() {
        repository.next = { CompletableDeferred<CollectionsResult>().await() }
        val model = model()
        model.onShown()
        model.open(CollectionKind.ALL_NOTES)

        assertEquals(FoldersUiState(CollectionsUiState.Loading), model.uiState.value)
    }

    @Test
    fun failureAndRetry() {
        repository.next = { CollectionsResult.Failed }
        val model = model()
        model.onShown()
        model.open(CollectionKind.ALL_NOTES)
        assertEquals(FoldersUiState(CollectionsUiState.Error), model.uiState.value)

        repository.next = { CollectionsResult.Loaded(sample) }
        model.retry()
        val retried = model.uiState.value.collections as CollectionsUiState.Loaded
        assertEquals(2, retried.items(CollectionKind.ALL_NOTES).size)
        model.retry()
        assertEquals(2, repository.calls.size)
    }

    @Test
    fun reloadsOnOpen() {
        val model = model()
        model.onShown()
        model.onShown()
        assertEquals(1, repository.calls.size)

        model.open(CollectionKind.ARCHIVE)
        model.onHidden()
        model.onShown()

        assertEquals(2, repository.calls.size)
        assertEquals(null, model.uiState.value.open)
    }

    @Test
    fun sessionChangeDiscards() {
        val model = model()
        model.onShown()
        repository.next = { CompletableDeferred<CollectionsResult>().await() }

        sessions.flow.value = SessionState.SignedIn(2, AccountProfile(null, null))
        assertEquals(FoldersUiState(), model.uiState.value)
        assertEquals(listOf(1L, 2L), repository.calls)

        sessions.flow.value = SessionState.SignedOut()
        assertEquals(FoldersUiState(), model.uiState.value)
        assertEquals(2, repository.calls.size)
    }

    @Test
    fun endedSessionResultIsIgnored() {
        repository.next = { CollectionsResult.SessionEnded }
        val model = model()
        model.onShown()

        assertEquals(FoldersUiState(), model.uiState.value)
    }

    private fun treeModel(): FoldersViewModel {
        repository.next = { CollectionsResult.Loaded(Collections(tree = tree)) }
        return model().also { it.onShown() }
    }

    @Test
    fun treeRows() {
        val model = treeModel()

        assertEquals(
            listOf(
                TreeRowUi("work", "work", CollectionItemType.FOLDER, 0, false),
                TreeRowUi("ideas", "ideas", CollectionItemType.FOLDER, 0, false),
                TreeRowUi("todo", null, CollectionItemType.NOTE, 0, false)
            ),
            model.uiState.value.treeRows
        )
    }

    @Test
    fun expandCollapseAndResetOnOpen() {
        val model = treeModel()
        model.toggle("work")
        model.toggle("trips")
        assertEquals(
            listOf("work" to 0, "trips" to 1, "plan" to 2, "ideas" to 0, "todo" to 0),
            model.uiState.value.treeRows.map { it.id to it.depth }
        )
        model.toggle("todo")
        assertEquals(5, model.uiState.value.treeRows.size)
        model.toggle("work")
        assertEquals(listOf("work", "ideas", "todo"), model.uiState.value.treeRows.map { it.id })

        model.toggle("work")
        model.onHidden()
        model.onShown()
        assertEquals(listOf("work", "ideas", "todo"), model.uiState.value.treeRows.map { it.id })
    }

    @Test
    fun aMoveReloadsTheTreeWithItsDestinationExpanded() {
        val bus = ItemChangeBus()
        repository.next = { CollectionsResult.Loaded(Collections(tree = tree)) }
        val model = FoldersViewModel(sessions, repository, bus).also { it.onShown() }
        assertEquals(false, model.uiState.value.treeRows.single { it.id == "work" }.expanded)

        bus.announce(ItemsChanged(expandFolderId = "work"))

        assertEquals(true, model.uiState.value.treeRows.single { it.id == "work" }.expanded)
    }

    @Test
    fun emptyTree() {
        repository.next = { CollectionsResult.Loaded(Collections()) }
        val model = model()
        model.onShown()

        assertEquals(emptyList<TreeRowUi>(), model.uiState.value.treeRows)
        model.openAdd(null)
        assertEquals(FoldersSheetUi.Add(null, null), model.uiState.value.sheet)
    }

    @Test
    fun treeLoadingAndFailed() {
        repository.next = { CompletableDeferred<CollectionsResult>().await() }
        val model = model()
        model.onShown()
        model.openAdd(null)
        assertEquals(FoldersUiState(CollectionsUiState.Loading), model.uiState.value)

        repository.next = { CollectionsResult.Failed }
        model.onHidden()
        model.onShown()
        model.openAdd(null)
        assertEquals(FoldersUiState(CollectionsUiState.Error), model.uiState.value)
    }

    @Test
    fun createRequiresName() {
        val model = treeModel()
        model.openAdd("work")
        assertEquals(FoldersSheetUi.Add("work", "work"), model.uiState.value.sheet)
        model.chooseKind(CollectionItemType.FOLDER)
        model.create()
        model.changeName("   ")
        model.create()
        assertEquals(0, repository.creates.size)
        assertEquals(false, (model.uiState.value.sheet as FoldersSheetUi.Name).canCreate)

        model.changeName("  Projects ")
        model.create()

        // Appended after the last child of "work" (key "a0" plus "0"), then the tree reloads with "work" expanded.
        assertEquals(listOf(listOf(1L, CollectionItemType.FOLDER, "work", "Projects", "a00")), repository.creates)
        assertEquals(null, model.uiState.value.sheet)
        assertEquals(2, repository.calls.size)
        assertEquals(
            listOf("work", "trips", "ideas", "todo"),
            model.uiState.value.treeRows.map { it.id }
        )
    }

    @Test
    fun createAtTopLevelStartsAfterRoots() {
        val model = treeModel()
        model.openAdd(null)
        model.chooseKind(CollectionItemType.NOTE)
        model.changeName("Packing")
        model.create()

        assertEquals(listOf(1L, CollectionItemType.NOTE, null, "Packing", "a20"), repository.creates.single())
    }

    @Test
    fun createFailureKeepsSheet() {
        val model = treeModel()
        model.openAdd(null)
        model.chooseKind(CollectionItemType.FOLDER)
        model.changeName("Projects")
        repository.createNext = { CreateItemResult.Failed }
        model.create()

        val sheet = model.uiState.value.sheet as FoldersSheetUi.Name
        assertEquals("Projects", sheet.name)
        assertEquals(true, sheet.failed)
        assertEquals(false, sheet.creating)
        assertEquals(1, repository.calls.size)

        repository.createNext = { CreateItemResult.Created("new-id") }
        model.create()
        assertEquals(2, repository.creates.size)
        assertEquals(null, model.uiState.value.sheet)
    }

    @Test
    fun sessionEndsDuringCreate() {
        val model = treeModel()
        model.openAdd(null)
        model.chooseKind(CollectionItemType.FOLDER)
        model.changeName("Projects")
        repository.createNext = { CompletableDeferred<CreateItemResult>().await() }
        model.create()
        assertEquals(true, (model.uiState.value.sheet as FoldersSheetUi.Name).creating)

        sessions.flow.value = SessionState.SignedOut()

        assertEquals(FoldersUiState(), model.uiState.value)
    }

    // folders-tab#AC-030
    @Test
    fun sessionChangeWhileFolderCreateIsHeldDiscardsLateResult() {
        assertSessionChangeDiscardsLateCreate(CollectionItemType.FOLDER)
    }

    // folders-tab#AC-030
    @Test
    fun sessionChangeWhileNoteCreateIsHeldOpensNothingLate() {
        assertSessionChangeDiscardsLateCreate(CollectionItemType.NOTE)
    }

    // Holds a create, changes the session, then releases the response: the sheet and the old tree stay gone and the
    // late note id is never sent to the editor.
    private fun assertSessionChangeDiscardsLateCreate(type: CollectionItemType) {
        val model = treeModel()
        model.openAdd(null)
        model.chooseKind(type)
        model.changeName("Packing")
        val held = CompletableDeferred<CreateItemResult>()
        repository.createNext = { held.await() }
        model.create()
        assertEquals(true, (model.uiState.value.sheet as FoldersSheetUi.Name).creating)

        repository.next = { CompletableDeferred<CollectionsResult>().await() }
        sessions.flow.value = SessionState.SignedIn(2, AccountProfile(null, null))
        assertEquals(FoldersUiState(), model.uiState.value)

        held.complete(CreateItemResult.Created("late-id"))

        assertEquals(FoldersUiState(), model.uiState.value)
        assertEquals(listOf(1L, 2L), repository.calls)
        assertEquals(1, repository.creates.size)
        assertNull(runBlocking { withTimeoutOrNull(200) { model.createdNotes.first() } })
    }

    @Test
    fun targetsForTheActionsSheet() {
        val model = treeModel()
        val folder = model.targetFor("work")!!
        assertEquals(CollectionItemType.FOLDER, folder.type)
        assertEquals(CollectionItemType.NOTE, model.targetFor("todo")!!.type)
        assertEquals(null, model.targetFor("missing"))
        assertEquals(0, repository.creates.size)
    }

    private companion object {
        fun folder(id: String, parent: String?, key: String) = TreeItem(id, CollectionItemType.FOLDER, id, parent, key)

        val tree = listOf(
            folder("work", null, "a0"),
            folder("ideas", null, "a1"),
            TreeItem("todo", CollectionItemType.NOTE, null, null, "a2"),
            folder("trips", "work", "a0"),
            TreeItem("plan", CollectionItemType.NOTE, "Plan", "trips", "a0")
        )
        val note = CollectionItem("a", CollectionItemType.NOTE, "A")
        val sample = Collections(
            allNotes = listOf(note, CollectionItem("b", CollectionItemType.NOTE, null)),
            favorites = listOf(note),
            archive = emptyList()
        )
    }
}
