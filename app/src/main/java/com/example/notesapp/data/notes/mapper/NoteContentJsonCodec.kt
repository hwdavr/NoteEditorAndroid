package com.example.notesapp.data.notes.mapper

import com.example.notesapp.domain.notes.editor.NoteContentCodec
import com.example.notesapp.domain.notes.editor.NoteParagraph
import com.example.notesapp.domain.notes.editor.richtext.Mark
import com.example.notesapp.domain.notes.editor.richtext.MarkSet
import com.example.notesapp.domain.notes.editor.richtext.MarkSpan
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.squareup.moshi.JsonDataException
import com.squareup.moshi.Moshi
import java.io.IOException
import java.util.UUID
import javax.inject.Inject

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
            ?: return null
        val paragraphs = blocks.mapNotNull(::paragraph)
        return when {
            paragraphs.size != blocks.size || paragraphs.map { it.id }.toSet().size != paragraphs.size -> null
            paragraphs.isEmpty() -> listOf(NoteParagraph(UUID.randomUUID().toString(), ""))
            else -> paragraphs
        }
    }

    private fun paragraph(value: Any?): NoteParagraph? {
        val block = (value as? Map<*, *>)?.takeIf {
            BLOCK_KEYS.containsAll(it.keys) && it["type"] == "paragraph" && (it["checked"] ?: false) == false
        } ?: return null
        val id = (block["id"] as? String)?.takeIf { it.isNotBlank() }
        val children = block["children"] as? List<*>
        val runs = children?.map(::run)
        if (id == null || runs == null || runs.any { it == null }) return null
        if (runs.any { '\n' in checkNotNull(it).first }) return null
        val text = runs.joinToString("") { checkNotNull(it).first }
        val spans = ArrayList<MarkSpan>()
        var position = 0
        runs.forEach {
            val (runText, marks) = checkNotNull(it)
            if (!marks.isEmpty && runText.isNotEmpty()) spans.add(MarkSpan(position, position + runText.length, marks))
            position += runText.length
        }
        return NoteParagraph(id, text, StyledText.of(text, spans).spans)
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
