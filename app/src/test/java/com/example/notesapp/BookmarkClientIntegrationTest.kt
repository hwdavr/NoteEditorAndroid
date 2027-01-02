package com.example.notesapp

import com.example.notesapp.data.notes.local.DeviceIdStore
import com.example.notesapp.data.notes.mapper.NoteContentJsonCodec
import com.example.notesapp.data.notes.remote.NotesService
import com.example.notesapp.data.notes.repository.DefaultEditorNoteRepository
import com.example.notesapp.data.notes.repository.DefaultNoteSyncRepository
import com.example.notesapp.domain.auth.repository.AccessSnapshot
import com.example.notesapp.domain.auth.repository.ProtectedRequestSession
import com.example.notesapp.domain.auth.repository.RenewalResult
import com.example.notesapp.domain.notes.ItemChangeBus
import com.example.notesapp.domain.notes.editor.DraftSync
import com.example.notesapp.domain.notes.editor.EditorContentAccess
import com.example.notesapp.domain.notes.editor.richtext.TextSelection
import com.example.notesapp.domain.notes.editor.toStyledText
import com.example.notesapp.domain.notes.usecase.NoteSyncUseCase
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import io.mockk.every
import io.mockk.mockk
import java.util.concurrent.CopyOnWriteArrayList
import javax.inject.Provider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

private const val GENERATION = 1L

// TC-US-1-05: the shipped note client against a loopback Notes service, on the shared scenario.
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class BookmarkClientIntegrationTest {
    private lateinit var item: JSONObject
    private val requests = CopyOnWriteArrayList<String>()
    private val server = MockWebServer()
    private val codec = NoteContentJsonCodec()

    private val session = object : ProtectedRequestSession {
        override fun currentAccess() = AccessSnapshot(GENERATION, "fixture-token")

        override suspend fun renew(rejected: AccessSnapshot): RenewalResult = RenewalResult.Unavailable

        override suspend fun reject(rejected: AccessSnapshot) = Unit
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = answer(request)
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
        Dispatchers.resetMain()
    }

    private fun answer(request: RecordedRequest): MockResponse {
        val path = request.requestUrl?.encodedPath.orEmpty()
        requests.add("${request.method} $path")
        return when {
            request.method == "GET" && path == "/v1/items" ->
                MockResponse().setBody(JSONArray().put(item).toString())
            request.method == "PATCH" && path == "/v1/notes/${item.getString("id")}" -> {
                val sent = JSONObject(request.body.readUtf8())
                item = JSONObject(item.toString())
                    .put("name", sent.getString("name"))
                    .put("content", sent.getString("content"))
                    .put("version", sent.getLong("expectedVersion") + 1)
                MockResponse().setBody(JSONObject().put("status", "merged").put("item", item).toString())
            }
            else -> MockResponse().setResponseCode(599)
        }
    }

    private val service: NotesService by lazy {
        Retrofit.Builder()
            .baseUrl(server.url("/"))
            .addConverterFactory(
                MoshiConverterFactory.create(Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build())
            )
            .build()
            .create(NotesService::class.java)
    }

    // Blocks as "type:id:text" and, for a bookmark, its address, title and description.
    private fun blocks(content: String, ids: Set<String>): List<String> {
        val blocks = JSONObject(content).getJSONArray("blocks")
        return List(blocks.length()) { blocks.getJSONObject(it) }.map { block ->
            val id = block.getString("id").takeIf { it in ids } ?: "*"
            val title = block.getJSONArray("children").getJSONObject(0).getString("text")
            if (block.getString("type") == "web_bookmark") {
                "web_bookmark:$id:${block.getString("url")}:$title:${block.optString("description")}"
            } else {
                "${block.getString("type")}:$id:$title"
            }
        }
    }

    // web-bookmarks#AC-019 web-bookmarks#AC-027 note-editor#AC-041 intent#SC-001
    @Test
    fun aStoredNoteOpensWithoutAWriteAndSavesItsBookmarksAsTheyWere() = runBlocking {
        val scenario = sharedScenario("web-bookmarks.json").getJSONObject("client")
        item = JSONObject(scenario.getJSONObject("item").toString())
        val account = FakeDraftAccount()
        val store = InMemoryDraftStore()
        val drafts = store.bound(account)
        val noteId = item.getString("id")
        val loader = DefaultEditorNoteRepository(Provider { service }, session, account, codec)
        val devices = mockk<DeviceIdStore> { every { deviceId() } returns "device" }
        val syncer = NoteSyncUseCase(
            DefaultNoteSyncRepository(Provider { service }, session, devices),
            codec,
            ItemChangeBus()
        )

        val opened = loader.load(noteId, GENERATION)

        assertEquals(EditorContentAccess.EDITABLE, opened.access)
        assertEquals(listOf("GET /v1/items"), requests.toList())

        val body = opened.paragraphs.toStyledText()
        val first = opened.paragraphs.first().text
        val edited = scenario.getString("editedFirstLine")
        val changed = body.applyEdit(
            TextSelection.cursor(first.length),
            edited + body.text.substring(first.length),
            TextSelection.cursor(edited.length),
            null
        ).text
        syncer.write(drafts, noteId, "Links", changed, DraftSync(opened.version, opened.paragraphs, dirty = false))
        syncer.sync(drafts, noteId).await()

        val blockList = scenario.getJSONArray("expectedBlocks")
        val expected = List(blockList.length()) { blockList.getString(it) }
        val ids = setOf("p1", "b1", "b2")
        assertEquals(expected, blocks(item.getString("content"), ids))
        val reopened = loader.load(noteId, GENERATION)
        assertEquals(opened.paragraphs.map { it.id }, reopened.paragraphs.take(opened.paragraphs.size).map { it.id })
        assertEquals(listOf("GET /v1/items", "PATCH /v1/notes/$noteId", "GET /v1/items"), requests.toList())
    }
}
