package com.example.notesapp.domain.notes.editor.highlight

/** A longer block is shown plain: highlighting work stays bounded whatever a note holds. */
const val MAX_HIGHLIGHTED_CODE_LENGTH = 20_000

/** The languages a code block offers, in the order offered. [stored] is the name kept in the note. */
enum class CodeLanguage {
    PLAINTEXT,
    KOTLIN,
    SWIFT,
    JAVA,
    JAVASCRIPT,
    PYTHON,
    JSON,
    SHELL,
    TYPESCRIPT,
    HTML,
    CSS,
    SQL,
    C,
    CPP,
    GO,
    RUST;

    val stored: String get() = name.lowercase()

    companion object {
        /** An unknown or missing name shows as Plain Text; the stored value itself is left as it is. */
        fun of(stored: String?): CodeLanguage = entries.firstOrNull { it.stored == stored } ?: PLAINTEXT
    }
}

enum class CodeTokenKind { KEYWORD, STRING, COMMENT }

/** One colored range of a block's code, in UTF-16 units; [end] is excluded. */
data class CodeToken(val start: Int, val end: Int, val kind: CodeTokenKind)

/** Colors code on the device. */
interface CodeHighlighter {
    /** The colored ranges of [code]; null when it cannot be highlighted, which shows it plain. */
    suspend fun highlight(code: String, language: CodeLanguage): List<CodeToken>?
}

/** The ranges last made for a block, with the code and language they were made from. Kept in memory only. */
data class CodeHighlight(val code: String, val language: CodeLanguage, val tokens: List<CodeToken>) {
    /**
     * The ranges to draw over [current] while newer ones are on their way: those in the unchanged beginning stay, those
     * in the unchanged end move with it and those the edit touches are left out.
     */
    fun tokensFor(current: String): List<CodeToken> {
        if (current == code) return tokens
        val shorter = minOf(code.length, current.length)
        var head = 0
        while (head < shorter && code[head] == current[head]) head++
        var tail = 0
        while (tail < shorter - head && code[code.length - 1 - tail] == current[current.length - 1 - tail]) tail++
        val moved = current.length - code.length
        return tokens.mapNotNull {
            when {
                it.end <= head -> it
                it.start >= code.length - tail -> it.copy(start = it.start + moved, end = it.end + moved)
                else -> null
            }
        }
    }
}
