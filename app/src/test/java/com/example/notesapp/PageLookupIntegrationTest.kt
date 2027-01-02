package com.example.notesapp

import com.example.notesapp.data.notes.page.OkHttpPageDetailsLookup
import com.example.notesapp.domain.notes.editor.bookmark.HostKind
import com.example.notesapp.domain.notes.editor.bookmark.addressLiteral
import com.example.notesapp.domain.notes.editor.bookmark.hostKind
import com.example.notesapp.domain.notes.editor.bookmark.isPublicAddress
import com.example.notesapp.domain.notes.usecase.LookUpBookmarkDetailsUseCase
import java.net.InetSocketAddress
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.Protocol
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog

private const val HEAD = "<head>"
private const val BODY = "<body>"

private fun JSONArray.objects() = (0 until length()).map(::getJSONObject)

private fun JSONArray.strings() = (0 until length()).map(::getString)

private fun JSONObject.resolutions(): Map<String, List<String>> = getJSONObject("resolves").let { hosts ->
    hosts.keys().asSequence().associateWith { hosts.getJSONArray(it).strings() }
}

// The shipped page client over real TLS to a loopback server, on the vectors both platforms share.
@RunWith(RobolectricTestRunner::class)
class PageLookupIntegrationTest {
    private val certificates = PageCertificates()
    private val server = MockWebServer()
    private val requests = CopyOnWriteArrayList<RecordedRequest>()

    @Volatile private var exchanges: Map<String, JSONObject> = emptyMap()

    @Before
    fun setUp() {
        ShadowLog.clear()
        server.protocols = listOf(Protocol.HTTP_1_1)
        server.useHttps(certificates.server.sslSocketFactory(), false)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests.add(request)
                return exchanges[urlOf(request)]?.let(::respond) ?: MockResponse().setResponseCode(599)
            }
        }
        server.start()
    }

    @After
    fun tearDown() = server.shutdown()

    private fun urlOf(request: RecordedRequest) = "https://${request.getHeader("Host")}${request.path}"

    private fun respond(exchange: JSONObject): MockResponse {
        var body = exchange.getString("body")
        if (exchange.has("padding")) {
            body = body.replace(HEAD, "$HEAD<!--${"x".repeat(exchange.getInt("padding"))}-->")
        }
        if (exchange.has("bodyPadding")) {
            body = body.replace(BODY, BODY + "x".repeat(exchange.getInt("bodyPadding")))
        }
        val response = MockResponse().setResponseCode(exchange.getInt("status")).setBody(body)
        val headers = exchange.getJSONObject("headers")
        headers.keys().forEach { response.addHeader(it, headers.getString(it)) }
        if (exchange.has("delayMs")) response.setHeadersDelay(exchange.getLong("delayMs"), TimeUnit.MILLISECONDS)
        return response
    }

    private fun network(resolves: Map<String, List<String>>, port: Int = server.port) =
        LoopbackPageNetwork(resolves, port, certificates.tls)

    private fun saved(network: LoopbackPageNetwork, address: String) = runBlocking {
        LookUpBookmarkDetailsUseCase(OkHttpPageDetailsLookup(network))(address)
    }

    private fun run(case: JSONObject): LoopbackPageNetwork {
        val name = case.getString("name")
        exchanges = case.getJSONArray("exchanges").objects().associateBy { it.getString("url") }
        requests.clear()
        val network = network(case.resolutions())
        val details = saved(network, case.getString("address"))
        val expected = case.getJSONObject("expected")

        assertEquals(name, expected.getJSONArray("requested").strings(), requests.map(::urlOf))
        assertEquals(name, expected.getString("title"), details.title)
        assertEquals(name, expected.getString("description"), details.description)
        assertTrue(name, network.connected.all { it.port == 443 })
        return network
    }

    // web-bookmarks#AC-014
    @Test
    fun theDestinationRuleAnswersTheSharedAddressesAndHosts() {
        val vectors = sharedScenario("web-bookmarks-destinations.json")
        vectors.getJSONArray("addresses").objects().forEach {
            val address = it.getString("address")
            assertEquals(address, it.getBoolean("public"), isPublicAddress(checkNotNull(addressLiteral(address))))
        }
        vectors.getJSONArray("unrecognized").strings().forEach { assertNull(it, addressLiteral(it)) }
        vectors.getJSONArray("hosts").objects().forEach {
            val kind = when (it.getString("result")) {
                "resolve" -> HostKind.NAME
                "literal" -> HostKind.LITERAL
                else -> HostKind.NEVER
            }
            assertEquals(it.getString("host"), kind, hostKind(it.getString("host")))
        }
    }

    // web-bookmarks#AC-014
    @Test
    fun noRequestReachesAnHttpNonPublicOrUnverifiedDestination() {
        val vectors = sharedScenario("web-bookmarks-destinations.json")
        exchanges = emptyMap()
        vectors.getJSONArray("resolutions").objects().forEach {
            val name = it.getString("name")
            requests.clear()
            val network = network(mapOf("guide.example" to it.getJSONArray("resolved").strings()))
            saved(network, "https://guide.example/a")

            assertEquals(name, if (it.getBoolean("eligible")) 1 else 0, requests.size)
            assertEquals(name, it.getBoolean("eligible"), network.connected.isNotEmpty())
        }
        val refused = vectors.getJSONArray("hosts").objects().filter { it.getString("result") == "never" }
            .map { "https://${it.getString("host")}/a" } +
            vectors.getJSONArray("addresses").objects()
                .filterNot { it.getBoolean("public") || '%' in it.getString("address") }
                .map { it.getString("address") }
                .map { if (':' in it) "https://[$it]/a" else "https://$it/a" } +
            "http://guide.example/a"
        requests.clear()
        refused.forEach { address ->
            val network = network(mapOf("guide.example" to listOf("8.8.8.8")))
            saved(network, address)
            assertEquals(address, emptyList<InetSocketAddress>(), network.connected.toList())
        }
        assertTrue(requests.isEmpty())
    }

    // web-bookmarks#AC-013 web-bookmarks#AC-015 web-bookmarks#AC-016
    @Test
    fun everySharedResponseEndsInItsDetailsAndRequests() {
        val cases = sharedScenario("web-bookmarks-responses.json").getJSONArray("cases").objects()
        assertTrue(cases.isNotEmpty())

        cases.forEach(::run)
    }

    // The same on answers a well-behaved server library cannot send.
    @Test
    fun answersThatAreNotWellFormedHttpNeverFailTheSave() {
        val cases = sharedScenario("web-bookmarks-responses.json").getJSONArray("wire").objects()
        assertTrue(cases.isNotEmpty())
        cases.forEach { case ->
            val bytes = Base64.getDecoder().decode(case.getString("responseBase64"))
            RawPageServer(certificates, bytes).use { raw ->
                val network = network(mapOf("guide.example" to listOf("8.8.8.8")), raw.port)
                val details = saved(network, "https://guide.example/a")
                val expected = case.getJSONObject("expected")
                assertEquals(case.getString("name"), expected.getString("title"), details.title)
                assertEquals(case.getString("name"), expected.getString("description"), details.description)
            }
        }
    }

    // web-bookmarks#AC-016
    @Test
    fun aRedirectToAnIneligibleDestinationIsNotRequested() {
        val cases = sharedScenario("web-bookmarks-responses.json").getJSONArray("cases").objects()
            .filter { it.getString("name").endsWith("is not requested") }
        assertTrue(cases.size >= 5)

        cases.forEach { case ->
            val network = run(case)
            assertEquals(case.getString("name"), 1, network.connected.size)
        }
    }

    // web-bookmarks#AC-030
    @Test
    fun requestsCarryOnlyTheAddressAndDiagnosticsHoldNothingOfIt() {
        val vectors = sharedScenario("web-bookmarks-responses.json")
        val rules = vectors.getJSONObject("request")
        val case = vectors.getJSONArray("cases").objects()
            .single { it.getString("name") == "a cookie set by a redirect is not sent back" }

        run(case)

        assertEquals(2, requests.size)
        requests.forEach { request ->
            assertEquals(rules.getString("method"), request.method)
            rules.getJSONArray("forbiddenHeaders").strings().forEach { assertNull(it, request.getHeader(it)) }
            assertEquals("NotesApp", request.getHeader("User-Agent"))
            assertEquals(0, request.bodySize)
            assertEquals(
                setOf("host", "user-agent", "accept", "accept-encoding", "connection"),
                request.headers.names().map { it.lowercase() }.toSet()
            )
        }
        val diagnostics = ShadowLog.getLogs().joinToString("\n") { "${it.tag} ${it.msg} ${it.throwable}" }
        assertTrue(diagnostics.contains("Page lookup: FOUND"))
        listOf("guide.example", "Field notes", "observations", "session=1").forEach {
            assertFalse(it, diagnostics.contains(it, ignoreCase = true))
        }
    }
}
