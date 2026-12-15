package com.example.notesapp

import com.example.notesapp.data.notes.remote.NotesService
import com.example.notesapp.data.notes.repository.DefaultNoteTitleRepository
import com.example.notesapp.domain.auth.model.AccountProfile
import com.example.notesapp.domain.auth.model.SessionState
import com.example.notesapp.domain.auth.model.SignInResult
import com.example.notesapp.domain.auth.model.SignOutResult
import com.example.notesapp.domain.auth.repository.AccessSnapshot
import com.example.notesapp.domain.auth.repository.ProtectedRequestSession
import com.example.notesapp.domain.auth.repository.RenewalResult
import com.example.notesapp.domain.auth.repository.SessionRepository
import com.example.notesapp.domain.notes.ItemChangeBus
import com.example.notesapp.ui.notes.viewmodel.HomeUiState
import com.example.notesapp.ui.notes.viewmodel.HomeViewModel
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

private const val WAIT_MILLIS = 10_000L
private const val FIXTURE_AUTHORIZATION = "fixture-home-search-access"

// Home search over the shipping stack: DefaultNoteTitleRepository calls a loopback server that serves the shared
// search-items.json response through the real Retrofit and Moshi client, and HomeViewModel filters the decoded notes.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@OptIn(ExperimentalCoroutinesApi::class)
class HomeSearchIntegrationTest {
    private class FakeSessions(initial: SessionState) : SessionRepository {
        override val state: StateFlow<SessionState> = MutableStateFlow(initial)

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

    private val server = MockWebServer()
    private lateinit var service: NotesService

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        server.shutdown()
    }

    // home-tab#AC-005
    @Test
    fun bodyMatchBeyondThePreviewStaysInTheList() {
        // Arrange
        val scenario = serveScenario("search-items.json")
        val home = signedInHome()
        awaitLoaded(home)
        val budget = scenario.getJSONObject("expected").getJSONObject("domain").getJSONArray("notes")
            .let { notes -> (0 until notes.length()).map { notes.getJSONObject(it) } }
            .first { it.getString("id") == "budget-note" }
            .getString("body")
        val query = "quarterly budget"
        assertTrue(budget.indexOf("Quarterly") > BEYOND_CARD_EXCERPT_CHARS)

        // Act
        home.updateSearchQuery(query)

        // Assert
        assertEquals(listOf("budget-note"), loadedIds(home))
    }

    // Supplemental: every query in the shared table returns its expected notes in the shared order.
    @Test
    fun everySharedSearchReturnsItsExpectedNotes() {
        val scenario = serveScenario("search-items.json")
        val home = signedInHome()
        awaitLoaded(home)
        val searches = scenario.getJSONObject("expected").getJSONObject("ui").getJSONArray("searches")

        for (index in 0 until searches.length()) {
            val search = searches.getJSONObject(index)
            home.updateSearchQuery(search.getString("query"))
            assertEquals(search.toStringList("noteIds"), loadedIds(home))
        }
    }

    // Starts the loopback server with the named shared scenario's response, and returns the scenario.
    private fun serveScenario(name: String): JSONObject {
        val scenario = sharedScenario(name)
        val items = scenario.getJSONArray("apiMocks").getJSONObject(0).getJSONArray("response").toString()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(200).setBody(items)
        }
        server.start()
        service = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .addConverterFactory(
                MoshiConverterFactory.create(Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build())
            )
            .build()
            .create(NotesService::class.java)
        return scenario
    }

    private fun signedInHome(): HomeViewModel {
        val sessions = FakeSessions(SessionState.SignedIn(1L, AccountProfile(null, null)))
        val repository = DefaultNoteTitleRepository(
            Provider { service },
            PreviewSession(AccessSnapshot(1L, FIXTURE_AUTHORIZATION))
        )
        return HomeViewModel(sessions, repository, ItemChangeBus(), emptyDraftsUseCase())
    }

    private fun awaitLoaded(home: HomeViewModel) = runBlocking {
        withTimeout(WAIT_MILLIS) {
            while (home.uiState.value !is HomeUiState.Loaded) delay(10)
        }
    }

    private fun loadedIds(home: HomeViewModel): List<String> =
        (home.uiState.value as HomeUiState.Loaded).notes.map { it.id }

    private fun JSONObject.toStringList(key: String): List<String> =
        getJSONArray(key).let { array: JSONArray -> (0 until array.length()).map { array.getString(it) } }

    private companion object {
        // The note card shows at most three lines, well under this many characters, so a match past it is only
        // found by the full body.
        const val BEYOND_CARD_EXCERPT_CHARS = 200
    }
}
