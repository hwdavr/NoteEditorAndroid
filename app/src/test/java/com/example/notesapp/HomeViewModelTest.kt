package com.example.notesapp

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.example.notesapp.domain.auth.model.AccountProfile
import com.example.notesapp.domain.auth.model.SessionState
import com.example.notesapp.domain.auth.model.SignInResult
import com.example.notesapp.domain.auth.model.SignOutResult
import com.example.notesapp.domain.auth.repository.SessionRepository
import com.example.notesapp.domain.notes.model.ArchiveResult
import com.example.notesapp.domain.notes.model.FolderPreview
import com.example.notesapp.domain.notes.model.HomePreview
import com.example.notesapp.domain.notes.model.HomePreviewResult
import com.example.notesapp.domain.notes.model.NoteTitle
import com.example.notesapp.domain.notes.repository.ArchiveRepository
import com.example.notesapp.domain.notes.repository.HomePreviewRepository
import com.example.notesapp.ui.notes.viewmodel.HomeNoteActionUi
import com.example.notesapp.ui.notes.viewmodel.HomeNoteUi
import com.example.notesapp.ui.notes.viewmodel.HomeUiState
import com.example.notesapp.ui.notes.viewmodel.HomeViewModel
import com.example.notesapp.ui.tabs.screen.HomeScreen
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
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

    private class FakePreviews : HomePreviewRepository {
        val calls = CopyOnWriteArrayList<Long>()
        var next: suspend (Long) -> HomePreviewResult = {
            HomePreviewResult.Loaded(HomePreview(emptyList(), emptyList()))
        }

        override suspend fun loadPreview(generation: Long): HomePreviewResult {
            calls.add(generation)
            return next(generation)
        }
    }

    private class FakeArchives : ArchiveRepository {
        val calls = CopyOnWriteArrayList<Pair<Long, String>>()
        var next: suspend (NoteTitle) -> ArchiveResult = { ArchiveResult.Archived(it.id) }

        override suspend fun archive(generation: Long, note: NoteTitle): ArchiveResult {
            calls.add(generation to note.id)
            return next(note)
        }
    }

    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    private lateinit var sessions: FakeSessions
    private lateinit var previews: FakePreviews
    private lateinit var archives: FakeArchives

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        sessions = FakeSessions()
        previews = FakePreviews()
        archives = FakeArchives()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun sharedLoading() {
        val gate = CompletableDeferred<HomePreviewResult>()
        previews.next = { gate.await() }
        val model = HomeViewModel(sessions, previews, archives)

        sessions.signedIn(1L)
        compose.setContent { HomeScreen(PaddingValues(), model.uiState.value) }

        assertEquals(HomeUiState.Loading, model.uiState.value)
        assertEquals(listOf(1L), previews.calls.toList())
        compose.onAllNodesWithTag("notes_load_progress").assertCountEquals(1)
    }

    @Test
    fun sameSharedLoading() {
        val gate = CompletableDeferred<HomePreviewResult>()
        previews.next = { gate.await() }
        val model = HomeViewModel(sessions, previews, archives)

        sessions.signedIn(1L)
        compose.setContent { HomeScreen(PaddingValues(), model.uiState.value) }

        assertEquals(HomeUiState.Loading, model.uiState.value)
        compose.onAllNodesWithTag("notes_load_progress").assertCountEquals(1)
        compose.onNodeWithTag("notes_folder_preview").assertDoesNotExist()
        compose.onNodeWithTag("notes_title_list").assertDoesNotExist()
    }

    @Test
    fun allNotePreviews() {
        val scenario = sharedScenario("home-preview-items.json")
        val items = scenario.getJSONArray("apiMocks").getJSONObject(0).getJSONArray("response")
        val notes = (0 until items.length()).map { items.getJSONObject(it) }
            .filter { it.getString("type") == "note" && it.isNull("deletedAt") }
            .distinctBy { it.getString("id") }
            .map { item -> NoteTitle(item.getString("id"), item.getString("name"), item.getString("content")) }
        val folders = scenario.getJSONObject(
            "expected"
        ).getJSONObject("domain").getJSONArray("folders").toFolderPreviews()
        val model = loadedModel(folders, notes)
        val state = model.uiState.value as HomeUiState.Loaded
        compose.setContent { HomeScreen(PaddingValues(), state) }

        assertEquals(listOf("Direct", "Nested"), state.notes.map { it.title })
        assertEquals(listOf("Direct body", "Nested body"), state.notes.map { it.body })
        compose.onAllNodesWithTag("notes_title_card").assertCountEquals(2)
        compose.onAllNodesWithTag("notes_body_excerpt").assertCountEquals(2)
        compose.onNodeWithText("Direct body").assertIsDisplayed()
        compose.onNodeWithText("Nested body").assertIsDisplayed()
    }

    @Test
    fun noNotes() {
        val model = loadedModel(emptyList(), emptyList())
        compose.setContent { HomeScreen(PaddingValues(), model.uiState.value) }

        assertEquals(emptyList<HomeNoteUi>(), (model.uiState.value as HomeUiState.Loaded).notes)
        compose.onNodeWithText("No notes yet").assertIsDisplayed()
        compose.onNodeWithTag("notes_title_card").assertDoesNotExist()
    }

    @Test
    fun retrySharedLoad() {
        var attempt = 0
        previews.next = {
            attempt += 1
            if (attempt == 1) {
                HomePreviewResult.Failed
            } else {
                HomePreviewResult.Loaded(
                    HomePreview(
                        listOf(FolderPreview("folder-1", "Work", 1)),
                        listOf(NoteTitle("note-1", "Groceries", "Milk, eggs, bread"))
                    )
                )
            }
        }
        val model = HomeViewModel(sessions, previews, archives)
        sessions.signedIn(1L)
        assertEquals(HomeUiState.Error, model.uiState.value)

        model.retry()

        val loaded = model.uiState.value as HomeUiState.Loaded
        assertEquals(2, previews.calls.size)
        assertEquals(listOf("Groceries"), loaded.notes.map { it.title })
        assertEquals(listOf("Work"), loaded.folders.map { it.name })
        compose.setContent { HomeScreen(PaddingValues(), loaded) }
        compose.onNodeWithText("Groceries").assertIsDisplayed()
        compose.onNodeWithText("Work").assertIsDisplayed()
    }

    @Test
    fun sessionChangeRejectsStale() {
        val oldResult = CompletableDeferred<HomePreviewResult>()
        val newResult = CompletableDeferred<HomePreviewResult>()
        previews.next = { generation ->
            if (generation == 1L) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { oldResult.await() }
            } else {
                newResult.await()
            }
        }
        val model = HomeViewModel(sessions, previews, archives)
        sessions.signedIn(1L)
        sessions.signedIn(2L)
        assertEquals(HomeUiState.Loading, model.uiState.value)
        oldResult.complete(
            HomePreviewResult.Loaded(HomePreview(emptyList(), listOf(NoteTitle("old", "Old account", "old body"))))
        )
        assertEquals(HomeUiState.Loading, model.uiState.value)
        newResult.complete(
            HomePreviewResult.Loaded(HomePreview(emptyList(), listOf(NoteTitle("new", "Second account", "new body"))))
        )

        val loaded = model.uiState.value as HomeUiState.Loaded

        assertEquals(listOf("Second account"), loaded.notes.map { it.title })
        assertEquals(2, previews.calls.size)
        compose.setContent { HomeScreen(PaddingValues(), loaded) }
        compose.onNodeWithText("Second account").assertIsDisplayed()
        compose.onNodeWithText("Old account").assertDoesNotExist()
    }

    @Test
    fun emptyBody() {
        val model = loadedModel(emptyList(), listOf(NoteTitle("empty-body", "Empty body", "")))
        compose.setContent { HomeScreen(PaddingValues(), model.uiState.value) }

        compose.onNodeWithText("Empty body").assertIsDisplayed()
        compose.onNodeWithTag("notes_body_excerpt").assertDoesNotExist()
    }

    @Test
    fun blankTitle() {
        val model = loadedModel(emptyList(), listOf(NoteTitle("blank-title", null, "Body")))
        compose.setContent { HomeScreen(PaddingValues(), model.uiState.value) }

        compose.onNodeWithText("Untitled note").assertIsDisplayed()
        compose.onNodeWithText("  ").assertDoesNotExist()
    }

    @Test
    fun foldersNewestFirst() {
        val scenario = sharedScenario("home-preview-items.json")
        val expectedFolders = scenario.getJSONObject("expected").getJSONObject("domain").getJSONArray("folders")
        val responseItems = scenario.getJSONArray("apiMocks").getJSONObject(0).getJSONArray("response")
        val responseById = (0 until responseItems.length()).map { responseItems.getJSONObject(it) }
            .associateBy { it.getString("id") }
        val folders = expectedFolders.toFolderPreviews()
        val timestamps = folders.map { responseById.getValue(it.id).getString("updatedAt") }
        assertEquals(timestamps.sortedDescending(), timestamps)
        val model = loadedModel(folders)

        val state = model.uiState.value as HomeUiState.Loaded

        assertEquals(folders, state.folders)
        assertEquals(listOf("Empty", "Projects", "Plans"), state.folders.map { it.name })
    }

    @Test
    fun noFolders() {
        val model = loadedModel(emptyList())
        compose.setContent { HomeScreen(PaddingValues(), model.uiState.value) }

        assertEquals(emptyList<FolderPreview>(), (model.uiState.value as HomeUiState.Loaded).folders)
        compose.onNodeWithTag("home_empty_folders").assertIsDisplayed()
        compose.onNodeWithTag("notes_folder_preview").assertDoesNotExist()
    }

    @Test
    fun sharedFailure() {
        previews.next = { HomePreviewResult.Failed }
        val model = HomeViewModel(sessions, previews, archives)
        sessions.signedIn(1L)
        compose.setContent { HomeScreen(PaddingValues(), model.uiState.value, onRetry = model::retry) }

        assertEquals(HomeUiState.Error, model.uiState.value)
        compose.onAllNodesWithTag("notes_load_error").assertCountEquals(1)
        compose.onAllNodesWithTag("notes_retry").assertCountEquals(1)
    }

    @Test
    fun recursiveCounts() {
        val scenario = sharedScenario("home-preview-items.json")
        val expectedFolders = scenario.getJSONObject("expected").getJSONObject("domain").getJSONArray("folders")
        val folders = expectedFolders.toFolderPreviews()
        val model = loadedModel(folders)

        val state = model.uiState.value as HomeUiState.Loaded

        assertEquals(listOf(0, 2, 1), state.folders.map { it.noteCount })
        assertEquals(expectedFolders.getJSONObject(0).getInt("noteCount"), state.folders.first().noteCount)
        assertEquals(expectedFolders.getJSONObject(1).getInt("noteCount"), state.folders[1].noteCount)
        assertEquals(expectedFolders.getJSONObject(2).getInt("noteCount"), state.folders[2].noteCount)
        compose.setContent { HomeScreen(PaddingValues(), state) }
        // All Notes shows this model's note count (0 here), so the zero label appears on it and on Empty.
        compose.onAllNodesWithText("0 notes").assertCountEquals(2)
        compose.onNodeWithText("2 notes").assertIsDisplayed()
        compose.onNodeWithText("1 note").assertIsDisplayed()
    }

    @Test
    fun zeroCount() {
        val scenario = sharedScenario("home-preview-items.json")
        val expectedFolders = scenario.getJSONObject("expected").getJSONObject("domain").getJSONArray("folders")
        val folders = expectedFolders.toFolderPreviews()
        val model = loadedModel(folders)
        compose.setContent { HomeScreen(PaddingValues(), model.uiState.value) }

        assertEquals(0, (model.uiState.value as HomeUiState.Loaded).folders.first().noteCount)
        assertEquals("Empty", folders.first().name)
        // All Notes shows this model's note count (0 here), so the zero label appears on it and on Empty.
        compose.onAllNodesWithText("0 notes").assertCountEquals(2)
    }

    @Test
    fun retryReloadsPreviewsAfterFailure() {
        previews.next = { HomePreviewResult.Failed }
        val model = HomeViewModel(sessions, previews, archives)
        sessions.signedIn(1L)
        assertEquals(HomeUiState.Error, model.uiState.value)

        previews.next = {
            HomePreviewResult.Loaded(
                HomePreview(listOf(FolderPreview("folder-1", "Work", 3)), emptyList())
            )
        }
        model.retry()

        assertEquals(2, previews.calls.size)
        assertEquals(HomeUiState.Loaded(emptyList(), listOf(FolderPreview("folder-1", "Work", 3))), model.uiState.value)
    }

    @Test
    fun retryDoesNothingWhenThereIsNoError() {
        val model = loadedModel(listOf(FolderPreview("folder-1", "Work", 0)))

        model.retry()

        assertEquals(1, previews.calls.size)
        assertEquals(HomeUiState.Loaded(emptyList(), listOf(FolderPreview("folder-1", "Work", 0))), model.uiState.value)
    }

    @Test
    fun sessionEndedResultKeepsHomeInLoadingState() {
        previews.next = { HomePreviewResult.SessionEnded }
        val model = HomeViewModel(sessions, previews, archives)

        sessions.signedIn(1L)

        assertEquals(HomeUiState.Loading, model.uiState.value)
    }

    @Test
    fun signingOutClearsLoadedHomeStateAndDoesNotLoadAnotherPreview() {
        val model = loadedModel(listOf(FolderPreview("folder-1", "Work", 0)))

        sessions.signedOut()

        assertEquals(HomeUiState.Loading, model.uiState.value)
        assertEquals(listOf(1L), previews.calls.toList())
    }

    // home-tab AC-027
    @Test
    fun selectingAFolderExposesItsName() {
        val model = loadedModel(listOf(FolderPreview("folder-1", "Work", 0)))

        model.selectFolder("folder-1")

        assertEquals("Work", (model.uiState.value as HomeUiState.Loaded).selectedFolderName)
    }

    // home-tab AC-028
    @Test
    fun allNotesExposesNoFolderName() {
        val model = loadedModel(listOf(FolderPreview("folder-1", "Work", 0)))
        assertEquals(null, (model.uiState.value as HomeUiState.Loaded).selectedFolderName)

        model.selectFolder("folder-1")
        model.selectFolder(null)

        assertEquals(null, (model.uiState.value as HomeUiState.Loaded).selectedFolderName)
    }

    // Fix Plan Decision 5: tapping the selected folder keeps it selected.
    @Test
    fun selectingTheSelectedFolderKeepsItSelected() {
        val model = loadedModel(listOf(FolderPreview("work", "Work", 1)), notes = twoNotes())

        model.selectFolder("work")
        model.selectFolder("work")

        val state = model.uiState.value as HomeUiState.Loaded
        assertEquals("work", state.selectedFolderId)
        assertEquals(listOf("Filed"), state.notes.map { it.title })
    }

    // Fix Plan Decision 1: the All Notes card keeps the total while a folder is selected.
    @Test
    fun allNotesCountStaysTheTotalWhileAFolderIsSelected() {
        val model = loadedModel(listOf(FolderPreview("work", "Work", 1)), notes = twoNotes())

        model.selectFolder("work")

        val state = model.uiState.value as HomeUiState.Loaded
        assertEquals(1, state.notes.size)
        assertEquals(2, state.allNotesCount)
    }

    // Fix Plan Decision 5: a retry after a failed load is a new load, so Home starts on All Notes with every note.
    @Test
    fun retryAfterAFailedLoadSelectsAllNotes() {
        var attempt = 0
        previews.next = {
            attempt += 1
            if (attempt == 1) HomePreviewResult.Failed else HomePreviewResult.Loaded(workPreview())
        }
        val model = HomeViewModel(sessions, previews, archives)
        sessions.signedIn(1L)
        assertEquals(HomeUiState.Error, model.uiState.value)

        model.retry()

        val state = model.uiState.value as HomeUiState.Loaded
        assertEquals(2, previews.calls.size)
        assertEquals(null, state.selectedFolderId)
        assertEquals(listOf("Filed", "Loose"), state.notes.map { it.title })
        assertEquals(2, state.allNotesCount)
    }

    @Test
    fun aNewSessionSelectsAllNotes() {
        val model = loadedModel(listOf(FolderPreview("work", "Work", 1)), notes = twoNotes())
        model.selectFolder("work")

        sessions.signedOut()
        sessions.signedIn(2L)

        val state = model.uiState.value as HomeUiState.Loaded
        assertEquals(null, state.selectedFolderId)
        assertEquals(2, state.notes.size)
    }

    // A selection before the load finishes, or of a folder that is not on Home, changes nothing.
    @Test
    fun selectingBeforeTheLoadOrAnUnknownFolderIsIgnored() {
        val gate = CompletableDeferred<HomePreviewResult>()
        previews.next = { gate.await() }
        val model = HomeViewModel(sessions, previews, archives)
        sessions.signedIn(1L)

        model.selectFolder("work")
        assertEquals(HomeUiState.Loading, model.uiState.value)
        gate.complete(HomePreviewResult.Loaded(workPreview()))
        model.selectFolder("not-on-home")

        val state = model.uiState.value as HomeUiState.Loaded
        assertEquals(null, state.selectedFolderId)
        assertEquals(2, state.notes.size)
    }

    // Archive: the note leaves Home only after the server merges it; the folder counts follow the note.
    @Test
    fun archiveMergedRemovesTheNoteAndLowersFolderCounts() {
        previews.next = { HomePreviewResult.Loaded(archivablePreview(editable = true)) }
        val model = HomeViewModel(sessions, previews, archives)
        sessions.signedIn(1L)

        model.openNoteOptions("filed")
        model.archiveNote()

        assertEquals(listOf(1L to "filed"), archives.calls.toList())
        assertEquals(HomeNoteActionUi.None, model.noteAction.value)
        val state = model.uiState.value as HomeUiState.Loaded
        assertEquals(listOf("loose"), state.notes.map { it.id })
        assertEquals(1, state.allNotesCount)
        assertEquals(0, state.folders.single { it.id == "work" }.noteCount)
    }

    // A failed archive keeps the note; the options close and the error dialog is shown over Home.
    @Test
    fun archiveFailureKeepsTheNoteAndShowsTheDialog() {
        previews.next = { HomePreviewResult.Loaded(archivablePreview(editable = true)) }
        archives.next = { ArchiveResult.Failed }
        val model = HomeViewModel(sessions, previews, archives)
        sessions.signedIn(1L)

        model.openNoteOptions("filed")
        model.archiveNote()

        assertEquals(HomeNoteActionUi.ArchiveFailed, model.noteAction.value)
        assertEquals(2, (model.uiState.value as HomeUiState.Loaded).notes.size)
        model.dismissArchiveFailed()
        assertEquals(HomeNoteActionUi.None, model.noteAction.value)
    }

    // While the request is in flight the sheet cannot be dismissed and a second tap sends nothing.
    @Test
    fun dismissAndSecondArchiveAreIgnoredWhileInFlight() {
        previews.next = { HomePreviewResult.Loaded(archivablePreview(editable = true)) }
        val gate = CompletableDeferred<ArchiveResult>()
        archives.next = { gate.await() }
        val model = HomeViewModel(sessions, previews, archives)
        sessions.signedIn(1L)

        model.openNoteOptions("filed")
        model.archiveNote()
        model.dismissNoteOptions()
        model.archiveNote()
        val archiving = HomeNoteActionUi.Archiving(HomeNoteUi("filed", "Filed", "in work", editable = true))
        assertEquals(archiving, model.noteAction.value)
        assertEquals(1, archives.calls.size)

        gate.complete(ArchiveResult.Archived("filed"))
        assertEquals(HomeNoteActionUi.None, model.noteAction.value)
    }

    // Closing the options changes no note and sends nothing.
    @Test
    fun dismissingTheOptionsLeavesHomeUnchanged() {
        previews.next = { HomePreviewResult.Loaded(archivablePreview(editable = true)) }
        val model = HomeViewModel(sessions, previews, archives)
        sessions.signedIn(1L)
        val before = model.uiState.value

        model.openNoteOptions("filed")
        model.dismissNoteOptions()

        assertEquals(HomeNoteActionUi.None, model.noteAction.value)
        assertEquals(before, model.uiState.value)
        assertEquals(emptyList<Pair<Long, String>>(), archives.calls.toList())
    }

    // A read-only note has no archive: its options open, but Archive sends nothing.
    @Test
    fun readOnlyNoteCannotBeArchived() {
        previews.next = { HomePreviewResult.Loaded(archivablePreview(editable = false)) }
        val model = HomeViewModel(sessions, previews, archives)
        sessions.signedIn(1L)

        model.openNoteOptions("filed")
        model.archiveNote()

        val options = HomeNoteActionUi.Options(HomeNoteUi("filed", "Filed", "in work", editable = false))
        assertEquals(options, model.noteAction.value)
        assertEquals(emptyList<Pair<Long, String>>(), archives.calls.toList())
    }

    private fun archivablePreview(editable: Boolean) = HomePreview(
        listOf(FolderPreview("work", "Work", 1)),
        listOf(
            NoteTitle("filed", "Filed", "in work", setOf("work"), version = 3, editable = editable),
            NoteTitle("loose", "Loose", "nowhere", version = 1, editable = editable)
        )
    )

    private fun twoNotes() = listOf(
        NoteTitle("filed", "Filed", "in work", setOf("work")),
        NoteTitle("loose", "Loose", "nowhere")
    )

    private fun workPreview() = HomePreview(listOf(FolderPreview("work", "Work", 1)), twoNotes())

    private fun loadedModel(folders: List<FolderPreview>, notes: List<NoteTitle> = emptyList()): HomeViewModel {
        previews.next = {
            HomePreviewResult.Loaded(HomePreview(folders, notes))
        }
        val model = HomeViewModel(sessions, previews, archives)
        sessions.signedIn(1L)
        return model
    }

    private fun JSONArray.toFolderPreviews(): List<FolderPreview> = (0 until length()).map { index ->
        val folder: JSONObject = getJSONObject(index)
        FolderPreview(folder.getString("id"), folder.getString("name"), folder.getInt("noteCount"))
    }
}
