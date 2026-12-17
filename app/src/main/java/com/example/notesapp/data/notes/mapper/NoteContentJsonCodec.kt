package com.example.notesapp.data.notes.mapper

import com.example.notesapp.domain.notes.editor.NoteContentCodec
import com.example.notesapp.domain.notes.editor.NoteParagraph
import com.squareup.moshi.JsonDataException
import com.squareup.moshi.Moshi
import java.io.IOException
import java.util.UUID
import javax.inject.Inject

private val DOCUMENT_KEYS = setOf("version", "blocks")
private val BLOCK_KEYS = setOf("id", "type", "children", "checked")
private val CHILD_KEYS = setOf("text", "marks")

// Stored content is editable only when saving it again as plain paragraphs cannot lose anything.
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

    override fun write(paragraphs: List<NoteParagraph>): String = json.toJson(
        linkedMapOf(
            "version" to 1,
            "blocks" to paragraphs.map {
                linkedMapOf(
                    "id" to it.id,
                    "type" to "paragraph",
                    "children" to listOf(linkedMapOf("text" to it.text, "marks" to emptyList<String>())),
                    "checked" to false
                )
            }
        )
    )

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
        val texts = children?.mapNotNull(::unmarkedText)
        val complete = id != null && texts != null && texts.size == children.size && texts.none { '\n' in it }
        return if (complete) NoteParagraph(checkNotNull(id), checkNotNull(texts).joinToString("")) else null
    }

    private fun unmarkedText(value: Any?): String? {
        val child = (value as? Map<*, *>)?.takeIf { CHILD_KEYS.containsAll(it.keys) }
        val marks = child?.let { it["marks"] ?: emptyList<Any>() } as? List<*>
        return if (marks?.isEmpty() == true) child?.get("text") as? String else null
    }
}
