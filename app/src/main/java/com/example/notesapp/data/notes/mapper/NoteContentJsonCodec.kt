package com.example.notesapp.data.notes.mapper

import com.example.notesapp.domain.notes.editor.NoteContentCodec
import com.example.notesapp.domain.notes.editor.NoteParagraph
import com.example.notesapp.domain.notes.editor.richtext.FORMULA_PLACEHOLDER
import com.example.notesapp.domain.notes.editor.richtext.FormulaElement
import com.example.notesapp.domain.notes.editor.richtext.Mark
import com.example.notesapp.domain.notes.editor.richtext.MarkSet
import com.example.notesapp.domain.notes.editor.richtext.MarkSpan
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.squareup.moshi.JsonDataException
import com.squareup.moshi.JsonReader
import com.squareup.moshi.Moshi
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import okio.Buffer

private val DOCUMENT_KEYS = setOf("version", "blocks")
private val BLOCK_KEYS = setOf("id", "type", "children", "checked")
private val CHILD_KEYS = setOf("text", "marks")

// Stored content is editable only when saving it again, with the five marks it may carry, cannot lose anything.
class NoteContentJsonCodec @Inject constructor() : NoteContentCodec {
    private val json = Moshi.Builder().build().adapter(Any::class.java)

    override fun read(raw: String?): List<NoteParagraph>? {
        val content = raw.orEmpty()
        val first = content.trimStart().firstOrNull()
        return if (first == '{' || first == '[') {
            readDocument(content)
        } else {
            content.split("\n").map { NoteParagraph(UUID.randomUUID().toString(), it) }
        }
    }

    override fun write(paragraphs: List<NoteParagraph>): String {
        if (paragraphs.any { it.formulas.isNotEmpty() }) return writeFormulaDocument(paragraphs)
        val canonical = paragraphs.map { it.copy(spans = StyledText.of(it.text, it.spans).spans) }
        val marked = canonical.any { it.spans.isNotEmpty() }
        return json.toJson(
            linkedMapOf(
                "version" to 1,
                "blocks" to canonical.map {
                    linkedMapOf(
                        "id" to it.id,
                        "type" to "paragraph",
                        "children" to if (marked) runs(it) else listOf(child(it.text, MarkSet.EMPTY)),
                        "checked" to false
                    )
                }
            )
        )
    }

    // Formula payloads are embedded as validated JSON without re-encoding their unknown fields or numeric values.
    private fun writeFormulaDocument(paragraphs: List<NoteParagraph>): String {
        val blocks = paragraphs.joinToString(",") { paragraph ->
            val body = StyledText.of(paragraph.text, paragraph.spans, paragraph.formulas)
            val children = mutableListOf<String>()
            var start = 0
            fun appendText(end: Int) {
                if (end == start) return
                val text = body.text.substring(start, end)
                val spans = body.spansInRange(start, end)
                children.addAll(runs(NoteParagraph(paragraph.id, text, spans)).map(json::toJson))
            }
            body.formulas.forEach { formula ->
                appendText(formula.offset)
                children.add(checkedFormulaPayload(formula.source, formula.originalPayload))
                start = formula.offset + 1
            }
            appendText(body.length)
            if (children.isEmpty()) children.add(json.toJson(child("", MarkSet.EMPTY)))
            "{\"id\":${json.toJson(paragraph.id)},\"type\":\"paragraph\",\"children\":[" +
                children.joinToString(",") + "],\"checked\":false}"
        }
        return "{\"version\":1,\"blocks\":[$blocks]}"
    }

    private fun checkedFormulaPayload(source: String, raw: String): String {
        val payload = try {
            json.fromJson(raw) as? Map<*, *>
        } catch (_: IOException) {
            null
        } catch (_: JsonDataException) {
            null
        }
        require(payload?.get("type") == "formula" && payload["source"] == source)
        return raw
    }

    // The runs of a paragraph: marked spans and the plain text between them, none empty; a blank line keeps one.
    private fun runs(paragraph: NoteParagraph): List<Map<String, Any>> {
        val out = mutableListOf<Map<String, Any>>()
        var position = 0
        paragraph.spans.forEach {
            if (it.start > position) out.add(child(paragraph.text.substring(position, it.start), MarkSet.EMPTY))
            out.add(child(paragraph.text.substring(it.start, it.end), it.marks))
            position = it.end
        }
        if (position < paragraph.text.length) out.add(child(paragraph.text.substring(position), MarkSet.EMPTY))
        return out.ifEmpty { listOf(child("", MarkSet.EMPTY)) }
    }

    private fun child(text: String, marks: MarkSet): Map<String, Any> =
        linkedMapOf("text" to text, "marks" to marks.toList().map { it.storedName })

    private fun readDocument(content: String): List<NoteParagraph>? {
        val document = try {
            json.fromJson(content) as? Map<*, *>
        } catch (_: IOException) {
            null
        } catch (_: JsonDataException) {
            null
        }
        val blocks = document
            ?.takeIf { it.keys == DOCUMENT_KEYS && it["version"] == 1.0 }
            ?.get("blocks") as? List<*>
        val rawBlocks = try {
            rawArrayProperty(content, "blocks")
        } catch (_: IOException) {
            null
        } catch (_: JsonDataException) {
            null
        }
        return if (blocks == null || rawBlocks == null || rawBlocks.size != blocks.size) {
            null
        } else {
            val paragraphs = blocks.mapIndexedNotNull { index, block -> paragraph(block, rawBlocks[index]) }
            when {
                paragraphs.size != blocks.size || paragraphs.map { it.id }.toSet().size != paragraphs.size -> null
                paragraphs.isEmpty() -> listOf(NoteParagraph(UUID.randomUUID().toString(), ""))
                else -> paragraphs
            }
        }
    }

    // Read raw child values so unrecognized formula fields, including large numbers, survive byte for byte.
    private fun rawArrayProperty(raw: String, key: String): List<String>? {
        val reader = JsonReader.of(Buffer().writeUtf8(raw))
        reader.beginObject()
        var values: List<String>? = null
        while (reader.hasNext()) {
            if (reader.nextName() == key) {
                val items = mutableListOf<String>()
                reader.beginArray()
                while (reader.hasNext()) items.add(reader.nextSource().readUtf8())
                reader.endArray()
                values = items
            } else {
                reader.skipValue()
            }
        }
        reader.endObject()
        return values
    }

    private fun paragraph(value: Any?, raw: String): NoteParagraph? {
        val block = (value as? Map<*, *>)?.takeIf {
            BLOCK_KEYS.containsAll(it.keys) && it["type"] == "paragraph" && (it["checked"] ?: false) == false
        }
        val id = (block?.get("id") as? String)?.takeIf { it.isNotBlank() }
        val children = block?.get("children") as? List<*>
        val rawChildren = try {
            rawArrayProperty(raw, "children")
        } catch (_: IOException) {
            null
        } catch (_: JsonDataException) {
            null
        }
        if (block == null || id == null || children == null) return null
        if (rawChildren == null || rawChildren.size != children.size) return null
        val text = StringBuilder()
        val spans = ArrayList<MarkSpan>()
        val formulas = ArrayList<FormulaElement>()
        var valid = true
        children.forEachIndexed { index, value ->
            val child = value as? Map<*, *>
            if (child == null) {
                valid = false
            } else if (child["type"] == "formula") {
                val source = child["source"] as? String
                if (source == null) {
                    valid = false
                } else {
                    formulas.add(FormulaElement(text.length, source, rawChildren[index]))
                    text.append(FORMULA_PLACEHOLDER)
                }
            } else {
                val run = run(value)
                if (run == null || '\n' in run.first) {
                    valid = false
                } else {
                    val (runText, marks) = run
                    if (!marks.isEmpty && runText.isNotEmpty()) {
                        spans.add(MarkSpan(text.length, text.length + runText.length, marks))
                    }
                    text.append(runText)
                }
            }
        }
        return if (valid) {
            val body = StyledText.of(text.toString(), spans, formulas)
            NoteParagraph(id, body.text, body.spans, body.formulas)
        } else {
            null
        }
    }

    // A child is text with at most the five known marks, each once; anything else is not editable.
    private fun run(value: Any?): Pair<String, MarkSet>? {
        val child = (value as? Map<*, *>)?.takeIf { CHILD_KEYS.containsAll(it.keys) } ?: return null
        val text = child["text"] as? String ?: return null
        val marks = if ("marks" in child) child["marks"] as? List<*> ?: return null else emptyList<Any>()
        val known = marks.map { (it as? String)?.let(Mark::fromStoredName) }
        return if (known.any { it == null } || known.toSet().size != known.size) {
            null
        } else {
            text to MarkSet.of(known.filterNotNull())
        }
    }
}
