package com.example.notesapp.data.notes.local.editor

import org.json.JSONArray
import org.json.JSONObject

// One optional array of a draft record. It is left out when it is empty, so a draft without it keeps its earlier shape.
internal fun <T> JSONObject.putEach(key: String, values: List<T>, encode: (T) -> JSONObject) {
    if (values.isNotEmpty()) put(key, JSONArray().apply { values.forEach { put(encode(it)) } })
}

internal fun <T> JSONObject.readEach(key: String, decode: (JSONObject) -> T): List<T> {
    if (!has(key)) return emptyList()
    val array = getJSONArray(key)
    return List(array.length()) { decode(array.getJSONObject(it)) }
}
