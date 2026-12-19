package com.example.notesapp

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Typeface
import android.text.SpannableString
import android.text.style.StyleSpan
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.platform.app.InstrumentationRegistry
import com.example.notesapp.auth.Auth0Scenarios
import com.example.notesapp.auth.InitialAccount
import com.example.notesapp.auth.InitialAccountRule
import com.example.notesapp.auth.SessionStorage
import com.example.notesapp.auth.case
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private const val WAIT_MILLIS = 10_000L
private const val HOME_ADD = "home_floating_add"
private const val HOME_NOTE = "notes_title_card"
private const val BODY = "editor_body"
private const val BACK = "editor_back"
private const val FORMAT = "editor_tool_format"
private const val BOLD = "editor_format_bold"
private const val BOLD_WEIGHT = 700
private const val RAIL_GAP_DP = 6f
private const val ROW_GAP_DP = 8f
private const val ROUNDING_PX = 3f

// TC-US-2-PLATFORM: the shipped MainActivity on the real emulator (API 34) with its real soft keyboard, input
// connection, selection handling, clipboard and encrypted draft store. The IME's own path is driven through the
// body field's InputConnection (setComposingText, commitText), which is the call sequence a keyboard makes.
@HiltAndroidTest
@OptIn(ExperimentalTestApi::class)
class NoteEditorFormattingPlatformTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val initialAccount = InitialAccountRule(hiltRule)

    @get:Rule(order = 2)
    val notes = NotesFixtureRule()

    @get:Rule(order = 3)
    val compose = createAndroidComposeRule<MainActivity>()

    // state:UI-21 state:UI-22 state:UI-23 note-editor#AC-030 note-editor#AC-058 note-editor#AC-060
    // note-editor#AC-061 intent#SC-010
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun theFormatRowStaysAboveTheOpenKeyboardAndKeepsFocusAndSelectionThroughEveryControl() {
        // Shared scenario: notes-authenticated-titles.json (fixture base)
        openNewEditor()
        compose.onNodeWithTag(BODY).performTextInput("Roadmap item")
        compose.onNodeWithTag(BODY).performClick()
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        compose.onNodeWithTag(BODY).performTextInputSelection(TextRange(0, 7))
        compose.waitUntil(WAIT_MILLIS) { gapAbove("editor_tool_add") in 0f..(RAIL_GAP_DP * density() + ROUNDING_PX) }

        compose.onNodeWithTag(FORMAT).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(BOLD), WAIT_MILLIS)
        assertTrue(imeVisible())
        compose.waitUntil(WAIT_MILLIS) { gapAbove(BOLD) in 0f..(ROW_GAP_DP * density() + ROUNDING_PX) }
        assertEquals(TextRange(0, 7), selection())
        compose.onNodeWithTag(BODY).assertIsFocused()

        compose.onNodeWithTag(BOLD).performClick()
        compose.waitForIdle()
        assertTrue(drawnSpans().any { it.start == 0 && it.end == 7 && it.item.fontWeight?.weight == BOLD_WEIGHT })
        assertEquals("active", stateOf(BOLD))
        assertTrue(imeVisible())
        assertEquals(TextRange(0, 7), selection())
        compose.onNodeWithTag(BODY).assertIsFocused()

        compose.onNodeWithTag("editor_format_collapse").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_tool_add"), WAIT_MILLIS)
        assertTrue(imeVisible())
        assertEquals(TextRange(0, 7), selection())
        compose.onNodeWithTag(BODY).assertIsFocused()
        compose.onNodeWithTag("editor_tool_add").assertIsDisplayed()
    }

    // note-editor#AC-049 note-editor#AC-002 intent#SC-010
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun composingTextFromTheInputMethodLosesNothingAndTakesTheMarksChosenForTyping() {
        // Shared scenario: notes-authenticated-titles.json (fixture base)
        openNewEditor()
        compose.onNodeWithTag(BODY).performClick()
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        compose.onNodeWithTag(FORMAT).performClick()
        compose.onNodeWithTag(BOLD).performClick()
        compose.waitForIdle()

        val connection = inputConnection()
        onUi {
            connection.setComposingText("n", 1)
            connection.setComposingText("ni", 1)
            connection.setComposingText("你", 1)
            connection.finishComposingText()
        }
        compose.waitForIdle()
        onUi { connection.commitText(" plain", 1) }
        compose.waitForIdle()

        assertEquals("你 plain", bodyText())
        assertTrue(drawnSpans().any { it.start == 0 && it.end >= 1 && it.item.fontWeight?.weight == BOLD_WEIGHT })
        assertTrue(imeVisible())
    }

    // note-editor#AC-049 intent#SC-010
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun styledTextOnTheClipboardIsPastedAsPlainText() {
        // Shared scenario: notes-authenticated-titles.json (fixture base)
        openNewEditor()
        compose.onNodeWithTag(BODY).performClick()
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        val styled = SpannableString("pasted bold").apply { setSpan(StyleSpan(Typeface.BOLD), 0, 6, 0) }
        onUi { clipboard().setPrimaryClip(ClipData.newPlainText("styled", styled)) }

        compose.onNodeWithTag(BODY).performSemanticsAction(SemanticsActions.PasteText)
        compose.waitForIdle()

        assertEquals("pasted bold", bodyText())
        // The keyboard may underline the word it composes (an unspecified-colour decoration of the composing range); a
        // mark would be bold, italic or monospace here.
        val marks = drawnSpans().filter {
            it.item.fontWeight != null || it.item.fontStyle != null || it.item.fontFamily != null
        }
        assertTrue("Pasted styling must be dropped: $marks", marks.isEmpty())
    }

    // note-editor#AC-060 intent#SC-010
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun aLongPressSelectsAWordWithItsHandlesAndTheFormatRowKeepsThatSelection() {
        // Shared scenario: notes-authenticated-titles.json (fixture base)
        openNewEditor()
        compose.onNodeWithTag(BODY).performTextInput("Roadmap item")
        compose.onNodeWithTag(BODY).performTouchInput { longClick(Offset(40f, 20f)) }
        compose.waitUntil(WAIT_MILLIS) { !selection().collapsed }
        val picked = selection()
        compose.onNodeWithTag(FORMAT).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(BOLD), WAIT_MILLIS)

        compose.onNodeWithTag(BOLD).performClick()
        compose.waitForIdle()

        assertEquals(picked, selection())
        assertTrue(drawnSpans().any { it.start == picked.min && it.end == picked.max })
        assertTrue(imeVisible())
    }

    // note-editor#AC-074 intent#SC-008 (leaving the editor and reopening it through the real encrypted draft store)
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun aFormattedUnsavedDraftSurvivesLeavingAndReopeningThroughTheRealKeystore() {
        // Shared scenario: notes-authenticated-titles.json (fixture base)
        openNewEditor()
        compose.onNodeWithTag(BODY).performTextInput("Draft formatted text")
        compose.onNodeWithTag(BODY).performTextInputSelection(TextRange(0, 5))
        compose.onNodeWithTag(FORMAT).performClick()
        compose.onNodeWithTag(BOLD).performClick()
        compose.waitUntilAtLeastOneExists(hasText("Pending sync"), WAIT_MILLIS)
        compose.onNodeWithTag(BACK).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)

        compose.onNodeWithText("Draft formatted text").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(BODY), WAIT_MILLIS)

        assertEquals("Draft formatted text", bodyText())
        assertTrue(drawnSpans().any { it.start == 0 && it.end == 5 && it.item.fontWeight?.weight == BOLD_WEIGHT })
        assertTrue(notes.createBodies().isEmpty())
    }

    // note-editor#AC-067 intent#SC-005 (a formatted note saved and reopened)
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-document", outcomes = ["saved"])
    fun aFormattedNoteIsSavedWithItsMarksAndReopensWithTheSameTextAndMarks() {
        // Shared scenario: notes-authenticated-titles.json, note-editor-sync-save.json (fixture base)
        Auth0Scenarios.load("notes-authenticated-titles.json").case("titlesLoaded")
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.onNodeWithText("Groceries").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(BODY), WAIT_MILLIS)
        compose.waitUntil(WAIT_MILLIS) { bodyText().startsWith("First") }
        compose.onNodeWithTag(BODY).performClick()
        compose.onNodeWithTag(BODY).performTextInputSelection(TextRange(0, 5))
        compose.onNodeWithTag(FORMAT).performClick()
        compose.onNodeWithTag(BOLD).performClick()
        compose.waitUntil(WAIT_MILLIS) { notes.changes().isNotEmpty() }
        assertTrue(notes.changes().last().second, notes.changes().last().second.contains("\\\"bold\\\""))

        compose.onNodeWithTag(BACK).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.onNodeWithText("Groceries").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(BODY), WAIT_MILLIS)
        compose.waitUntil(WAIT_MILLIS) { bodyText().startsWith("First") }

        assertEquals("First\nSecond", bodyText())
        assertTrue(drawnSpans().any { it.start == 0 && it.end == 5 && it.item.fontWeight?.weight == BOLD_WEIGHT })
    }

    private fun openNewEditor() {
        Auth0Scenarios.load("notes-authenticated-titles.json").case("titlesLoaded")
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.onNodeWithTag(HOME_ADD).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(BODY), WAIT_MILLIS)
    }

    private fun onUi(block: () -> Unit) = compose.runOnUiThread(block)

    private fun inputConnection(): InputConnection {
        var connection: InputConnection? = null
        onUi { connection = compose.activity.currentFocus?.onCreateInputConnection(EditorInfo()) }
        return checkNotNull(connection) { "The focused view offered no input connection" }
    }

    private fun clipboard(): ClipboardManager = InstrumentationRegistry.getInstrumentation().targetContext
        .getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    private fun density(): Float =
        InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density

    private fun selection(): TextRange =
        compose.onNodeWithTag(BODY).fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]

    private fun bodyText(): String =
        compose.onNodeWithTag(BODY).fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    private fun stateOf(tag: String): String? =
        compose.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)

    private fun drawnSpans(): List<AnnotatedString.Range<SpanStyle>> {
        val layouts = mutableListOf<TextLayoutResult>()
        val node = compose.onNodeWithTag(BODY).fetchSemanticsNode()
        assertTrue(node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts))
        return layouts.single().layoutInput.text.spanStyles
    }

    private fun gapAbove(tag: String): Float =
        keyboardTop() - compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow.bottom

    private fun imeVisible(): Boolean {
        var visible = false
        onUi {
            visible = ViewCompat.getRootWindowInsets(compose.activity.window.decorView)
                ?.isVisible(WindowInsetsCompat.Type.ime()) == true
        }
        return visible
    }

    private fun keyboardTop(): Float {
        var top = Float.MAX_VALUE
        onUi {
            val root = compose.activity.window.decorView
            val insets = ViewCompat.getRootWindowInsets(root)
            if (insets?.isVisible(WindowInsetsCompat.Type.ime()) == true) {
                top = root.height - insets.getInsets(WindowInsetsCompat.Type.ime()).bottom.toFloat()
            }
        }
        return top
    }
}
