package com.example.notesapp

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.example.notesapp.auth.Auth0Scenarios
import com.example.notesapp.data.notes.page.OkHttpPageDetailsLookup
import com.example.notesapp.domain.notes.editor.bookmark.PageDetails
import com.example.notesapp.domain.notes.editor.bookmark.PageDetailsLookup
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import java.net.InetSocketAddress
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test

private const val ADDRESS = "https://$PAGE_HOST/a"
private const val PAGE = "<!doctype html><html><head><title>Field notes</title></head><body></body></html>"

// The running app's own page lookup on the device's TLS stack, connected to an address it checked.
@HiltAndroidTest
class PageLookupTlsPlatformTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val page = PageSiteRule()

    @get:Rule(order = 2)
    val compose = createAndroidComposeRule<MainActivity>()

    @Inject lateinit var lookup: PageDetailsLookup

    @Before
    fun setUp() {
        hiltRule.inject()
        page.answer = { MockResponse().setHeader("Content-Type", "text/html").setBody(PAGE) }
    }

    private fun lookUp(): PageDetails? = runBlocking { lookup.lookup(ADDRESS) }

    private fun assertRefused() {
        assertNull(lookUp())
        assertEquals("no request may be sent over a refused certificate", 0, page.requestCount)
        // The refusal happened in TLS, after connecting to the checked address.
        assertEquals(listOf(InetSocketAddress(PAGE_ADDRESS, 443)), testPageNetwork.connected.distinct())
        // Only the certificate was wrong: with a good one the same route answers.
        page.serve()
        // A client of its own takes up the trust served now; the app's keeps what it was first built with.
        val control = runBlocking { OkHttpPageDetailsLookup(testPageNetwork).lookup(ADDRESS) }
        assertEquals(PageDetails("Field notes", null), control)
    }

    // web-bookmarks#AC-013
    @Test
    fun aPageIsFetchedFromTheCheckedAddressUnderItsHostName() {
        val case = Auth0Scenarios.load("web-bookmarks-responses.json").getJSONArray("cases").getJSONObject(0)
        val body = case.getJSONArray("exchanges").getJSONObject(0).getString("body")
        val expected = case.getJSONObject("expected")
        page.answer = { MockResponse().setHeader("Content-Type", "text/html").setBody(body) }

        assertEquals(PageDetails(expected.getString("title"), expected.getString("description")), lookUp())

        assertEquals(listOf(InetSocketAddress(PAGE_ADDRESS, 443)), testPageNetwork.connected.toList())
        val request = page.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/a", request.path)
        assertEquals(PAGE_HOST, request.getHeader("Host"))
    }

    // A refused certificate: no request leaves the app.
    @Test
    fun aCertificateForAnotherHostIsRefused() {
        page.serve(pageCertificate("other.example", page.authority))
        assertRefused()
    }

    @Test
    fun anExpiredCertificateIsRefused() {
        page.serve(pageCertificate(PAGE_HOST, page.authority, expired = true))
        assertRefused()
    }

    @Test
    fun aCertificateFromAnUnknownAuthorityIsRefused() {
        page.serve(pageCertificate(PAGE_HOST, testAuthority()))
        assertRefused()
    }

    @Test
    fun theSystemsOwnChecksRefuseACertificateItDoesNotTrust() {
        page.serve(tls = null)
        assertRefused()
    }
}
