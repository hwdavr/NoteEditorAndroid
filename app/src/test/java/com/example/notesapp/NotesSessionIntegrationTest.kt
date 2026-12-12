package com.example.notesapp

import com.example.notesapp.data.auth.local.SessionStore
import com.example.notesapp.data.auth.remote.Auth0Gateway
import com.example.notesapp.data.auth.remote.AuthGatewayException
import com.example.notesapp.data.auth.repository.DefaultSessionRepository
import com.example.notesapp.data.notes.remote.NotesService
import com.example.notesapp.data.notes.repository.DefaultNoteTitleRepository
import com.example.notesapp.domain.auth.model.AccountProfile
import com.example.notesapp.domain.auth.model.Session
import com.example.notesapp.domain.auth.model.SessionState
import com.example.notesapp.domain.auth.model.SignInResult
import com.example.notesapp.domain.auth.model.SignOutResult
import com.example.notesapp.domain.auth.repository.AccessSnapshot
import com.example.notesapp.domain.auth.repository.ProtectedRequestSession
import com.example.notesapp.domain.auth.repository.RenewalResult
import com.example.notesapp.domain.notes.model.HomePreviewResult
import com.example.notesapp.domain.notes.model.NoteTitleResult
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Provider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

private const val WAIT_MILLIS = 10_000L
private const val HOLD_MILLIS = 20_000L

// Drives the shipping DefaultSessionRepository and DefaultNoteTitleRepository against a loopback MockWebServer that
// follows notes-authenticated-titles.json. Credentials are scripted at the refresh seam only.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NotesSessionIntegrationTest {
    private val servers = mutableListOf<AutoCloseable>()

    @After
    fun closeServers() {
        servers.forEach { it.close() }
    }

    private class ScriptedGateway : Auth0Gateway {
        var loginBehavior: suspend () -> Session = { throw AuthGatewayException.Failed() }
        var logoutBehavior: suspend () -> Unit = {}

        override suspend fun login(): Session = loginBehavior()

        override suspend fun logout() = logoutBehavior()
    }

    private class MemoryStore(var current: Session? = null) : SessionStore {
        override suspend fun read(): Session? = current

        override suspend fun write(session: Session) {
            current = session
        }

        override suspend fun clear() {
            current = null
        }
    }

    // One request as the loopback server saw it; the credential is a redacted label, never the token.
    private data class Receipt(
        val method: String,
        val path: String,
        val query: String?,
        val credential: String,
        val status: Int
    )

    private class Step(val authorization: String, val status: Int, val body: String, val hold: Boolean) {
        val consumed = AtomicBoolean(false)
    }

    private class NotesLoopback(case: JSONObject, private val onArrival: () -> Unit) : AutoCloseable {
        private val steps: List<Step> = parseSteps(case.getJSONArray("notes"))
        private val labels = ConcurrentHashMap<String, String>()
        private val released = CountDownLatch(1)
        val receipts = CopyOnWriteArrayList<Receipt>()
        private val server: MockWebServer = MockWebServer().also { started ->
            started.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = answer(request)
            }
            started.start()
        }

        val service: NotesService = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .addConverterFactory(
                MoshiConverterFactory.create(Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build())
            )
            .build()
            .create(NotesService::class.java)

        fun release() {
            released.countDown()
        }

        override fun close() {
            server.shutdown()
        }

        private fun answer(request: RecordedRequest): MockResponse {
            val token = request.getHeader("Authorization")?.removePrefix("Bearer ")?.trim().orEmpty()
            val credential = synchronized(labels) { labels.getOrPut(token) { "credential#${labels.size + 1}" } }
            val url = request.requestUrl
            val path = url?.encodedPath.orEmpty()
            val query = url?.encodedQuery
            val step = steps.firstOrNull { it.authorization == token && it.consumed.compareAndSet(false, true) }
            val wellFormed = request.method == "GET" && path == "/v1/items" && query == null
            if (!wellFormed || step == null) {
                receipts.add(Receipt(request.method.orEmpty(), path, query, credential, 599))
                onArrival()
                return MockResponse().setResponseCode(599)
            }
            receipts.add(Receipt(request.method.orEmpty(), path, query, credential, step.status))
            onArrival()
            if (step.hold && !released.await(HOLD_MILLIS, TimeUnit.MILLISECONDS)) {
                return MockResponse().setResponseCode(599)
            }
            return MockResponse().setResponseCode(step.status).setBody(step.body)
        }

        private fun parseSteps(array: JSONArray): List<Step> = (0 until array.length()).map { index ->
            val step = array.getJSONObject(index)
            val body = step.opt("body")
            Step(
                authorization = step.getString("authorization"),
                status = step.getInt("status"),
                body = if (body == null || body == JSONObject.NULL) "" else body.toString(),
                hold = step.optBoolean("hold", false)
            )
        }
    }

    // A real session repository and Notes repository wired to one loopback case. Arrivals record the refresh token
    // the store held when each request reached the server, which proves persistence happened before a replay.
    private inner class Harness(caseJson: JSONObject, renewer: ScriptedAuth0Renewer, seed: Session?) {
        val store = MemoryStore(seed)
        val gateway = ScriptedGateway()
        val session = DefaultSessionRepository(gateway, store, renewer)
        val refreshAtArrival = CopyOnWriteArrayList<String?>()
        val notes = NotesLoopback(caseJson) { refreshAtArrival.add(store.current?.refreshToken) }
        val titles = DefaultNoteTitleRepository(Provider { notes.service }, session)

        init {
            servers.add(notes)
        }

        fun generation(): Long = (session.state.value as SessionState.SignedIn).generation
    }

    private fun seedFrom(grantCase: String): Session {
        val grant = sharedScenario("auth0-token-grants.json").getJSONObject("cases").getJSONObject(grantCase)
        val tokens = grant.getJSONObject("tokens")
        val profile = grant.getJSONObject("profile")
        return Session(
            subject = grant.getString("subject"),
            generation = 0L,
            accessToken = tokens.getString("accessToken"),
            refreshToken = if (tokens.isNull("refreshToken")) null else tokens.getString("refreshToken"),
            idToken = if (tokens.isNull("idToken")) null else tokens.getString("idToken"),
            expiresAtMillis = null,
            profile = AccountProfile.sanitized(
                if (profile.isNull("name")) null else profile.getString("name"),
                if (profile.isNull("email")) null else profile.getString("email")
            )
        )
    }

    // The shared case, optionally with a different refresh-grant response for the same notes sequence.
    private fun notesCase(name: String, renewalKey: String? = null): JSONObject {
        val cases = sharedScenario("notes-authenticated-titles.json").getJSONObject("cases")
        val case = JSONObject(cases.getJSONObject(name).toString())
        if (renewalKey != null) case.put("renewal", renewalKey)
        return case
    }

    private suspend fun awaitUntil(condition: () -> Boolean) {
        withTimeout(WAIT_MILLIS) {
            while (!condition()) delay(10)
        }
    }

    private class PreviewSession(private val access: AccessSnapshot) : ProtectedRequestSession {
        override fun currentAccess(): AccessSnapshot = access

        override suspend fun renew(rejected: AccessSnapshot): RenewalResult = RenewalResult.SignInRequired

        override suspend fun reject(rejected: AccessSnapshot) = Unit
    }

    @Test
    fun testHomePreviewMapsSharedMixedItemsFromOneUnfilteredRequest() {
        val scenario = sharedScenario("home-preview-items.json")
        val apiMock = scenario.getJSONArray("apiMocks").getJSONObject(0)
        val expected = scenario.getJSONObject("expected").getJSONObject("domain").getJSONArray("folders")
        val authorization = "fixture-home-preview-access"
        val case = JSONObject().put(
            "notes",
            JSONArray().put(
                JSONObject()
                    .put("authorization", authorization)
                    .put("status", apiMock.getInt("status"))
                    .put("body", apiMock.getJSONArray("response"))
            )
        )
        val loopback = NotesLoopback(case) {}
        servers.add(loopback)
        val access = AccessSnapshot(7L, authorization)
        val repository = DefaultNoteTitleRepository(Provider { loopback.service }, PreviewSession(access))

        val result = runBlocking { repository.loadPreview(access.generation) }

        assertTrue(result is HomePreviewResult.Loaded)
        val actual = (result as HomePreviewResult.Loaded).preview.folders
        assertEquals(expected.length(), actual.size)
        assertEquals(
            (0 until expected.length()).map { expected.getJSONObject(it).getString("id") },
            actual.map { it.id }
        )
        assertEquals(
            (0 until expected.length()).map { expected.getJSONObject(it).getString("name") },
            actual.map { it.name }
        )
        assertEquals(
            (0 until expected.length()).map { expected.getJSONObject(it).getInt("noteCount") },
            actual.map { it.noteCount }
        )
        val previewNotes = (result as HomePreviewResult.Loaded).preview.notes
        assertEquals(listOf("note-1", "note-2"), previewNotes.map { it.id })
        assertEquals(listOf("Direct", "Nested"), previewNotes.map { it.title })
        assertEquals(listOf("Direct body", "Nested body"), previewNotes.map { it.body })
        assertEquals(1, loopback.receipts.size)
        assertEquals("GET", loopback.receipts.single().method)
        assertEquals("/v1/items", loopback.receipts.single().path)
        assertEquals(null, loopback.receipts.single().query)
        assertEquals(200, loopback.receipts.single().status)
    }

    // fix-home-folder-filter TC-06 (ARCH; home-tab FR-002 / AC-002): each note keeps its folder ancestors, so a folder
    // filter lists exactly the notes its count reports.
    @Test
    fun homePreviewAssignsNotesToTheirFolderAncestors() {
        val scenario = sharedScenario("home-preview-items.json")
        val apiMock = scenario.getJSONArray("apiMocks").getJSONObject(0)
        val authorization = "fixture-home-preview-access"
        val case = JSONObject().put(
            "notes",
            JSONArray().put(
                JSONObject()
                    .put("authorization", authorization)
                    .put("status", apiMock.getInt("status"))
                    .put("body", apiMock.getJSONArray("response"))
            )
        )
        val loopback = NotesLoopback(case) {}
        servers.add(loopback)
        val access = AccessSnapshot(7L, authorization)
        val repository = DefaultNoteTitleRepository(Provider { loopback.service }, PreviewSession(access))

        val preview = (runBlocking { repository.loadPreview(access.generation) } as HomePreviewResult.Loaded).preview

        val membership = preview.notes.associate { it.title to it.folderIds }
        assertEquals(setOf("root"), membership["Direct"])
        assertEquals(setOf("nested", "root"), membership["Nested"])
        assertEquals(
            mapOf("root" to 2, "nested" to 1, "empty" to 0),
            preview.folders.associate { it.id to it.noteCount }
        )
    }

    @Test
    fun testHomePreviewCountsDeepDescendantsOnceAndTerminatesFolderCycles() {
        val scenario = sharedScenario("home-preview-items.json")
        val apiMock = scenario.getJSONArray("apiMocks").getJSONObject(0)
        val items = JSONArray(apiMock.getJSONArray("response").toString())
        val folderTemplate = (0 until items.length()).map(
            items::getJSONObject
        ).first { it.getString("type") == "folder" }
        val noteTemplate = (0 until items.length()).map(items::getJSONObject).first { it.getString("type") == "note" }
        items.put(JSONObject(folderTemplate.toString()).put("id", "deep").put("parentId", "nested").put("name", "Deep"))
        items.put(
            JSONObject(noteTemplate.toString()).put("id", "note-deep").put("parentId", "deep").put("name", "Deep note")
        )
        items.put(
            JSONObject(folderTemplate.toString()).put("id", "cycle-a").put("parentId", "cycle-b").put("name", "Cycle A")
        )
        items.put(
            JSONObject(folderTemplate.toString()).put("id", "cycle-b").put("parentId", "cycle-a").put("name", "Cycle B")
        )
        items.put(
            JSONObject(
                noteTemplate.toString()
            ).put("id", "cycle-note").put("parentId", "cycle-a").put("name", "Cycle note")
        )
        val authorization = "fixture-home-preview-recursion-access"
        val case = JSONObject().put(
            "notes",
            JSONArray().put(
                JSONObject().put(
                    "authorization",
                    authorization
                ).put("status", apiMock.getInt("status")).put("body", items)
            )
        )
        val loopback = NotesLoopback(case) {}
        servers.add(loopback)
        val access = AccessSnapshot(9L, authorization)
        val repository = DefaultNoteTitleRepository(Provider { loopback.service }, PreviewSession(access))

        val result = runBlocking { repository.loadPreview(access.generation) }

        assertTrue(result is HomePreviewResult.Loaded)
        val preview = (result as HomePreviewResult.Loaded).preview
        assertEquals(
            mapOf("root" to 3, "nested" to 2, "deep" to 1, "cycle-a" to 1, "cycle-b" to 1, "empty" to 0),
            preview.folders.associate { it.id to it.noteCount }
        )
        assertEquals(listOf("note-1", "note-2", "note-deep", "cycle-note"), preview.notes.map { it.id })
        assertEquals(1, loopback.receipts.size)
        assertEquals("/v1/items", loopback.receipts.single().path)
    }

    @Test
    fun homePreviewExtractsReadableBody() {
        val scenario = sharedScenario("home-preview-rich-content.json")
        val apiMock = scenario.getJSONArray("apiMocks").getJSONObject(0)
        val expectedNotes = scenario.getJSONObject("expected").getJSONObject("domain").getJSONArray("notes")
        val authorization = "fixture-home-preview-rich-content-access"
        val case = JSONObject().put(
            "notes",
            JSONArray().put(
                JSONObject()
                    .put("authorization", authorization)
                    .put("status", apiMock.getInt("status"))
                    .put("body", apiMock.getJSONArray("response"))
            )
        )
        val loopback = NotesLoopback(case) {}
        servers.add(loopback)
        val access = AccessSnapshot(8L, authorization)
        val repository = DefaultNoteTitleRepository(Provider { loopback.service }, PreviewSession(access))

        val result = runBlocking { repository.loadPreview(access.generation) }

        assertTrue(result is HomePreviewResult.Loaded)
        val actual = (result as HomePreviewResult.Loaded).preview.notes
        val expected = (0 until expectedNotes.length()).map { index ->
            val note = expectedNotes.getJSONObject(index)
            Triple(
                note.getString("id"),
                note.getString("title"),
                if (note.isNull("body")) null else note.getString("body")
            )
        }
        assertEquals(expected, actual.map { Triple(it.id, it.title, it.body) })
        assertEquals(1, loopback.receipts.size)
        assertEquals("GET", loopback.receipts.single().method)
        assertEquals("/v1/items", loopback.receipts.single().path)
        assertEquals(200, loopback.receipts.single().status)
    }

    // intent#SC-003
    @Test
    fun testAuthenticationPreserveRenewalCredentials() {
        val shared = sharedScenario("notes-authenticated-titles.json")
        val grants = sharedScenario("auth0-token-grants.json")
        assertTrue(shared.getJSONObject("cases").has("unauthorizedRecovered"))
        assertTrue(grants.getJSONObject("cases").has("authorizationCodeGrant"))
        val rotatedCase = notesCase("unauthorizedRecovered")
        val rotatedExpected = rotatedCase.getJSONObject("expected")
        val grant = seedFrom("authorizationCodeGrant")

        // Rotated refresh and ID tokens are persisted before the replayed request reaches the server.
        val renewer = ScriptedAuth0Renewer(ScriptedAuth0Renewer.fromScenario("rotated"))
        val rotated = Harness(rotatedCase, renewer, grant)
        runBlocking { rotated.session.restore() }
        val rotatedResult = runBlocking { rotated.titles.loadTitles(rotated.generation()) }
        assertTrue(rotatedResult is NoteTitleResult.Loaded)
        assertEquals(2, rotated.notes.receipts.size)
        assertEquals(401, rotated.notes.receipts[0].status)
        assertEquals(200, rotated.notes.receipts[1].status)
        assertEquals(1, renewer.calls.get())
        val persisted = rotatedExpected.getString("persistedRefreshTokenAfterRenewal")
        assertEquals(persisted, rotated.store.current?.refreshToken)
        assertEquals("fixture-id-rotated-account-one", rotated.store.current?.idToken)
        assertEquals(rotatedExpected.getString("persistedRefreshTokenAfterRenewal"), rotated.refreshAtArrival[1])

        // Omitted optional values keep the prior refresh and ID tokens.
        val omittedRenewer = ScriptedAuth0Renewer(ScriptedAuth0Renewer.fromScenario("omittedOptional"))
        val omitted = Harness(
            notesCase("unauthorizedRecovered", "omittedOptional"),
            omittedRenewer,
            seedFrom("authorizationCodeGrant")
        )
        runBlocking { omitted.session.restore() }
        val omittedResult = runBlocking { omitted.titles.loadTitles(omitted.generation()) }
        assertTrue(omittedResult is NoteTitleResult.Loaded)
        assertEquals("fixture-refresh-account-one", omitted.store.current?.refreshToken)
        assertEquals("fixture-id-account-one", omitted.store.current?.idToken)
        assertEquals("fixture-access-renewed-account-one", omitted.session.currentAccess()?.accessToken)
    }

    // intent#SC-003
    @Test
    fun testAuthenticationShareRenewalAcrossConcurrentRequests() {
        val shared = sharedScenario("notes-authenticated-titles.json")
        val grants = sharedScenario("auth0-token-grants.json")
        assertTrue(shared.getJSONObject("cases").has("concurrentUnauthorizedShareRenewal"))
        assertTrue(grants.getJSONObject("cases").has("authorizationCodeGrant"))
        val case = notesCase("concurrentUnauthorizedShareRenewal")
        lateinit var harness: Harness
        // The renewal waits until both original requests were rejected, so the two loads are truly concurrent.
        val renewer = ScriptedAuth0Renewer { refreshToken ->
            awaitUntil { harness.notes.receipts.count { it.status == 401 } >= 2 }
            ScriptedAuth0Renewer.fromScenario("rotated")(refreshToken)
        }
        harness = Harness(case, renewer, seedFrom("authorizationCodeGrant"))
        runBlocking { harness.session.restore() }
        val generation = harness.generation()

        val results = runBlocking {
            listOf(
                async(Dispatchers.IO) { harness.titles.loadTitles(generation) },
                async(Dispatchers.IO) { harness.titles.loadTitles(generation) }
            ).awaitAll()
        }

        assertTrue(results.all { it is NoteTitleResult.Loaded })
        assertEquals(1, renewer.calls.get())
        assertEquals(4, harness.notes.receipts.size)
        // Two originals and exactly one replay each: no request was retried a second time.
        assertEquals(2, harness.notes.receipts.count { it.status == 401 })
        assertEquals(2, harness.notes.receipts.count { it.status == 200 })
    }

    // intent#SC-003
    @Test
    fun testAuthenticationIgnoreStaleSessionResults() = runBlocking(Dispatchers.IO) {
        val shared = sharedScenario("notes-authenticated-titles.json")
        val grants = sharedScenario("auth0-token-grants.json")
        assertTrue(shared.getJSONObject("cases").has("staleSignOutDiscardsPendingLoad"))
        assertTrue(grants.getJSONObject("cases").has("authorizationCodeGrant"))
        val signOutCase = notesCase("staleSignOutDiscardsPendingLoad")
        val accountChangeCase = notesCase("staleAccountChangeDiscardsPendingLoad")
        assertEquals(false, signOutCase.getJSONObject("expected").getBoolean("staleResultApplied"))
        assertEquals(false, accountChangeCase.getJSONObject("expected").getBoolean("staleResultApplied"))

        // Sign-out while the earlier load is in flight: the late result cannot restore the signed-out session.
        val signOut = Harness(signOutCase, ScriptedAuth0Renewer(), seedFrom("authorizationCodeGrant"))
        signOut.session.restore()
        val pending = async { signOut.titles.loadTitles(signOut.generation()) }
        awaitUntil { signOut.notes.receipts.size >= 1 }
        assertEquals(SignOutResult.SUCCESS, signOut.session.signOut())
        signOut.notes.release()
        assertEquals(NoteTitleResult.SessionEnded, pending.await())
        assertEquals(SessionState.SignedOut(), signOut.session.state.value)
        assertEquals(1, signOut.notes.receipts.size)

        // Newer sign-in while the earlier load is in flight: the earlier result cannot retry under the newer account.
        val change = Harness(accountChangeCase, ScriptedAuth0Renewer(), seedFrom("authorizationCodeGrant"))
        change.gateway.loginBehavior = { seedFrom("secondAccountGrant") }
        change.session.restore()
        val earlier = async { change.titles.loadTitles(change.generation()) }
        awaitUntil { change.notes.receipts.size >= 1 }
        assertEquals(SignOutResult.SUCCESS, change.session.signOut())
        assertEquals(SignInResult.SUCCESS, change.session.signIn())
        change.notes.release()
        assertEquals(NoteTitleResult.SessionEnded, earlier.await())
        val newer = change.session.state.value as SessionState.SignedIn
        assertEquals(2L, newer.generation)
        assertEquals(AccountProfile("Second Account", "account.two@example.test"), newer.profile)

        val loaded = change.titles.loadTitles(change.generation())
        assertEquals(listOf("note_900"), (loaded as NoteTitleResult.Loaded).titles.map { it.id })
        assertEquals(2, change.notes.receipts.size)
        assertEquals(listOf("credential#1", "credential#2"), change.notes.receipts.map { it.credential })
        assertEquals(0, change.notes.receipts.count { it.status == 401 })
    }

    // intent#SC-003
    @Test
    fun testAuthenticationPreserveASessionDuringTemporaryFailure() {
        val shared = sharedScenario("notes-authenticated-titles.json")
        val grants = sharedScenario("auth0-token-grants.json")
        assertTrue(shared.getJSONObject("cases").has("renewalTemporaryFailure"))
        assertTrue(grants.getJSONObject("cases").has("authorizationCodeGrant"))
        val case = notesCase("renewalTemporaryFailure")
        val renewer = ScriptedAuth0Renewer(ScriptedAuth0Renewer.fromScenario("temporaryUnavailable503"))
        val harness = Harness(case, renewer, seedFrom("authorizationCodeGrant"))
        runBlocking { harness.session.restore() }
        val generation = harness.generation()

        val result = runBlocking { harness.titles.loadTitles(generation) }

        assertEquals(NoteTitleResult.Failed, result)
        assertEquals(1, harness.notes.receipts.size)
        assertEquals(1, renewer.calls.get())
        // The session stays signed in with its credentials, available for later recovery.
        val expectedProfile = AccountProfile("Test Account", "account.one@example.test")
        assertEquals(SessionState.SignedIn(generation, expectedProfile), harness.session.state.value)
        assertEquals("fixture-refresh-account-one", harness.store.current?.refreshToken)
        assertEquals("fixture-access-account-one", harness.session.currentAccess()?.accessToken)
        assertEquals("fixture-id-account-one", harness.store.current?.idToken)
    }
}
