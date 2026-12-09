package com.example.notesapp

import com.example.notesapp.domain.auth.model.AccountProfile
import com.example.notesapp.domain.auth.model.SessionState
import com.example.notesapp.domain.auth.model.SignInResult
import com.example.notesapp.domain.auth.model.SignOutResult
import com.example.notesapp.domain.auth.repository.SessionRepository
import com.example.notesapp.domain.notes.model.CollectionItem
import com.example.notesapp.domain.notes.model.CollectionItemType
import com.example.notesapp.domain.notes.model.CollectionKind
import com.example.notesapp.domain.notes.model.Collections
import com.example.notesapp.domain.notes.model.CollectionsResult
import com.example.notesapp.domain.notes.repository.CollectionsRepository
import com.example.notesapp.ui.folders.viewmodel.CollectionRowUi
import com.example.notesapp.ui.folders.viewmodel.CollectionsUiState
import com.example.notesapp.ui.folders.viewmodel.FoldersUiState
import com.example.notesapp.ui.folders.viewmodel.FoldersViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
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

        override suspend fun loadCollections(generation: Long): CollectionsResult {
            calls.add(generation)
            return next()
        }
    }

    private val sessions = FakeSessions()
    private val repository = FakeRepository()

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun tearDown() = Dispatchers.resetMain()

    private fun model() = FoldersViewModel(sessions, repository)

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

    private companion object {
        val note = CollectionItem("a", CollectionItemType.NOTE, "A")
        val sample = Collections(
            allNotes = listOf(note, CollectionItem("b", CollectionItemType.NOTE, null)),
            favorites = listOf(note),
            archive = emptyList()
        )
    }
}
