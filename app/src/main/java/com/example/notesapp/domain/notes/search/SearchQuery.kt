package com.example.notesapp.domain.notes.search

import java.text.Normalizer

private val COMBINING_MARKS = '\u0300'..'\u036F'
private val SEPARATORS = Regex("[\\s\\p{Z}]+")

// A search query as folded words. Case and accents are ignored, and text is matched literally.
class SearchQuery(raw: String) {
    private val words = fold(raw).split(SEPARATORS).filter { it.isNotEmpty() }

    val isBlank: Boolean = words.isEmpty()

    // Every word must be part of one of the fields; a word never spans two fields. The fields are folded.
    fun matches(foldedFields: List<String>): Boolean = words.all { word -> foldedFields.any { it.contains(word) } }

    companion object {
        // Canonical decomposition without combining marks, lowercased; the two Greek sigmas are one letter.
        fun fold(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD)
            .filterNot { it in COMBINING_MARKS }
            .lowercase()
            .replace('\u03C2', '\u03C3')
    }
}
