package com.example.notesapp.data.notes.local.editor

import com.example.notesapp.domain.notes.editor.BodyStyle
import com.example.notesapp.domain.notes.editor.DraftFailure
import com.example.notesapp.domain.notes.editor.DraftStoreException
import com.example.notesapp.domain.notes.editor.DraftSync
import com.example.notesapp.domain.notes.editor.EditorDraft
import com.example.notesapp.domain.notes.editor.KeptDraft
import com.example.notesapp.domain.notes.editor.NoteParagraph
import com.example.notesapp.domain.notes.editor.ParagraphCode
import com.example.notesapp.domain.notes.editor.PendingSave
import com.example.notesapp.domain.notes.editor.richtext.CodeRange
import com.example.notesapp.domain.notes.editor.richtext.FormulaElement
import com.example.notesapp.domain.notes.editor.richtext.Mark
import com.example.notesapp.domain.notes.editor.richtext.MarkSet
import com.example.notesapp.domain.notes.editor.richtext.MarkSpan
import com.example.notesapp.domain.notes.editor.styledBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog

private const val LOG_TAG = "NotesApp/DraftRecord"
private const val SECRET = "needle words"

@RunWith(RobolectricTestRunner::class)
class DraftRecordJsonTest {
    private val bold = MarkSet.of(Mark.BOLD)

    @Before
    fun clearLogs() = ShadowLog.clear()

    private fun formatted() = EditorDraft(
        "Title",
        "Hello world",
        4,
        DraftSync(
            baseVersion = 3,
            paragraphs = listOf(NoteParagraph("a", "Hello world", listOf(MarkSpan(0, 5, bold)))),
            pending = PendingSave(
                "Title",
                "Hello world",
                "content",
                listOf(NoteParagraph("a", "Hello world", listOf(MarkSpan(6, 11, MarkSet.of(Mark.CODE))))),
                3,
                style = BodyStyle(marks = listOf(MarkSpan(6, 11, MarkSet.of(Mark.CODE))))
            ),
            kept = KeptDraft(
                "Old",
                "Lost words",
                style = BodyStyle(marks = listOf(MarkSpan(0, 4, MarkSet.of(Mark.ITALIC, Mark.UNDERLINE))))
            ),
            dirty = true
        ),
        style = BodyStyle(marks = listOf(MarkSpan(0, 5, bold), MarkSpan(6, 11, MarkSet.of(Mark.CODE))))
    )

    // note-editor#AC-074 note-editor#AC-079
    @Test
    fun formattingSurvivesTheEncryptedRecordShape() {
        val restored = DraftRecordJson.decode(JSONObject(DraftRecordJson.encode(formatted()).toString()))

        val original = formatted()
        assertEquals(original.body, restored.body)
        assertEquals(original.style.marks, restored.style.marks)
        assertEquals(original.sync.paragraphs, restored.sync.paragraphs)
        assertEquals(original.sync.pending, restored.sync.pending)
        assertEquals(original.sync.kept, restored.sync.kept)
        assertTrue(ShadowLog.getLogsForTag(LOG_TAG).isEmpty())
    }

    @Test
    fun formulasSurviveDraftPendingParagraphAndConflictRecordRoundTrips() {
        val formula = FormulaElement(1, "x^2", "{original payload}")
        val body = "a\uFFFCb"
        val paragraph = NoteParagraph("block", body, formulas = listOf(formula))
        val style = BodyStyle(formulas = listOf(formula))
        val pending = PendingSave("Title", body, "content", listOf(paragraph), 1, style = style)
        val kept = KeptDraft("Conflict", body, style = BodyStyle(formulas = listOf(formula)))
        val draft = EditorDraft(
            "Title",
            body,
            2,
            DraftSync(paragraphs = listOf(paragraph), pending = pending, kept = kept),
            style = BodyStyle(formulas = listOf(formula))
        )
        val restored = DraftRecordJson.decode(JSONObject(DraftRecordJson.encode(draft).toString()))
        assertEquals(draft.styledBody, restored.styledBody)
        assertEquals(draft.sync.paragraphs, restored.sync.paragraphs)
        assertEquals(pending, restored.sync.pending)
        assertEquals(kept, restored.sync.kept)
        assertEquals(1, DraftRecordJson.encodeKept(kept).getJSONArray("bodyFormulas").length())
    }

    @Test
    fun malformedFormulaMetadataFailsClosedInsteadOfDroppingTheFormula() {
        val entry = JSONObject().put("offset", 1).put("source", "x").put("originalPayload", "payload")
        val record = JSONObject().put("title", "Title").put("body", "abc").put("generation", 1)
            .put("bodyFormulas", JSONArray().put(entry))
        try {
            DraftRecordJson.decode(record)
            fail("Formula position without its placeholder must be rejected")
        } catch (_: IllegalArgumentException) {
            // The caller translates malformed encrypted records to a corruption failure.
        }
    }

    // note-editor#AC-079
    @Test
    fun aKeptConflictDraftMovedToHistoryKeepsItsFormatting() {
        val kept = checkNotNull(formatted().sync.kept)

        val history = DraftRecordJson.encodeKept(kept)

        assertEquals("Lost words", history.getString("body"))
        assertEquals(1, history.getJSONArray("bodyMarks").length())
        assertEquals(
            listOf("italic", "underline"),
            strings(history.getJSONArray("bodyMarks").getJSONObject(0).getJSONArray("marks"))
        )
    }

    // note-editor#AC-075
    @Test
    fun aRecordWrittenBeforeFormattingOpensWithItsTextAndNoMarks() {
        val golden = JSONObject(
            """{"title":"Plan","body":"One\nTwo","generation":7,"baseVersion":2,""" +
                """"paragraphs":[{"id":"a","text":"One"},{"id":"b","text":"Two"}],"conflict":false,"dirty":true,""" +
                """"kept":{"title":"Old","body":"Lost"},"pending":{"title":"Plan","body":"One\nTwo","content":"c",""" +
                """"paragraphs":[{"id":"a","text":"One"}],"expectedVersion":2,"parentId":null,"sortKey":null}}"""
        )

        val draft = DraftRecordJson.decode(golden)

        assertEquals("One\nTwo", draft.body)
        assertTrue(draft.style.marks.isEmpty())
        assertEquals(listOf("One", "Two"), draft.sync.paragraphs.map { it.text })
        assertTrue(draft.sync.paragraphs.all { it.spans.isEmpty() })
        assertEquals("Lost", draft.sync.kept?.body)
        assertTrue(checkNotNull(draft.sync.pending).style.marks.isEmpty())
        assertTrue(ShadowLog.getLogsForTag(LOG_TAG).isEmpty())
        assertFalse("marks" in DraftRecordJson.encode(draft).toString().lowercase())
    }

    // note-editor#AC-072
    @Test
    fun anUnformattedDraftKeepsTodaysExactShape() {
        val record = DraftRecordJson.encode(
            EditorDraft("T", "Body", 1, DraftSync(1, listOf(NoteParagraph("a", "Body"))))
        )

        assertFalse(record.has("bodyMarks"))
        assertFalse(record.getJSONArray("paragraphs").getJSONObject(0).has("marks"))
        assertEquals(
            setOf("title", "body", "generation", "baseVersion", "paragraphs", "conflict", "dirty"),
            record.keys().asSequence().toSet()
        )
    }

    // note-editor#AC-076
    @Test
    fun marksThatDoNotHoldUpAreDroppedButTheTextIsAlwaysKept() {
        val invalid = listOf(
            "overlap" to """[{"start":0,"end":6,"marks":["bold"]},{"start":5,"end":8,"marks":["italic"]}]""",
            "unsorted" to """[{"start":6,"end":8,"marks":["bold"]},{"start":0,"end":2,"marks":["bold"]}]""",
            "past the end" to """[{"start":0,"end":99,"marks":["bold"]}]""",
            "negative start" to """[{"start":-1,"end":3,"marks":["bold"]}]""",
            "empty range" to """[{"start":3,"end":3,"marks":["bold"]}]""",
            "unknown mark" to """[{"start":0,"end":3,"marks":["highlight"]}]""",
            "case different" to """[{"start":0,"end":3,"marks":["Bold"]}]""",
            "repeated mark" to """[{"start":0,"end":3,"marks":["bold","bold"]}]""",
            "no marks" to """[{"start":0,"end":3,"marks":[]}]""",
            "marks not a list" to """[{"start":0,"end":3,"marks":"bold"}]""",
            "start not a number" to """[{"start":"0","end":3,"marks":["bold"]}]""",
            "over a line break" to """[{"start":0,"end":8,"marks":["bold"]}]""",
            "not a list" to """{"start":0,"end":3}""",
            "null" to "null",
            "more spans than characters" to
                """[{"start":0,"end":1,"marks":["bold"]},{"start":1,"end":2,"marks":["bold"]},""" +
                """{"start":2,"end":3,"marks":["bold"]},{"start":3,"end":4,"marks":["bold"]}]"""
        )
        for ((name, marks) in invalid) {
            ShadowLog.clear()
            val body = if (name == "more spans than characters") "abc" else "one two\nthree"
            val record = JSONObject().put("title", "T").put("body", body).put("generation", 1)
                .put("bodyMarks", JSONTokener(marks).nextValue())

            val draft = DraftRecordJson.decode(record)

            assertEquals(name, body, draft.body)
            assertTrue(name, draft.style.marks.isEmpty())
            assertEquals(name, 1, ShadowLog.getLogsForTag(LOG_TAG).size)
        }
    }

    // note-editor#AC-076
    @Test
    fun severalUnreadableMarkListsInOneRecordLogOnceAndNeverQuoteContent() {
        val record = DraftRecordJson.encode(
            EditorDraft(
                "T",
                SECRET,
                1,
                DraftSync(
                    paragraphs = listOf(NoteParagraph("a", SECRET)),
                    pending = PendingSave("T", SECRET, "c", listOf(NoteParagraph("a", SECRET)), 1),
                    kept = KeptDraft("K", SECRET)
                )
            )
        )
        val bad = JSONArray("""[{"start":0,"end":99,"marks":["bold"]}]""")
        record.put("bodyMarks", bad)
        record.getJSONArray("paragraphs").getJSONObject(0).put("marks", bad)
        record.getJSONObject("pending").put("bodyMarks", bad)
        record.getJSONObject("kept").put("bodyMarks", bad)

        val draft = DraftRecordJson.decode(record)

        assertEquals(SECRET, draft.body)
        assertEquals(SECRET, draft.sync.paragraphs.single().text)
        assertEquals(SECRET, draft.sync.kept?.body)
        val logs = ShadowLog.getLogsForTag(LOG_TAG)
        assertEquals(1, logs.size)
        assertFalse(logs.single().msg.contains("needle"))
        assertNotNull(logs.single().msg)
    }

    // note-editor#AC-076
    @Test
    fun aFieldThatIsNotAMarkListStillFailsAsAMalformedRecord() {
        try {
            DraftRecordJson.decode(JSONObject().put("body", "x").put("generation", 1))
            fail("a record without a title is malformed")
        } catch (_: JSONException) {
            // The store maps this to CORRUPT as before.
        }
    }

    // note-editor#AC-076
    @Test
    fun aRecordAtTheRealCapPersistsAndOneUnitOverFailsAsInvalidInput() {
        val empty = DraftRecordJson.bytes(DraftRecordJson.encode(EditorDraft("T", "", 1))).size
        val fits = EditorDraft("T", "a".repeat(MAX_RECORD_BYTES - empty), 1)
        val over = EditorDraft("T", "a".repeat(MAX_RECORD_BYTES - empty + 1), 1)

        assertEquals(MAX_RECORD_BYTES, DraftRecordJson.bytes(DraftRecordJson.encode(fits)).size)
        assertEquals(DraftFailure.INVALID_INPUT, failure { DraftRecordJson.bytes(DraftRecordJson.encode(over)) })
    }

    // note-editor#AC-076
    @Test
    fun formattingThatPushesARecordPastTheCapFailsAndTheSameTextWithoutMarksFits() {
        val body = "ab".repeat(1_900_000)
        val plain = EditorDraft("T", body, 1)
        val marks = List(30_000) { MarkSpan(it * 2, it * 2 + 1, bold) }
        val sized = DraftRecordJson.bytes(DraftRecordJson.encode(plain)).size
        assertTrue(sized <= MAX_RECORD_BYTES)
        val formatted = EditorDraft("T", body, 1, DraftSync(), BodyStyle(marks = marks))
        val formattedBytes = DraftRecordJson.encode(formatted).toString().length
        assertTrue(formattedBytes > MAX_RECORD_BYTES)

        assertEquals(
            DraftFailure.INVALID_INPUT,
            failure {
                val over = EditorDraft("T", body, 1, DraftSync(), BodyStyle(marks = marks))
                DraftRecordJson.bytes(DraftRecordJson.encode(over))
            }
        )
    }

    // mermaid-diagrams#AC-021 mermaid-diagrams#AC-035
    @Test
    fun aDiagramSurvivesTheDraftRecordAndADraftFromBeforeDiagramsOpensAsBefore() {
        val diagram = CodeRange("d1", 4, 20, null, diagram = true)
        val code = CodeRange("c1", 21, 22, "kotlin")
        val body = "One\nflowchart TD\nA-B\nx"
        val content = listOf(
            NoteParagraph("p", "One"),
            NoteParagraph("d1", "flowchart TD\nA-B", code = ParagraphCode(null, diagram = true))
        )
        val draft = EditorDraft(
            "T",
            body,
            1,
            DraftSync(paragraphs = content),
            BodyStyle(codes = listOf(diagram, code))
        )

        val record = JSONObject(DraftRecordJson.encode(draft).toString())
        val restored = DraftRecordJson.decode(record)

        assertEquals(listOf(diagram, code), restored.style.codes)
        assertEquals(content, restored.sync.paragraphs)
        record.remove("bodyMermaids")
        assertEquals(listOf(code), DraftRecordJson.decode(record).style.codes)
    }

    // mermaid-diagrams#AC-021
    @Test
    fun aDiagramRecordThatDoesNotHoldUpFailsRatherThanBecomingText() {
        val diagram = CodeRange("d1", 0, 3, null, diagram = true)
        val draft = EditorDraft("T", "abc", 1, DraftSync(), BodyStyle(codes = listOf(diagram)))
        val record = JSONObject(DraftRecordJson.encode(draft).toString())
        record.getJSONArray("bodyMermaids").getJSONObject(0).put("end", 9)

        assertThrows(IllegalArgumentException::class.java) { DraftRecordJson.decode(record) }
    }

    private fun failure(block: () -> Unit): DraftFailure? = try {
        block()
        null
    } catch (error: DraftStoreException) {
        error.failure
    }

    private fun strings(array: JSONArray) = List(array.length()) { array.getString(it) }
}
