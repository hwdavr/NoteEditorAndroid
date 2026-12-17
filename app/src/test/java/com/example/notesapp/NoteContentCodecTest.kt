package com.example.notesapp

import com.example.notesapp.data.notes.local.editor.DraftSyncJson
import com.example.notesapp.data.notes.mapper.NoteContentJsonCodec
import com.example.notesapp.domain.notes.editor.DraftSync
import com.example.notesapp.domain.notes.editor.KeptDraft
import com.example.notesapp.domain.notes.editor.NoteParagraph
import com.example.notesapp.domain.notes.editor.PendingSave
import com.example.notesapp.domain.notes.editor.reconcileParagraphs
import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NoteContentCodecTest {
    private val codec = NoteContentJsonCodec()

    @Test
    fun sharedContentClassificationCasesHold() {
        val cases = JSONObject(
            File("../../sharedContracts/test-scenarios/note-editor-content-classification.json").readText()
        ).getJSONArray("cases")
        assertTrue(cases.length() > 0)
        for (index in 0 until cases.length()) {
            val case = cases.getJSONObject(index)
            val name = case.getString("name")
            val lines = codec.read(case.getString("content"))?.map { it.text }
            if (case.getBoolean("editable")) {
                val expected = case.getJSONArray("lines")
                assertEquals(name, List(expected.length()) { expected.getString(it) }, lines)
            } else {
                assertNull(name, lines)
            }
        }
    }

    @Test
    fun writtenParagraphsReadBackWithTheirIds() {
        val paragraphs = listOf(NoteParagraph("a", "First"), NoteParagraph("b", ""))

        assertEquals(paragraphs, codec.read(codec.write(paragraphs)))
    }

    @Test
    fun documentsThatWouldLoseInformationStayReadOnly() {
        val block = """{"id":"a","type":"paragraph","children":[{"text":"x","marks":[]}]}"""
        listOf(
            """{"version":1,"blocks":[$block,$block]}""",
            """{"version":1,"blocks":["a"]}""",
            """{"version":1,"blocks":[{"id":" ","type":"paragraph","children":[]}]}""",
            """{"version":1,"blocks":[{"id":"a","type":"paragraph"}]}""",
            """{"version":1,"blocks":[{"id":"a","type":"paragraph","children":["x"]}]}""",
            """{"version":1,"blocks":[{"id":"a","type":"paragraph","children":[{"text":"x\ny"}]}]}""",
            """{"version":1,"blocks":[],"title":"x"}"""
        ).forEach { assertNull(it, codec.read(it)) }
    }

    @Test
    fun anEmptyDocumentOpensWithOneEmptyLine() {
        assertEquals(listOf(""), codec.read("""{"version":1,"blocks":[]}""")?.map { it.text })
        assertEquals(listOf(""), codec.read(null)?.map { it.text })
    }

    @Test
    fun editsKeepParagraphIdentity() {
        val previous = listOf(NoteParagraph("a", "one"), NoteParagraph("b", "two"), NoteParagraph("c", "three"))
        var next = 0
        val newId = { "n${next++}" }

        val edited = reconcileParagraphs(previous, "one\ntwo!\nthree", newId)
        val inserted = reconcileParagraphs(previous, "zero\none\ntwo\nthree", newId)
        val removed = reconcileParagraphs(previous, "one\nthree", newId)

        assertEquals(listOf("a", "b", "c"), edited.map { it.id })
        assertEquals("two!", edited[1].text)
        assertEquals(listOf("n0", "a", "b", "c"), inserted.map { it.id })
        assertEquals(listOf("a", "c"), removed.map { it.id })
    }

    @Test
    fun veryLargeNotesAreStillReconciledByPosition() {
        val previous = List(2_100) { NoteParagraph("id$it", "line $it") }
        val body = previous.joinToString("\n") { it.text }

        val result = reconcileParagraphs(previous, body) { "new" }

        assertEquals(previous, result)
    }

    @Test
    fun draftSynchronizationStateSurvivesSerialization() {
        val paragraphs = listOf(NoteParagraph("a", "Body"))
        val sync = DraftSync(
            baseVersion = 3,
            paragraphs = paragraphs,
            pending = PendingSave("T", "Body", "content", paragraphs, 3, "parent", "a0"),
            conflict = true,
            kept = KeptDraft("Old", "Lost"),
            dirty = false
        )

        val restored = DraftSyncJson.read(JSONObject(DraftSyncJson.write(JSONObject(), sync).toString()))

        assertEquals(3L, restored.baseVersion)
        assertEquals(paragraphs, restored.paragraphs)
        assertEquals(sync.pending, restored.pending)
        assertEquals("Lost", restored.kept?.body)
        assertTrue(restored.conflict)
        assertEquals(false, restored.dirty)
    }

    @Test
    fun recordsWrittenBeforeSynchronizationReadAsUnsentDrafts() {
        val restored = DraftSyncJson.read(JSONObject().put("title", "T"))

        assertNull(restored.baseVersion)
        assertNull(restored.pending)
        assertNull(restored.kept)
        assertTrue(restored.dirty)
    }
}
