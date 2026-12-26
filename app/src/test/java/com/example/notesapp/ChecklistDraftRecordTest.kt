package com.example.notesapp

import com.example.notesapp.data.notes.local.editor.DraftRecordJson
import com.example.notesapp.domain.notes.editor.BodyStyle
import com.example.notesapp.domain.notes.editor.DraftSync
import com.example.notesapp.domain.notes.editor.EditorDraft
import com.example.notesapp.domain.notes.editor.KeptDraft
import com.example.notesapp.domain.notes.editor.NoteParagraph
import com.example.notesapp.domain.notes.editor.PendingSave
import com.example.notesapp.domain.notes.editor.richtext.BlockType
import com.example.notesapp.domain.notes.editor.richtext.LineBlock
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
    private val blocks = listOf(LineBlock(0, true), LineBlock(5, false))
    private val body = StyledText.of("Milk\nEggs\nLater", emptyList(), blocks = blocks)
    private val lines = listOf(
        NoteParagraph("a", "Milk", block = LineBlock(0, true)),
        NoteParagraph("b", "Eggs", block = LineBlock(0, false)),
        NoteParagraph("c", "Later")
    )

    private fun draft() = EditorDraft(
        "T",
        body.text,
        1,
        DraftSync(
            paragraphs = lines,
            pending = PendingSave("T", body.text, "{}", lines, 1, style = BodyStyle(blocks = blocks)),
            kept = KeptDraft("Old", body.text, style = BodyStyle(blocks = blocks))
        ),
        style = BodyStyle(blocks = blocks)
    )

    // note-editor#AC-158
    @Test
    fun draftsPendingSavesAndKeptConflictTextKeepTheirItems() {
        val restored = DraftRecordJson.decode(DraftRecordJson.encode(draft()))

        assertEquals(body, restored.styledBody)
        assertEquals(body, restored.sync.kept?.styledBody)
        assertEquals(blocks, restored.sync.pending?.style?.blocks)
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

    // note-editor#AC-186
    @Test
    fun draftsKeepEveryBlockTypeAndTheStateOfAToggle() {
        val types = BlockType.entries
        val text = types.joinToString("\n") { it.storedName }
        var start = 0
        val typed = types.map { type ->
            LineBlock(start, type == BlockType.TODO, type, type != BlockType.TOGGLE).also {
                start += type.storedName.length + 1
            }
        }
        val styled = StyledText.of(text, emptyList(), blocks = typed)
        val paragraphs = typed.mapIndexed { index, block ->
            NoteParagraph("p$index", block.type.storedName, block = block.copy(start = 0))
        }
        val draft = EditorDraft(
            "T",
            styled.text,
            1,
            DraftSync(paragraphs = paragraphs),
            style = BodyStyle(blocks = styled.blocks)
        )

        val restored = DraftRecordJson.decode(DraftRecordJson.encode(draft))

        assertEquals(styled, restored.styledBody)
        assertEquals(paragraphs, restored.sync.paragraphs)
    }
}
