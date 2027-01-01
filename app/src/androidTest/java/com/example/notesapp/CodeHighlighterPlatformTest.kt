package com.example.notesapp

import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.ServiceConnection
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.notesapp.auth.Auth0Scenarios
import com.example.notesapp.data.highlight.SandboxCodeHighlighter
import com.example.notesapp.data.script.SandboxLimits
import com.example.notesapp.domain.notes.editor.highlight.CodeLanguage
import com.example.notesapp.domain.notes.editor.highlight.CodeToken
import com.example.notesapp.domain.notes.editor.highlight.CodeTokenKind
import com.example.notesapp.domain.notes.editor.highlight.MAX_HIGHLIGHTED_CODE_LENGTH
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

// The real boundary: highlight.js in this device's JavaScript sandbox. A device without the sandbox fails these.
@RunWith(AndroidJUnit4::class)
class CodeHighlighterPlatformTest {
    private val target = InstrumentationRegistry.getInstrumentation().targetContext
    private val highlighter = SandboxCodeHighlighter(target)

    // The engine belongs to the process: without this a test would meet the connection of the one before.
    @Before
    fun dropTheEngine() = runBlocking { highlighter.closeEngine() }

    private fun highlight(code: String, language: CodeLanguage) = runBlocking { highlighter.highlight(code, language) }

    private fun JSONObject.tokens(): List<CodeToken> = getJSONArray("tokens").let { tokens ->
        List(tokens.length()) { tokens.getJSONObject(it) }.map {
            CodeToken(it.getInt("start"), it.getInt("end"), CodeTokenKind.valueOf(it.getString("kind").uppercase()))
        }
    }

    // intent#SC-003 code-blocks#AC-042
    @Test
    fun everyLanguageColorsItsSampleOnTheRealEngine() {
        val samples = Auth0Scenarios.load("note-editor-code-highlighting.json").getJSONArray("samples")
        val languages = List(samples.length()) { samples.getJSONObject(it) }.map { sample ->
            val language = CodeLanguage.of(sample.getString("language"))
            assertEquals(language.stored, sample.tokens(), highlight(sample.getString("code"), language))
            language
        }
        assertEquals(CodeLanguage.entries.toSet(), languages.toSet())
    }

    // code-blocks#AC-043
    @Test
    fun codeIsPassedAsDataAndComesBackUnchangedInPlace() {
        // Quotes, a line break, a backslash and text that would end a script string or call into the engine.
        val code = "val a = \"'); throw 1; ('\\\\\"\nval 😀 = null // \u2028 </script>"

        val tokens = highlight(code, CodeLanguage.KOTLIN)

        assertNotNull(tokens)
        assertEquals("val", tokens!!.first().let { code.substring(it.start, it.end) })
        assertTrue(tokens.all { it.end <= code.length })
        assertTrue(tokens.any { it.kind == CodeTokenKind.COMMENT })
    }

    // code-blocks#AC-044
    @Test
    fun anOversizedBlockIsLeftPlainAndTheEngineStaysUsable() {
        val oversized = "val a = 1\n".repeat(MAX_HIGHLIGHTED_CODE_LENGTH / 10 + 1)

        assertNull(highlight(oversized, CodeLanguage.KOTLIN))
        assertEquals(CodeTokenKind.KEYWORD, highlight("val a = 1", CodeLanguage.KOTLIN)!!.first().kind)
    }

    // code-blocks#AC-043
    @Test
    fun theLargestColoredBlockFinishesWithinTheRunLimit() {
        val largest = "val name = \"value\" // note\n".repeat(MAX_HIGHLIGHTED_CODE_LENGTH / 27)
        highlight("val a = 1", CodeLanguage.KOTLIN)
        val started = SystemClock.elapsedRealtime()

        val tokens = highlight(largest, CodeLanguage.KOTLIN)

        assertNotNull(tokens)
        assertTrue(
            "took ${SystemClock.elapsedRealtime() - started} ms",
            SystemClock.elapsedRealtime() - started < 2_000
        )
    }

    // code-blocks#AC-044
    @Test
    fun aDeviceWithoutTheEngineShowsTheCodePlain() {
        val unsupported = SandboxCodeHighlighter(target, SandboxLimits(2_000) { false })

        assertNull(unsupported.highlightNow())
    }

    // code-blocks#AC-044
    @Test
    fun aDroppedEngineConnectionLeavesTheCodePlainAndTheNextRunColorsIt() {
        val context = RecordingContext(target)
        val highlighter = SandboxCodeHighlighter(context)
        assertNotNull(highlighter.highlightNow())

        InstrumentationRegistry.getInstrumentation().runOnMainSync { context.drop() }

        assertNull(highlighter.highlightNow())
        assertEquals(CodeTokenKind.KEYWORD, highlighter.highlightNow()?.firstOrNull()?.kind)
    }

    // code-blocks#AC-044
    @Test
    fun aRunOverTheTimeLimitLeavesTheCodePlainAndTheNextRunColorsIt() {
        val largest = "val name = \"value\" // note\n".repeat(MAX_HIGHLIGHTED_CODE_LENGTH / 27)
        val hurried = SandboxCodeHighlighter(target, SandboxLimits(1) { true })

        assertNull(runBlocking { hurried.highlight(largest, CodeLanguage.KOTLIN) })
        assertEquals(CodeTokenKind.KEYWORD, highlighter.highlightNow()?.firstOrNull()?.kind)
    }

    // code-blocks#AC-044
    @Test
    fun aRefusedEngineConnectionLeavesTheCodePlain() {
        assertNull(SandboxCodeHighlighter(RefusingContext(target)).highlightNow())
    }

    // code-blocks#AC-044
    @Test
    fun aForbiddenEngineConnectionLeavesTheCodePlain() {
        assertNull(SandboxCodeHighlighter(ForbiddingContext(target)).highlightNow())
    }

    // code-blocks#AC-043
    @Test
    fun leavingWhileTheEngineConnectsKeepsHighlightingUsable() = runBlocking {
        val context = HeldConnectionContext(target)
        val highlighter = SandboxCodeHighlighter(context)
        val leaving = launch(Dispatchers.Default) { highlighter.highlight("val a = 1", CodeLanguage.KOTLIN) }
        assertTrue(context.asked.await(5, TimeUnit.SECONDS))

        leaving.cancelAndJoin()
        context.connect()

        val tokens = withTimeout(10_000) { highlighter.highlight("val a = 1", CodeLanguage.KOTLIN) }
        assertEquals(CodeTokenKind.KEYWORD, tokens?.firstOrNull()?.kind)
    }

    private fun SandboxCodeHighlighter.highlightNow() = runBlocking { highlight("val a = 1", CodeLanguage.KOTLIN) }
}

private open class EngineContext(base: Context) : ContextWrapper(base) {
    override fun getApplicationContext(): Context = this
}

private class RefusingContext(base: Context) : EngineContext(base) {
    override fun bindService(service: Intent, connection: ServiceConnection, flags: Int): Boolean = false

    override fun unbindService(connection: ServiceConnection) = Unit
}

private class ForbiddingContext(base: Context) : EngineContext(base) {
    override fun bindService(service: Intent, connection: ServiceConnection, flags: Int): Boolean =
        throw SecurityException("The engine may not be bound")

    override fun unbindService(connection: ServiceConnection) = Unit
}

// Binds as asked and keeps the connection, so a test can drop it.
private class RecordingContext(base: Context) : EngineContext(base) {
    private var bound: ServiceConnection? = null

    override fun bindService(service: Intent, connection: ServiceConnection, flags: Int): Boolean {
        bound = connection
        return super.bindService(service, connection, flags)
    }

    fun drop() = checkNotNull(bound).onServiceDisconnected(ComponentName(this, "engine"))
}

// Accepts the binding and makes it only on `connect`, so a test can act while the engine is still connecting.
private class HeldConnectionContext(base: Context) : EngineContext(base) {
    val asked = CountDownLatch(1)
    private var held: (() -> Unit)? = null

    override fun bindService(service: Intent, connection: ServiceConnection, flags: Int): Boolean {
        held = { super.bindService(service, connection, flags) }
        asked.countDown()
        return true
    }

    override fun unbindService(connection: ServiceConnection) {
        if (held == null) super.unbindService(connection)
        held = null
    }

    fun connect() {
        held?.invoke()
        held = null
    }
}
