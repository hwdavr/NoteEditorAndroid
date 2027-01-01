package com.example.notesapp.data.script

import android.content.Context
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.concurrent.futures.await
import androidx.javascriptengine.IsolateStartupParameters
import androidx.javascriptengine.JavaScriptIsolate
import androidx.javascriptengine.JavaScriptSandbox
import androidx.javascriptengine.MemoryLimitExceededException
import androidx.javascriptengine.SandboxDeadException
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val HEAP_LIMIT_BYTES = 64L * 1024 * 1024

// A process may bind the JavaScript sandbox only once, so all scripts share this connection.
private object SandboxConnection {
    // Waits for the connection apart from the caller, so that leaving a note does not cancel it.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var connection: ListenableFuture<JavaScriptSandbox>? = null

    suspend fun connect(context: Context): JavaScriptSandbox {
        val made = current(context)
        return scope.async { made.await() }.await()
    }

    // A connection that is still being made is waited for, not replaced.
    @Synchronized
    private fun current(context: Context): ListenableFuture<JavaScriptSandbox> = connection
        ?: JavaScriptSandbox.createConnectedInstanceAsync(context).also { connection = it }

    // A connection still being made is kept: cancelling it would leave the service counted as bound for good.
    @Synchronized
    fun drop() {
        val made = connection?.takeIf { it.isDone } ?: return
        connection = null
        // A connection that failed has nothing to close.
        runCatching { made.get().close() }
    }
}

/**
 * Bundled scripts in their own isolate of the system WebView's JavaScript sandbox, an isolated process that sees only
 * what is passed to it. One script that fails or takes too long leaves the others' isolates running, as far as the
 * device's WebView allows.
 */
internal class SandboxScript(
    private val tag: String,
    private val scripts: List<String>,
    private val features: List<String>
) {
    private val mutex = Mutex()
    private var sandbox: JavaScriptSandbox? = null
    private var isolate: JavaScriptIsolate? = null
    private var passed = 0L

    /** The answer of [call], or null where the engine is missing, fails or takes longer than [limitMillis]. */
    suspend fun run(context: Context, limitMillis: Long, call: suspend (JavaScriptIsolate, String) -> String): String? =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                try {
                    // Starting the engine is not counted against the time a run may take.
                    val ready = start(context)
                    val output = ready?.let { withTimeoutOrNull(limitMillis) { call(it, "data${++passed}") } }
                    if (ready != null && output == null) {
                        Log.w(tag, "The script took too long")
                        discard()
                    }
                    output
                } catch (error: CancellationException) {
                    discard()
                    throw error
                } catch (error: Exception) {
                    // The library reports a failing engine with several types, plain RuntimeException among them.
                    Log.w(tag, "The script failed: ${error.javaClass.simpleName}")
                    discard(sandboxLost = lost(error) || isolate == null)
                    null
                }
            }
        }

    // After these the connection itself cannot be used again.
    private fun lost(error: Exception): Boolean =
        error is SandboxDeadException || error is MemoryLimitExceededException || error is IllegalStateException

    /** Closes this script's isolate and the process's connection, so that the next run connects again. */
    suspend fun close() = mutex.withLock { discard(sandboxLost = true) }

    // Closing an isolate stops what it is running only where the WebView can terminate it; else the connection goes.
    private fun discard(sandboxLost: Boolean = false) {
        val stops = runCatching {
            sandbox?.isFeatureSupported(JavaScriptSandbox.JS_FEATURE_ISOLATE_TERMINATION)
        }.getOrNull() == true
        runCatching { isolate?.close() }
        isolate = null
        if (sandboxLost || !stops) SandboxConnection.drop()
    }

    private suspend fun start(context: Context): JavaScriptIsolate? {
        val connected = SandboxConnection.connect(context)
        if (connected !== sandbox) {
            isolate = null
            sandbox = connected
        }
        isolate?.let { return it }
        if (!features.all { connected.isFeatureSupported(it) }) {
            Log.w(tag, "The JavaScript sandbox on this device is too old")
            return null
        }
        val parameters = IsolateStartupParameters()
        if (connected.isFeatureSupported(JavaScriptSandbox.JS_FEATURE_ISOLATE_MAX_HEAP_SIZE)) {
            parameters.maxHeapSizeBytes = HEAP_LIMIT_BYTES
        }
        val created = connected.createIsolate(parameters)
        scripts.forEach { name ->
            val script = context.assets.open(name).bufferedReader().use { it.readText() }
            // The trailing value keeps the result a string, which is all an evaluation can return.
            created.evaluateJavaScriptAsync("$script\n;''").await()
        }
        isolate = created
        return created
    }
}

/** How long a run may take, and whether this device has the sandbox at all. */
internal data class SandboxLimits(
    val runMillis: Long = 2_000L,
    val supported: () -> Boolean = JavaScriptSandbox::isSupported
)

/** An engine that answers about one text. The text goes in as named bytes, never as part of a script. */
abstract class SandboxEngine internal constructor(
    private val script: SandboxScript,
    private val context: Context,
    private val limits: SandboxLimits
) {
    /** Drops the process's engine, so that the next run connects again. */
    @VisibleForTesting
    internal suspend fun closeEngine() = script.close()

    protected val supported: Boolean get() = limits.supported()

    /** The answer of the script function [call], in which `bytes` is [text] as UTF-16. */
    protected suspend fun ask(text: String, call: String): String? =
        script.run(context, limits.runMillis) { isolate, name ->
            isolate.provideNamedData(name, text.toByteArray(Charsets.UTF_16LE))
            isolate.evaluateJavaScriptAsync(
                "android.consumeNamedDataAsArrayBuffer('$name').then(function (bytes) { return $call; })"
            ).await()
        }
}
