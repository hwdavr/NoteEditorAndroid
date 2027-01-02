package com.example.notesapp

import android.accessibilityservice.AccessibilityService
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.platform.app.InstrumentationRegistry
import com.example.notesapp.auth.InitialAccount
import com.example.notesapp.auth.InitialAccountRule
import com.example.notesapp.auth.SessionStorage
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

private const val WAIT_MILLIS = 20_000L
private const val BACK_ATTEMPTS = 6
private const val BACK_EFFECT_MILLIS = 10_000L
private const val BROWSER_PACKAGE = "com.android.chrome"

// The shipped app handing a bookmark to the device's own browser, and coming back from it.
@HiltAndroidTest
@OptIn(ExperimentalTestApi::class)
class NoteEditorBookmarkBrowserTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val initialAccount = InitialAccountRule(hiltRule)

    @get:Rule(order = 2)
    val notes = NotesFixtureRule()

    @get:Rule(order = 3)
    val page = LoopbackPageRule()

    @get:Rule(order = 4)
    val compose = createAndroidComposeRule<MainActivity>()

    // TC-US-1-PLATFORM. web-bookmarks#AC-010 web-bookmarks#AC-029 web-bookmarks#AC-011 intent#SC-002
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun aTapOpensTheSystemBrowserAndReturnsOrSaysItCannot() {
        val address = "${page.baseAddress}/guide?from=note"
        compose.openGroceries()
        compose.addBookmark(address)

        compose.onNodeWithTag("bookmark_block").performClick()
        val request = page.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/guide?from=note", request.path)
        returnFromBrowser()
        compose.onNodeWithTag("bookmark_saved_address", useUnmergedTree = true).assertTextEquals(address)
        compose.onNodeWithTag("editor_title").assertTextEquals("Groceries")

        try {
            shell("pm disable-user --user 0 $BROWSER_PACKAGE")
            compose.onNodeWithTag("bookmark_block").performClick()
            compose.waitUntilAtLeastOneExists(hasTestTag("bookmark_browser_error"), WAIT_MILLIS)
            compose.onNodeWithTag("bookmark_browser_error_ok").performClick()
            compose.onNodeWithTag("bookmark_block").assertIsDisplayed()
        } finally {
            shell("pm enable $BROWSER_PACKAGE")
        }
    }

    // The browser may show its own prompts first, so Back is sent until the note is in front again. Each Back is given
    // time to act before the next: one still queued when the note returns would leave the note, then the app. The page
    // can be requested before the browser has covered the note, so its arrival in front is waited for too.
    private fun returnFromBrowser() {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        compose.waitUntil(WAIT_MILLIS) { !inFront() }
        var attempts = 0
        while (!inFront() && attempts < BACK_ATTEMPTS) {
            automation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            val nextBackAt = SystemClock.uptimeMillis() + BACK_EFFECT_MILLIS
            compose.waitUntil(WAIT_MILLIS) { inFront() || SystemClock.uptimeMillis() >= nextBackAt }
            attempts++
        }
        compose.waitUntil(WAIT_MILLIS) { inFront() }
        compose.waitUntilAtLeastOneExists(hasTestTag("bookmark_block"), WAIT_MILLIS)
    }

    private fun inFront() =
        compose.activity.lifecycle.currentState == Lifecycle.State.RESUMED && compose.activity.hasWindowFocus()

    private fun shell(command: String) {
        val output = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes() }
    }
}
