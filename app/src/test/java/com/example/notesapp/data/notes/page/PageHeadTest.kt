package com.example.notesapp.data.notes.page

import com.example.notesapp.sharedScenario
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

// The page reader on the vectors both platforms share.
@RunWith(RobolectricTestRunner::class)
class PageHeadTest {
    // web-bookmarks#AC-003
    @Test
    fun titlesAndDescriptionsAreReadAsTheSharedCasesSay() {
        val cases = sharedScenario("web-bookmarks-page-details.json").getJSONArray("cases")
        assertTrue(cases.length() > 0)
        (0 until cases.length()).map(cases::getJSONObject).forEach { case ->
            val details = readPageHead(case.getString("html")).details
            val name = case.getString("name")
            assertEquals(name, case.textOrNull("title"), details.title)
            assertEquals(name, case.textOrNull("description"), details.description)
        }
    }

    private fun JSONObject.textOrNull(key: String): String? = if (isNull(key)) null else getString(key)
}
