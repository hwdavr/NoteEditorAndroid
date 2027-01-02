package com.example.notesapp.data.notes.page

import android.util.Log
import com.example.notesapp.domain.notes.editor.bookmark.HostKind
import com.example.notesapp.domain.notes.editor.bookmark.PAGE_DEADLINE_MILLIS
import com.example.notesapp.domain.notes.editor.bookmark.PageDetails
import com.example.notesapp.domain.notes.editor.bookmark.PageDetailsLookup
import com.example.notesapp.domain.notes.editor.bookmark.addressLiteral
import com.example.notesapp.domain.notes.editor.bookmark.bookmarkAddress
import com.example.notesapp.domain.notes.editor.bookmark.hostKind
import com.example.notesapp.domain.notes.editor.bookmark.isPublicAddress
import java.io.IOException
import java.net.InetAddress
import java.net.Proxy
import java.net.UnknownHostException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Authenticator
import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionPool
import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.Buffer

private const val TAG = "NotesApp/PageLookup"
private const val CLIENT_NAME = "NotesApp"
private const val MAX_REDIRECTS = 5
private const val MAX_BYTES = 512L * 1024
private const val CHUNK_BYTES = 8L * 1024
private val REDIRECTS = setOf(301, 302, 303, 307, 308)
private val HTML_TYPES = setOf("text/html", "application/xhtml+xml")
private val SCHEME = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:.*")

private sealed interface Answer {
    data class Redirect(val location: String) : Answer
    data class Page(val details: PageDetails) : Answer
}

// What a lookup came to, and all that is ever logged about one: no address, host, page text or error message.
private enum class Outcome { FOUND, NOT_ELIGIBLE, NO_DETAILS, UNUSABLE_REDIRECT, TOO_MANY_REDIRECTS, ABANDONED }

private class Ending(val outcome: Outcome, val details: PageDetails? = null)

/**
 * Fetches a page's details over HTTPS from an address checked to be public (web-bookmarks#AC-014, AC-016). The
 * client connects only to what its resolver returns, which is only what was checked, for the first request and for
 * every redirect. It has no proxy, cookies, cache, credentials or automatic redirects, and shares nothing with the
 * Notes API client (AC-030).
 */
@Singleton
class OkHttpPageDetailsLookup @Inject constructor(private val network: PageNetwork) : PageDetailsLookup {
    private val resolver: ExecutorService = Executors.newCachedThreadPool { work ->
        Thread(work, "page-resolver").apply { isDaemon = true }
    }

    private val client: OkHttpClient by lazy {
        val builder = OkHttpClient.Builder()
            .proxy(Proxy.NO_PROXY)
            .followRedirects(false)
            .followSslRedirects(false)
            .cookieJar(CookieJar.NO_COOKIES)
            .cache(null)
            .authenticator(Authenticator.NONE)
            .socketFactory(network.sockets)
            .connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS))
            .callTimeout(PAGE_DEADLINE_MILLIS, TimeUnit.MILLISECONDS)
        network.tls?.let { builder.sslSocketFactory(it.sockets, it.trust) }
        builder.build()
    }

    override suspend fun lookup(address: String): PageDetails? {
        val start = bookmarkAddress(address)?.toHttpUrlOrNull()
        val ending = if (start == null) Ending(Outcome.NOT_ELIGIBLE) else follow(start, 0)
        log(ending.outcome)
        return ending.details
    }

    private suspend fun follow(url: HttpUrl, redirects: Int): Ending {
        val checked = checkedAddresses(url) ?: return Ending(Outcome.NOT_ELIGIBLE)
        return when (val answer = get(url, checked)) {
            null -> Ending(Outcome.NO_DETAILS)
            is Answer.Page -> Ending(Outcome.FOUND, answer.details)
            is Answer.Redirect -> redirect(target(url, answer.location), redirects + 1)
        }
    }

    private suspend fun redirect(next: HttpUrl?, count: Int): Ending = when {
        count > MAX_REDIRECTS -> Ending(Outcome.TOO_MANY_REDIRECTS)
        next == null -> Ending(Outcome.UNUSABLE_REDIRECT)
        else -> follow(next, count)
    }

    private fun log(outcome: Outcome) {
        Log.i(TAG, "Page lookup: $outcome")
    }

    // A redirect's address, held to the same rule as a saved one.
    private fun target(from: HttpUrl, location: String): HttpUrl? {
        if (SCHEME.matches(location) && bookmarkAddress(location) == null) return null
        return from.resolve(location)?.takeIf { bookmarkAddress(it.toString()) != null }
    }

    // The addresses that may be connected to for this URL, or null when it must not be requested.
    private suspend fun checkedAddresses(url: HttpUrl): List<InetAddress>? {
        if (!url.isHttps) return null
        val addresses = when (hostKind(url.host)) {
            HostKind.NEVER -> emptyList()
            HostKind.LITERAL -> listOfNotNull(addressLiteral(url.host)?.let(InetAddress::getByAddress))
            HostKind.NAME -> resolve(url.host)
        }
        return addresses.takeIf { found -> found.isNotEmpty() && found.all { isPublicAddress(it.address) } }
    }

    // A resolver that does not answer cannot be interrupted, so it is left behind when the lookup is over.
    private suspend fun resolve(host: String): List<InetAddress> = suspendCancellableCoroutine { waiting ->
        waiting.invokeOnCancellation { log(Outcome.ABANDONED) }
        resolver.execute { waiting.resume(runCatching { network.resolve(host) }.getOrDefault(emptyList())) }
    }

    private suspend fun get(url: HttpUrl, checked: List<InetAddress>): Answer? {
        val pinned = object : Dns {
            override fun lookup(hostname: String): List<InetAddress> =
                if (hostname == url.host) checked else throw UnknownHostException()
        }
        val request = Request.Builder().url(url)
            .header("User-Agent", CLIENT_NAME)
            .header("Accept", "text/html")
            .header("Accept-Encoding", "identity")
            .build()
        val call = client.newBuilder().dns(pinned).build().newCall(request)
        return suspendCancellableCoroutine { waiting ->
            waiting.invokeOnCancellation {
                log(Outcome.ABANDONED)
                call.cancel()
            }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = waiting.resume(null)

                // Whatever a server sends, reading it ends in an answer or in none.
                override fun onResponse(call: Call, response: Response) =
                    waiting.resume(runCatching { response.use(::read) }.getOrNull())
            })
        }
    }

    private fun read(response: Response): Answer? {
        if (response.code in REDIRECTS) return response.header("Location")?.let(Answer::Redirect)
        val body = response.body ?: return null
        val type = body.contentType()
        if (!response.isSuccessful || type == null || "${type.type}/${type.subtype}" !in HTML_TYPES) return null
        val charset = type.charset() ?: Charsets.UTF_8
        val source = body.source()
        val bytes = Buffer()
        while (true) {
            val more = bytes.size < MAX_BYTES && source.read(bytes, minOf(CHUNK_BYTES, MAX_BYTES - bytes.size)) >= 0
            val head = readPageHead(bytes.snapshot().string(charset))
            if (head.ended || !more) return Answer.Page(head.details)
        }
    }
}
