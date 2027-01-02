package com.example.notesapp

import com.example.notesapp.data.notes.page.PageNetwork
import com.example.notesapp.data.notes.page.PageTls
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketAddress
import java.net.UnknownHostException
import java.util.concurrent.CopyOnWriteArrayList
import javax.net.SocketFactory
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlin.concurrent.thread
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate

// Loopback doubles for page lookups: reserved hosts resolve to what a test names and every connection is carried to
// a local TLS server, so the shipped address and destination rules run unchanged.

internal val PAGE_HOSTS = listOf("guide.example", "other.example", "inside.example")

internal class PageCertificates {
    private val authority = HeldCertificate.Builder().certificateAuthority(0).build()
    private val served = HeldCertificate.Builder().signedBy(authority)
        .apply { PAGE_HOSTS.forEach(::addSubjectAlternativeName) }.build()

    val server = HandshakeCertificates.Builder().heldCertificate(served).build()

    val tls: PageTls = HandshakeCertificates.Builder().addTrustedCertificate(authority.certificate).build()
        .let { PageTls(it.sslSocketFactory(), it.trustManager) }
}

internal class LoopbackPageNetwork(
    private val hosts: Map<String, List<String>>,
    private val serverPort: Int,
    override val tls: PageTls?
) : PageNetwork {
    val resolved = CopyOnWriteArrayList<String>()
    val connected = CopyOnWriteArrayList<InetSocketAddress>()

    override fun resolve(host: String): List<InetAddress> {
        resolved.add(host)
        return hosts[host]?.map(InetAddress::getByName) ?: throw UnknownHostException()
    }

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
}

/** A TLS server that answers every request with exactly [response], well formed or not, and closes. */
internal class RawPageServer(certificates: PageCertificates, private val response: ByteArray) : AutoCloseable {
    private val socket = certificates.server.sslContext().serverSocketFactory
        .createServerSocket(0, 1, InetAddress.getByName("127.0.0.1")) as SSLServerSocket

    val port: Int get() = socket.localPort

    init {
        thread(isDaemon = true) {
            while (!socket.isClosed) {
                runCatching { answer(socket.accept() as SSLSocket) }
            }
        }
    }

    private fun answer(connection: SSLSocket) = connection.use {
        val request = it.inputStream.bufferedReader()
        while (!request.readLine().isNullOrEmpty()) continue
        it.outputStream.write(response)
        it.outputStream.flush()
    }

    override fun close() = socket.close()
}
