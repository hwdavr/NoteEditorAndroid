package com.example.notesapp

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.notesapp.auth.Auth0Scenarios
import com.example.notesapp.data.highlight.SandboxCodeHighlighter
import com.example.notesapp.domain.notes.editor.highlight.CodeLanguage
import com.example.notesapp.domain.notes.editor.highlight.CodeToken
import com.example.notesapp.domain.notes.editor.highlight.CodeTokenKind
import com.example.notesapp.domain.notes.editor.highlight.MAX_HIGHLIGHTED_CODE_LENGTH
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

// The real boundary: highlight.js in this device's JavaScript sandbox. A device without the sandbox fails these.
@RunWith(AndroidJUnit4::class)
class CodeHighlighterPlatformTest {
    private val highlighter = SandboxCodeHighlighter(InstrumentationRegistry.getInstrumentation().targetContext)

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
}
