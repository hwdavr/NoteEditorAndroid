package com.example.notesapp.data.notes.mapper

import com.example.notesapp.domain.notes.editor.NoteContentCodec
import com.example.notesapp.domain.notes.editor.NoteParagraph
import com.example.notesapp.domain.notes.editor.richtext.FORMULA_PLACEHOLDER
import com.example.notesapp.domain.notes.editor.richtext.FormulaElement
import com.example.notesapp.domain.notes.editor.richtext.LinkSpan
import com.example.notesapp.domain.notes.editor.richtext.Mark
import com.example.notesapp.domain.notes.editor.richtext.MarkSet
import com.example.notesapp.domain.notes.editor.richtext.MarkSpan
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.domain.notes.editor.richtext.linksInRange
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
private const val PARAGRAPH = "paragraph"
private const val CHECKBOX = "checkbox"
private val LINK_KEYS = CHILD_KEYS + "linkTargetId" + "inlineId"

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
        val canonical = paragraphs.map {
            val styled = StyledText.of(it.text, it.spans, links = it.links)
            it.copy(spans = styled.spans, links = styled.links)
        }
        val marked = canonical.any { it.spans.isNotEmpty() || it.links.isNotEmpty() }
        return json.toJson(
            linkedMapOf(
                "version" to 1,
                "blocks" to canonical.map {
                    linkedMapOf(
                        "id" to it.id,
                        "type" to blockType(it),
                        "children" to if (marked) runs(it) else listOf(child(it.text, MarkSet.EMPTY)),
                        "checked" to (it.checked ?: false)
                    )
                }
            )
        )
    }

    // Formula payloads are embedded as validated JSON without re-encoding their unknown fields or numeric values.
    private fun writeFormulaDocument(paragraphs: List<NoteParagraph>): String {
        val blocks = paragraphs.joinToString(",") { paragraph ->
            val body = StyledText.of(paragraph.text, paragraph.spans, paragraph.formulas, paragraph.links)
            val children = mutableListOf<String>()
            var start = 0
            fun appendText(end: Int) {
                if (end == start) return
                val text = body.text.substring(start, end)
                val spans = body.spansInRange(start, end)
                val links = body.linksInRange(start, end)
                children.addAll(runs(NoteParagraph(paragraph.id, text, spans, links = links)).map(json::toJson))
            }
            body.formulas.forEach { formula ->
                appendText(formula.offset)
                children.add(checkedFormulaPayload(formula.source, formula.originalPayload))
                start = formula.offset + 1
            }
            appendText(body.length)
            if (children.isEmpty()) children.add(json.toJson(child("", MarkSet.EMPTY)))
            "{\"id\":${json.toJson(paragraph.id)},\"type\":\"${blockType(paragraph)}\",\"children\":[" +
                children.joinToString(",") + "],\"checked\":${paragraph.checked ?: false}}"
        }
        return "{\"version\":1,\"blocks\":[$blocks]}"
    }

    private fun blockType(paragraph: NoteParagraph) = if (paragraph.checked == null) PARAGRAPH else CHECKBOX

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

    // The runs of a paragraph: stretches of equal marks and link, none empty; a blank line keeps one.
    private fun runs(paragraph: NoteParagraph): List<Map<String, Any>> {
        val edges = sortedSetOf(0, paragraph.text.length)
        paragraph.spans.forEach {
            edges.add(it.start)
            edges.add(it.end)
        }
        paragraph.links.forEach {
            edges.add(it.start)
            edges.add(it.end)
        }
        val out = edges.toList().zipWithNext().map { (from, to) ->
            val marks = paragraph.spans.firstOrNull { it.start <= from && it.end >= to }?.marks ?: MarkSet.EMPTY
            val target = paragraph.links.firstOrNull { it.start <= from && it.end >= to }?.targetId
            child(paragraph.text.substring(from, to), marks, target)
        }
        return out.ifEmpty { listOf(child("", MarkSet.EMPTY)) }
    }

    private fun child(text: String, marks: MarkSet, targetId: String? = null): Map<String, Any> {
        val child = linkedMapOf<String, Any>("text" to text, "marks" to marks.toList().map { it.storedName })
        if (targetId != null) {
            child["linkTargetId"] = targetId
            child["inlineId"] = targetId
        }
        return child
    }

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
            BLOCK_KEYS.containsAll(it.keys) && isLine(it["type"], it["checked"] ?: false)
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
        val links = ArrayList<LinkSpan>()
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
                if (run == null || '\n' in run.text) {
                    valid = false
                } else {
                    val (runText, marks, target) = run
                    if (target != null && runText.isNotEmpty()) {
                        links.add(LinkSpan(text.length, text.length + runText.length, target))
                    }
                    if (!marks.isEmpty && runText.isNotEmpty()) {
                        spans.add(MarkSpan(text.length, text.length + runText.length, marks))
                    }
                    text.append(runText)
                }
            }
        }
        return if (valid) {
            val body = StyledText.of(text.toString(), spans, formulas, links)
            val checked = if (block["type"] == CHECKBOX) block["checked"] == true else null
            NoteParagraph(id, body.text, body.spans, body.formulas, body.links, checked)
        } else {
            null
        }
    }

    // A paragraph is never ticked; a checklist item is ticked or not.
    private fun isLine(type: Any?, checked: Any): Boolean =
        (type == PARAGRAPH && checked == false) || (type == CHECKBOX && checked is Boolean)

    // A child is text with at most the five known marks, each once, and optionally one note link; anything else is
    // not editable.
    private fun run(value: Any?): Run? {
        val child = (value as? Map<*, *>)?.takeIf { LINK_KEYS.containsAll(it.keys) } ?: return null
        val text = child["text"] as? String ?: return null
        val marks = if ("marks" in child) child["marks"] as? List<*> ?: return null else emptyList<Any>()
        val known = marks.map { (it as? String)?.let(Mark::fromStoredName) }
        val target = child["linkTargetId"] as? String
        return if (known.any { it == null } || known.toSet().size != known.size || !isLinkSupported(child)) {
            null
        } else {
            Run(text, MarkSet.of(known.filterNotNull()), target)
        }
    }

    // A link names one non-blank target; an inline id, when present, repeats it.
    private fun isLinkSupported(child: Map<*, *>): Boolean = if (child.keys.all { it in CHILD_KEYS }) {
        true
    } else {
        val target = child["linkTargetId"]
        target is String && target.isNotBlank() && ("inlineId" !in child || child["inlineId"] == target)
    }

    private data class Run(val text: String, val marks: MarkSet, val targetId: String?)
}
