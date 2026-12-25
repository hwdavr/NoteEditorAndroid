package com.example.notesapp.data.notes.local.editor

import com.example.notesapp.domain.notes.editor.DraftSync
import com.example.notesapp.domain.notes.editor.KeptDraft
import com.example.notesapp.domain.notes.editor.NoteParagraph
import com.example.notesapp.domain.notes.editor.PendingSave
import com.example.notesapp.domain.notes.editor.richtext.LineBlock
import org.json.JSONArray
import org.json.JSONObject

// Optional keys of an encrypted draft record; a record written before synchronization reads as a new, unsent draft,
// and one written before formatting reads without marks.
internal object DraftSyncJson {
    fun write(record: JSONObject, sync: DraftSync): JSONObject {
        record.put("baseVersion", sync.baseVersion).put("paragraphs", paragraphs(sync.paragraphs))
            .put("conflict", sync.conflict).put("dirty", sync.dirty)
        sync.kept?.let { record.put("kept", DraftRecordJson.encodeKept(it)) }
        sync.pending?.let {
            val pending = JSONObject().put("title", it.title).put("body", it.body).put("content", it.content)
                .put("paragraphs", paragraphs(it.paragraphs)).put("expectedVersion", it.expectedVersion)
                .put("parentId", it.parentId).put("sortKey", it.sortKey)
            DraftMarksJson.put(pending, "bodyMarks", it.bodyMarks)
            DraftFormulaJson.put(pending, "bodyFormulas", it.bodyFormulas)
            DraftLinkJson.put(pending, "bodyLinks", it.bodyLinks)
            DraftItemJson.put(pending, "bodyItems", it.bodyBlocks)
            record.put("pending", pending)
        }
        return record
    }

    fun read(record: JSONObject, marks: DraftMarksReader = DraftMarksReader()): DraftSync = DraftSync(
        baseVersion = record.optionalLong("baseVersion"),
        paragraphs = record.optJSONArray("paragraphs")?.let { paragraphs(it, marks) }.orEmpty(),
        pending = record.optJSONObject("pending")?.let {
            val body = it.getString("body")
            PendingSave(
                title = it.getString("title"),
                body = body,
                content = it.getString("content"),
                paragraphs = paragraphs(it.getJSONArray("paragraphs"), marks),
                expectedVersion = it.optionalLong("expectedVersion"),
                parentId = it.optionalString("parentId"),
                sortKey = it.optionalString("sortKey"),
                bodyMarks = marks.read(it, "bodyMarks", body),
                bodyFormulas = DraftFormulaJson.read(it, "bodyFormulas", body),
                bodyLinks = DraftLinkJson.read(it, "bodyLinks", body),
                bodyBlocks = DraftItemJson.read(it, "bodyItems", body)
            )
        },
        conflict = record.optBoolean("conflict", false),
        kept = record.optJSONObject("kept")?.let {
            val body = it.getString("body")
            KeptDraft(
                it.getString("title"),
                body,
                marks.read(it, "bodyMarks", body),
                DraftFormulaJson.read(it, "bodyFormulas", body),
                DraftLinkJson.read(it, "bodyLinks", body),
                DraftItemJson.read(it, "bodyItems", body)
            )
        },
        dirty = record.optBoolean("dirty", true)
    )

    private fun paragraphs(values: List<NoteParagraph>): JSONArray = JSONArray().apply {
        values.forEach {
            val item = JSONObject().put("id", it.id).put("text", it.text)
            DraftMarksJson.put(item, "marks", it.spans)
            DraftFormulaJson.put(item, "formulas", it.formulas)
            DraftLinkJson.put(item, "links", it.links)
            it.block?.let { block -> item.put("block", DraftItemJson.json(block)) }
            put(item)
        }
    }

    private fun paragraphs(array: JSONArray, marks: DraftMarksReader): List<NoteParagraph> = List(array.length()) {
        val item = array.getJSONObject(it)
        val text = item.getString("text")
        NoteParagraph(
            item.getString("id"),
            text,
            marks.read(item, "marks", text),
            DraftFormulaJson.read(item, "formulas", text),
            DraftLinkJson.read(item, "links", text),
            item.optJSONObject("block")?.let { block -> DraftItemJson.read(block, 0) }
                ?: if (item.has("checked")) LineBlock(0, item.getBoolean("checked")) else null
        )
    }

    private fun JSONObject.optionalLong(name: String): Long? = if (has(name) && !isNull(name)) getLong(name) else null

    private fun JSONObject.optionalString(name: String): String? =
        if (has(name) && !isNull(name)) getString(name) else null
}
