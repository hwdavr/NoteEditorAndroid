package com.example.notesapp.data.notes.mapper

import org.json.JSONObject

internal object HomePreviewContentMapper {
    private val malformedDocumentPrefix = Regex("""^\{\s*"version"\s*:\s*\d+\s*,\s*"blocks"\s*:""")

    fun toPreviewText(content: String?): String? {
        if (content == null) return null
        val source = content.trim()
        if (source.isEmpty()) return content

        val document = runCatching { JSONObject(source) }.getOrNull()
            ?: return if (malformedDocumentPrefix.containsMatchIn(source)) "" else content
        val version = document.opt("version") as? Number ?: return content
        if (!document.has("blocks")) return content
        if (version.toDouble() != 1.0) return ""
        val blocks = document.optJSONArray("blocks") ?: return ""

        return buildList {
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
}
