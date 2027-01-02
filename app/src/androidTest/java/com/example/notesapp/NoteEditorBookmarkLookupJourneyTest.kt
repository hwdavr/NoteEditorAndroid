package com.example.notesapp

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.example.notesapp.auth.Auth0Scenarios
import com.example.notesapp.auth.InitialAccount
import com.example.notesapp.auth.SessionStorage
import dagger.hilt.android.testing.HiltAndroidTest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import okhttp3.mockwebserver.MockResponse
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private const val WAIT_MILLIS = 20_000L
private const val HOLD_MILLIS = 2_000L
private const val ADDRESS = "https://$PAGE_HOST/a"

// Page details in the shipped app: looked up on Save over TLS, shown while waiting and kept with the note.
@HiltAndroidTest
@OptIn(ExperimentalTestApi::class)
class NoteEditorBookmarkLookupJourneyTest : SheetKeyboardScreens() {
    @get:Rule(order = 2)
    val page = PageSiteRule()

    // TC-US-2-PLATFORM. web-bookmarks#AC-013 web-bookmarks#AC-027 web-bookmarks#AC-030 intent#SC-003
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun theLookedUpDetailsStayWithTheNoteAfterItIsReopened() {
        val case = Auth0Scenarios.load("web-bookmarks-responses.json").getJSONArray("cases").getJSONObject(0)
        val exchange = case.getJSONArray("exchanges").getJSONObject(0)
        val expected = case.getJSONObject("expected")
        page.answer = {
            MockResponse().setHeader("Content-Type", "text/html; charset=utf-8").setBody(exchange.getString("body"))
        }
        compose.openGroceries()
        compose.addBookmark(case.getString("address"))

        assertCard(expected)
        val description = expected.getString("description")
        compose.waitUntil(WAIT_MILLIS) { savedBookmark()?.optString("description") == description }
        compose.onNodeWithTag("editor_back").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("notes_title_card"), WAIT_MILLIS)
        compose.openGroceries()
        compose.waitUntilAtLeastOneExists(hasTestTag("bookmark_block"), WAIT_MILLIS)
        assertCard(expected)

        val request = page.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/a", request.path)
        listOf("Authorization", "Cookie", "Proxy-Authorization", "Referer").forEach {
            assertNull(it, request.getHeader(it))
        }
        assertFalse(request.headers.toString(), request.headers.toString().contains("Groceries"))
        assertEquals(0, request.bodySize)
        // Reopening the note fetched nothing.
        assertEquals(1, page.requestCount)
    }

    // TC-US-2-11. web-bookmarks#AC-031 state:bookmark-preview
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun theAddressSheetShowsProgressUntilThePageAnswers() {
        val answer = CountDownLatch(1)
        page.answer = {
            answer.await(HOLD_MILLIS, TimeUnit.MILLISECONDS)
            MockResponse().setHeader("Content-Type", "text/html").setBody("<head><title>Field notes</title></head>")
        }
        compose.openGroceries()
        compose.openAddressSheet()
        compose.onNodeWithTag("bookmark_address").performTextInput(ADDRESS)
        compose.waitUntil(WAIT_MILLIS) { keyboardShown() }

        compose.onNodeWithTag("bookmark_save").performClick()

        compose.waitUntilAtLeastOneExists(hasTestTag("bookmark_preview_progress"), WAIT_MILLIS)
        compose.onNodeWithTag("bookmark_preview_progress").assertIsDisplayed()
        compose.onNodeWithTag("bookmark_save").assertIsNotEnabled()
        compose.onNodeWithTag("bookmark_cancel").assertIsEnabled()
        assertTrue("a block appeared during the wait", gone("bookmark_block"))
        assertNull("the note was sent during the wait", savedBookmark())
        answer.countDown()

        compose.waitUntilAtLeastOneExists(hasTestTag("bookmark_block"), WAIT_MILLIS)
        compose.onNodeWithTag("bookmark_title", useUnmergedTree = true).assertTextEquals("Field notes")
        compose.waitUntil(WAIT_MILLIS) { gone("bookmark_address_sheet") && !keyboardShown() }
        compose.waitUntil(WAIT_MILLIS) { savedBookmark() != null }
    }

    private fun assertCard(expected: JSONObject) {
        compose.onNodeWithTag("bookmark_title", useUnmergedTree = true).assertTextEquals(expected.getString("title"))
        compose.onNodeWithTag("bookmark_description", useUnmergedTree = true)
            .assertTextEquals(expected.getString("description"))
        compose.onNodeWithTag("bookmark_saved_address", useUnmergedTree = true).assertTextEquals(ADDRESS)
    }

    private fun gone(tag: String) = compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isEmpty()

    // The bookmark block of the last save the Notes service received.
    private fun savedBookmark(): JSONObject? {
        val sent = notes.changes().lastOrNull()?.second ?: return null
        val blocks = JSONObject(JSONObject(sent).getString("content")).getJSONArray("blocks")
        return (0 until blocks.length()).map(blocks::getJSONObject)
            .firstOrNull { it.getString("type") == "web_bookmark" }
    }
}
