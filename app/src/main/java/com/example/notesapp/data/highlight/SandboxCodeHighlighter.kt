package com.example.notesapp.data.highlight

import android.content.Context
import android.util.Log
import androidx.concurrent.futures.await
import androidx.javascriptengine.IsolateStartupParameters
import androidx.javascriptengine.JavaScriptException
import androidx.javascriptengine.JavaScriptIsolate
import androidx.javascriptengine.JavaScriptSandbox
import com.example.notesapp.domain.notes.editor.highlight.CodeHighlighter
import com.example.notesapp.domain.notes.editor.highlight.CodeLanguage
import com.example.notesapp.domain.notes.editor.highlight.CodeToken
import com.example.notesapp.domain.notes.editor.highlight.CodeTokenKind
import com.example.notesapp.domain.notes.editor.highlight.MAX_HIGHLIGHTED_CODE_LENGTH
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONException

private const val TAG = "NotesApp/CodeHighlight"
private const val RUN_LIMIT_MILLIS = 2_000L
private const val HEAP_LIMIT_BYTES = 64L * 1024 * 1024
private val SCRIPTS = listOf("highlight/highlight.min.js", "highlight/highlight-tokens.js")

// A process may bind the sandbox only once, so the connection and its isolate are the process's.
private object Engine {
    val mutex = Mutex()
    var sandbox: JavaScriptSandbox? = null
    var isolate: JavaScriptIsolate? = null
    var passed = 0L

    fun close() {
        isolate?.close()
        isolate = null
        sandbox?.close()
        sandbox = null
    }
}

/**
 * highlight.js in the system WebView's JavaScript sandbox, an isolated process that sees only what is passed to it. The
 * code goes in as named bytes and is never part of a script. A device without the sandbox, or a run that fails or takes
 * too long, shows the code plain.
 */
@Singleton
class SandboxCodeHighlighter @Inject constructor(
    @ApplicationContext private val context: Context
) : CodeHighlighter {
    private var unavailable = false

    override suspend fun highlight(code: String, language: CodeLanguage): List<CodeToken>? {
        if (language == CodeLanguage.PLAINTEXT || code.isEmpty()) return emptyList()
        if (code.length > MAX_HIGHLIGHTED_CODE_LENGTH) return null
        return withContext(Dispatchers.IO) { Engine.mutex.withLock { run(code, language) } }
    }

    private suspend fun run(code: String, language: CodeLanguage): List<CodeToken>? {
        if (unavailable) return null
        return try {
            // Starting the engine is not counted against the time a run may take.
            val ready = Engine.isolate ?: start() ?: return null
            val output = withTimeoutOrNull(RUN_LIMIT_MILLIS) { ready.tokens(code, language) }
            if (output == null) {
                Log.w(TAG, "Highlighting took too long")
                Engine.close()
            }
            output?.let { parseTokens(it, code.length) }
        } catch (error: CancellationException) {
            Engine.close()
            throw error
        } catch (error: JavaScriptException) {
            failed(error)
        } catch (error: IOException) {
            failed(error)
        } catch (error: IllegalStateException) {
            failed(error)
        }
    }

    private fun failed(error: Exception): List<CodeToken>? {
        Log.w(TAG, "Highlighting failed: ${error.javaClass.simpleName}")
        Engine.close()
        return null
    }

    private suspend fun start(): JavaScriptIsolate? {
        if (!JavaScriptSandbox.isSupported()) return giveUp()
        val connected = Engine.sandbox
            ?: JavaScriptSandbox.createConnectedInstanceAsync(context).await().also { Engine.sandbox = it }
        val needed = listOf(
            JavaScriptSandbox.JS_FEATURE_PROMISE_RETURN,
            JavaScriptSandbox.JS_FEATURE_PROVIDE_CONSUME_ARRAY_BUFFER
        )
        if (!needed.all { connected.isFeatureSupported(it) }) return giveUp()
        val parameters = IsolateStartupParameters()
        if (connected.isFeatureSupported(JavaScriptSandbox.JS_FEATURE_ISOLATE_MAX_HEAP_SIZE)) {
            parameters.maxHeapSizeBytes = HEAP_LIMIT_BYTES
        }
        val created = connected.createIsolate(parameters)
        Engine.isolate = created
        SCRIPTS.forEach { name ->
            val script = context.assets.open(name).bufferedReader().use { it.readText() }
            // The trailing value keeps the result a string, which is all an evaluation can return.
            created.evaluateJavaScriptAsync("$script\n;''").await()
        }
        return created
    }

    private fun giveUp(): JavaScriptIsolate? {
        Log.w(TAG, "The JavaScript sandbox is unavailable on this device")
        unavailable = true
        Engine.close()
        return null
    }

    private suspend fun JavaScriptIsolate.tokens(code: String, language: CodeLanguage): String {
        val name = "code${++Engine.passed}"
        provideNamedData(name, code.toByteArray(Charsets.UTF_16LE))
        return evaluateJavaScriptAsync(
            "android.consumeNamedDataAsArrayBuffer('$name')" +
                ".then(function (bytes) { return codeTokensFromUtf16(bytes, '${language.stored}'); })"
        ).await()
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
