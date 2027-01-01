package com.example.notesapp

import com.example.notesapp.data.notes.local.editor.DraftSyncJson
import com.example.notesapp.data.notes.mapper.NoteContentJsonCodec
import com.example.notesapp.domain.notes.editor.DraftSync
import com.example.notesapp.domain.notes.editor.KeptDraft
import com.example.notesapp.domain.notes.editor.MermaidTemplate
import com.example.notesapp.domain.notes.editor.NoteParagraph
import com.example.notesapp.domain.notes.editor.PendingSave
import com.example.notesapp.domain.notes.editor.reconcileParagraphs
import com.example.notesapp.domain.notes.editor.richtext.BlockType
import com.example.notesapp.domain.notes.editor.richtext.LineBlock
import com.example.notesapp.domain.notes.editor.richtext.Mark
import com.example.notesapp.domain.notes.editor.richtext.MarkSet
import com.example.notesapp.domain.notes.editor.richtext.MarkSpan
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.domain.notes.editor.richtext.TextSelection
import com.example.notesapp.domain.notes.editor.toStyledText
import java.io.File
import org.json.JSONArray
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

    // note-editor#AC-040 note-editor#AC-041 note-editor#AC-028 note-editor#AC-056 note-editor#AC-068
    // note-editor#AC-133 note-editor#AC-183 note-editor#AC-184 note-editor#AC-185 code-blocks#AC-029
    // mermaid-diagrams#AC-010 mermaid-diagrams#AC-036 mermaid-diagrams#AC-037
    @Test
    fun sharedContentClassificationCasesHold() {
        val scenarioFile = File("../../sharedContracts/test-scenarios/note-editor-content-classification.json")
        val cases = JSONObject(scenarioFile.readText()).getJSONArray("cases")
        assertTrue(cases.length() > 0)
        for (index in 0 until cases.length()) {
            val case = cases.getJSONObject(index)
            val name = case.getString("name")
            val read = codec.read(case.getString("content"))
            if (case.getBoolean("editable")) {
                val expected = case.getJSONArray("lines")
                assertEquals(name, List(expected.length()) { expected.getString(it) }, read?.map { it.text })
                val blocks = expectedBlocks(case, expected.length())
                assertEquals(name, blocks, read?.map { it.block })
                assertEquals(name, blocks, codec.read(codec.write(checkNotNull(read)))?.map { it.block })
                val diagrams = case.optJSONArray("diagrams")
                val expectedDiagrams = List(diagrams?.length() ?: 0) { checkNotNull(diagrams).getInt(it) }
                assertEquals(name, expectedDiagrams, diagramLines(checkNotNull(read)))
                val reread = checkNotNull(codec.read(codec.write(read)))
                assertEquals(name, expectedDiagrams, diagramLines(reread))
                assertEquals(name, read.map { it.id to it.text }, reread.map { it.id to it.text })
                case.optJSONArray("runs")?.let { assertEquals(name, expectedRuns(it), read?.map(::runsOf)) }
                case.optJSONArray("links")?.let {
                    assertEquals(name, expectedLinks(it), read?.map(::linksOf))
                    val saved = codec.write(checkNotNull(read))
                    assertEquals(name, expectedLinks(it), codec.read(saved)?.map(::linksOf))
                }
            } else {
                assertNull(name, read)
            }
        }
    }

    // note-editor#AC-069 note-editor#AC-070 note-editor#AC-071
    // note-editor#AC-159
    @Test
    fun sharedWriteCasesSaveCanonicalRunsAndUnmarkedDocumentsExactlyAsBefore() {
        val scenarioFile = File("../../sharedContracts/test-scenarios/note-editor-content-classification.json")
        val cases = JSONObject(scenarioFile.readText()).getJSONArray("writeCases")
        assertTrue(cases.length() > 0)
        for (index in 0 until cases.length()) {
            val case = cases.getJSONObject(index)
            val name = case.getString("name")
            val paragraphs = expectedRuns(case.getJSONArray("paragraphs")).mapIndexed { line, runs ->
                paragraph("id$line", runs)
            }
            val saved = codec.write(paragraphs)
            assertEquals(name, expectedRuns(case.getJSONArray("expectedRuns")), codec.read(saved)?.map(::runsOf))
            if (case.optBoolean("legacyEncoding")) assertEquals(name, legacyEncoding(paragraphs), saved)
        }
    }

    // Supplementary literal for the canonical order; the shared classification and write cases carry AC-041 and AC-069.
    @Test
    fun anEditedNoteSavesMarksInTheCanonicalOrderAndOpeningNeverRewrites() {
        val stored = """{"version":1,"blocks":[{"id":"a","type":"paragraph","children":""" +
            """[{"text":"Order","marks":["code","bold"]}],"checked":false}]}"""

        val opened = checkNotNull(codec.read(stored))
        val saved = codec.write(opened)

        assertEquals(listOf(Mark.BOLD, Mark.CODE), opened.single().spans.single().marks.toList())
        assertTrue(saved.contains("\"marks\":[\"bold\",\"code\"]"))
        assertEquals(opened, codec.read(saved))
    }

    // note-editor#AC-067
    @Test
    fun formattedTextSavedAndReadBackShowsTheSameTextAndMarks() {
        val body = StyledText.of(
            "Hi\nthere you",
            listOf(MarkSpan(0, 2, MarkSet.of(Mark.BOLD)), MarkSpan(9, 12, MarkSet.of(Mark.CODE)))
        )
        var next = 0
        val saved = codec.write(reconcileParagraphs(emptyList(), body) { "n${next++}" })
        val restored = checkNotNull(codec.read(saved)).toStyledText()

        assertEquals(body, restored)
    }

    // Supplementary identity check; the shared write cases carry AC-070.
    @Test
    fun reconcilingKeepsIdentityWhenOnlyTheFormattingChanged() {
        val previous = listOf(NoteParagraph("a", "one"), NoteParagraph("b", "two"))
        val formatted = StyledText.of("one\ntwo", listOf(MarkSpan(4, 7, MarkSet.of(Mark.ITALIC))))

        val result = reconcileParagraphs(previous, formatted) { "new" }

        assertEquals(listOf("a", "b"), result.map { it.id })
        assertEquals(listOf(MarkSpan(0, 3, MarkSet.of(Mark.ITALIC))), result[1].spans)
        assertTrue(result[0].spans.isEmpty())
    }

    private fun diagramLines(paragraphs: List<NoteParagraph>) =
        paragraphs.indices.filter { paragraphs[it].code?.diagram == true }

    // mermaid-diagrams#AC-002
    @Test
    fun theStartersAreTheSharedOnes() {
        val scenario = JSONObject(File("../../sharedContracts/test-scenarios/note-editor-mermaid.json").readText())
        val starters = scenario.getJSONObject("starters")

        assertEquals(MermaidTemplate.entries.size, starters.length())
        MermaidTemplate.entries.forEach { assertEquals(it.name, starters.getString(it.name), it.source) }
    }

    // (label, target) pairs of one paragraph.
    private fun linksOf(paragraph: NoteParagraph) =
        paragraph.links.map { paragraph.text.substring(it.start, it.end) to it.targetId }

    private fun expectedLinks(paragraphs: JSONArray) = List(paragraphs.length()) { line ->
        val links = paragraphs.getJSONArray(line)
        List(links.length()) {
            links.getJSONObject(it).getString("text") to links.getJSONObject(it).getString("target")
        }
    }

    // (text, marks) pairs of one paragraph; the text between marked spans is one unmarked run.
    private fun runsOf(paragraph: NoteParagraph): List<Pair<String, List<String>>> {
        val runs = mutableListOf<Pair<String, List<String>>>()
        var position = 0
        paragraph.spans.forEach {
            if (it.start > position) runs.add(paragraph.text.substring(position, it.start) to emptyList())
            runs.add(paragraph.text.substring(it.start, it.end) to it.marks.toList().map(Mark::storedName))
            position = it.end
        }
        if (position < paragraph.text.length) runs.add(paragraph.text.substring(position) to emptyList())
        return runs
    }

    // types lists each line's stored type, null for body text; without it a listed tick still means a to-do.
    private fun expectedBlocks(case: JSONObject, lines: Int): List<LineBlock?> {
        val checked = case.optJSONArray("checked")
        val types = case.optJSONArray("types")
        val closed = case.optJSONArray("closed")
        val closedLines = List(closed?.length() ?: 0) { closed?.getInt(it) }
        return List(lines) { line ->
            val tick = checked?.takeIf { !it.isNull(line) }?.getBoolean(line)
            val name = types?.takeIf { !it.isNull(line) }?.getString(line)
            val type = name?.let { checkNotNull(BlockType.fromStoredName(it)) }
                ?: BlockType.TODO.takeIf { tick != null }
            type?.let { LineBlock(0, tick ?: false, it, line !in closedLines) }
        }
    }

    private fun expectedRuns(paragraphs: JSONArray) = List(paragraphs.length()) { line ->
        val runs = paragraphs.getJSONArray(line)
        List(runs.length()) { run ->
            val item = runs.getJSONObject(run)
            val marks = item.getJSONArray("marks")
            item.getString("text") to List(marks.length()) { marks.getString(it) }
        }
    }

    // A paragraph holding the runs as they are given, merged or not, canonical or not; empty runs have no span.
    private fun paragraph(id: String, runs: List<Pair<String, List<String>>>): NoteParagraph {
        val spans = mutableListOf<MarkSpan>()
        var position = 0
        runs.forEach { (text, marks) ->
            val set = MarkSet.of(marks.map { checkNotNull(Mark.fromStoredName(it)) })
            if (text.isNotEmpty() && !set.isEmpty) spans.add(MarkSpan(position, position + text.length, set))
            position += text.length
        }
        return NoteParagraph(id, runs.joinToString("") { it.first }, spans)
    }

    // The document exactly as it was written before marks existed.
    private fun legacyEncoding(paragraphs: List<NoteParagraph>) = paragraphs.joinToString(
        ",",
        """{"version":1,"blocks":[""",
        "]}"
    ) { """{"id":"${it.id}","type":"paragraph","children":[{"text":"${it.text}","marks":[]}],"checked":false}""" }

    @Test
    fun formulaChildrenPreserveUnknownJsonAndSurroundingEdits() {
        val payload = """{"type":"formula","source":"a \\ll b","unknown":{"n":12345678901234567890,"v":null}}"""
        val content = """{"version":1,"blocks":[{"id":"a","type":"paragraph","children":[""" +
            """{"text":"Before "},$payload,{"text":" after"}],"checked":false}]}"""
        val opened = checkNotNull(codec.read(content)).toStyledText()
        assertEquals("Before \uFFFC after", opened.text)
        assertEquals(payload, opened.formulas.single().originalPayload)
        val updated = opened.applyEdit(
            TextSelection.cursor(0),
            "Revised " + opened.text,
            TextSelection.cursor(8),
            null
        ).text
        val saved = codec.write(reconcileParagraphs(checkNotNull(codec.read(content)), updated) { "new" })
        assertTrue(saved.contains(payload))
        assertEquals(updated, checkNotNull(codec.read(saved)).toStyledText())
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

        val edited = reconcileParagraphs(previous, StyledText.plain("one\ntwo!\nthree"), newId)
        val inserted = reconcileParagraphs(previous, StyledText.plain("zero\none\ntwo\nthree"), newId)
        val removed = reconcileParagraphs(previous, StyledText.plain("one\nthree"), newId)

        assertEquals(listOf("a", "b", "c"), edited.map { it.id })
        assertEquals("two!", edited[1].text)
        assertEquals(listOf("n0", "a", "b", "c"), inserted.map { it.id })
        assertEquals(listOf("a", "c"), removed.map { it.id })
    }

    @Test
    fun veryLargeNotesAreStillReconciledByPosition() {
        val previous = List(2_100) { NoteParagraph("id$it", "line $it") }
        val body = previous.joinToString("\n") { it.text }

        val result = reconcileParagraphs(previous, StyledText.plain(body)) { "new" }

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
