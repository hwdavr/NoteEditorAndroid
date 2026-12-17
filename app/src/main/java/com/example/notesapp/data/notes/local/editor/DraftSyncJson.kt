package com.example.notesapp.data.notes.local.editor

import com.example.notesapp.domain.notes.editor.DraftSync
import com.example.notesapp.domain.notes.editor.KeptDraft
import com.example.notesapp.domain.notes.editor.NoteParagraph
import com.example.notesapp.domain.notes.editor.PendingSave
import org.json.JSONArray
import org.json.JSONObject

// Optional keys of an encrypted draft record; a record written before synchronization reads as a new, unsent draft.
internal object DraftSyncJson {
    fun write(record: JSONObject, sync: DraftSync): JSONObject {
        record.put("baseVersion", sync.baseVersion).put("paragraphs", paragraphs(sync.paragraphs))
            .put("conflict", sync.conflict).put("dirty", sync.dirty)
        sync.kept?.let { record.put("kept", JSONObject().put("title", it.title).put("body", it.body)) }
        sync.pending?.let {
            record.put(
                "pending",
                JSONObject().put("title", it.title).put("body", it.body).put("content", it.content)
                    .put("paragraphs", paragraphs(it.paragraphs)).put("expectedVersion", it.expectedVersion)
                    .put("parentId", it.parentId).put("sortKey", it.sortKey)
            )
        }
        return record
    }

    fun read(record: JSONObject): DraftSync = DraftSync(
        baseVersion = record.optionalLong("baseVersion"),
        paragraphs = record.optJSONArray("paragraphs")?.let(::paragraphs).orEmpty(),
        pending = record.optJSONObject("pending")?.let {
            PendingSave(
                title = it.getString("title"),
                body = it.getString("body"),
                content = it.getString("content"),
                paragraphs = paragraphs(it.getJSONArray("paragraphs")),
                expectedVersion = it.optionalLong("expectedVersion"),
                parentId = it.optionalString("parentId"),
                sortKey = it.optionalString("sortKey")
            )
        },
        conflict = record.optBoolean("conflict", false),
        kept = record.optJSONObject("kept")?.let { KeptDraft(it.getString("title"), it.getString("body")) },
        dirty = record.optBoolean("dirty", true)
    )

    private fun paragraphs(values: List<NoteParagraph>): JSONArray =
        JSONArray().apply { values.forEach { put(JSONObject().put("id", it.id).put("text", it.text)) } }

    private fun paragraphs(array: JSONArray): List<NoteParagraph> = List(array.length()) {
        val item = array.getJSONObject(it)
        NoteParagraph(item.getString("id"), item.getString("text"))
    }

    private fun JSONObject.optionalLong(name: String): Long? = if (has(name) && !isNull(name)) getLong(name) else null

    private fun JSONObject.optionalString(name: String): String? =
        if (has(name) && !isNull(name)) getString(name) else null
}
