package com.example.notesapp

import com.example.notesapp.domain.auth.model.AccountProfile
import com.example.notesapp.domain.auth.model.SessionState
import com.example.notesapp.domain.auth.model.SignInResult
import com.example.notesapp.domain.auth.model.SignOutResult
import com.example.notesapp.domain.auth.repository.SessionRepository
import com.example.notesapp.domain.notes.ItemChangeBus
import com.example.notesapp.domain.notes.model.CollectionItemType
import com.example.notesapp.domain.notes.model.Collections
import com.example.notesapp.domain.notes.model.CollectionsResult
import com.example.notesapp.domain.notes.model.CreateItemResult
import com.example.notesapp.domain.notes.model.TreeItem
import com.example.notesapp.domain.notes.repository.CollectionsRepository
import com.example.notesapp.ui.folders.viewmodel.CollectionsUiState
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

// Folders search on the shipping FoldersViewModel, with the session and repository seams replaced in memory.
@OptIn(ExperimentalCoroutinesApi::class)
class FoldersSearchViewModelTest {
    private class FakeSessions : SessionRepository {
        val flow = MutableStateFlow<SessionState>(SessionState.SignedIn(1, AccountProfile(null, null)))
        override val state: StateFlow<SessionState> = flow

        override suspend fun restore() = Unit

        override suspend fun signIn(): SignInResult = SignInResult.BUSY

        override suspend fun signOut(): SignOutResult = SignOutResult.NOT_SIGNED_IN

        override suspend fun expire(generation: Long) = Unit
    }

    private class FakeRepository : CollectionsRepository {
        var next: suspend () -> CollectionsResult = { CollectionsResult.Loaded(Collections(tree = sampleTree())) }
        var createNext: suspend () -> CreateItemResult = { CreateItemResult.Created("new-id") }

        override suspend fun loadCollections(generation: Long): CollectionsResult = next()

        override suspend fun createItem(
            generation: Long,
            type: CollectionItemType,
            parentId: String?,
            name: String,
            sortKey: String,
            clientId: String
        ): CreateItemResult = createNext()
    }

    private lateinit var sessions: FakeSessions
    private lateinit var repository: FakeRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        sessions = FakeSessions()
        repository = FakeRepository()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // folders-tab#AC-051
    @Test
    fun collapsedFoldersAreSearchedWithoutOpeningThemInTheTree() {
        // Arrange: Travel Plans is collapsed in the tree, so Day 1 plan is hidden there.
        val model = FoldersViewModel(sessions, repository, ItemChangeBus())
        model.onShown()
        assertEquals(listOf("work", "travel"), model.uiState.value.treeRows.map { it.id })

        // Act
        model.updateSearchQuery("day")

        // Assert
        val state = model.uiState.value
        val results = requireNotNull(state.search).ownedRows
        assertEquals(listOf("travel", "day-one"), results.map { it.id })
        assertEquals(listOf(0, 1), results.map { it.depth })
        assertEquals(listOf("work", "travel"), state.treeRows.map { it.id })
        assertFalse(state.treeRows.first { it.id == "travel" }.expanded)
    }

    // folders-tab#AC-054
    @Test
    fun aQueryTypedWhileItemsLoadIsKeptAndShowsNoResultsYet() {
        // Arrange
        repository.next = { CompletableDeferred<CollectionsResult>().await() }
        val model = FoldersViewModel(sessions, repository, ItemChangeBus())
        model.onShown()

        // Act
        model.updateSearchQuery("day")

        // Assert
        val state = model.uiState.value
        assertEquals(CollectionsUiState.Loading, state.collections)
        assertNull(state.search)
        assertEquals("day", state.searchQuery)
        assertTrue(state.isSearching)
    }

    // folders-tab#AC-054
    @Test
    fun aFailedLoadKeepsTheQueryAndRetryShowsTheResults() {
        // Arrange
        repository.next = { CollectionsResult.Failed }
        val model = FoldersViewModel(sessions, repository, ItemChangeBus())
        model.onShown()
        assertEquals(CollectionsUiState.Error, model.uiState.value.collections)

        // Act
        model.updateSearchQuery("day")
        assertNull(model.uiState.value.search)
        repository.next = { CollectionsResult.Loaded(Collections(tree = sampleTree())) }
        model.retry()

        // Assert
        val state = model.uiState.value
        assertEquals("day", state.searchQuery)
        assertEquals(listOf("travel", "day-one"), requireNotNull(state.search).ownedRows.map { it.id })
    }

    // folders-tab#AC-055
    @Test
    fun aSessionChangeDiscardsTheQueryAndItsResults() {
        // Arrange
        val model = FoldersViewModel(sessions, repository, ItemChangeBus())
        model.onShown()
        model.updateSearchQuery("day")
        requireNotNull(model.uiState.value.search)

        // Act
        sessions.flow.value = SessionState.SignedIn(2, AccountProfile(null, null))

        // Assert
        assertEquals("", model.uiState.value.searchQuery)
        assertNull(model.uiState.value.search)
        assertFalse(model.uiState.value.isSearching)
    }

    // folders-tab#AC-060
    @Test
    fun aCreateFromTheResultsClearsTheQueryAndShowsTheNewItemInTheTree() {
        // Arrange: searching for the roadmap, then adding a note under its folder from the results
        val model = FoldersViewModel(sessions, repository, ItemChangeBus())
        model.onShown()
        model.updateSearchQuery("roadmap")
        assertEquals(
            listOf("work", "projects", "roadmap"),
            requireNotNull(model.uiState.value.search).ownedRows.map { it.id }
        )
        repository.next = { CollectionsResult.Loaded(Collections(tree = sampleTree() + newNote())) }
        model.openAdd("projects")
        model.chooseKind(CollectionItemType.NOTE)
        model.changeName("Budget")

        // Act
        model.create()

        // Assert
        val state = model.uiState.value
        assertEquals("", state.searchQuery)
        assertNull(state.search)
        assertTrue(state.treeRows.any { it.id == "new-note" && it.depth == 2 })
    }

    // Supplemental (AC-049): result rows toggle their folders, and a shared folder's result row cannot be added to.
    @Test
    fun resultRowsToggleFoldersAndSharedFoldersCannotBeAddedTo() {
        // Arrange
        repository.next = { CollectionsResult.Loaded(Collections(tree = sampleTree(), shared = sharedTree())) }
        val model = FoldersViewModel(sessions, repository, ItemChangeBus())
        model.onShown()
        model.updateSearchQuery("release")
        val shared = requireNotNull(model.uiState.value.search).sharedRows
        assertEquals(listOf("release", "release-plan"), shared.map { it.id })
        assertTrue(shared.none { it.canAdd })

        // Act
        model.toggle("release")

        // Assert
        assertEquals(listOf("release"), model.uiState.value.search!!.sharedRows.map { it.id })
    }
}

private fun sampleTree(): List<TreeItem> = listOf(
    TreeItem("work", CollectionItemType.FOLDER, "Work", null, "a0"),
    TreeItem("projects", CollectionItemType.FOLDER, "Projects", "work", "a0"),
    TreeItem("roadmap", CollectionItemType.NOTE, "Roadmap", "projects", "a0", body = "Targets"),
    TreeItem("travel", CollectionItemType.FOLDER, "Travel Plans", null, "a1"),
    TreeItem("day-one", CollectionItemType.NOTE, "Day 1 plan", "travel", "a0", body = "Museum")
)

private fun sharedTree(): List<TreeItem> = listOf(
    TreeItem("release", CollectionItemType.FOLDER, "Release", null, "a0", editable = false),
    TreeItem(
        "release-plan",
        CollectionItemType.NOTE,
        "Release plan",
        "release",
        "a0",
        body = "Checklist",
        editable = false
    )
)

private fun newNote() = TreeItem("new-note", CollectionItemType.NOTE, "Budget", "projects", "a00")
