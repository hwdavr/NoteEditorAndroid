package com.example.notesapp

import com.example.notesapp.domain.notes.editor.bookmark.bookmarkAddress
import com.example.notesapp.domain.notes.editor.bookmark.bookmarkHost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

// TC-US-1-01: the one address rule, on the vectors both platforms share.
@RunWith(RobolectricTestRunner::class)
class BookmarkAddressTest {
    private fun addresses(file: String) = sharedScenario(file).getJSONObject("addresses")

    // web-bookmarks#AC-001
    @Test
    fun anAcceptedAddressIsSavedWithoutItsSurroundingSpace() {
        val cases = addresses("web-bookmarks.json").getJSONArray("accepted")
        assertTrue(cases.length() > 0)
        for (index in 0 until cases.length()) {
            val case = cases.getJSONObject(index)
            val input = case.getString("input")
            assertEquals(input, case.getString("saved"), bookmarkAddress(input))
        }
    }

    // web-bookmarks#AC-002 web-bookmarks#AC-028
    @Test
    fun aRejectedAddressCanNeitherBeSavedNorOpened() {
        val cases = addresses("web-bookmarks.json").getJSONArray("rejected")
        assertTrue(cases.length() > 0)
        for (index in 0 until cases.length()) {
            val input = cases.getString(index)
            assertNull(input, bookmarkAddress(input))
        }
    }

    // web-bookmarks#AC-001
    @Test
    fun theTitleBeforeDetailsAreLookedUpIsTheHost() {
        assertEquals("example.com", bookmarkHost("https://example.com:8443/path?q=1"))
        assertEquals("127.0.0.1", bookmarkHost("http://127.0.0.1:8080/notes"))
    }
}
