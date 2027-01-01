package com.example.notesapp.ui.editor.viewmodel

import com.example.notesapp.domain.notes.editor.highlight.CodeHighlight
import com.example.notesapp.domain.notes.editor.highlight.CodeHighlighter
import com.example.notesapp.domain.notes.editor.highlight.CodeLanguage
import com.example.notesapp.domain.notes.editor.richtext.codeText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

private data class ShownCode(val id: String, val code: String, val language: CodeLanguage)

private val EditorUiState.shownCode: List<ShownCode>
    get() = shownBody.let { body ->
        body.codes.filterNot { it.diagram }.map { ShownCode(it.id, body.codeText(it), CodeLanguage.of(it.language)) }
    }

/**
 * Keeps the colors of the shown code blocks up to date, without typing ever waiting for it: while a block is being
 * colored, later changes are merged into one more pass over what the block then holds.
 */
internal suspend fun MutableStateFlow<EditorUiState>.highlightCode(highlighter: CodeHighlighter) {
    map { it.shownCode }.distinctUntilChanged().conflate().collect { blocks ->
        blocks.forEach { block ->
            val known = value.highlights[block.id]
            if (known?.code != block.code || known.language != block.language) {
                // Code that cannot be colored is kept with no ranges, so it is shown plain and not tried again.
                val tokens = highlighter.highlight(block.code, block.language).orEmpty()
                val made = CodeHighlight(block.code, block.language, tokens)
                update { it.copy(highlights = it.highlights + (block.id to made)) }
            }
        }
    }
}
