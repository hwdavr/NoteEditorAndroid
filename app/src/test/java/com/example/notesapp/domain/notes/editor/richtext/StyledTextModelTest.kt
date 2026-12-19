package com.example.notesapp.domain.notes.editor.richtext

import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

// Runs the shared formatting-model rows against this platform's StyledText.
class StyledTextModelTest {
    // note-editor#AC-001 note-editor#AC-003 note-editor#AC-004 note-editor#AC-043 note-editor#AC-044
    // note-editor#AC-045 note-editor#AC-046 note-editor#AC-047 note-editor#AC-050 note-editor#AC-051
    // note-editor#AC-063 note-editor#AC-064
    @Test
    fun sharedFormattingModelRowsHold() {
        val scenarioFile = File("../../sharedContracts/test-scenarios/note-editor-formatting-model.json")
        val rows = JSONObject(scenarioFile.readText()).getJSONArray("cases")
        assertEquals(87, rows.length())
        for (index in 0 until rows.length()) run(rows.getJSONObject(index))
    }

    private fun run(row: JSONObject) {
        val name = row.getString("name")
        val text = StyledText.of(row.getString("text"), spans(row.getJSONArray("spans")))
        val selection = selection(row.getJSONObject("selection"))
        val override = marks(row.opt("typingOverride"))
        val args = row.getJSONObject("args")
        val expected = row.getJSONObject("expected")
        val result = when (row.getString("op")) {
            "toggle" -> text.toggle(checkNotNull(Mark.fromStoredName(args.getString("mark"))), selection, override)
            "clear" -> text.clear(selection)
            "applyEdit" ->
                text.applyEdit(
                    selection,
                    args.getString("newText"),
                    selection(args.getJSONObject("newSelection")),
                    override
                )
            else -> {
                assertEquals(name, marks(expected.getJSONArray("marks")), text.activeMarks(selection, override))
                return
            }
        }
        assertEquals(name, expected.getString("text"), result.text.text)
        assertEquals(
            name,
            StyledText.of(result.text.text, spans(expected.getJSONArray("spans"))).spans,
            result.text.spans
        )
        assertEquals(name, selection(expected.getJSONObject("selection")), result.selection)
        assertEquals(name, marks(expected.opt("typingOverride")), result.typingOverride)
    }

    private fun spans(array: JSONArray) = List(array.length()) {
        val item = array.getJSONObject(it)
        MarkSpan(item.getInt("start"), item.getInt("end"), marks(item.getJSONArray("marks"))!!)
    }

    private fun selection(item: JSONObject) = TextSelection(item.getInt("start"), item.getInt("end"))

    private fun marks(value: Any?): MarkSet? = (value as? JSONArray)?.let { array ->
        MarkSet.of(
            List(array.length()) { Mark.fromStoredName(array.getString(it))!! }
        )
    }

    // note-editor#AC-046
    @Test
    fun togglingAMarkTwiceReturnsToTheOriginalMarks() {
        val original = StyledText.of("hello", listOf(MarkSpan(0, 5, MarkSet.of(Mark.ITALIC))))
        val selection = TextSelection(1, 4)

        val once = original.toggle(Mark.BOLD, selection, null).text
        val twice = once.toggle(Mark.BOLD, selection, null).text

        assertNotEquals(original, once)
        assertEquals(original, twice)
    }

    @Test
    fun rawSpansAreNormalisedOnConstruction() {
        val text = StyledText.of(
            "ab\ncd",
            listOf(
                MarkSpan(0, 5, MarkSet.of(Mark.BOLD)),
                MarkSpan(1, 4, MarkSet.of(Mark.ITALIC)),
                MarkSpan(90, 95, MarkSet.of(Mark.CODE))
            )
        )

        assertEquals(
            listOf(
                MarkSpan(0, 1, MarkSet.of(Mark.BOLD)),
                MarkSpan(1, 2, MarkSet.of(Mark.BOLD, Mark.ITALIC)),
                MarkSpan(3, 4, MarkSet.of(Mark.BOLD, Mark.ITALIC)),
                MarkSpan(4, 5, MarkSet.of(Mark.BOLD))
            ),
            text.spans
        )
    }

    @Test
    fun theMarkSetKeepsTheCanonicalOrderAndNamesAreCaseSensitive() {
        val set = MarkSet.of(Mark.CODE, Mark.BOLD, Mark.UNDERLINE)

        assertEquals(listOf(Mark.BOLD, Mark.UNDERLINE, Mark.CODE), set.toList())
        assertTrue(Mark.ITALIC !in set)
        assertNull(Mark.fromStoredName("Bold"))
        assertEquals(Mark.STRIKETHROUGH, Mark.fromStoredName("strikethrough"))
        assertTrue(MarkSet.EMPTY.isEmpty)
    }

    @Test
    fun theTextIsNeverPrintedByToString() {
        val text = StyledText.of("secret words", listOf(MarkSpan(0, 6, MarkSet.of(Mark.BOLD))))

        assertTrue("secret" !in text.toString())
        assertTrue("secret" !in StyledEdit(text, TextSelection.cursor(0), null).toString())
    }

    @Test
    fun anUnchangedTextKeepsAPendingToggleOnlyWhileTheSelectionStays() {
        val text = StyledText.plain("ab")
        val here = TextSelection.cursor(1)
        val bold = MarkSet.of(Mark.BOLD)

        assertEquals(bold, text.applyEdit(here, "ab", here, bold).typingOverride)
        assertNull(text.applyEdit(here, "ab", TextSelection.cursor(2), bold).typingOverride)
    }

    @Test
    fun anEditAtTheEndOfAHugeFormattedBodyRebuildsOnlyTheSpansAfterIt() {
        val bold = MarkSet.of(Mark.BOLD)
        val body = "ab".repeat(100_000)
        val spans = List(100_000) { MarkSpan(it * 2, it * 2 + 1, bold) }
        val text = StyledText.of(body, spans)
        assertEquals(100_000, text.spans.size)

        val edit = text.applyEdit(
            TextSelection.cursor(body.length - 4),
            body.take(body.length - 4) + "x" + body.takeLast(4),
            TextSelection.cursor(body.length - 3),
            null
        )

        val rebuilt = edit.text.spans.indices.count { edit.text.spans[it] !== text.spans.getOrNull(it) }
        assertTrue("rebuilt $rebuilt spans", rebuilt <= 8)
        assertEquals(100_000, edit.text.spans.size)
        assertSame(text.spans[0], edit.text.spans[0])
    }
}
