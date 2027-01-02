package com.example.notesapp

import java.net.InetAddress
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.rules.ExternalResource

private const val REQUEST_SECONDS = 60L

/** One request the browser made, by method and path only. */
data class PageRequest(val method: String, val path: String)

/** A page served on the device's loopback address, for the system browser to ask for. */
class LoopbackPageRule : ExternalResource() {
    private val receipts = LinkedBlockingQueue<PageRequest>()
    private val server = MockWebServer()

    val baseAddress: String get() = "http://127.0.0.1:${server.port}"

    override fun before() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                receipts.add(PageRequest(request.method.orEmpty(), request.path.orEmpty()))
                return MockResponse().setHeader("Content-Type", "text/html").setBody("<title>Fixture</title>")
            }
        }
        server.start(InetAddress.getByName("127.0.0.1"), 0)
    }

    override fun after() {
        server.shutdown()
    }

    /** The next request, failing the test when the browser makes none. */
    fun takeRequest(): PageRequest = receipts.poll(REQUEST_SECONDS, TimeUnit.SECONDS)
        ?: throw AssertionError("The browser asked for nothing within $REQUEST_SECONDS seconds")
}
