package com.example.notesapp.data.notes.local.editor

import com.example.notesapp.domain.notes.editor.richtext.ChecklistItem
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import org.json.JSONObject

// Checklist items of a draft record: [{"start":int,"checked":bool}]. Invalid metadata fails closed, as for links, so an
// item or its tick is never silently lost.
internal object DraftItemJson {
    fun put(owner: JSONObject, key: String, items: List<ChecklistItem>) {
        owner.putEach(key, items) { JSONObject().put("start", it.start).put("checked", it.checked) }
    }

    fun read(owner: JSONObject, key: String, text: String): List<ChecklistItem> {
        val items = owner.readEach(key) { value ->
            val start = value.get("start")
            val checked = value.get("checked")
            require(start is Int && checked is Boolean)
            ChecklistItem(start, checked)
        }
        val body = StyledText.of(text, emptyList(), items = items)
        require(body.items.size == items.size)
        return body.items
    }
}
