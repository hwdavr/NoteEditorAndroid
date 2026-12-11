package com.example.notesapp

import com.example.notesapp.data.notes.local.DeviceIdStore
import com.example.notesapp.data.notes.remote.NotesService
import com.example.notesapp.data.notes.repository.DefaultCollectionsRepository
import com.example.notesapp.domain.auth.model.AccountProfile
import com.example.notesapp.domain.auth.model.SessionState
import com.example.notesapp.domain.auth.model.SignInResult
import com.example.notesapp.domain.auth.model.SignOutResult
import com.example.notesapp.domain.auth.repository.AccessSnapshot
import com.example.notesapp.domain.auth.repository.ProtectedRequestSession
import com.example.notesapp.domain.auth.repository.RenewalResult
import com.example.notesapp.domain.auth.repository.SessionRepository
import com.example.notesapp.domain.notes.ItemChangeBus
import com.example.notesapp.ui.folders.viewmodel.CollectionsUiState
import com.example.notesapp.ui.folders.viewmodel.FoldersViewModel
import com.example.notesapp.ui.folders.viewmodel.TreeRowUi
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.util.concurrent.CopyOnWriteArrayList
import javax.inject.Provider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

private const val WAIT_MILLIS = 10_000L
private const val FIXTURE_AUTHORIZATION = "fixture-folders-search-access"
private const val FOLDERS_MOCK = 1

// Folders search over the shipping stack: DefaultCollectionsRepository calls a loopback server that serves the
// Folders entry of the shared search-items.json (every item, archived included) through the real Retrofit and Moshi
// client, and FoldersViewModel builds the match trees from the decoded items.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@OptIn(ExperimentalCoroutinesApi::class)
class FoldersSearchIntegrationTest {
    private class FakeSessions : SessionRepository {
        override val state: StateFlow<SessionState> =
            MutableStateFlow(SessionState.SignedIn(1L, AccountProfile(null, null)))

        override suspend fun restore() = Unit

        override suspend fun signIn(): SignInResult = SignInResult.BUSY

        override suspend fun signOut(): SignOutResult = SignOutResult.NOT_SIGNED_IN

        override suspend fun expire(generation: Long) = Unit
    }

    private class PreviewSession(private val access: AccessSnapshot) : ProtectedRequestSession {
        override fun currentAccess(): AccessSnapshot = access

        override suspend fun renew(rejected: AccessSnapshot): RenewalResult = RenewalResult.SignInRequired

        override suspend fun reject(rejected: AccessSnapshot) = Unit
    }

    // One expected tree row from the shared table: the visible id, its depth, and whether it has a chevron and is open.
    private data class Row(val id: String, val depth: Int, val expandable: Boolean, val expanded: Boolean)

    private val server = MockWebServer()
    private val queries = CopyOnWriteArrayList<String?>()
    private lateinit var scenario: JSONObject
    private lateinit var service: NotesService

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        scenario = sharedScenario("search-items.json")
        val items = scenario.getJSONArray("apiMocks").getJSONObject(FOLDERS_MOCK).getJSONArray("response").toString()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                queries.add(request.requestUrl?.query)
                return MockResponse().setResponseCode(200).setBody(items)
            }
        }
        server.start()
        service = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .addConverterFactory(
                MoshiConverterFactory.create(Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build())
            )
            .build()
            .create(NotesService::class.java)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        server.shutdown()
    }

    // folders-tab#AC-048
    @Test
    fun matchesAppearUnderTheirParentFoldersAndSharedMatchesUnderShared() {
        // Arrange
        val folders = signedInFolders()
        awaitLoaded(folders)
        val searches = sharedScenario("search-items.json")
            .getJSONObject("expected").getJSONObject("folders").getJSONArray("searches")

        for (index in 0 until searches.length()) {
            val search = searches.getJSONObject(index)

            // Act
            folders.updateSearchQuery(search.getString("query"))

            // Assert
            val results = requireNotNull(folders.uiState.value.search)
            assertEquals(search.getString("query"), expectedRows(search, "owned"), results.ownedRows.map { it.toRow() })
            assertEquals(
                search.getString("query"),
                expectedRows(search, "shared"),
                results.sharedRows.map { it.toRow() }
            )
        }
    }

    // folders-tab#AC-052
    @Test
    fun anItemAppearsOnceAndFolderDescriptionsAreNotSearched() {
        // Fixture: sharedContracts/test-scenarios/search-items.json, apiMocks[1] (served by setUp).
        // Arrange: the server repeats the roadmap note, and the Ideas folder only mentions a plan in its description.
        val folders = signedInFolders()
        awaitLoaded(folders)

        // Act
        folders.updateSearchQuery("plan")

        // Assert
        val results = requireNotNull(folders.uiState.value.search)
        val owned = results.ownedRows.map { it.id }
        assertEquals(1, owned.count { it == "roadmap" })
        assertFalse(owned.contains("ideas"))
        assertEquals(1, results.sharedRows.map { it.id }.count { it == "team-plan" })
    }

    // folders-tab#AC-053
    @Test
    fun archivedFoldersAndNotesAreExcludedFromResults() {
        // Fixture: sharedContracts/test-scenarios/search-items.json, apiMocks[1] (served by setUp).
        // Arrange
        val folders = signedInFolders()
        awaitLoaded(folders)

        // Act: "old" is in the archived folder's name and the archived note's body; "archived" is in the archived note's title
        folders.updateSearchQuery("old")
        val fromOld = requireNotNull(folders.uiState.value.search)
        folders.updateSearchQuery("archived")
        val fromArchived = requireNotNull(folders.uiState.value.search)

        // Assert
        assertTrue(fromOld.isEmpty)
        assertTrue(fromArchived.isEmpty)
        assertEquals(listOf("includeDeleted=true"), queries.filterNotNull().distinct())
    }

    private fun TreeRowUi.toRow() = Row(id, depth, expandable, expanded)

    private fun expectedRows(search: JSONObject, key: String): List<Row> =
        search.getJSONArray(key).let { array: JSONArray ->
            (0 until array.length()).map { index ->
                val row = array.getJSONObject(index)
                Row(row.getString("id"), row.getInt("depth"), row.getBoolean("expandable"), row.getBoolean("expanded"))
            }
        }

    private fun signedInFolders(): FoldersViewModel {
        val repository = DefaultCollectionsRepository(
            Provider { service },
            PreviewSession(AccessSnapshot(1L, FIXTURE_AUTHORIZATION)),
            DeviceIdStore(RuntimeEnvironment.getApplication())
        )
        return FoldersViewModel(FakeSessions(), repository, ItemChangeBus()).also { it.onShown() }
    }

    private fun awaitLoaded(folders: FoldersViewModel) = runBlocking {
        withTimeout(WAIT_MILLIS) {
            while (folders.uiState.value.collections !is CollectionsUiState.Loaded) delay(10)
        }
    }
}
