package com.example.notesapp

import com.example.notesapp.auth.Auth0Scenarios
import com.example.notesapp.auth.case
import com.example.notesapp.data.auth.remote.Auth0TokenRenewer
import com.example.notesapp.data.auth.remote.RenewalException
import com.example.notesapp.data.auth.remote.RenewedCredentials
import com.example.notesapp.data.notes.remote.NotesApiConfig
import com.example.notesapp.data.notes.remote.NotesService
import com.example.notesapp.data.notes.remote.createNotesService
import com.example.notesapp.di.NotesConfigModule
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import dagger.Module
import dagger.Provides
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.json.JSONArray
import org.json.JSONObject
import org.junit.rules.ExternalResource
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

// Test-only composition for the authenticated Home rows. The Notes service is a loopback MockWebServer driven by
// notes-authenticated-titles.json; the refresh grant is scripted from the same file. Production repositories,
// ViewModels and the shipping MainActivity run unchanged. Nothing here is compiled into the shipping app.

const val NOTES_SCENARIO_FILE = "notes-authenticated-titles.json"
private const val SEARCH_SCENARIO_FILE = "search-items.json"
private const val LOOPBACK_HOST = "127.0.0.1"
private const val UNMATCHED_STATUS = 599
private const val RECEIVE_TIMEOUT_SECONDS = 10L
private const val HOLD_TIMEOUT_SECONDS = 20L
private const val CALL_TIMEOUT_SECONDS = 20L
private const val NOTES_PATH = "/v1/items"
private const val ARCHIVED_QUERY = "includeDeleted=true"
private const val COLLECTION_VISITS = 4
private const val CREATED_STATUS = 201
private val CREATE_PATHS = setOf("/v1/folders", "/v1/notes")
private val CHANGE_METHODS = setOf("PATCH", "DELETE")
private const val FAILED_STATUS = 500
private const val NOTE_DETAIL_QUERY = "type=note"

// Cases whose item changes (favorite, rename, move, archive) answer 500 instead of "merged".
private val FAILING_CHANGE_CASES = setOf("sheet-actions-failing", "note-editor-action-failing")

// Names the notes-authenticated-titles.json case a test drives. Read by NotesFixtureRule before the activity launches.
// outcomes: note-editor outcome names (note-editor-sync-save.json or note-editor-create-replay.json), answered in the
// order the note save or create requests arrive; the last one repeats. holdFirstChange holds the first answer until
// NotesFixtureRule.releaseChange(), so a test can send a newer edit while the older save is still in flight.
// holdNoteLoad holds the first note-detail read (GET /v1/items?type=note, the editor's load) until
// NotesFixtureRule.releaseHeld(), so a test can act while the editor shows its loading skeleton.
@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.CLASS)
annotation class NotesScenario(
    val case: String,
    val outcomes: Array<String> = [],
    val holdFirstChange: Boolean = false,
    val holdNoteLoad: Boolean = false
)

// One request as the loopback server saw it. The credential is a redacted label (credential#n), never the token.
data class NotesReceipt(
    val method: String,
    val path: String,
    val query: String?,
    val credential: String,
    val status: Int
)

// The Notes fixture of one test: scripted responses consumed in order per authorization token, plus the held and
// renewal behavior the case declares. Failures are loud: an unmatched request gets 599 and is recorded.
class NotesFixture private constructor(
    val caseName: String,
    private val case: JSONObject,
    private val renewalResponses: JSONObject,
    private val server: MockWebServer,
    // Trust anchor for the test-owned client only; the shipping client keeps the system trust store.
    val clientTrust: HandshakeCertificates,
    // Named note-editor outcomes for saves and creates, in arrival order; empty keeps the legacy answers.
    private val outcomeQueue: List<JSONObject> = emptyList(),
    private val holdFirstChange: Boolean = false,
    private val holdNoteLoad: Boolean = false
) : AutoCloseable {
    private class Step(
        val authorization: String,
        val status: Int,
        val body: String,
        val hold: Boolean,
        val query: String?
    ) {
        val consumed = AtomicBoolean(false)
    }

    private val steps: List<Step> = parseSteps(case.getJSONArray("notes"))
    private val credentialLabels = ConcurrentHashMap<String, String>()
    private val arrivals = LinkedBlockingQueue<NotesReceipt>()
    private val history = CopyOnWriteArrayList<NotesReceipt>()
    private val released = CountDownLatch(1)
    private val renewals = AtomicInteger(0)
    private val noteLoadHeld = AtomicBoolean(false)

    // The JSON bodies of the creates the app sent, in arrival order.
    val createBodies = CopyOnWriteArrayList<String>()
    private val served = AtomicInteger(0)
    private val outcomeIndex = AtomicInteger(0)

    // The note the last accepted save wrote; later note-detail reads return it, as the server would.
    @Volatile private var savedItem: JSONObject? = null

    // The note the last accepted create wrote; later Folders tree reads include it, as the server would.
    @Volatile private var createdItem: JSONObject? = null
    private val changeReleased = CountDownLatch(1)

    // Counted down once the held note answer has been returned to the server, so a test can wait for that answer itself.
    private val changeAnswered = CountDownLatch(1)
    private val changeIndex = AtomicInteger(0)

    // sheet-actions: the item changes the app sent, as "METHOD path" to JSON body, in arrival order.
    val changes = CopyOnWriteArrayList<Pair<String, String>>()

    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = answer(request)
        }
    }

    // Built from the bound loopback address: MockWebServer.url() reports the host name, which is not the allowlisted IP.
    val baseUrl: HttpUrl = HttpUrl.Builder().scheme("https").host(LOOPBACK_HOST).port(server.port).build()

    // Waits for the next request in arrival order; a missing request fails the test instead of passing silently.
    fun takeRequest(): NotesReceipt = arrivals.poll(RECEIVE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        ?: throw AssertionError("No Notes request arrived within $RECEIVE_TIMEOUT_SECONDS seconds for $caseName")

    fun receivedRequests(): List<NotesReceipt> = history.toList()

    fun releaseHeld() {
        released.countDown()
    }

    fun releaseChange() {
        changeReleased.countDown()
    }

    fun servedCount(): Int = served.get()

    // True once the held note answer (holdFirstChange) has been returned; false if that did not happen in time.
    fun awaitChangeAnswered(): Boolean = changeAnswered.await(HOLD_TIMEOUT_SECONDS, TimeUnit.SECONDS)

    fun renewalCalls(): Int = renewals.get()

    // The refresh grant named by the case; an unscripted renewal fails loudly.
    fun renewCredentials(): RenewedCredentials {
        renewals.incrementAndGet()
        val name = if (case.isNull("renewal")) {
            throw IllegalStateException("Renewal was not scripted for Notes scenario $caseName")
        } else {
            case.getString("renewal")
        }
        val response = renewalResponses.getJSONObject(name)
        return renewalResult(response.getInt("status"), response.getJSONObject("body"))
    }

    // A dispatch that waits on a hold keeps its connection queue active, and MockWebServer.shutdown() waits for every
    // active queue. Releasing the holds here lets the held answers finish even when the test ended before its release.
    override fun close() {
        releaseHeld()
        releaseChange()
        server.shutdown()
    }

    private fun answer(request: RecordedRequest): MockResponse {
        val token = request.getHeader("Authorization")?.removePrefix("Bearer ")?.trim().orEmpty()
        val credential = credentialLabel(token)
        val url = request.requestUrl
        val path = url?.encodedPath.orEmpty()
        val query = url?.encodedQuery
        val step = steps.firstOrNull {
            it.authorization == token && it.query == query && it.consumed.compareAndSet(false, true)
        }
        if (request.method == "POST" && path in CREATE_PATHS) return answerCreate(request, path, credential)
        if (request.method == "PATCH" && path.startsWith("/v1/notes/") && outcomeQueue.isNotEmpty()) {
            return answerOutcome(request, path, credential, request.body.readUtf8())
        }
        if (request.method in CHANGE_METHODS && path.startsWith("$NOTES_PATH/")) {
            return answerChange(request, path, credential)
        }
        val wellFormed = request.method == "GET" && path == NOTES_PATH
        if (!wellFormed || step == null) {
            record(NotesReceipt(request.method.orEmpty(), path, query, credential, UNMATCHED_STATUS))
            return MockResponse().setResponseCode(UNMATCHED_STATUS).setBody("unmatched fixture request")
        }
        record(NotesReceipt(request.method.orEmpty(), path, query, credential, step.status))
        val holds = step.hold || (holdNoteLoad && query == NOTE_DETAIL_QUERY && noteLoadHeld.compareAndSet(false, true))
        if (holds && !released.await(HOLD_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
            return MockResponse().setResponseCode(UNMATCHED_STATUS).setBody("hold was never released")
        }
        served.incrementAndGet()
        val isJson = step.body.startsWith("[") || step.body.startsWith("{")
        val contentType = if (isJson) "application/json" else "text/plain"
        return MockResponse().setResponseCode(step.status).setHeader("Content-Type", contentType)
            .setBody(detailBody(treeBody(step.body, query), query))
    }

    // folders-tree: a create is recorded with its body and answered 201; the next reload serves the scripted list.
    private fun answerCreate(request: RecordedRequest, path: String, credential: String): MockResponse {
        val body = request.body.readUtf8()
        createBodies.add(body)
        if (path == "/v1/notes" && outcomeQueue.isNotEmpty()) return answerOutcome(request, path, credential, body)
        record(NotesReceipt("POST", path, null, credential, CREATED_STATUS))
        // A folder create answers with the new folder, carrying its id; the app treats an answer without one as failed.
        // Note creates keep the empty answer: the Folders rows expect a root note create to leave the tree in place.
        val answer = if (path == "/v1/folders") {
            val sent = JSONObject(body)
            treeItem(
                id = "new",
                type = "folder",
                name = sent.getString("name"),
                parent = sent.optString("parentId").takeIf { it.isNotEmpty() },
                key = sent.getString("sortKey")
            ).toString()
        } else {
            "{}"
        }
        return MockResponse().setResponseCode(CREATED_STATUS).setHeader("Content-Type", "application/json")
            .setBody(answer)
    }

    // A saved answer echoes the title and body the request sent at the next version, as a server would.
    private fun answeredBody(mock: JSONObject, path: String, body: String): String {
        val raw = mock.get("response")
        if (raw is JSONObject && path == "/v1/notes" && mock.getInt("status") == CREATED_STATUS) {
            // A created note keeps the client id, folder, name and body the request sent, at version 1.
            val sent = JSONObject(body)
            val item = JSONObject(raw.toString())
                .put("id", sent.getString("id"))
                .put("parentId", if (sent.isNull("parentId")) JSONObject.NULL else sent.getString("parentId"))
                .put("name", sent.getString("name"))
                .put("content", sent.getString("content"))
                .put("sortKey", sent.getString("sortKey"))
                .put("version", 1)
            savedItem = item
            createdItem = item
            return item.toString()
        }
        if (raw !is JSONObject || !raw.has("item") || !path.startsWith("/v1/notes/") || mock.getInt("status") != 200) {
            return raw.toString()
        }
        val sent = JSONObject(body)
        val item = JSONObject(raw.getJSONObject("item").toString())
            .put("id", path.substringAfterLast('/'))
            .put("name", sent.getString("name"))
            .put("content", sent.getString("content"))
            .put("version", sent.getLong("expectedVersion") + 1)
        savedItem = item
        return JSONObject(raw.toString()).put("item", item).toString()
    }

    // After an accepted create, the Folders tree list (archived items included) carries the created note, as the server
    // would, so the tree shows it under its folder once the editor returns (folders-tab AC-028, AC-060).
    private fun treeBody(list: String, query: String?): String {
        val created = createdItem ?: return list
        if (query != ARCHIVED_QUERY || !list.startsWith("[")) return list
        val items = JSONArray(list)
        val createdId = created.getString("id")
        if ((0 until items.length()).none { items.getJSONObject(it).getString("id") == createdId }) items.put(created)
        return items.toString()
    }

    // After an accepted save, the note-detail list and the active-items list (Home) carry the saved note in place of the
    // scripted one, as the server would; the Home card then shows the saved title on return (TC-US-2-02 journey).
    private fun detailBody(list: String, query: String?): String {
        val saved = savedItem ?: return list
        if ((query != null && query != "type=note") || !list.startsWith("[")) return list
        val items = JSONArray(list)
        val savedId = saved.getString("id")
        val index = (0 until items.length()).firstOrNull { items.getJSONObject(it).getString("id") == savedId }
        if (index == null) items.put(saved) else items.put(index, saved)
        return items.toString()
    }

    // note-editor: the next named outcome for a save or create. The first answer waits when the case holds it.
    private fun answerOutcome(request: RecordedRequest, path: String, credential: String, body: String): MockResponse {
        val index = outcomeIndex.getAndIncrement()
        val mock = outcomeQueue[minOf(index, outcomeQueue.size - 1)]
        val status = mock.getInt("status")
        val response = answeredBody(mock, path, body)
        val isJson = response.startsWith("{") || response.startsWith("[")
        changes.add("${request.method} $path" to body)
        record(NotesReceipt(request.method.orEmpty(), path, null, credential, status))
        if (index == 0 && holdFirstChange && !changeReleased.await(HOLD_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
            return MockResponse().setResponseCode(UNMATCHED_STATUS).setBody("change hold was never released")
        }
        served.incrementAndGet()
        if (index == 0 && holdFirstChange) changeAnswered.countDown()
        return MockResponse().setResponseCode(status)
            .setHeader("Content-Type", if (isJson) "application/json" else "text/plain").setBody(response)
    }

    // sheet-actions: a change is answered "merged", or 500 for the failing cases. holdFirstChange holds the first change
    // until releaseChange(), so a More action stays in flight while the test tries other actions and edits.
    private fun answerChange(request: RecordedRequest, path: String, credential: String): MockResponse {
        changes.add("${request.method} $path" to request.body.readUtf8())
        val index = changeIndex.getAndIncrement()
        val status = if (caseName in FAILING_CHANGE_CASES) FAILED_STATUS else 200
        record(NotesReceipt(request.method.orEmpty(), path, null, credential, status))
        if (index == 0 && holdFirstChange && !changeReleased.await(HOLD_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
            return MockResponse().setResponseCode(UNMATCHED_STATUS).setBody("change hold was never released")
        }
        served.incrementAndGet()
        return MockResponse().setResponseCode(status).setHeader("Content-Type", "application/json")
            .setBody("""{"status":"merged","item":null}""")
    }

    private fun record(receipt: NotesReceipt) {
        history.add(receipt)
        arrivals.add(receipt)
    }

    private fun credentialLabel(token: String): String = synchronized(credentialLabels) {
        credentialLabels.getOrPut(token) { "credential#${credentialLabels.size + 1}" }
    }

    companion object {
        // Home reads the active items once; each Folders visit reads every item including archived ones.
        private fun collectionsCase(name: String): JSONObject {
            val mocks = Auth0Scenarios.load("folder-collections-items.json").getJSONArray("apiMocks")
            val authorization = Auth0Scenarios.load("auth0-token-grants.json")
                .case("authorizationCodeGrant").getJSONObject("tokens").getString("accessToken")
            val all = mocks.getJSONObject(0).getJSONArray("response")
            val active = mocks.getJSONObject(1).getJSONArray("response")
            // The empty case drops every favorite flag, so Favorites has no items.
            if (name == "folder-collections-no-favorites") {
                (0 until all.length()).forEach { all.getJSONObject(it).put("isFavorite", false) }
            }
            fun step(body: JSONArray) =
                JSONObject().put("authorization", authorization).put("status", 200).put("body", body)
            val steps = JSONArray().put(step(active))
            repeat(COLLECTION_VISITS) { steps.put(step(all).put("query", ARCHIVED_QUERY)) }
            return JSONObject().put("notes", steps).put("renewal", JSONObject.NULL)
        }

        private fun treeItem(id: String, type: String, name: String, parent: String?, key: String) = JSONObject()
            .put("id", id).put("userId", "fixture-account").put("type", type)
            .put("parentId", parent ?: JSONObject.NULL).put("name", name).put("content", "")
            .put("sortKey", key).put("version", 1).put("deviceId", "fixture-device").put("lastSyncedVersion", 1)
            .put("createdAt", "2026-01-01T00:00:00Z").put("updatedAt", "2026-05-01T00:00:00Z")
            .put("deletedAt", JSONObject.NULL).put("isFavorite", false).put("isShared", false)
            .put("accessRole", "full_access")

        // Folders with one note inside; the second list, served after a create, adds a folder under "work".
        private fun treeCase(): JSONObject {
            val authorization = Auth0Scenarios.load("auth0-token-grants.json")
                .case("authorizationCodeGrant").getJSONObject("tokens").getString("accessToken")
            val first = Auth0Scenarios.load("folders-tree-items.json")
                .getJSONArray("apiMocks").getJSONObject(0).getJSONArray("response")
            val second = JSONArray(first.toString()).put(treeItem("new", "folder", "Projects", "work", "a00"))
            fun step(body: JSONArray, query: String?) = JSONObject().put("authorization", authorization)
                .put("status", 200).put("body", body).apply { query?.let { put("query", it) } }
            return JSONObject().put(
                "notes",
                JSONArray().put(step(JSONArray(), null)).put(step(first, ARCHIVED_QUERY))
                    .put(step(second, ARCHIVED_QUERY)).put(step(second, ARCHIVED_QUERY))
            ).put("renewal", JSONObject.NULL)
        }

        // folders-search: Home loads nothing, then the Folders visit and the picker loads read the Folders entry of
        // search-items.json, archived items included. The moved case serves the roadmap under Travel Plans after a move.
        // edit changes the roadmap in the later reads only (rename, favorite and archive cases), as the server would
        // after the change: the renamed name, the favorite flag, or the deletedAt of an archived item.
        private fun foldersSearchCase(moved: Boolean, edit: ((JSONObject) -> Unit)? = null): JSONObject {
            val authorization = Auth0Scenarios.load("auth0-token-grants.json")
                .case("authorizationCodeGrant").getJSONObject("tokens").getString("accessToken")
            val response = Auth0Scenarios.load(SEARCH_SCENARIO_FILE).getJSONArray("apiMocks").getJSONObject(1)
                .getJSONArray("response")
            val base = JSONArray(response.toString())
            val later = JSONArray(response.toString())
            if (moved) {
                (0 until later.length()).map { later.getJSONObject(it) }
                    .filter { it.getString("id") == "roadmap" }
                    .forEach { it.put("parentId", "travel") }
            }
            if (edit != null) {
                (0 until later.length()).map { later.getJSONObject(it) }
                    .filter { it.getString("id") == "roadmap" }
                    .forEach(edit)
            }
            fun step(body: JSONArray, query: String?) = JSONObject().put("authorization", authorization)
                .put("status", 200).put("body", body).apply { query?.let { put("query", it) } }
            val steps = JSONArray().put(step(JSONArray(), null))
            // After an edit, the active-items read that follows the change serves the edited list without archived items.
            if (edit != null) {
                val active = JSONArray()
                (0 until later.length()).map { later.getJSONObject(it) }
                    .filter { it.isNull("deletedAt") }
                    .forEach { active.put(it) }
                steps.put(step(active, null))
            }
            // An edited case reads the base list once before the edit, so the first read after the edit is already later.
            repeat(if (edit == null) 2 else 1) { steps.put(step(base, ARCHIVED_QUERY)) }
            repeat(COLLECTION_VISITS + 2) { steps.put(step(later, ARCHIVED_QUERY)) }
            return JSONObject().put("notes", steps).put("renewal", JSONObject.NULL)
        }

        private fun foldersSearchErrorCase(): JSONObject {
            val base = foldersSearchCase(moved = false)
            base.getJSONArray("notes").getJSONObject(1)
                .put("status", 500)
                .put("body", """{"error":"server_error"}""")
            return base
        }

        private fun foldersSearchOpenNoteCase(): JSONObject {
            val fixture = foldersSearchCase(moved = false)
            val notes = fixture.getJSONArray("notes")
            val detail = JSONObject(notes.getJSONObject(2).toString())
                .put("query", "type=note")
            notes.put(2, detail)
            return fixture
        }

        // sheet-actions: Home, the first Folders load, then every picker load and reload with the case's later tree.
        private fun sheetActionsCase(name: String): JSONObject {
            val tree = treeCase().getJSONArray("notes")
            val first = tree.getJSONObject(1)
            val later = JSONArray(first.getJSONArray("body").toString())
            if (name == "sheet-actions-renamed") later.getJSONObject(0).put("name", "Work Trips")
            if (name == "sheet-actions-archived") {
                later.remove(0)
                later.remove(0)
            }
            val next = JSONObject(first.toString()).put("body", later)
            val steps = JSONArray().put(tree.getJSONObject(0)).put(first)
            repeat(COLLECTION_VISITS) { steps.put(JSONObject(next.toString())) }
            return JSONObject().put("notes", steps).put("renewal", JSONObject.NULL)
        }

        // Starts the loopback server for one case. The server is bound to 127.0.0.1 only; any other host fails.
        fun start(
            caseName: String,
            root: JSONObject,
            outcomes: List<String> = emptyList(),
            holdFirstChange: Boolean = false,
            holdNoteLoad: Boolean = false
        ): NotesFixture {
            val case = root.getJSONObject("cases").optJSONObject(caseName)
                ?: if (caseName == "editor-folder-tree-note") {
                    editorFolderTreeCase()
                } else if (caseName == "note-editor-create-folder") {
                    createInFolderCase()
                } else if (caseName.startsWith("note-editor-")) {
                    noteEditorCase(caseName)
                } else if (caseName == "folders-search-error") {
                    foldersSearchErrorCase()
                } else if (caseName == "folders-search-open-note") {
                    foldersSearchOpenNoteCase()
                } else if (caseName == "editor-folder-note") {
                    editorFolderCase()
                } else if (caseName.startsWith("editor-")) {
                    editorCase(caseName, root)
                } else if (caseName == "home-preview-items") {
                    val fixture = Auth0Scenarios.load("home-preview-items.json")
                    val api = fixture.getJSONArray("apiMocks").getJSONObject(0)
                    val authorization = Auth0Scenarios.load("auth0-token-grants.json")
                        .case("authorizationCodeGrant").getJSONObject("tokens").getString("accessToken")
                    JSONObject().put(
                        "notes",
                        JSONArray().put(
                            JSONObject()
                                .put("authorization", authorization)
                                .put("status", api.getInt("status"))
                                .put("body", api.getJSONArray("response"))
                        )
                    ).put("renewal", JSONObject.NULL)
                } else if (caseName == "folders-tree") {
                    treeCase()
                } else if (caseName == "folders-search" || caseName == "folders-search-moved") {
                    foldersSearchCase(moved = caseName == "folders-search-moved")
                } else if (caseName == "folders-search-renamed") {
                    foldersSearchCase(moved = false) { it.put("name", "Roadmap 2") }
                } else if (caseName == "folders-search-favorited") {
                    foldersSearchCase(moved = false) { it.put("isFavorite", true) }
                } else if (caseName == "folders-search-archived") {
                    foldersSearchCase(moved = false) { it.put("deletedAt", "2026-12-16T00:00:00Z") }
                } else if (caseName.startsWith("sheet-actions")) {
                    sheetActionsCase(caseName)
                } else if (caseName.startsWith("folder-collections")) {
                    collectionsCase(caseName)
                } else {
                    throw IllegalStateException("Unknown Notes scenario $caseName in $NOTES_SCENARIO_FILE")
                }
            // On-device TLS with a generated loopback certificate; cleartext is blocked by the app's network policy.
            val certificate = HeldCertificate.Builder()
                .commonName(LOOPBACK_HOST)
                .addSubjectAlternativeName(LOOPBACK_HOST)
                .build()
            val serverHandshake = HandshakeCertificates.Builder().heldCertificate(certificate).build()
            val clientTrust = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
            val server = MockWebServer()
            server.useHttps(serverHandshake.sslSocketFactory(), false)
            server.start(InetAddress.getByName(LOOPBACK_HOST), 0)
            check(server.port > 0) { "Notes fixture did not bind a loopback port" }
            val queue = outcomes.map { name ->
                noteEditorOutcomes[name] ?: throw IllegalStateException("Unknown note-editor outcome $name")
            }
            return NotesFixture(
                caseName,
                case,
                root.getJSONObject("renewalResponses"),
                server,
                clientTrust,
                queue,
                holdFirstChange,
                holdNoteLoad
            )
        }

        // note-editor-create-folder: Home is empty; the Folders tree lists work before a create and after it; note
        // detail reads return the created note once the create is answered.
        private fun createInFolderCase(): JSONObject {
            val tree = treeCase().getJSONArray("notes")
            val home = tree.getJSONObject(0)
            val first = tree.getJSONObject(1)
            val second = tree.getJSONObject(2)
            val notes = JSONArray()
            repeat(NOTE_EDITOR_REPEATS) { notes.put(JSONObject(home.toString())) }
            notes.put(JSONObject(first.toString()))
            repeat(NOTE_EDITOR_REPEATS) { notes.put(JSONObject(second.toString())) }
            repeat(NOTE_EDITOR_REPEATS) {
                notes.put(
                    JSONObject().put("authorization", home.getString("authorization")).put("status", 200)
                        .put("body", JSONArray()).put("query", "type=note")
                )
            }
            return JSONObject().put("notes", notes).put("renewal", JSONObject.NULL)
        }

        // Outcome names from note-editor-sync-save.json and note-editor-create-replay.json; names are unique across both.
        private val noteEditorOutcomes: Map<String, JSONObject> by lazy {
            listOf("note-editor-sync-save.json", "note-editor-create-replay.json")
                .flatMap { file ->
                    Auth0Scenarios.load(file).getJSONArray("apiMocks").let { mocks ->
                        (0 until mocks.length()).map { mocks.getJSONObject(it) }
                    }
                }
                .associateBy { it.getString("name") }
        }

        // Enough copies for the classification case, which opens one note per scenario case (37) in one run.
        private const val NOTE_EDITOR_REPEATS = 120

        // note-editor-document: note_001 holds a version-1 document of two paragraphs (AC-041).
        // note-editor-classification: one Home note per stored content class in note-editor-content-classification.json.
        private fun noteEditorHome(name: String, titles: JSONArray): JSONArray {
            if (name == "note-editor-document") {
                val plain = Auth0Scenarios.load("note-editor-content-classification.json").getJSONArray("cases")
                    .let { cases -> (0 until cases.length()).map { cases.getJSONObject(it) } }
                    .first { it.getString("name") == "plain document" }.getString("content")
                (0 until titles.length()).map { titles.getJSONObject(it) }
                    .filter { it.getString("id") == "note_001" }
                    .forEach { it.put("content", plain) }
                return titles
            }
            if (name != "note-editor-classification") return titles
            val template = titles.getJSONObject(0)
            val cases = Auth0Scenarios.load("note-editor-content-classification.json").getJSONArray("cases")
            val out = JSONArray()
            for (index in 0 until cases.length()) {
                val case = cases.getJSONObject(index)
                out.put(
                    JSONObject(template.toString())
                        .put("id", "cls-$index")
                        .put("name", case.getString("name"))
                        .put("content", case.getString("content"))
                        .put("accessRole", "full_access")
                        .put("sortKey", "a%02d".format(index))
                )
            }
            return out
        }

        // note-editor cases read the Home titles (and Folders when named) and serve the same note list to every
        // note-detail read. The detail variant decides what a later read sees: original, server latest, or a failure.
        private fun noteEditorCase(name: String): JSONObject {
            val titles = Auth0Scenarios.load(NOTES_SCENARIO_FILE).case("titlesLoaded").getJSONArray("notes")
                .getJSONObject(0)
            val authorization = titles.getString("authorization")
            val home = noteEditorHome(name, JSONArray(titles.getJSONArray("body").toString()))
            // The note-editor rows edit these notes, so each one is full access unless its case says otherwise.
            (0 until home.length()).map { home.getJSONObject(it) }.forEach { item ->
                if (!item.has("accessRole")) item.put("accessRole", "full_access")
            }
            fun step(body: JSONArray, query: String?, status: Int = 200) =
                JSONObject().put("authorization", authorization)
                    .put("status", status).put("body", body).apply { query?.let { put("query", it) } }
            fun errorStep(query: String?) = JSONObject().put("authorization", authorization).put("status", 500)
                .put("body", """{"error":"server_error"}""").put("query", query)
            val notes = JSONArray()
            repeat(NOTE_EDITOR_REPEATS) { notes.put(step(home, null)) }
            val original = JSONArray(home.toString())
            val latestItem = JSONObject(
                Auth0Scenarios.load("note-editor-sync-save.json").getJSONArray("apiMocks").let { mocks ->
                    (0 until mocks.length()).map {
                        mocks.getJSONObject(
                            it
                        )
                    }.first { it.getString("name") == "conflict" }
                }.getJSONObject("response").getJSONObject("item").toString()
            ).put("id", "note_001")
            val latest = JSONArray(home.toString())
            (0 until latest.length()).firstOrNull { latest.getJSONObject(it).getString("id") == "note_001" }?.let {
                latest.put(it, latestItem)
            }
            fun detailSteps(detail: JSONArray) {
                repeat(NOTE_EDITOR_REPEATS) { notes.put(step(detail, "type=note")) }
            }
            when (name) {
                "note-editor-home", "note-editor-document", "note-editor-classification",
                "note-editor-action-failing" -> detailSteps(original)
                "note-editor-conflict-latest" -> {
                    notes.put(step(original, "type=note"))
                    repeat(NOTE_EDITOR_REPEATS) { notes.put(step(latest, "type=note")) }
                }
                "note-editor-conflict-latest-fails" -> {
                    notes.put(step(original, "type=note"))
                    notes.put(errorStep("type=note"))
                    repeat(NOTE_EDITOR_REPEATS) { notes.put(step(latest, "type=note")) }
                }
                else -> throw IllegalStateException("Unknown note-editor Notes scenario $name")
            }
            return JSONObject().put("notes", notes).put("renewal", JSONObject.NULL)
        }

        private fun editorFolderCase(): JSONObject {
            val fixture = Auth0Scenarios.load("folder-collections-items.json")
            val api = fixture.getJSONArray("apiMocks")
            val active = api.getJSONObject(1)
            val authorization = Auth0Scenarios.load("auth0-token-grants.json")
                .case("authorizationCodeGrant").getJSONObject("tokens").getString("accessToken")
            val notes = collectionsCase("folder-collections").getJSONArray("notes")
            notes.put(
                JSONObject()
                    .put("authorization", authorization)
                    .put("status", active.getInt("status"))
                    .put("query", "type=note")
                    .put("body", active.getJSONArray("response"))
            )
            return JSONObject().put("notes", notes).put("renewal", JSONObject.NULL)
        }

        private fun editorFolderTreeCase(): JSONObject {
            val tree = treeCase()
            val notes = tree.getJSONArray("notes")
            val detail = notes.getJSONObject(1)
            // The production journey loads Home, Folders, then the selected note.
            notes.put(2, JSONObject(detail.toString()).put("query", "type=note"))
            return tree
        }

        private fun editorCase(name: String, root: JSONObject): JSONObject {
            val original = root.getJSONObject("cases").getJSONObject("titlesLoaded")
                .getJSONArray("notes").getJSONObject(0)
            val authorization = original.getString("authorization")
            val activeItems = JSONArray(original.getJSONArray("body").toString())
            val target = (0 until activeItems.length()).map(activeItems::getJSONObject)
                .first { it.getString("id") == "note_001" }
            when (name) {
                "editor-readonly-note" -> target.put("accessRole", "read_only")
                // note-editor-code-blocks.json: a stored block between two lines.
                "editor-readonly-code-note" -> target.put(
                    "content",
                    Auth0Scenarios.load("note-editor-code-blocks.json").getJSONArray("stored").getJSONObject(0)
                        .getString("content")
                ).put("accessRole", "read_only")
                "editor-unsupported-note" -> target.put(
                    "content",
                    """{"version":1,"blocks":[
                        {"id":"block-one","type":"paragraph","children":[
                            {"text":"Original rich text","marks":["highlight"]}
                        ],"checked":false}
                    ]}"""
                ).put("accessRole", "full_access")
                "editor-existing-note", "editor-load-failure" -> Unit
                else -> throw IllegalStateException("Unknown editor Notes scenario $name")
            }
            val notes = JSONArray().put(JSONObject(original.toString()))
            val detail = JSONObject(original.toString())
                .put("query", "type=note")
                .put("body", activeItems)
            if (name == "editor-load-failure") {
                notes.put(JSONObject(detail.toString()).put("status", 500).put("body", """{"error":"server_error"}"""))
            }
            notes.put(detail)
            return JSONObject().put("notes", notes).put("renewal", JSONObject.NULL)
        }

        private fun parseSteps(array: JSONArray): List<Step> = (0 until array.length()).map { index ->
            val step = array.getJSONObject(index)
            val body = step.opt("body")
            Step(
                authorization = step.getString("authorization"),
                status = step.getInt("status"),
                body = if (body == null || body == JSONObject.NULL) "" else body.toString(),
                hold = step.optBoolean("hold", false),
                query = step.optString("query").takeIf { it.isNotEmpty() }
            )
        }

        // Same mapping contract as Auth0RefreshTokenRenewer: blank optional values are omitted, 400-403 is definitive.
        private fun renewalResult(status: Int, body: JSONObject): RenewedCredentials = when (status) {
            in 200..299 -> RenewedCredentials(
                accessToken = body.getString("access_token"),
                refreshToken = body.optString("refresh_token").takeIf { it.isNotBlank() },
                idToken = body.optString("id_token").takeIf { it.isNotBlank() },
                expiresAtMillis = null
            )
            in 400..403 -> throw RenewalException.Rejected()
            else -> throw RenewalException.Temporary()
        }
    }
}

// Holds the active fixture for the Hilt composition and the scripted renewer; cleared after each test.
object NotesFixtureRegistry {
    @Volatile
    var active: NotesFixture? = null
}

// Starts the loopback Notes fixture before the activity-launching rule and shuts it down afterwards.
// The case comes from the test's @NotesScenario annotation, which is read before the rule chain runs.
class NotesFixtureRule : ExternalResource() {
    private var caseName: String? = null
    private var outcomes: List<String> = emptyList()
    private var holdFirstChange = false
    private var holdNoteLoad = false
    private var fixture: NotesFixture? = null

    override fun apply(base: Statement, description: Description): Statement {
        val annotation = description.getAnnotation(NotesScenario::class.java)
            ?: throw IllegalStateException("${description.methodName} needs @NotesScenario for the Notes fixture")
        caseName = annotation.case
        outcomes = annotation.outcomes.toList()
        holdFirstChange = annotation.holdFirstChange
        holdNoteLoad = annotation.holdNoteLoad
        return super.apply(base, description)
    }

    override fun before() {
        val name = checkNotNull(caseName) { "NotesFixtureRule applied without a scenario" }
        val root = Auth0Scenarios.load(NOTES_SCENARIO_FILE)
        val started = NotesFixture.start(name, root, outcomes, holdFirstChange, holdNoteLoad)
        fixture = started
        NotesFixtureRegistry.active = started
    }

    override fun after() {
        NotesFixtureRegistry.active = null
        fixture?.close()
        fixture = null
    }

    fun takeRequest(): NotesReceipt = checkNotNull(fixture) { "Notes fixture is not running" }.takeRequest()

    fun receivedRequests(): List<NotesReceipt> =
        checkNotNull(fixture) { "Notes fixture is not running" }.receivedRequests()

    fun renewalCalls(): Int = checkNotNull(fixture) { "Notes fixture is not running" }.renewalCalls()

    fun createBodies(): List<String> = checkNotNull(fixture) { "Notes fixture is not running" }.createBodies.toList()

    fun changes(): List<Pair<String, String>> =
        checkNotNull(fixture) { "Notes fixture is not running" }.changes.toList()

    fun releaseHeld() {
        checkNotNull(fixture) { "Notes fixture is not running" }.releaseHeld()
    }

    // Releases the first held save or create answer (NotesScenario.holdFirstChange).
    fun releaseChange() {
        checkNotNull(fixture) { "Notes fixture is not running" }.releaseChange()
    }

    fun servedCount(): Int = checkNotNull(fixture) { "Notes fixture is not running" }.servedCount()

    // Waits until the held note answer (NotesScenario.holdFirstChange) has been returned after releaseChange().
    fun awaitChangeAnswered(): Boolean = checkNotNull(fixture) { "Notes fixture is not running" }.awaitChangeAnswered()
}

// For classes that mix tests with and without Notes data: only a test annotated with @NotesScenario gets a fixture.
class OptionalNotesFixtureRule : TestRule {
    override fun apply(base: Statement, description: Description): Statement =
        if (description.getAnnotation(NotesScenario::class.java) == null) {
            base
        } else {
            NotesFixtureRule().apply(base, description)
        }
}

// Scripted refresh grant for the instrumented session: the response comes from the active case's renewal key.
@Singleton
class FixtureAuth0TokenRenewer @Inject constructor() : Auth0TokenRenewer {
    override suspend fun renew(refreshToken: String): RenewedCredentials {
        val fixture = NotesFixtureRegistry.active
            ?: throw IllegalStateException("Renewal requested without an active Notes fixture")
        return fixture.renewCredentials()
    }
}

// Routes the shipping NotesService to the loopback fixture when a test declares one. Without a fixture the host is
// blank on every machine, so the shipping createNotesService path fails the request loudly and no test reaches the
// Notes service named in local configuration.
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [NotesConfigModule::class])
object FixtureNotesConfigModule {
    @Provides
    @Singleton
    fun provideNotesApiConfig(): NotesApiConfig = NotesApiConfig(host = "")

    @Provides
    @Singleton
    fun provideNotesService(config: NotesApiConfig): NotesService {
        val fixture = NotesFixtureRegistry.active ?: return createNotesService(config)
        return loopbackNotesService(fixture.baseUrl, fixture.clientTrust)
    }
}

// Same Retrofit and Moshi composition as createNotesService, pointed at the loopback TLS fixture. The shipping builder
// trusts only the system store, which cannot anchor the generated fixture certificate, so the fixture supplies its
// own trust anchor for this client alone.
private fun loopbackNotesService(baseUrl: HttpUrl, trust: HandshakeCertificates): NotesService {
    check(baseUrl.host == LOOPBACK_HOST) { "Notes fixture must stay on $LOOPBACK_HOST" }
    val client = OkHttpClient.Builder()
        .sslSocketFactory(trust.sslSocketFactory(), trust.trustManager)
        .connectTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()
    val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    return Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(client)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(NotesService::class.java)
}
