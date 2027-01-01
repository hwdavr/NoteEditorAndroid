package com.example.notesapp.data.notes.mapper

import com.example.notesapp.domain.notes.editor.NoteContentCodec
import com.example.notesapp.domain.notes.editor.NoteParagraph
import com.example.notesapp.domain.notes.editor.ParagraphCode
import com.example.notesapp.domain.notes.editor.richtext.BlockType
import com.example.notesapp.domain.notes.editor.richtext.FORMULA_PLACEHOLDER
import com.example.notesapp.domain.notes.editor.richtext.FormulaElement
import com.example.notesapp.domain.notes.editor.richtext.LineBlock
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
private val TOGGLE_KEYS = BLOCK_KEYS + "expanded"
private val CHILD_KEYS = setOf("text", "marks")
private const val PARAGRAPH = "paragraph"
private const val CODE = "code"
private const val MERMAID = "mermaid"
private val CODE_KEYS = BLOCK_KEYS + "language"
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
                    if (it.code != null) return@map codeBlock(it, it.code)
                    val block = linkedMapOf(
                        "id" to it.id,
                        "type" to blockType(it),
                        "children" to if (marked) runs(it) else listOf(child(it.text, MarkSet.EMPTY)),
                        "checked" to (it.block?.checked ?: false)
                    )
                    if (it.block?.type == BlockType.TOGGLE) block["expanded"] = it.block.open
                    block
                }
            )
        )
    }

    // Formula payloads are embedded as validated JSON without re-encoding their unknown fields or numeric values.
    private fun writeFormulaDocument(paragraphs: List<NoteParagraph>): String {
        val blocks = paragraphs.joinToString(",") { paragraph ->
            paragraph.code?.let { return@joinToString json.toJson(codeBlock(paragraph, it)) }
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
                children.joinToString(",") + "],\"checked\":${paragraph.block?.checked ?: false}" +
                paragraph.block?.takeIf { it.type == BlockType.TOGGLE }?.let { ",\"expanded\":${it.open}" }.orEmpty() +
                "}"
        }
        return "{\"version\":1,\"blocks\":[$blocks]}"
    }

    // All the lines of a code or diagram block are one run without marks.
    private fun codeBlock(paragraph: NoteParagraph, code: ParagraphCode): Map<String, Any> {
        val block = linkedMapOf(
            "id" to paragraph.id,
            "type" to if (code.diagram) MERMAID else CODE,
            "children" to listOf(child(paragraph.text, MarkSet.EMPTY)),
            "checked" to false
        )
        code.language?.let { block["language"] = it }
        return block
    }

    private fun blockType(paragraph: NoteParagraph) = paragraph.block?.type?.storedName ?: PARAGRAPH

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

    // A code or diagram block is editable only when saving it again loses nothing: one unmarked run of text and, for
    // code only, at most a language name.
    private fun codeParagraph(block: Map<*, *>, diagram: Boolean): NoteParagraph? {
        val id = (block["id"] as? String)?.takeIf { it.isNotBlank() }
        val child = (block["children"] as? List<*>)?.singleOrNull() as? Map<*, *>
        val text = child?.takeIf { CHILD_KEYS.containsAll(it.keys) }?.get("text") as? String
        val unmarked = child != null && ("marks" !in child || (child["marks"] as? List<*>)?.isEmpty() == true)
        val language = block["language"] as? String
        val keys = if (diagram) BLOCK_KEYS else CODE_KEYS
        val known = keys.containsAll(block.keys) && ("checked" !in block || block["checked"] == false) &&
            ("language" !in block || language != null)
        return text?.takeIf { unmarked && known }?.let { code ->
            id?.let { NoteParagraph(it, code, code = ParagraphCode(language, diagram)) }
        }
    }

    private fun paragraph(value: Any?, raw: String): NoteParagraph? {
        val type = (value as? Map<*, *>)?.get("type")
        return if (type == CODE || type == MERMAID) {
            codeParagraph(value as Map<*, *>, type == MERMAID)
        } else {
            lineParagraph(value, raw)
        }
    }

    private fun lineParagraph(value: Any?, raw: String): NoteParagraph? {
        val block = (value as? Map<*, *>)?.takeIf(::isLine)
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
            NoteParagraph(id, body.text, body.spans, body.formulas, body.links, lineBlock(block))
        } else {
            null
        }
    }

    // A line is body text or a basic block. Only a to-do is ticked, and only a toggle says whether it is open.
    private fun isLine(block: Map<*, *>): Boolean {
        val type = blockTypeOf(block)
        val checked = block["checked"] ?: false
        val keys = if (type == BlockType.TOGGLE) TOGGLE_KEYS else BLOCK_KEYS
        return keys.containsAll(block.keys) &&
            (block["type"] == PARAGRAPH || type != null) &&
            (if (type == BlockType.TODO) checked is Boolean else checked == false) &&
            ("expanded" !in block || block["expanded"] is Boolean)
    }

    private fun blockTypeOf(block: Map<*, *>): BlockType? = (block["type"] as? String)?.let(BlockType::fromStoredName)

    private fun lineBlock(block: Map<*, *>): LineBlock? = blockTypeOf(block)?.let {
        LineBlock(0, block["checked"] == true, it, block["expanded"] != false)
    }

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
