package com.example.notesapp

import android.app.Instrumentation
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import androidx.core.content.IntentCompat
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.example.notesapp.auth.Auth0Scenarios
import com.example.notesapp.auth.InitialAccount
import com.example.notesapp.auth.InitialAccountRule
import com.example.notesapp.auth.SessionStorage
import com.example.notesapp.auth.case
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private const val WAIT_MILLIS = 20_000L
private const val BODY = "editor_body"
private const val FIRST_LINE = "Milk, eggs, bread"
private const val STARTER = "flowchart TD\nA[Start]\nB[Finish]\nA --> B"

// Viewing, copying and sharing a diagram in the shipped app, through the real script engine and file provider.
@HiltAndroidTest
@OptIn(ExperimentalTestApi::class)
class NoteEditorMermaidViewJourneyTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val initialAccount = InitialAccountRule(hiltRule)

    @get:Rule(order = 2)
    val notes = NotesFixtureRule()

    @get:Rule(order = 3)
    val compose = createAndroidComposeRule<MainActivity>()

    // mermaid-diagrams#AC-003 mermaid-diagrams#AC-004 mermaid-diagrams#AC-005 mermaid-diagrams#AC-011
    // mermaid-diagrams#AC-013 mermaid-diagrams#AC-033 TC-US-2-PLATFORM
    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.O)
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun viewZoomCopyAndShareADiagramThenReturnToTheNote() {
        openGroceries()
        insertFlowchart()
        awaitSaved()
        val saves = notes.changes().size

        compose.onNodeWithTag("mermaid_view_chart").performScrollTo().performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("mermaid_chart_canvas"), WAIT_MILLIS)
        compose.onNodeWithTag("mermaid_fullscreen").performScrollTo().performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("mermaid_viewer_canvas"), WAIT_MILLIS)
        compose.onNodeWithTag("mermaid_zoom_value").assertTextEquals("100%")
        compose.onNodeWithTag("mermaid_zoom_in").performClick()
        compose.onNodeWithTag("mermaid_zoom_value").assertTextEquals("125%")
        compose.onNodeWithTag("mermaid_zoom_out").performClick()
        compose.onNodeWithTag("mermaid_zoom_out").performClick()
        compose.onNodeWithTag("mermaid_zoom_value").assertTextEquals("80%")
        compose.onNodeWithTag("mermaid_fit").performClick()
        compose.waitForIdle()
        val fitted = zoomValue()
        assertTrue("Fit gave $fitted", fitted != "80%")

        compose.onNodeWithTag("mermaid_copy_source").performClick()
        compose.waitUntil(WAIT_MILLIS) { clipboardText() == STARTER }

        val chooser = shareAndCancel()
        assertSharedSvg(chooser)
        // Leaving the chooser keeps the viewer as it was.
        compose.onNodeWithTag("mermaid_zoom_value").assertTextEquals(fitted)

        compose.onNodeWithTag("mermaid_viewer_back").performClick()
        compose.waitUntil(WAIT_MILLIS) { absent("mermaid_viewer_canvas") }
        compose.onNodeWithTag("mermaid_chart_canvas").assertExists()
        assertEquals("Viewing must not write the note", saves, notes.changes().size)
    }

    private fun shareAndCancel(): Intent {
        var seen: Intent? = null
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != Intent.ACTION_CHOOSER) return null
                seen = intent
                return Instrumentation.ActivityResult(0, null)
            }
        }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.addMonitor(monitor)
        try {
            compose.onNodeWithTag("mermaid_share_svg").performClick()
            compose.waitUntil(WAIT_MILLIS) { seen != null }
        } finally {
            instrumentation.removeMonitor(monitor)
        }
        return checkNotNull(seen)
    }

    private fun assertSharedSvg(chooser: Intent) {
        val send = checkNotNull(IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java))
        assertEquals("image/svg+xml", send.type)
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        val file = checkNotNull(IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val provider = checkNotNull(context.packageManager.resolveContentProvider(checkNotNull(file.authority), 0))
        assertFalse(provider.exported)
        assertTrue(provider.grantUriPermissions)
        val svg = context.contentResolver.openInputStream(file).use { checkNotNull(it).reader().readText() }
        assertTrue(svg.startsWith("<svg"))
        assertTrue(svg.contains(">Start</text>") && svg.contains(">Finish</text>"))
        assertFalse(svg.contains("href") || svg.contains("<style") || svg.contains("<script"))
    }

    private fun insertFlowchart() {
        compose.onNodeWithTag(BODY).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(BODY).performTextInputSelection(TextRange(FIRST_LINE.length))
        compose.onNodeWithTag("editor_tool_add").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("basic_blocks_panel"), WAIT_MILLIS)
        compose.onNodeWithTag("basic_blocks_panel").performScrollToNode(hasTestTag("editor_block_mermaid"))
        compose.onNodeWithTag("editor_block_mermaid").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("mermaid_template_flowchart"), WAIT_MILLIS)
        compose.onNodeWithTag("mermaid_template_flowchart").performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun openGroceries() {
        Auth0Scenarios.load("notes-authenticated-titles.json").case("titlesLoaded")
        compose.waitUntilAtLeastOneExists(hasTestTag("notes_title_card"), WAIT_MILLIS)
        compose.onNodeWithText("Groceries").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(BODY), WAIT_MILLIS)
        compose.waitUntil(WAIT_MILLIS) {
            val body = compose.onAllNodesWithTag(BODY).fetchSemanticsNodes().first()
            body.config[SemanticsProperties.EditableText].text.isNotEmpty()
        }
    }

    private fun awaitSaved() = compose.waitUntil(WAIT_MILLIS) {
        notes.changes().isNotEmpty() && absent("editor_sync_status")
    }

    private fun absent(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty()

    private fun zoomValue(): String = compose.onNodeWithTag("mermaid_zoom_value").fetchSemanticsNode()
        .config[SemanticsProperties.Text].joinToString { it.text }

    private fun clipboardText(): String {
        var text = ""
        compose.runOnUiThread {
            val clipboard = compose.activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            text = clipboard.primaryClip?.getItemAt(0)?.text.toString()
        }
        return text
    }
}
