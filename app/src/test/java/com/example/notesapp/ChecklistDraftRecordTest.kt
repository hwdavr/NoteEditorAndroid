package com.example.notesapp

import com.example.notesapp.data.notes.local.editor.DraftRecordJson
import com.example.notesapp.domain.notes.editor.DraftSync
import com.example.notesapp.domain.notes.editor.EditorDraft
import com.example.notesapp.domain.notes.editor.KeptDraft
import com.example.notesapp.domain.notes.editor.NoteParagraph
import com.example.notesapp.domain.notes.editor.PendingSave
import com.example.notesapp.domain.notes.editor.richtext.ChecklistItem
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.domain.notes.editor.styledBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ChecklistDraftRecordTest {
    private val items = listOf(ChecklistItem(0, true), ChecklistItem(5, false))
    private val body = StyledText.of("Milk\nEggs\nLater", emptyList(), items = items)
    private val lines = listOf(
        NoteParagraph("a", "Milk", checked = true),
        NoteParagraph("b", "Eggs", checked = false),
        NoteParagraph("c", "Later")
    )

    private fun draft() = EditorDraft(
        "T",
        body.text,
        1,
        DraftSync(
            paragraphs = lines,
            pending = PendingSave("T", body.text, "{}", lines, 1, bodyItems = items),
            kept = KeptDraft("Old", body.text, bodyItems = items)
        ),
        bodyItems = items
    )

    // note-editor#AC-158
    @Test
    fun draftsPendingSavesAndKeptConflictTextKeepTheirItems() {
        val restored = DraftRecordJson.decode(DraftRecordJson.encode(draft()))

        assertEquals(body, restored.styledBody)
        assertEquals(body, restored.sync.kept?.styledBody)
        assertEquals(items, restored.sync.pending?.bodyItems)
        assertEquals(lines, restored.sync.pending?.paragraphs)
        assertEquals(lines, restored.sync.paragraphs)
    }

    // note-editor#AC-158
    @Test
    fun aDraftWrittenBeforeChecklistsOpensAsPlainLines() {
        val old = DraftRecordJson.encode(EditorDraft("T", body.text, 1))

        assertTrue(!old.has("bodyItems"))
        assertEquals(StyledText.of(body.text, emptyList()), DraftRecordJson.decode(old).styledBody)
    }

    // note-editor#AC-158
    @Test
    fun invalidItemsAreRefusedInsteadOfDropped() {
        listOf(
            JSONObject().put("start", 2).put("checked", true),
            JSONObject().put("start", 99).put("checked", true),
            JSONObject().put("start", 0).put("checked", "yes")
        ).forEach { item ->
            val record = DraftRecordJson.encode(draft()).put("bodyItems", JSONArray().put(item))
            assertThrows(Exception::class.java) { DraftRecordJson.decode(record) }
        }
    }
}
