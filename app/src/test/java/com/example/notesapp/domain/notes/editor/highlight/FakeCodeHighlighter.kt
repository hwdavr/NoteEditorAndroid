package com.example.notesapp.domain.notes.editor.highlight

/** Records what it was asked and answers as the test says; without an answer it colors nothing. */
class FakeCodeHighlighter(
    private val answer: suspend (String, CodeLanguage) -> List<CodeToken>? = { _, _ -> emptyList() }
) : CodeHighlighter {
    val requests = mutableListOf<Pair<String, CodeLanguage>>()

    override suspend fun highlight(code: String, language: CodeLanguage): List<CodeToken>? {
        requests += code to language
        return answer(code, language)
    }
}
