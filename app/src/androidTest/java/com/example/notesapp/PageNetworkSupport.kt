package com.example.notesapp

import com.example.notesapp.data.notes.page.PageNetwork
import com.example.notesapp.data.notes.page.PageTls
import com.example.notesapp.di.PageNetworkModule
import dagger.Module
import dagger.Provides
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketAddress
import java.net.UnknownHostException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory
import okhttp3.Protocol
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.rules.ExternalResource

// Test-only composition for page lookups: reserved hosts resolve to the addresses a test names, and every connection
// is carried to a loopback TLS server. The shipped address and destination rules run unchanged. Nothing here is
// compiled into the shipping app.

/**
 * Resolves only the [hosts] a test names, so no instrumented test reaches a live site, and sends each connection to
 * [serverPort] on the loopback address. [connected] keeps the addresses the client asked to connect to.
 */
class LoopbackPageNetwork : PageNetwork {
    @Volatile var hosts: Map<String, List<String>> = emptyMap()

    @Volatile var serverPort = 0

    @Volatile override var tls: PageTls? = null

    val connected = CopyOnWriteArrayList<InetSocketAddress>()

    override fun resolve(host: String): List<InetAddress> =
        hosts[host]?.map(InetAddress::getByName) ?: throw UnknownHostException()

    override val sockets: SocketFactory = object : SocketFactory() {
        override fun createSocket(): Socket = object : Socket() {
            override fun connect(endpoint: SocketAddress, timeout: Int) {
                connected.add(endpoint as InetSocketAddress)
                super.connect(InetSocketAddress(InetAddress.getByName("127.0.0.1"), serverPort), timeout)
            }
        }

        override fun createSocket(host: String, port: Int): Socket = throw UnsupportedOperationException()

        override fun createSocket(host: String, port: Int, local: InetAddress, localPort: Int): Socket =
            throw UnsupportedOperationException()

        override fun createSocket(host: InetAddress, port: Int): Socket = throw UnsupportedOperationException()

        override fun createSocket(host: InetAddress, port: Int, local: InetAddress, localPort: Int): Socket =
            throw UnsupportedOperationException()
    }

    fun reset() {
        hosts = emptyMap()
        serverPort = 0
        tls = null
        connected.clear()
    }
}

/** The network of the app under test. */
val testPageNetwork = LoopbackPageNetwork()

@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [PageNetworkModule::class])
object TestPageNetworkModule {
    @Provides
    fun providePageNetwork(): PageNetwork = testPageNetwork
}

const val PAGE_HOST = "guide.example"
const val PAGE_ADDRESS = "8.8.8.8"
private const val DAY_MILLIS = 86_400_000L

/** The certificate authority a test's app is told to trust. */
fun testAuthority(): HeldCertificate = HeldCertificate.Builder().certificateAuthority(0).build()

fun pageCertificate(host: String, authority: HeldCertificate?, expired: Boolean = false): HeldCertificate {
    val builder = HeldCertificate.Builder().addSubjectAlternativeName(host)
    authority?.let(builder::signedBy)
    val now = System.currentTimeMillis()
    if (expired) builder.validityInterval(now - 2 * DAY_MILLIS, now - DAY_MILLIS)
    return builder.build()
}

fun trusting(authority: HeldCertificate): PageTls {
    val trusted = HandshakeCertificates.Builder().addTrustedCertificate(authority.certificate).build()
    return PageTls(trusted.sslSocketFactory(), trusted.trustManager)
}

private const val REQUEST_SECONDS = 20L

/**
 * A page for one reserved host, served over TLS to the app under test. Before a test serves anything else, the host's
 * certificate is from an authority the app is told to trust and the page answers 404.
 */
class PageSiteRule : ExternalResource() {
    val authority = testAuthority()
    private val receipts = LinkedBlockingQueue<RecordedRequest>()
    private var started: MockWebServer? = null

    /** What the page answers for a path with its query. */
    @Volatile var answer: (String) -> MockResponse = { MockResponse().setResponseCode(404) }

    /** How many requests reached the current server. */
    val requestCount: Int get() = started?.requestCount ?: 0

    override fun before() {
        testPageNetwork.reset()
        serve()
    }

    override fun after() {
        testPageNetwork.reset()
        started?.shutdown()
    }

    /** Serves with [certificate] from here on; the app trusts [tls], or only what the system does when it is null. */
    fun serve(
        certificate: HeldCertificate = pageCertificate(PAGE_HOST, authority),
        tls: PageTls? = trusting(authority)
    ) {
        started?.shutdown()
        val served = HandshakeCertificates.Builder().heldCertificate(certificate).build()
        val server = MockWebServer()
        server.protocols = listOf(Protocol.HTTP_1_1)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                receipts.add(request)
                return answer(request.path.orEmpty())
            }
        }
        server.useHttps(served.sslSocketFactory(), false)
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        started = server
        testPageNetwork.hosts = mapOf(PAGE_HOST to listOf(PAGE_ADDRESS))
        testPageNetwork.serverPort = server.port
        testPageNetwork.tls = tls
    }

    /** The next request, failing the test when none is made. */
    fun takeRequest(): RecordedRequest = receipts.poll(REQUEST_SECONDS, TimeUnit.SECONDS)
        ?: throw AssertionError("The page was asked for nothing within $REQUEST_SECONDS seconds")
}
