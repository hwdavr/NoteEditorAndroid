package com.example.notesapp.data.notes.local.editor

import android.util.Log
import com.example.notesapp.domain.notes.editor.BodyStyle
import com.example.notesapp.domain.notes.editor.DraftFailure
import com.example.notesapp.domain.notes.editor.DraftStoreException
import com.example.notesapp.domain.notes.editor.EditorDraft
import com.example.notesapp.domain.notes.editor.KeptDraft
import com.example.notesapp.domain.notes.editor.StyledDraftContent
import org.json.JSONObject

private const val TAG = "NotesApp/DraftRecord"

internal const val MAX_RECORD_BYTES = 4 * 1024 * 1024

// The plain JSON of one draft record, before it is encrypted (data-model.md section 5).
internal object DraftRecordJson {
    fun encode(draft: EditorDraft): JSONObject {
        val record = JSONObject().put("title", draft.title).put("body", draft.body).put("generation", draft.generation)
        putStyles(record, draft)
        return DraftSyncJson.write(record, draft.sync)
    }

    fun encodeKept(kept: KeptDraft): JSONObject {
        val record = JSONObject().put("title", kept.title).put("body", kept.body)
        putStyles(record, kept)
        return record
    }

    // Everything over the body text: marks, formulas, links, line types and code blocks.
    fun putStyles(record: JSONObject, content: StyledDraftContent) {
        DraftMarksJson.put(record, "bodyMarks", content.style.marks)
        DraftFormulaJson.put(record, "bodyFormulas", content.style.formulas)
        DraftLinkJson.put(record, "bodyLinks", content.style.links)
        DraftItemJson.put(record, "bodyItems", content.style.blocks)
        DraftCodeJson.put(record, "bodyCodes", content.style.codes)
    }

    fun readStyle(record: JSONObject, body: String, marks: DraftMarksReader) = BodyStyle(
        marks.read(record, "bodyMarks", body),
        DraftFormulaJson.read(record, "bodyFormulas", body),
        DraftLinkJson.read(record, "bodyLinks", body),
        DraftItemJson.read(record, "bodyItems", body),
        DraftCodeJson.read(record, "bodyCodes", body)
    )

    // The bytes to encrypt. A record over the cap cannot be stored; the failure is the one every write failure uses.
    fun bytes(record: JSONObject): ByteArray {
        val plain = record.toString().toByteArray(Charsets.UTF_8)
        if (plain.size > MAX_RECORD_BYTES) throw DraftStoreException(DraftFailure.INVALID_INPUT)
        return plain
    }

    // Marks that do not hold up are dropped with one content-free diagnostic; any other malformed field throws.
    fun decode(record: JSONObject): EditorDraft {
        val marks = DraftMarksReader()
        val body = record.getString("body")
        val draft = EditorDraft(
            record.getString("title"),
            body,
            record.getLong("generation"),
            DraftSyncJson.read(record, marks),
            readStyle(record, body, marks)
        )
        if (marks.dropped) Log.w(TAG, "Dropped unreadable formatting from a stored draft; the text is kept")
        return draft
    }
}
