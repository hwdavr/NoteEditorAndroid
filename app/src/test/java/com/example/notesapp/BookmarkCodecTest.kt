package com.example.notesapp

import com.example.notesapp.data.notes.mapper.NoteContentJsonCodec
import com.example.notesapp.domain.notes.editor.NoteParagraph
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

// TC-US-1-03: stored bookmarks, on the vectors both platforms share.
@RunWith(RobolectricTestRunner::class)
class BookmarkCodecTest {
    private val codec = NoteContentJsonCodec()
    private fun stored(file: String) = sharedScenario(file).getJSONArray("stored").let { cases ->
        List(cases.length()) { cases.getJSONObject(it) }
    }

    private fun bookmarks(paragraphs: List<NoteParagraph>) = paragraphs.mapNotNull { paragraph ->
        paragraph.code?.bookmark?.let { listOf(paragraph.id, paragraph.text, it.title, it.description) }
    }

    private fun expected(case: JSONObject) = case.getJSONArray("bookmarks").let { list ->
        List(list.length()) { list.getJSONObject(it) }.map {
            listOf(
                it.getString("id"),
                it.getString("url"),
                it.getString("title"),
                if (it.has("description")) it.getString("description") else null
            )
        }
    }

    // web-bookmarks#AC-033 note-editor#AC-040 web-bookmarks#AC-019
    @Test
    fun aSupportedBookmarkOpensEditableAndSavesWhatItHeld() {
        val cases = stored("web-bookmarks.json").filter { it.getBoolean("editable") }
        assertTrue(cases.isNotEmpty())
        cases.forEach { case ->
            val name = case.getString("name")
            val read = checkNotNull(codec.read(case.getString("content"))) { name }
            assertEquals(name, expected(case), bookmarks(read))
            val again = checkNotNull(codec.read(codec.write(read))) { name }
            assertEquals(name, expected(case), bookmarks(again))
            assertEquals(name, read.map { it.id }, again.map { it.id })
        }
    }

    // web-bookmarks#AC-024
    @Test
    fun aBookmarkThatCannotBeKeptIsShownButNeverEdited() {
        val cases = stored("web-bookmarks.json").filter { !it.getBoolean("editable") }
        assertTrue(cases.isNotEmpty())
        cases.forEach { case ->
            val name = case.getString("name")
            assertNull(name, codec.read(case.getString("content")))
            val shown = checkNotNull(codec.readProtected(case.getString("content"))) { name }
            assertEquals(name, "Before", shown.first().text)
            val placeholder = checkNotNull(shown.last().code?.bookmark) { name }
            assertTrue(name, !placeholder.available)
            assertEquals(name, "", shown.last().text)
        }
    }

    // web-bookmarks#AC-034 note-editor#AC-040
    @Test
    fun aNoteWithoutBookmarksReadsAndSavesAsBefore() {
        val content = """{"version":1,"blocks":[{"id":"p1","type":"paragraph","children":""" +
            """[{"text":"https://example.com","marks":[]}],"checked":false}]}"""

        val read = checkNotNull(codec.read(content))

        assertNull(read.single().code)
        assertEquals(content, codec.write(read))
    }
}
