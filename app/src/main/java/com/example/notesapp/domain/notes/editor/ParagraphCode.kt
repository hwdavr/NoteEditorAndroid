package com.example.notesapp.domain.notes.editor

import com.example.notesapp.domain.notes.editor.richtext.CodeRange

/**
 * What makes a paragraph a code block or a Mermaid [diagram]. [language] is null for a diagram and for a stored code
 * block without one.
 */
data class ParagraphCode(val language: String?, val diagram: Boolean = false)

// Where each code block lies once the paragraphs are joined by line breaks.
internal fun List<NoteParagraph>.codeRanges(): List<CodeRange> {
    val starts = runningFold(0) { start, paragraph -> start + paragraph.text.length + 1 }
    return mapIndexedNotNull { index, paragraph ->
        paragraph.code?.let {
            CodeRange(paragraph.id, starts[index], starts[index] + paragraph.text.length, it.language, it.diagram)
        }
    }
}
