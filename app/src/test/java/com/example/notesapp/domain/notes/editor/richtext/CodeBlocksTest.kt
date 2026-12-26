package com.example.notesapp.domain.notes.editor.richtext

import com.example.notesapp.data.notes.local.editor.DraftRecordJson
import com.example.notesapp.data.notes.mapper.HomePreviewContentMapper
import com.example.notesapp.data.notes.mapper.NoteContentJsonCodec
import com.example.notesapp.domain.notes.editor.BodyStyle
import com.example.notesapp.domain.notes.editor.DraftSync
import com.example.notesapp.domain.notes.editor.EditorDraft
import com.example.notesapp.domain.notes.editor.KeptDraft
import com.example.notesapp.domain.notes.editor.reconcileParagraphs
import com.example.notesapp.domain.notes.editor.styledBody
import com.example.notesapp.domain.notes.editor.toStyledText
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

// Runs the shared code block rows against this platform's codec, StyledText, history and draft record.
@RunWith(RobolectricTestRunner::class)
class CodeBlocksTest {
    private val codec = NoteContentJsonCodec()
    private val scenarios =
        JSONObject(File("../../sharedContracts/test-scenarios/note-editor-code-blocks.json").readText())

    // code-blocks#AC-025 code-blocks#AC-028 code-blocks#AC-030 code-blocks#AC-003 intent#SC-001 intent#SC-004
    @Test
    fun storedBlocksReadAndWriteBackUnchanged() = rows("stored") { row, name ->
        val paragraphs = checkNotNull(codec.read(row.getString("content")))
        val body = paragraphs.toStyledText()
        assertEquals(name, row.getString("text"), body.text)
        assertEquals(name, codes(row), body.codes)
        val again = reconcileParagraphs(paragraphs, body) { "new" }
        assertEquals(name, paragraphs, again)
        val written = JSONObject(codec.write(again)).getJSONArray("blocks")
        val stored = JSONObject(row.getString("content")).getJSONArray("blocks")
        assertEquals(name, stored.toString(), written.toString())
    }

    // code-blocks#AC-005 code-blocks#AC-016 code-blocks#AC-019 code-blocks#AC-020 code-blocks#AC-021
    // code-blocks#AC-022 code-blocks#AC-037 code-blocks#AC-038 code-blocks#AC-039 intent#SC-005
    @Test
    fun blockOperationsMatchTheSharedRows() = rows("operations") { row, name ->
        val before = row.getJSONObject("before")
        val body = body(before)
        val selection = selection(before.getJSONArray("selection"))
        val edit = when (val operation = row.getString("operation")) {
            "insertCode" -> body.insertCodeBlock(selection, "new")
            "removeCode" -> body.removeCodeBlock(row.getString("target"))
            "lineBefore" -> body.bodyLineBefore(row.getString("target"))
            "lineAfter" -> body.bodyLineAfter(row.getString("target"))
            "backspace" -> body.backspaceAtPartStart(selection)
            "forwardDelete" -> body.deleteForwardAtPartEnd(selection)
            else -> error("Unknown operation $operation")
        }
        if (row.isNull("after")) {
            assertNull(name, edit)
        } else {
            val after = row.getJSONObject("after")
            assertEquals(name, body(after), edit?.text)
            assertEquals(name, selection(after.getJSONArray("selection")), edit?.selection)
        }
    }

    // code-blocks#AC-007 code-blocks#AC-023 code-blocks#AC-036 code-blocks#AC-050 code-blocks#AC-051 intent#SC-005
    @Test
    fun fieldEditsStayInOnePartAndUndoAndRedo() = rows("edits") { row, name ->
        val before = row.getJSONObject("before")
        val body = body(before)
        val selection = selection(before.getJSONArray("selection"))
        val after = selection(row.getJSONArray("newSelection"))
        val edited = body.applyEdit(selection, row.getString("newText"), after, null).text
        assertEquals(name, body(row.getJSONObject("after")), edited)
        val history = EditHistory()
        history.record(body, selection, edited, after, EditHistory.Kind.TYPING)
        val undone = checkNotNull(history.undo(edited)).text
        assertEquals(name, body, undone)
        assertEquals(name, edited, checkNotNull(history.redo(undone)).text)
    }

    // code-blocks#AC-023 code-blocks#AC-050
    @Test
    fun addingAndDeletingABlockAreOneUndoStepEach() {
        val plain = StyledText.plain("a\n\nb")
        val cursor = TextSelection.cursor(2)
        val added = plain.insertCodeBlock(cursor, "c1")
        assertEquals(plain.text, added.text.text)
        val history = EditHistory()
        history.record(plain, cursor, added.text, added.selection, EditHistory.Kind.REPLACE)
        assertEquals(plain, checkNotNull(history.undo(added.text)).text)
        assertEquals(added.text, checkNotNull(history.redo(plain)).text)

        val removed = checkNotNull(added.text.removeCodeBlock("c1"))
        history.record(added.text, added.selection, removed.text, removed.selection, EditHistory.Kind.DELETE)
        assertEquals(added.text, checkNotNull(history.undo(removed.text)).text)
    }

    // code-blocks#AC-009 code-blocks#AC-040
    @Test
    fun codeTakesNoFormattingAndAClosedToggleOpensBeforeABlockIsAdded() {
        val body = StyledText.of("x", emptyList(), codes = listOf(CodeRange("c1", 0, 1, null)))
        val all = TextSelection(0, 1)
        assertEquals(body, body.toggle(Mark.BOLD, all, null).text)
        assertEquals(body, body.withBlockType(all, BlockType.QUOTE))
        assertFalse(body.canLink(all))

        val toggle = LineBlock(0, type = BlockType.TOGGLE, open = false)
        val closed = StyledText.of("t\nhidden", emptyList(), blocks = listOf(toggle))
        val opened = closed.insertCodeBlock(TextSelection.cursor(1), "c1").text
        assertEquals("t\n\nhidden", opened.text)
        assertEquals(listOf(toggle.copy(open = true)), opened.blocks)
    }

    // code-blocks#AC-026
    @Test
    fun aDraftKeepsItsBlocksAndOneWrittenWithoutThemOpensAsBefore() {
        val codes = listOf(CodeRange("c1", 2, 3, "cobol"), CodeRange("c2", 4, 5, null))
        val draft = EditorDraft(
            "t",
            "a\nx\ny",
            1,
            DraftSync(
                kept = KeptDraft(
                    "t",
                    "x",
                    style = BodyStyle(
                        codes = listOf(
                            CodeRange("c1", 0, 1, "go")
                        )
                    )
                )
            ),
            style = BodyStyle(codes = codes)
        )
        val read = DraftRecordJson.decode(JSONObject(DraftRecordJson.encode(draft).toString()))
        assertEquals(codes, read.styledBody.codes)
        assertEquals("go", read.sync.kept?.style?.codes?.single()?.language)

        val older = DraftRecordJson.encode(draft).apply { remove("bodyCodes") }
        assertEquals(emptyList<CodeRange>(), DraftRecordJson.decode(older).style.codes)

        val broken = DraftRecordJson.encode(draft)
        broken.getJSONArray("bodyCodes").getJSONObject(0).put("start", 1)
        assertThrows(IllegalArgumentException::class.java) { DraftRecordJson.decode(broken) }
    }

    // code-blocks#AC-031
    @Test
    fun aHomePreviewShowsTheCodeText() {
        val stored = scenarios.getJSONArray("stored")
        repeat(stored.length()) {
            val row = stored.getJSONObject(it)
            val preview = checkNotNull(HomePreviewContentMapper.toPreviewText(row.getString("content")))
            row.getString("text").lines().filter(String::isNotBlank).forEach { line ->
                assertTrue(row.getString("name"), preview.contains(line.trim()))
            }
        }
    }

    private fun rows(key: String, check: (JSONObject, String) -> Unit) {
        val rows = scenarios.getJSONArray(key)
        repeat(rows.length()) { check(rows.getJSONObject(it), rows.getJSONObject(it).getString("name")) }
    }

    private fun body(value: JSONObject) = StyledText.of(value.getString("text"), emptyList(), codes = codes(value))

    private fun codes(value: JSONObject): List<CodeRange> {
        val codes = value.getJSONArray("codes")
        return List(codes.length()) {
            val code = codes.getJSONObject(it)
            val language = if (code.isNull("language")) null else code.getString("language")
            CodeRange(code.getString("id"), code.getInt("start"), code.getInt("end"), language)
        }
    }

    private fun selection(value: JSONArray) = TextSelection(value.getInt(0), value.getInt(1))
}
