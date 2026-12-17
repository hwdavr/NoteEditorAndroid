package com.example.notesapp

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import com.example.notesapp.auth.Auth0Scenarios
import com.example.notesapp.auth.Auth0Scenarios.hostedLogin
import com.example.notesapp.auth.Auth0Scenarios.hostedLogout
import com.example.notesapp.auth.FakeAuth0Gateway
import com.example.notesapp.auth.InitialAccount
import com.example.notesapp.auth.InitialAccountRule
import com.example.notesapp.auth.RetainEditorDrafts
import com.example.notesapp.auth.SessionStorage
import com.example.notesapp.auth.targetContext
import com.example.notesapp.data.auth.local.AndroidSessionStore
import com.example.notesapp.domain.notes.editor.DraftStore
import com.example.notesapp.domain.notes.editor.VerifiedDraftAccount
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private const val WAIT_MILLIS = 10_000L
private const val SETTLE_MILLIS = 1_000L
private const val SETTINGS_TAB = "sample_tab_settings"
private const val SETTINGS_CONTENT = "sample_settings_content"
private const val SIGN_OUT = "settings_sign_out"
private const val ONBOARDING = "onboarding_content"
private const val LOG_IN = "onboarding_log_in"
private const val HOME_TAB = "sample_tab_home"
private const val HOME_NOTE = "notes_title_card"
private const val EDITOR_BODY = "editor_body"
private const val EDITOR_BACK = "editor_back"
private const val GROCERIES = "Groceries"
private const val ACCOUNT_ONE_TEXT = "account one draft"

// TC-US-2-05 (note-editor AC-021), two invocations: account one leaves an unsent edit, then account two signs in on the
// same device and must not see it. The late-answer part of AC-021 spans a process boundary here, so it is not covered.
@HiltAndroidTest
@OptIn(ExperimentalTestApi::class)
class AccountDraftIsolationTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val initialAccount = InitialAccountRule(hiltRule)

    @get:Rule(order = 2)
    val notes = NotesFixtureRule()

    @get:Rule(order = 3)
    val compose = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var gateway: FakeAuth0Gateway

    @Inject
    lateinit var drafts: DraftStore

    @Inject
    lateinit var account: VerifiedDraftAccount

    // TC-US-2-05 (first run): note-editor#AC-021. Starts from an empty draft store, then leaves an edit whose save is
    // refused, so it stays local. Shared scenario fixture: `note-editor-sync-save.json` (`read-only` outcome).
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @RetainEditorDrafts
    @NotesScenario("note-editor-home", outcomes = ["read-only"])
    fun accountOneUnsentEditStaysLocal() {
        // Shared scenario fixture: `note-editor-sync-save.json`
        targetContext().noBackupFilesDir.resolve("editor-drafts-v2").deleteRecursively()
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.onNodeWithText(GROCERIES).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(EDITOR_BODY), WAIT_MILLIS)
        val node = compose.onNodeWithTag(EDITOR_BODY)
        val current = node.fetchSemanticsNode().config[SemanticsProperties.EditableText].text
        node.performTextReplacement("$current $ACCOUNT_ONE_TEXT")
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_save_error_dialog"), WAIT_MILLIS)
        assertEquals(1, notes.changes().size)
    }

    // TC-US-2-05 (second run): note-editor#AC-021. Runs as a different signed-in account on the same device and must not
    // see account one's text. Shared scenario fixture: `note-editor-sync-save.json` (account two).
    @Test
    @InitialAccount(
        grant = "authorizationCodeGrant",
        storage = SessionStorage.DEVICE,
        subject = "fixture|account-two"
    )
    @RetainEditorDrafts
    @NotesScenario("note-editor-home")
    fun accountTwoDoesNotSeeAccountOneUnsentEdit() {
        assertEquals("fixture|account-two", runBlocking { AndroidSessionStore(targetContext()).read()?.subject })
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        assertTrue(
            "A different signed-in account must not see the first account's unsent edit",
            compose.onAllNodesWithTag(HOME_NOTE).fetchSemanticsNodes().none { node ->
                node.config[SemanticsProperties.Text].any { it.text.contains(ACCOUNT_ONE_TEXT) }
            }
        )
        compose.onNodeWithText(GROCERIES).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(EDITOR_BODY), WAIT_MILLIS)
        compose.onNodeWithTag(EDITOR_BODY).assertTextContains("Milk, eggs, bread", substring = true)
        compose.onNodeWithTag(EDITOR_BACK).performClick()
        assertTrue(notes.changes().isEmpty())
    }

    // TC-US-2-05 (same process): note-editor#AC-021. Account one's save is held, so its answer is late. Account one
    // signs out and account two signs in on the same process; only then is the late account-one answer released. Account
    // two must not see account one's text, and the late answer must not change its screen.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"], holdFirstChange = true)
    fun lateAccountOneAnswerAfterSwitchDoesNotReachAccountTwo() {
        // Shared scenario fixture: `note-editor-sync-save.json` (`saved`, held)
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        val firstSubject = runBlocking { AndroidSessionStore(targetContext()).read()?.subject }
        compose.onNodeWithText(GROCERIES).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(EDITOR_BODY), WAIT_MILLIS)
        val node = compose.onNodeWithTag(EDITOR_BODY)
        val current = node.fetchSemanticsNode().config[SemanticsProperties.EditableText].text
        node.performTextReplacement("$current $ACCOUNT_ONE_TEXT")
        compose.waitUntil(WAIT_MILLIS) { notes.receivedRequests().any { it.method == "PATCH" } }

        compose.onNodeWithTag(EDITOR_BACK).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_TAB), WAIT_MILLIS)
        gateway.logoutBehavior = hostedLogout(Auth0Scenarios.load("auth0-logout.json"), "logoutSuccess")
        compose.onNodeWithTag(SETTINGS_TAB).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(SETTINGS_CONTENT), WAIT_MILLIS)
        compose.onNodeWithTag(SIGN_OUT).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(ONBOARDING), WAIT_MILLIS)

        val grants = Auth0Scenarios.load("auth0-token-grants.json")
        gateway.loginBehavior = hostedLogin(
            Auth0Scenarios.load("auth0-authorization.json"),
            "callbackSecondAccount",
            grants
        )
        compose.onNodeWithTag(LOG_IN).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_TAB), WAIT_MILLIS)
        val secondSubject = runBlocking { AndroidSessionStore(targetContext()).read()?.subject }
        assertTrue(
            "Sign-in must switch to a different account",
            secondSubject != null && secondSubject != firstSubject
        )
        assertNoAccountOneDraft()
        assertNoAccountOneText()

        notes.releaseChange()
        // The released answer must be returned before the test ends; wait for that answer, not for any served response.
        assertTrue("The held account-one answer was not returned", notes.awaitChangeAnswered())
        compose.waitForIdle()
        Thread.sleep(SETTLE_MILLIS)
        assertNoAccountOneDraft()
        assertNoAccountOneText()
        assertEquals(0, notes.createBodies().size)
    }

    // The store of the signed-in account two holds no draft; account one's draft lives in account one's container.
    private fun assertNoAccountOneDraft() {
        val identity = checkNotNull(account.currentIdentity()) { "No verified session" }
        assertTrue(
            "Account two has no local drafts from account one",
            runBlocking { drafts.list(identity) }.isEmpty()
        )
    }

    private fun assertNoAccountOneText() {
        assertTrue(
            "Account two must not see account one's unsent text",
            compose.onAllNodesWithTag(HOME_NOTE).fetchSemanticsNodes().none { node ->
                node.config[SemanticsProperties.Text].any { it.text.contains(ACCOUNT_ONE_TEXT) }
            }
        )
    }
}
