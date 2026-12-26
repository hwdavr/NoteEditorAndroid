package com.example.notesapp.domain.notes.editor

import com.example.notesapp.domain.notes.editor.richtext.CodeRange

/** What makes a paragraph a code block. [language] is null for a stored block without one. */
data class ParagraphCode(val language: String?)

// Where each code block lies once the paragraphs are joined by line breaks.
internal fun List<NoteParagraph>.codeRanges(): List<CodeRange> {
    val starts = runningFold(0) { start, paragraph -> start + paragraph.text.length + 1 }
    return mapIndexedNotNull { index, paragraph ->
        paragraph.code?.let {
            CodeRange(paragraph.id, starts[index], starts[index] + paragraph.text.length, it.language)
        }
    }
}
