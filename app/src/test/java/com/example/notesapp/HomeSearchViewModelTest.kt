package com.example.notesapp

import com.example.notesapp.domain.auth.model.AccountProfile
import com.example.notesapp.domain.auth.model.SessionState
import com.example.notesapp.domain.auth.model.SignInResult
import com.example.notesapp.domain.auth.model.SignOutResult
import com.example.notesapp.domain.auth.repository.SessionRepository
import com.example.notesapp.domain.notes.ItemChangeBus
import com.example.notesapp.domain.notes.model.FolderPreview
import com.example.notesapp.domain.notes.model.HomePreview
import com.example.notesapp.domain.notes.model.HomePreviewResult
import com.example.notesapp.domain.notes.model.NoteTitle
import com.example.notesapp.domain.notes.repository.HomePreviewRepository
import com.example.notesapp.ui.notes.viewmodel.HomeUiState
import com.example.notesapp.ui.notes.viewmodel.HomeViewModel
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

// Home search rules on the shipping HomeViewModel, with the session and preview seams replaced in memory.
@OptIn(ExperimentalCoroutinesApi::class)
class HomeSearchViewModelTest {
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
    }

    private class FakePreviews : HomePreviewRepository {
        var next: suspend (Long) -> HomePreviewResult = {
            HomePreviewResult.Loaded(HomePreview(emptyList(), emptyList()))
        }

        override suspend fun loadPreview(generation: Long): HomePreviewResult = next(generation)
    }

    private lateinit var sessions: FakeSessions
    private lateinit var previews: FakePreviews
    private val bus = ItemChangeBus()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        sessions = FakeSessions()
        previews = FakePreviews()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // home-tab#AC-043
    @Test
    fun matchesKeepTheOrderOfTheSelectedList() {
        // Arrange
        val notes = listOf(note("charlie", "Plan charlie"), note("alpha", "Plan alpha"), note("other", "Shopping"))
        previews.next = { HomePreviewResult.Loaded(HomePreview(emptyList(), notes)) }
        val model = HomeViewModel(sessions, previews, bus, emptyDraftsUseCase())
        sessions.signedIn(1L)

        // Act
        model.updateSearchQuery("plan")

        // Assert
        assertEquals(listOf("charlie", "alpha"), loadedIds(model))
    }

    // home-tab#AC-037
    @Test
    fun blankQueryShowsTheWholeSelectedList() {
        // Arrange
        val notes = listOf(note("one", "Plan one"), note("two", "Shopping"))
        previews.next = { HomePreviewResult.Loaded(HomePreview(emptyList(), notes)) }
        val model = HomeViewModel(sessions, previews, bus, emptyDraftsUseCase())
        sessions.signedIn(1L)

        // Act
        model.updateSearchQuery("   ")

        // Assert
        assertEquals(listOf("one", "two"), loadedIds(model))
    }

    // home-tab#AC-038
    @Test
    fun queryNarrowsEachFilterAndStaysInTheField() {
        // Arrange
        val folders = listOf(FolderPreview("work", "Work", 1))
        val notes = listOf(
            note("work-plan", "Plan work", folderIds = setOf("work")),
            note("home-plan", "Plan home"),
            note("home-list", "Shopping")
        )
        previews.next = { HomePreviewResult.Loaded(HomePreview(folders, notes)) }
        val model = HomeViewModel(sessions, previews, bus, emptyDraftsUseCase())
        sessions.signedIn(1L)
        model.updateSearchQuery("plan")

        // Act
        model.selectFolder("work")
        val inWorkFilter = loadedIds(model)
        model.selectFolder(null)

        // Assert
        assertEquals(listOf("work-plan"), inWorkFilter)
        assertEquals("plan", model.searchQuery.value)
        assertEquals(listOf("work-plan", "home-plan"), loadedIds(model))
    }

    // home-tab#AC-039
    @Test
    fun queryIsKeptWhileFailedAndAppliesAfterRetry() {
        // Arrange
        var attempts = 0
        previews.next = {
            attempts += 1
            if (attempts == 1) {
                HomePreviewResult.Failed
            } else {
                HomePreviewResult.Loaded(
                    HomePreview(emptyList(), listOf(note("plan", "Plan"), note("list", "Shopping")))
                )
            }
        }
        val model = HomeViewModel(sessions, previews, bus, emptyDraftsUseCase())
        sessions.signedIn(1L)
        model.updateSearchQuery("plan")

        // Act
        model.retry()

        // Assert
        assertEquals("plan", model.searchQuery.value)
        assertEquals(listOf("plan"), loadedIds(model))
    }

    // home-tab#AC-040
    @Test
    fun sessionChangeDiscardsTheQueryAndThePriorAccountResults() {
        // Arrange
        previews.next = { generation ->
            val notes = if (generation == 1L) listOf(note("old", "Plan old")) else listOf(note("new", "Shopping"))
            HomePreviewResult.Loaded(HomePreview(emptyList(), notes))
        }
        val model = HomeViewModel(sessions, previews, bus, emptyDraftsUseCase())
        sessions.signedIn(1L)
        model.updateSearchQuery("plan")

        // Act
        sessions.signedIn(2L)

        // Assert
        assertEquals("", model.searchQuery.value)
        assertEquals(listOf("new"), loadedIds(model))
    }

    private fun note(id: String, title: String, folderIds: Set<String> = emptySet()) = NoteTitle(
        id = id,
        title = title,
        folderIds = folderIds
    )

    private fun loadedIds(model: HomeViewModel): List<String> =
        (model.uiState.value as HomeUiState.Loaded).notes.map { it.id }
}
