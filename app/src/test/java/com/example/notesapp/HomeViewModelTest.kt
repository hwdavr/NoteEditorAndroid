package com.example.notesapp

import com.example.notesapp.domain.auth.model.AccountProfile
import com.example.notesapp.domain.auth.model.SessionState
import com.example.notesapp.domain.auth.model.SignInResult
import com.example.notesapp.domain.auth.model.SignOutResult
import com.example.notesapp.domain.auth.repository.SessionRepository
import com.example.notesapp.domain.notes.model.NoteTitle
import com.example.notesapp.domain.notes.model.NoteTitleResult
import com.example.notesapp.domain.notes.repository.NoteTitleRepository
import com.example.notesapp.ui.notes.viewmodel.HomeNoteUi
import com.example.notesapp.ui.notes.viewmodel.HomeUiState
import com.example.notesapp.ui.notes.viewmodel.HomeViewModel
import java.util.concurrent.CopyOnWriteArrayList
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

// Home title state for the signed-in session: loading, loaded, empty, recoverable error, and session changes.
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    private class FakeSessions : SessionRepository {
        val flow = MutableStateFlow<SessionState>(SessionState.Restoring)
        override val state: StateFlow<SessionState> = flow

        override suspend fun restore() = Unit

        override suspend fun signIn(): SignInResult = SignInResult.BUSY

        override suspend fun signOut(): SignOutResult = SignOutResult.NOT_SIGNED_IN

        override suspend fun expire(generation: Long) = Unit

        fun signedIn(generation: Long) {
            flow.value = SessionState.SignedIn(generation, AccountProfile(null, null))
        }

        fun signedOut() {
            flow.value = SessionState.SignedOut()
        }
    }

    private class FakeTitles : NoteTitleRepository {
        val calls = CopyOnWriteArrayList<Long>()
        var next: suspend (Long) -> NoteTitleResult = { NoteTitleResult.Loaded(emptyList()) }

        override suspend fun loadTitles(generation: Long): NoteTitleResult {
            calls.add(generation)
            return next(generation)
        }
    }

    private lateinit var sessions: FakeSessions
    private lateinit var titles: FakeTitles

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        sessions = FakeSessions()
        titles = FakeTitles()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun testLoadingUntilTheSessionIsSignedIn() {
        val model = HomeViewModel(sessions, titles)
        assertEquals(HomeUiState.Loading, model.uiState.value)
        assertEquals(emptyList<Long>(), titles.calls.toList())
    }

    @Test
    fun testSignedInLoadsTitlesAndKeepsAbsentTitles() {
        titles.next = { NoteTitleResult.Loaded(listOf(NoteTitle("a", "Groceries"), NoteTitle("b", null))) }
        val model = HomeViewModel(sessions, titles)
        sessions.signedIn(1L)
        assertEquals(listOf(1L), titles.calls.toList())
        assertEquals(
            HomeUiState.Loaded(listOf(HomeNoteUi("a", "Groceries"), HomeNoteUi("b", null))),
            model.uiState.value
        )
    }

    @Test
    fun testEmptyResultShowsEmpty() {
        titles.next = { NoteTitleResult.Loaded(emptyList()) }
        val model = HomeViewModel(sessions, titles)
        sessions.signedIn(1L)
        assertEquals(HomeUiState.Empty, model.uiState.value)
    }

    @Test
    fun testFailedLoadShowsErrorAndRetryStartsANewLoad() {
        titles.next = { NoteTitleResult.Failed }
        val model = HomeViewModel(sessions, titles)
        sessions.signedIn(1L)
        assertEquals(HomeUiState.Error, model.uiState.value)

        titles.next = { NoteTitleResult.Loaded(listOf(NoteTitle("a", "Groceries"))) }
        model.retry()
        assertEquals(listOf(1L, 1L), titles.calls.toList())
        assertEquals(HomeUiState.Loaded(listOf(HomeNoteUi("a", "Groceries"))), model.uiState.value)
    }

    @Test
    fun testRetryOutsideErrorDoesNothing() {
        titles.next = { NoteTitleResult.Loaded(listOf(NoteTitle("a", "Groceries"))) }
        val model = HomeViewModel(sessions, titles)
        sessions.signedIn(1L)
        model.retry()
        assertEquals(listOf(1L), titles.calls.toList())
    }

    @Test
    fun testSessionEndedResultIsDiscarded() {
        titles.next = { NoteTitleResult.SessionEnded }
        val model = HomeViewModel(sessions, titles)
        sessions.signedIn(1L)
        assertEquals(HomeUiState.Loading, model.uiState.value)
    }

    @Test
    fun testSignOutDiscardsTitlesAndCancelsThePendingLoad() {
        val gate = CompletableDeferred<NoteTitleResult>()
        titles.next = { gate.await() }
        val model = HomeViewModel(sessions, titles)
        sessions.signedIn(1L)
        sessions.signedOut()
        assertEquals(HomeUiState.Loading, model.uiState.value)

        gate.complete(NoteTitleResult.Loaded(listOf(NoteTitle("a", "Old account note"))))
        assertEquals(HomeUiState.Loading, model.uiState.value)
    }

    @Test
    fun testNewGenerationReloadsForTheNewSession() {
        titles.next = { generation ->
            NoteTitleResult.Loaded(listOf(NoteTitle("g$generation", "Generation $generation")))
        }
        val model = HomeViewModel(sessions, titles)
        sessions.signedIn(1L)
        sessions.signedOut()
        sessions.signedIn(2L)
        assertEquals(listOf(1L, 2L), titles.calls.toList())
        assertEquals(HomeUiState.Loaded(listOf(HomeNoteUi("g2", "Generation 2"))), model.uiState.value)
    }
}
