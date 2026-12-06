package com.example.notesapp.data.notes.mapper

import org.json.JSONArray
import org.json.JSONObject

internal object HomePreviewContentMapper {
    private val malformedDocumentPrefix = Regex("""^\{\s*"version"\s*:\s*\d+\s*,\s*"blocks"\s*:""")

    fun toPreviewText(content: String?): String? {
        if (content == null) return null
        val source = content.trim()
        val document = runCatching { JSONObject(source) }.getOrNull()
        return when {
            source.isEmpty() -> content
            document != null -> documentPreview(document, content)
            malformedDocumentPrefix.containsMatchIn(source) -> ""
            else -> content
        }
    }

    private fun documentPreview(document: JSONObject, content: String): String {
        val version = document.opt("version") as? Number
        return when {
            version == null || !document.has("blocks") -> content
            version.toDouble() != 1.0 -> ""
            else -> document.optJSONArray("blocks")?.let(::paragraphsText).orEmpty()
        }
    }

    private fun paragraphsText(blocks: JSONArray): String = buildList {
        for (index in 0 until blocks.length()) {
            val children = blocks.optJSONObject(index)?.optJSONArray("children") ?: continue
            val paragraph = buildString {
                for (childIndex in 0 until children.length()) {
                    val child = children.optJSONObject(childIndex) ?: continue
                    append(child.opt("text") as? String ?: "")
                }
            }.trim()
            if (paragraph.isNotEmpty()) add(paragraph)
        }
    }.joinToString("\n")
}
