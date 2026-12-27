package com.example.notesapp

import com.example.notesapp.domain.notes.editor.highlight.CodeHighlight
import com.example.notesapp.domain.notes.editor.highlight.CodeLanguage
import com.example.notesapp.domain.notes.editor.highlight.CodeToken
import com.example.notesapp.domain.notes.editor.highlight.CodeTokenKind
import com.example.notesapp.domain.notes.editor.richtext.CodeRange
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.domain.notes.editor.richtext.TextSelection
import com.example.notesapp.ui.editor.viewmodel.DraftStatus
import com.example.notesapp.ui.editor.viewmodel.EditorAccess
import com.example.notesapp.ui.editor.viewmodel.EditorUiState

internal const val LEAD = "Check the tag before release."
internal const val TAIL = "Run this after the tag is pushed."
internal const val SHELL = "./gradlew assembleRelease\nxcodebuild archive"
internal val KOTLIN_CODE = """
    fun releaseTag(version: String, build: Int): String {
        // Tag format agreed with both apps and CI
        return "release/${'$'}version+${'$'}build"
    }
""".trimIndent()

internal fun codeReady() = codeNote(
    LEAD to null,
    KOTLIN_CODE to "kotlin",
    TAIL to null,
    SHELL to CodeRange.PLAIN_TEXT,
    "Ask Sam to review." to null
)

internal fun codeEmptyBlock() = codeNote(LEAD to null, "" to CodeRange.PLAIN_TEXT, TAIL to null)

/** The cursor closes the third line of the Kotlin sample. */
internal fun codeTypingState(): EditorUiState {
    val state = codeNote(LEAD to null, KOTLIN_CODE to "kotlin", TAIL to null)
    val thirdLineEnd = state.body.codes.single().start + KOTLIN_CODE.lastIndexOf('\n')
    return state.copy(selection = TextSelection.cursor(thirdLineEnd))
}

internal fun EditorUiState.cursorIn(id: String) =
    copy(selection = TextSelection.cursor(body.codes.first { it.id == id }.start))

internal fun EditorUiState.readOnly() =
    copy(access = EditorAccess.READ_ONLY, status = DraftStatus.NONE, canUndo = false)

/** Text lines and code blocks in order; a part with a language is one block, named c1, c2 and so on. */
internal fun codeNote(vararg parts: Pair<String, String?>): EditorUiState {
    var start = 0
    val codes = mutableListOf<CodeRange>()
    parts.forEach { (text, language) ->
        if (language != null) codes += CodeRange("c${codes.size + 1}", start, start + text.length, language)
        start += text.length + 1
    }
    val text = parts.joinToString("\n") { it.first }
    return EditorUiState(
        loading = false,
        access = EditorAccess.EDITABLE,
        title = "Build notes",
        body = StyledText.of(text, emptyList(), codes = codes),
        selection = TextSelection.cursor(text.length),
        status = DraftStatus.SAVED,
        canUndo = true,
        highlights = mapOf("c1" to sampleHighlight(KOTLIN_CODE))
    )
}

/** The colors the highlighter gives the sample; its JavaScript sandbox does not run on the JVM. */
private fun sampleHighlight(code: String): CodeHighlight {
    fun tokens(pattern: String, kind: CodeTokenKind) =
        Regex(pattern).findAll(code).map { CodeToken(it.range.first, it.range.last + 1, kind) }
    val colored = tokens("\\bfun\\b|\\breturn\\b", CodeTokenKind.KEYWORD) +
        tokens("//[^\n]*", CodeTokenKind.COMMENT).filterNot { code[it.start - 1] == ':' } +
        tokens("\"[^\"]*\"", CodeTokenKind.STRING)
    return CodeHighlight(code, CodeLanguage.KOTLIN, colored.sortedBy { it.start }.toList())
}
