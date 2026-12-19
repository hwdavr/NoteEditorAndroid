package com.example.notesapp.data.notes.local.editor

import com.example.notesapp.domain.notes.editor.richtext.Mark
import com.example.notesapp.domain.notes.editor.richtext.MarkSet
import com.example.notesapp.domain.notes.editor.richtext.MarkSpan
import org.json.JSONArray
import org.json.JSONObject

private const val LINE_BREAK = '\n'

// Optional mark lists of a draft record: [{"start":int,"end":int,"marks":["bold",...]}] over a plain text.
internal object DraftMarksJson {
    fun write(spans: List<MarkSpan>): JSONArray = JSONArray().apply {
        spans.forEach { span ->
            put(
                JSONObject().put("start", span.start).put("end", span.end)
                    .put("marks", JSONArray(span.marks.toList().map { it.storedName }))
            )
        }
    }

    // Puts the list under key only when there is something to store, so an unformatted record keeps its old shape.
    fun put(owner: JSONObject, key: String, spans: List<MarkSpan>) {
        if (spans.isNotEmpty()) owner.put(key, write(spans))
    }
}

// Reads mark lists with bounds checks. A list that does not hold up is dropped and the text stays, so a damaged mark
// list never costs the user's words; dropped records one flag so the caller can log once, without any content.
internal class DraftMarksReader {
    var dropped: Boolean = false
        private set

    fun read(owner: JSONObject, key: String, text: String): List<MarkSpan> {
        if (!owner.has(key)) return emptyList()
        val spans = parse(owner.opt(key), text)
        if (spans == null) dropped = true
        return spans.orEmpty()
    }

    // Sorted, apart, inside the text, never over a line break, known marks only, and no more spans than characters.
    private fun parse(value: Any?, text: String): List<MarkSpan>? {
        val array = value as? JSONArray ?: return null
        if (array.length() > text.length) return null
        val spans = ArrayList<MarkSpan>(array.length())
        var previousEnd = 0
        for (index in 0 until array.length()) {
            val span = span(array.opt(index), text) ?: return null
            if (span.start < previousEnd) return null
            previousEnd = span.end
            spans.add(span)
        }
        return spans
    }

    private fun span(value: Any?, text: String): MarkSpan? {
        val item = value as? JSONObject ?: return null
        val start = item.opt("start") as? Int
        val end = item.opt("end") as? Int
        val marks = marks(item.opt("marks"))
        if (start == null || end == null || marks == null) return null
        val valid = start >= 0 && start < end && end <= text.length && !marks.isEmpty && !hasLineBreak(text, start, end)
        return if (valid) MarkSpan(start, end, marks) else null
    }

    // Looks only inside the span: an unbounded search from start rescans the rest of the text for every span.
    private fun hasLineBreak(text: String, start: Int, end: Int): Boolean =
        (start until end).any { text[it] == LINE_BREAK }

    private fun marks(value: Any?): MarkSet? {
        val array = value as? JSONArray ?: return null
        val known = List(array.length()) { (array.opt(it) as? String)?.let(Mark::fromStoredName) }
        val valid = known.none { it == null } && known.toSet().size == known.size
        return if (valid) MarkSet.of(known.filterNotNull()) else null
    }
}
