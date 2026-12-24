package com.example.notesapp.data.notes.local.editor

import com.example.notesapp.domain.notes.editor.richtext.LinkSpan
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import org.json.JSONArray
import org.json.JSONObject

// Note links of a draft record: [{"start":int,"end":int,"target":id}]. Invalid metadata fails closed, as for
// formulas, so a link is never silently lost.
internal object DraftLinkJson {
    fun put(owner: JSONObject, key: String, links: List<LinkSpan>) {
        if (links.isEmpty()) return
        val array = JSONArray()
        links.forEach { array.put(JSONObject().put("start", it.start).put("end", it.end).put("target", it.targetId)) }
        owner.put(key, array)
    }

    fun read(owner: JSONObject, key: String, text: String): List<LinkSpan> {
        if (!owner.has(key)) return emptyList()
        val array = owner.getJSONArray(key)
        val links = List(array.length()) { index ->
            val value = array.getJSONObject(index)
            val start = value.get("start")
            val end = value.get("end")
            require(start is Int && end is Int && end <= text.length)
            require(value.get("target") is String)
            LinkSpan(start, end, value.getString("target"))
        }
        return StyledText.of(text, emptyList(), links = links).links
    }
}
