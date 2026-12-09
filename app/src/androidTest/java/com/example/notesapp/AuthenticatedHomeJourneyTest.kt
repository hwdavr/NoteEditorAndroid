package com.example.notesapp

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import com.example.notesapp.auth.Auth0Scenarios
import com.example.notesapp.auth.FakeAuth0Gateway
import com.example.notesapp.auth.InitialAccount
import com.example.notesapp.auth.InitialAccountRule
import com.example.notesapp.auth.SessionStorage
import com.example.notesapp.auth.SwitchableSessionStore
import com.example.notesapp.auth.case
import com.example.notesapp.auth.targetContext
import com.example.notesapp.data.auth.local.AndroidSessionStore
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private const val WAIT_MILLIS = 10_000L
private const val ONBOARDING = "onboarding_content"
private const val ONBOARDING_EXPIRED = "onboarding_session_expired"
private const val HOME_TAB = "sample_tab_home"
private const val FOLDERS_TAB = "sample_tab_folders"
private const val SETTINGS_TAB = "sample_tab_settings"
private const val SIGN_OUT = "settings_sign_out"
private const val NOTE_CARD = "notes_title_card"
private const val ALL_NOTES_CARD = "home_all_notes_card"
private const val FOLDER_CARD = "home_folder_card"
private const val LOAD_PROGRESS = "notes_load_progress"
private const val LOAD_ERROR = "notes_load_error"
private const val RETRY = "notes_retry"
private const val EMPTY_MESSAGE = "notes_empty_message"
private const val TITLE_LIST = "notes_title_list"
private const val EXPIRED_TEXT = "Your session has expired. Please log in again."
private const val LOAD_ERROR_TEXT = "Couldn't load your previews."
private const val EMPTY_TEXT = "No notes yet"
private const val UNTITLED_TEXT = "Untitled note"

// Instrumented rows for authenticated Home and 401 recovery. The shipping MainActivity runs the real repositories and
// ViewModels; Notes traffic goes to the loopback NotesFixture, the hosted sign-out is the FakeAuth0Gateway, and the
// refresh grant is scripted from notes-authenticated-titles.json.
@HiltAndroidTest
@OptIn(ExperimentalTestApi::class)
class AuthenticatedHomeJourneyTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val initialAccount = InitialAccountRule(hiltRule)

    @get:Rule(order = 2)
    val notes = NotesFixtureRule()

    @get:Rule(order = 3)
    val compose = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var store: SwitchableSessionStore

    @Inject
    lateinit var gateway: FakeAuth0Gateway

    // Real device boundary: the seeded session is in AndroidKeyStore and the loopback Notes fixture answers the
    // shipping Home request. Token rotation must reach the device store before the retry is sent.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("unauthorizedRecovered")
    fun testAuthenticationRecoverAnUnauthorizedRequest() {
        Auth0Scenarios.load("notes-authenticated-titles.json").case("unauthorizedRecovered")
        val grant = Auth0Scenarios.load("auth0-token-grants.json").case("authorizationCodeGrant")
        val rotated = Auth0Scenarios.load("notes-authenticated-titles.json")
            .getJSONObject("renewalResponses").getJSONObject("rotated").getJSONObject("body")
        awaitTag(NOTE_CARD)
        compose.onNodeWithText("Groceries").assertIsDisplayed()
        compose.onAllNodesWithTag(NOTE_CARD).assertCountEquals(1)
        val request = notes.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/v1/items", request.path)
        assertEquals(null, request.query)
        assertEquals(401, request.status)
        val retried = notes.takeRequest()
        assertEquals("GET", retried.method)
        assertEquals("/v1/items", retried.path)
        assertEquals(200, retried.status)
        assertEquals(1, notes.renewalCalls())
        assertTrue(retried.credential != request.credential)
        val persisted = runBlocking { AndroidSessionStore(targetContext()).read() }
        assertEquals(rotated.getString("refresh_token"), persisted?.refreshToken)
        assertEquals(grant.getString("subject"), persisted?.subject)
    }

    @Test
    @InitialAccount(grant = "authorizationCodeGrant")
    @NotesScenario("unauthorizedRetryRejected")
    fun testAuthenticationRetryIsRejected() {
        Auth0Scenarios.load("notes-authenticated-titles.json").case("unauthorizedRetryRejected")
        Auth0Scenarios.load("auth0-token-grants.json").case("authorizationCodeGrant")
        awaitTag(ONBOARDING_EXPIRED)
        compose.onNodeWithTag(ONBOARDING).assertIsDisplayed()
        compose.onNodeWithText(EXPIRED_TEXT).assertIsDisplayed()
        compose.onNodeWithTag(HOME_TAB).assertDoesNotExist()
        val original = notes.takeRequest()
        assertEquals(401, original.status)
        val retried = notes.takeRequest()
        assertEquals(401, retried.status)
        assertEquals(2, notes.receivedRequests().size)
        assertEquals(1, notes.renewalCalls())
        assertNull(runBlocking { store.read() })
    }

    @Test
    @InitialAccount(grant = "profileEmailOnly")
    @NotesScenario("unauthorizedWithoutRefreshToken")
    fun testAuthenticationNoRenewalCredential() {
        Auth0Scenarios.load("notes-authenticated-titles.json").case("unauthorizedWithoutRefreshToken")
        Auth0Scenarios.load("auth0-token-grants.json").case("profileEmailOnly")
        awaitTag(ONBOARDING_EXPIRED)
        compose.onNodeWithText(EXPIRED_TEXT).assertIsDisplayed()
        val only = notes.takeRequest()
        assertEquals(401, only.status)
        assertEquals(1, notes.receivedRequests().size)
        assertEquals(0, notes.renewalCalls())
        assertNull(runBlocking { store.read() })
    }

    @Test
    @InitialAccount(grant = "authorizationCodeGrant")
    @NotesScenario("renewalDefinitivelyRejected")
    fun testAuthenticationRequireLoginAfterDefinitiveRenewalRejection() {
        Auth0Scenarios.load("notes-authenticated-titles.json").case("renewalDefinitivelyRejected")
        Auth0Scenarios.load("auth0-token-grants.json").case("authorizationCodeGrant")
        awaitTag(ONBOARDING_EXPIRED)
        compose.onNodeWithText(EXPIRED_TEXT).assertIsDisplayed()
        val only = notes.takeRequest()
        assertEquals(401, only.status)
        assertEquals(1, notes.receivedRequests().size)
        assertEquals(1, notes.renewalCalls())
        assertNull(runBlocking { store.read() })
    }

    // Home shows the loading state until the held Notes response is released.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant")
    @NotesScenario("loadingPending")
    fun testNoteManagementLoadNoteTitles() {
        Auth0Scenarios.load("notes-authenticated-titles.json").case("loadingPending")
        Auth0Scenarios.load("auth0-token-grants.json").case("authorizationCodeGrant")
        awaitTag(LOAD_PROGRESS)
        compose.onNodeWithTag(LOAD_PROGRESS).assertIsDisplayed()
        compose.onAllNodesWithTag(LOAD_PROGRESS).assertCountEquals(1)
        compose.onAllNodesWithTag(NOTE_CARD).assertCountEquals(0)
        val pending = notes.takeRequest()
        assertEquals(200, pending.status)
        notes.releaseHeld()
        awaitTag(NOTE_CARD)
        compose.onNodeWithText("Groceries").assertIsDisplayed()
        compose.onNodeWithTag(LOAD_PROGRESS).assertDoesNotExist()
    }

    @Test
    @InitialAccount(grant = "authorizationCodeGrant")
    @NotesScenario("titlesLoaded")
    fun testNoteManagementDisplayAvailableNoteTitles() {
        Auth0Scenarios.load("notes-authenticated-titles.json").case("titlesLoaded")
        Auth0Scenarios.load("auth0-token-grants.json").case("authorizationCodeGrant")
        awaitTag(TITLE_LIST)
        compose.onNodeWithText("Groceries").assertIsDisplayed()
        compose.onAllNodesWithTag(NOTE_CARD).assertCountEquals(3)
        compose.onAllNodesWithText(UNTITLED_TEXT).assertCountEquals(2)
        compose.onNodeWithText("Milk, eggs, bread").assertIsDisplayed()
        compose.onNodeWithText("Untitled body text").assertIsDisplayed()
        compose.onNodeWithText("Whitespace title body").assertIsDisplayed()
        compose.onNodeWithTag(EMPTY_MESSAGE).assertDoesNotExist()
        assertEquals(1, notes.receivedRequests().size)
    }

    @Test
    @InitialAccount(grant = "authorizationCodeGrant")
    @NotesScenario("emptyList")
    fun testNoteManagementDisplayAnEmptyList() {
        Auth0Scenarios.load("notes-authenticated-titles.json").case("emptyList")
        Auth0Scenarios.load("auth0-token-grants.json").case("authorizationCodeGrant")
        awaitTag(EMPTY_MESSAGE)
        compose.onNodeWithTag(EMPTY_MESSAGE).assertIsDisplayed()
        compose.onNodeWithText(EMPTY_TEXT).assertIsDisplayed()
        compose.onAllNodesWithTag(NOTE_CARD).assertCountEquals(0)
        compose.onNodeWithTag(HOME_TAB).assertIsSelected()
    }

    @Test
    @InitialAccount(grant = "authorizationCodeGrant")
    @NotesScenario("loadError")
    fun testNoteManagementShowARecoverableLoadError() {
        Auth0Scenarios.load("notes-authenticated-titles.json").case("loadError")
        Auth0Scenarios.load("auth0-token-grants.json").case("authorizationCodeGrant")
        awaitTag(LOAD_ERROR)
        compose.onNodeWithText(LOAD_ERROR_TEXT).assertIsDisplayed()
        compose.onNodeWithTag(RETRY).assertIsDisplayed()
        compose.onNodeWithTag(HOME_TAB).assertIsDisplayed()
        compose.onNodeWithTag(ONBOARDING).assertDoesNotExist()
        assertEquals(1, notes.receivedRequests().size)
        assertEquals(0, notes.renewalCalls())
    }

    @Test
    @InitialAccount(grant = "authorizationCodeGrant")
    @NotesScenario("retryHeldAfterLoadError")
    fun testNoteManagementRetryLoadingTitles() {
        Auth0Scenarios.load("notes-authenticated-titles.json").case("retryHeldAfterLoadError")
        Auth0Scenarios.load("auth0-token-grants.json").case("authorizationCodeGrant")
        awaitTag(RETRY)
        val first = notes.takeRequest()
        assertEquals(500, first.status)
        compose.onNodeWithTag(RETRY).performClick()
        awaitTag(LOAD_PROGRESS)
        compose.onNodeWithTag(LOAD_PROGRESS).assertIsDisplayed()
        compose.onAllNodesWithTag(LOAD_PROGRESS).assertCountEquals(1)
        compose.onAllNodesWithTag(NOTE_CARD).assertCountEquals(0)
        val retried = notes.takeRequest()
        assertEquals(200, retried.status)
        notes.releaseHeld()
        awaitTag(NOTE_CARD)
        compose.onNodeWithText("Groceries").assertIsDisplayed()
        assertEquals(2, notes.receivedRequests().size)
        assertEquals(0, notes.renewalCalls())
    }

    // The held load belongs to the signed-in session; signing out before it is released must discard its result.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant")
    @NotesScenario("staleSignOutDiscardsPendingLoad")
    fun testNoteManagementDiscardTitlesOnSessionChange() {
        Auth0Scenarios.load("notes-authenticated-titles.json").case("staleSignOutDiscardsPendingLoad")
        Auth0Scenarios.load("auth0-token-grants.json").case("authorizationCodeGrant")
        awaitTag(LOAD_PROGRESS)
        val pending = notes.takeRequest()
        assertEquals(200, pending.status)
        compose.onNodeWithTag(SETTINGS_TAB).performClick()
        compose.onNodeWithTag(SIGN_OUT).performClick()
        awaitTag(ONBOARDING)
        notes.releaseHeld()
        compose.waitUntil(WAIT_MILLIS) { notes.servedCount() >= 1 }
        compose.onNodeWithTag(ONBOARDING).assertIsDisplayed()
        compose.onNodeWithTag(HOME_TAB).assertDoesNotExist()
        compose.onAllNodesWithTag(NOTE_CARD).assertCountEquals(0)
        assertEquals(1, notes.receivedRequests().size)
        assertNull(runBlocking { store.read() })
    }

    // Tab changes keep the activity-scoped Home titles; the return to Home must not reload from the service.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesRetainedAcrossTabs")
    fun testNoteManagementReturnToHomeWithinTheSameSession() {
        Auth0Scenarios.load("notes-authenticated-titles.json").case("titlesRetainedAcrossTabs")
        Auth0Scenarios.load("auth0-token-grants.json").case("authorizationCodeGrant")
        awaitTag(NOTE_CARD)
        compose.onNodeWithText("Groceries").assertIsDisplayed()
        compose.onNodeWithTag(FOLDERS_TAB).performClick()
        compose.onNodeWithTag(FOLDERS_TAB).assertIsSelected()
        compose.onNodeWithTag(HOME_TAB).performClick()
        compose.onNodeWithTag(HOME_TAB).assertIsSelected()
        compose.onNodeWithText("Groceries").assertIsDisplayed()
        compose.onAllNodesWithTag(NOTE_CARD).assertCountEquals(1)
        assertEquals(1, notes.receivedRequests().count { it.query == null })
        assertEquals(0, notes.renewalCalls())
    }

    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("home-preview-items")
    fun tabReturnPreservesContent() {
        Auth0Scenarios.load("home-preview-items.json").getJSONObject("expected")
        Auth0Scenarios.load("auth0-token-grants.json").case("authorizationCodeGrant")
        awaitTag(NOTE_CARD)
        compose.onNodeWithText("Projects").assertIsDisplayed()
        compose.onNodeWithText("Direct").assertIsDisplayed()
        compose.onNodeWithText("Direct body").assertIsDisplayed()
        compose.onNodeWithText("Nested").assertIsDisplayed()
        compose.onNodeWithText("Nested body").assertIsDisplayed()
        compose.onNodeWithTag(FOLDERS_TAB).performClick()
        compose.onNodeWithTag(FOLDERS_TAB).assertIsSelected()
        compose.onNodeWithTag(HOME_TAB).performClick()
        compose.onNodeWithTag(HOME_TAB).assertIsSelected()
        compose.onNodeWithText("Direct body").assertIsDisplayed()
        compose.onNodeWithText("Nested body").assertIsDisplayed()
        compose.onNodeWithText("Projects").assertIsDisplayed()
        compose.onNodeWithTag(ALL_NOTES_CARD).assertTextContains("2 notes")
        compose.onNode(hasTestTag(FOLDER_CARD) and hasText("Projects")).assertTextContains("2 notes")
        compose.onAllNodesWithTag(NOTE_CARD).assertCountEquals(2)
        assertEquals(1, notes.receivedRequests().count { it.query == null })
        val request = notes.receivedRequests().single { it.query == null }
        assertEquals("GET", request.method)
        assertEquals("/v1/items", request.path)
        assertEquals(null, request.query)
        assertEquals(200, request.status)
    }

    private fun awaitTag(tag: String) {
        compose.waitUntilAtLeastOneExists(hasTestTag(tag), WAIT_MILLIS)
    }
}
