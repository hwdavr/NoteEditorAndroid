package com.example.notesapp.data.notes.page

import java.net.InetAddress
import javax.inject.Inject
import javax.net.SocketFactory
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.X509TrustManager

/** How a page lookup reaches the network. It decides where bytes go, never which destinations are allowed. */
interface PageNetwork {
    /** Every address of [host]; throws when there is none. */
    fun resolve(host: String): List<InetAddress>

    val sockets: SocketFactory

    /** Certificate checks other than the system's; null for the system's. */
    val tls: PageTls?
}

class PageTls(val sockets: SSLSocketFactory, val trust: X509TrustManager)

/** The device's resolver, sockets and certificate checks. */
class SystemPageNetwork @Inject constructor() : PageNetwork {
    override fun resolve(host: String): List<InetAddress> = InetAddress.getAllByName(host).toList()

    override val sockets: SocketFactory get() = SocketFactory.getDefault()

    override val tls: PageTls? = null
}
