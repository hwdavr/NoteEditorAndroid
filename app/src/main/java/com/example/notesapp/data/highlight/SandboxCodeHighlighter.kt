package com.example.notesapp.data.highlight

import android.content.Context
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.javascriptengine.JavaScriptSandbox
import com.example.notesapp.data.script.SandboxEngine
import com.example.notesapp.data.script.SandboxLimits
import com.example.notesapp.data.script.SandboxScript
import com.example.notesapp.domain.notes.editor.highlight.CodeHighlighter
import com.example.notesapp.domain.notes.editor.highlight.CodeLanguage
import com.example.notesapp.domain.notes.editor.highlight.CodeToken
import com.example.notesapp.domain.notes.editor.highlight.CodeTokenKind
import com.example.notesapp.domain.notes.editor.highlight.MAX_HIGHLIGHTED_CODE_LENGTH
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import org.json.JSONArray
import org.json.JSONException

private const val TAG = "NotesApp/CodeHighlight"

// The process's one isolate for highlighting.
private val Highlighting = SandboxScript(
    TAG,
    listOf("highlight/highlight.min.js", "highlight/highlight-tokens.js"),
    listOf(
        JavaScriptSandbox.JS_FEATURE_PROMISE_RETURN,
        JavaScriptSandbox.JS_FEATURE_PROVIDE_CONSUME_ARRAY_BUFFER
    )
)

/**
 * highlight.js in the JavaScript sandbox. The code goes in as named bytes and is never part of a script. A device
 * without the sandbox, or a run that fails or takes too long, shows the code plain.
 */
@Singleton
class SandboxCodeHighlighter @VisibleForTesting internal constructor(context: Context, limits: SandboxLimits) :
    SandboxEngine(Highlighting, context, limits),
    CodeHighlighter {
    @Inject
    constructor(@ApplicationContext context: Context) : this(context, SandboxLimits())

    override suspend fun highlight(code: String, language: CodeLanguage): List<CodeToken>? {
        if (language == CodeLanguage.PLAINTEXT || code.isEmpty()) return emptyList()
        if (code.length > MAX_HIGHLIGHTED_CODE_LENGTH || !supported) return null
        val output = ask(code, "codeTokensFromUtf16(bytes, '${language.stored}')")
        return output?.let { parseTokens(it, code.length) }
    }
}

// The ranges are only used as colors, so anything that does not fit the code is refused.
internal fun parseTokens(output: String, length: Int): List<CodeToken>? = try {
    if (output == "null") {
        null
    } else {
        val ranges = JSONArray(output)
        List(ranges.length()) { index ->
            val range = ranges.getJSONArray(index)
            val kind = CodeTokenKind.entries.firstOrNull { it.name.equals(range.getString(2), ignoreCase = true) }
            CodeToken(range.getInt(0), range.getInt(1), kind ?: throw JSONException("Unknown kind"))
        }.takeIf { tokens -> tokens.all { it.start >= 0 && it.start < it.end && it.end <= length } }
    }
} catch (error: JSONException) {
    Log.w(TAG, "Unreadable highlighting result: ${error.javaClass.simpleName}")
    null
}
