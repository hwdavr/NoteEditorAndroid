package com.example.notesapp.data.notes.local.editor

import com.example.notesapp.domain.notes.editor.richtext.FormulaElement
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import org.json.JSONArray
import org.json.JSONObject

// Formula payloads are part of the encrypted record. Invalid metadata fails closed rather than losing data.
internal object DraftFormulaJson {
    fun put(record: JSONObject, key: String, formulas: List<FormulaElement>) {
        if (formulas.isEmpty()) return
        val array = JSONArray()
        formulas.forEach { formula ->
            array.put(
                JSONObject().put("offset", formula.offset).put("source", formula.source)
                    .put("originalPayload", formula.originalPayload)
            )
        }
        record.put(key, array)
    }

    fun read(record: JSONObject, key: String, text: String): List<FormulaElement> {
        if (!record.has(key)) return emptyList()
        val array = record.getJSONArray(key)
        val formulas = List(array.length()) { index ->
            val value = array.getJSONObject(index)
            val offset = value.get("offset")
            require(offset is Number && offset.toDouble() == offset.toInt().toDouble())
            require(value.get("source") is String && value.get("originalPayload") is String)
            FormulaElement(offset.toInt(), value.getString("source"), value.getString("originalPayload"))
        }
        return StyledText.of(text, emptyList(), formulas).formulas
    }
}
