package com.example.notesapp

import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.lifecycle.Lifecycle
import androidx.test.platform.app.InstrumentationRegistry
import com.example.notesapp.auth.Auth0Scenarios
import com.example.notesapp.auth.Auth0Scenarios.hostedLogin
import com.example.notesapp.auth.Auth0Scenarios.hostedLogout
import com.example.notesapp.auth.DeviceSessionStore
import com.example.notesapp.auth.FakeAuth0Gateway
import com.example.notesapp.auth.InitialAccount
import com.example.notesapp.auth.InitialAccountRule
import com.example.notesapp.auth.SessionStorage
import com.example.notesapp.auth.SwitchableSessionStore
import com.example.notesapp.auth.case
import com.example.notesapp.auth.nullableString
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test

private const val WAIT_MILLIS = 5_000L
private const val ONBOARDING = "onboarding_content"
private const val HOME_TAB = "sample_tab_home"
private const val FOLDERS_TAB = "sample_tab_folders"
private const val SETTINGS_TAB = "sample_tab_settings"
private const val SIGN_OUT = "settings_sign_out"
private const val ACCOUNT_NAME = "settings_account_name"
private const val ACCOUNT_EMAIL = "settings_account_email"

// Replacement install needs a first compatible debug build and a newer signed build installed over it with app
// data kept. run-android-instrumented-tests.sh installs only the current build, so the row stays Blocked.
private fun requireSignedUpgradeArtifacts(testId: String) {
    fail(
        "BLOCKED $testId: replacement-install evidence needs a first compatible signed debug build and a newer " +
            "signed build installed over it with app data retained; run-android-instrumented-tests.sh supplies neither."
    )
}

@HiltAndroidTest
@OptIn(ExperimentalTestApi::class)
class AccountJourneyTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val initialAccount = InitialAccountRule(hiltRule)

    @get:Rule(order = 2)
    val compose = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var store: SwitchableSessionStore

    @Inject
    lateinit var gateway: FakeAuth0Gateway

    @Test
    fun testOnboardingShowOnboardingToSignedOutUsers() {
        awaitOnboarding()
        compose.onNodeWithTag(ONBOARDING).assertIsDisplayed()
        compose.onNodeWithTag(HOME_TAB).assertDoesNotExist()
        compose.onNodeWithTag(FOLDERS_TAB).assertDoesNotExist()
        compose.onNodeWithTag(SETTINGS_TAB).assertDoesNotExist()
    }

    @Test
    fun testOnboardingCreateAnAccount() {
        val authorization = Auth0Scenarios.load("auth0-authorization.json")
        val grants = Auth0Scenarios.load("auth0-token-grants.json")
        gateway.loginBehavior = hostedLogin(authorization, "callbackSuccess", grants)
        awaitOnboarding()
        compose.onNodeWithTag("onboarding_create_account").performClick()
        awaitLogins(1)
        assertEquals(1, gateway.loginCalls.get())
    }

    @Test
    fun testOnboardingLogInToAnExistingAccount() {
        val authorization = Auth0Scenarios.load("auth0-authorization.json")
        val grants = Auth0Scenarios.load("auth0-token-grants.json")
        gateway.loginBehavior = hostedLogin(authorization, "callbackSuccess", grants)
        awaitOnboarding()
        tapLogIn()
        awaitLogins(1)
        assertEquals(1, gateway.loginCalls.get())
    }

    // MOCK-VERIFIED (supplemental, user-approved verification exception 2026-12-02). The hosted Auth0 login is replaced
    // by FakeAuth0Gateway, which reports a successful hosted login from auth0-authorization.json "callbackSuccess". The
    // session goes through the shipping MainActivity, repository and AndroidKeyStore-backed store. Real hosted login:
    // not verified by automation.
    @Test
    @DeviceSessionStore
    fun testOnboardingEnterHomeAfterAuthentication() {
        val authorization = Auth0Scenarios.load("auth0-authorization.json")
        val grants = Auth0Scenarios.load("auth0-token-grants.json")
        val grant = grants.case(authorization.case("callbackSuccess").getString("grant"))
        gateway.loginBehavior = hostedLogin(authorization, "callbackSuccess", grants)
        awaitOnboarding()
        tapLogIn()
        awaitTabs()
        compose.onNodeWithTag(HOME_TAB).assertIsSelected()
        compose.onNodeWithTag("sample_home_content").assertIsDisplayed()
        assertEquals(1, gateway.loginCalls.get())
        assertEquals(grant.getString("subject"), runBlocking { store.read() }?.subject)
        assertBackDoesNotRevealOnboarding()
    }

    @Test
    fun testOnboardingAuthenticationFails() {
        val authorization = Auth0Scenarios.load("auth0-authorization.json")
        val grants = Auth0Scenarios.load("auth0-token-grants.json")
        gateway.loginBehavior = hostedLogin(authorization, "stateMismatch", grants)
        awaitOnboarding()
        tapCreateAccount()
        awaitText(string(R.string.onboarding_error_message))
        compose.onNodeWithTag(ONBOARDING).assertIsDisplayed()
        compose.onNodeWithTag("onboarding_create_account").assertIsEnabled()
        // Trying again from the same screen completes the sign-in.
        gateway.loginBehavior = hostedLogin(authorization, "callbackSuccess", grants)
        tapCreateAccount()
        awaitTabs()
        compose.onNodeWithTag(HOME_TAB).assertIsSelected()
    }

    @Test
    fun testOnboardingCancelAuthentication() {
        val authorization = Auth0Scenarios.load("auth0-authorization.json")
        val grants = Auth0Scenarios.load("auth0-token-grants.json")
        gateway.loginBehavior = hostedLogin(authorization, "userCancelled", grants)
        awaitOnboarding()
        tapCreateAccount()
        awaitLogins(1)
        compose.waitForIdle()
        compose.onNodeWithTag(ONBOARDING).assertIsDisplayed()
        compose.onNodeWithTag("onboarding_create_account").assertIsEnabled()
        compose.onNodeWithText(string(R.string.onboarding_error_message)).assertDoesNotExist()
        compose.onNodeWithTag(HOME_TAB).assertDoesNotExist()
        assertNull(runBlocking { store.read() })
    }

    @Test
    fun testOnboardingAvoidOverlappingAuthenticationAttempts() {
        val authorization = Auth0Scenarios.load("auth0-authorization.json")
        val grants = Auth0Scenarios.load("auth0-token-grants.json")
        val release = CompletableDeferred<Unit>()
        val hosted = hostedLogin(authorization, "callbackSuccess", grants)
        gateway.loginBehavior = {
            release.await()
            hosted()
        }
        awaitOnboarding()
        tapCreateAccount()
        compose.onNodeWithTag("onboarding_auth_progress").assertIsDisplayed()
        compose.onNodeWithTag("onboarding_log_in").assertIsNotEnabled()
        compose.onNodeWithTag("onboarding_create_account").assertIsNotEnabled()
        tapLogIn()
        release.complete(Unit)
        awaitTabs()
        assertEquals(1, gateway.loginCalls.get())
    }

    @Test
    fun testOnboardingViewTheIntroduction() {
        awaitOnboarding()
        compose.onNodeWithText(string(R.string.onboarding_write), substring = true).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.onboarding_your_ideas)).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.onboarding_save_share)).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.onboarding_have_account)).assertIsDisplayed()
        compose.onNodeWithTag("onboarding_log_in").assertIsDisplayed()
        val introTop = compose.onNodeWithText(string(R.string.onboarding_save_share))
            .fetchSemanticsNode().boundsInRoot.top
        val accountTop = compose.onNodeWithTag("onboarding_create_account").fetchSemanticsNode().boundsInRoot.top
        assertTrue("introduction must precede the account choices", introTop < accountTop)
    }

    @Test
    @InitialAccount("authorizationCodeGrant")
    fun testAuthenticationRestoreAccountProfileDetails() {
        val profile = Auth0Scenarios.load("auth0-token-grants.json").case("authorizationCodeGrant")
            .getJSONObject("profile")
        awaitTabs()
        openSettings()
        compose.onNodeWithTag(ACCOUNT_NAME).assertTextEquals(profile.getString("name"))
        compose.onNodeWithTag(ACCOUNT_EMAIL).assertTextEquals(profile.getString("email"))
    }

    @Test
    @InitialAccount("authorizationCodeGrant")
    fun testAuthenticationDiscardTheEarlierAccountProfile() {
        val authorization = Auth0Scenarios.load("auth0-authorization.json")
        val grants = Auth0Scenarios.load("auth0-token-grants.json")
        val firstName = grants.case("authorizationCodeGrant").getJSONObject("profile").getString("name")
        val secondName = grants.case("secondAccountGrant").getJSONObject("profile").getString("name")
        awaitTabs()
        openSettings()
        compose.onNodeWithText(firstName).assertIsDisplayed()
        signOutFromSettings(Auth0Scenarios.load("auth0-logout.json"), "logoutSuccess")
        gateway.loginBehavior = hostedLogin(authorization, "callbackSecondAccount", grants)
        tapLogIn()
        awaitTabs()
        openSettings()
        compose.onNodeWithText(secondName).assertIsDisplayed()
        compose.onNodeWithText(firstName).assertDoesNotExist()
    }

    // MOCK-VERIFIED (supplemental, user-approved verification exception 2026-12-02). FakeAuth0Gateway stands in for the
    // hosted login; the tokens are written through the real repository into the AndroidKeyStore-backed store. The
    // requested scope is not observed by this mock. Real hosted login: not verified by automation.
    // Token values are compared with assertTrue so a failure never prints them.
    @Test
    @DeviceSessionStore
    fun testAuthenticationSignInAndStoreCredentials() {
        val authorization = Auth0Scenarios.load("auth0-authorization.json")
        val grants = Auth0Scenarios.load("auth0-token-grants.json")
        val grant = grants.case("authorizationCodeGrant")
        gateway.loginBehavior = hostedLogin(authorization, "callbackSuccess", grants)
        awaitOnboarding()
        tapLogIn()
        awaitTabs()
        val stored = checkNotNull(runBlocking { store.read() }) { "session was not committed before the tabs" }
        val tokens = grant.getJSONObject("tokens")
        assertEquals(grant.getString("subject"), stored.subject)
        assertTrue("access token was not stored", tokens.getString("accessToken") == stored.accessToken)
        assertTrue("refresh token was not stored", tokens.nullableString("refreshToken") == stored.refreshToken)
        assertTrue("ID token was not stored", tokens.nullableString("idToken") == stored.idToken)
    }

    @Test
    @InitialAccount("authorizationCodeGrant", storage = SessionStorage.DEVICE)
    fun testAuthenticationRestoreASavedSession() {
        val grant = Auth0Scenarios.load("auth0-token-grants.json").case("authorizationCodeGrant")
        assertEquals(grant.getString("subject"), runBlocking { store.read() }?.subject)
        awaitTabs()
        compose.onNodeWithTag(ONBOARDING).assertDoesNotExist()
        compose.onNodeWithTag(HOME_TAB).assertIsSelected()
        compose.onNodeWithTag("sample_home_title").assertIsDisplayed()
    }

    @Test
    @InitialAccount("authorizationCodeGrant")
    fun testAuthenticationSignOut() {
        signOutFromSettings(Auth0Scenarios.load("auth0-logout.json"), "logoutSuccess")
        compose.onNodeWithTag(HOME_TAB).assertDoesNotExist()
        compose.onNodeWithTag(SIGN_OUT).assertDoesNotExist()
        assertNull(runBlocking { store.read() })
    }

    // Replacement install is outside the in-process runner; the row fails loudly until the artifacts exist.
    @Test
    fun testAuthenticationRetainCredentialsAcrossUpdates() {
        requireSignedUpgradeArtifacts("TC-US-1-15")
    }

    @Test
    @InitialAccount("profileUnavailable")
    fun testAppNavigationAndSettingsIdentifyTheSignedInProfile() {
        awaitTabs()
        openSettings()
        compose.onNodeWithTag("settings_account_status")
            .assertTextEquals(string(R.string.settings_account_signed_in_status))
        compose.onNodeWithTag(SIGN_OUT).assertIsDisplayed()
    }

    @Test
    @InitialAccount("authorizationCodeGrant")
    fun testAppNavigationAndSettingsSignOutFromSettings() {
        signOutFromSettings(Auth0Scenarios.load("auth0-logout.json"), "logoutSuccess")
        compose.onNodeWithTag(HOME_TAB).assertDoesNotExist()
    }

    @Test
    @InitialAccount("authorizationCodeGrant")
    fun testAppNavigationAndSettingsSelectTheSettingsTab() {
        awaitTabs()
        compose.onNodeWithTag(SETTINGS_TAB).performClick()
        compose.onNodeWithTag("sample_settings_content").assertIsDisplayed()
        compose.onNodeWithTag(SETTINGS_TAB).assertIsSelected()
        compose.onNodeWithTag(SIGN_OUT).assertIsDisplayed()
        compose.onNodeWithTag(HOME_TAB).performClick()
        compose.onNodeWithTag("sample_home_content").assertIsDisplayed()
        compose.onNodeWithTag(HOME_TAB).assertIsSelected()
        assertNotNull(runBlocking { store.read() })
    }

    @Test
    @InitialAccount("authorizationCodeGrant")
    fun testAppNavigationAndSettingsSignOutFails() {
        val logout = Auth0Scenarios.load("auth0-logout.json")
        gateway.logoutBehavior = hostedLogout(logout, "logoutFailure")
        awaitTabs()
        openSettings()
        compose.onNodeWithTag(SIGN_OUT).performClick()
        awaitText(string(R.string.settings_sign_out_error))
        compose.onNodeWithTag(ACCOUNT_NAME).assertIsDisplayed()
        compose.onNodeWithTag(SIGN_OUT).assertIsDisplayed()
        // The row offers another attempt, which succeeds once the hosted logout completes.
        signOutFromSettings(logout, "logoutSuccess")
        assertEquals(2, gateway.logoutCalls.get())
    }

    @Test
    @InitialAccount("authorizationCodeGrant")
    fun testSampleTabsOpenTheSignedInTabs() {
        awaitTabs()
        compose.onNodeWithTag("sample_home_content").assertIsDisplayed()
        compose.onNodeWithTag(HOME_TAB).assertIsSelected()
        compose.onNodeWithTag(ONBOARDING).assertDoesNotExist()
    }

    @Test
    @InitialAccount("authorizationCodeGrant")
    fun testSampleTabsSelectATab() {
        awaitTabs()
        compose.onNodeWithTag(FOLDERS_TAB).performClick()
        compose.onNodeWithTag("sample_folders_content").assertIsDisplayed()
        compose.onNodeWithTag(FOLDERS_TAB).assertIsSelected()
        compose.onNodeWithTag(SETTINGS_TAB).performClick()
        compose.onNodeWithTag("sample_settings_content").assertIsDisplayed()
        compose.onNodeWithTag(SETTINGS_TAB).assertIsSelected()
        compose.onNodeWithTag(HOME_TAB).performClick()
        compose.onNodeWithTag("sample_home_content").assertIsDisplayed()
        compose.onNodeWithTag(HOME_TAB).assertIsSelected()
    }

    @Test
    @InitialAccount("authorizationCodeGrant")
    fun testSampleTabsReselectTheCurrentTab() {
        awaitTabs()
        compose.onNodeWithTag(HOME_TAB).performClick()
        compose.onNodeWithTag("sample_home_content").assertIsDisplayed()
        compose.onNodeWithTag(HOME_TAB).assertIsSelected()
    }

    @Test
    fun testSampleTabsKeepTheTabsBehindOnboarding() {
        awaitOnboarding()
        compose.onNodeWithTag(HOME_TAB).assertDoesNotExist()
        compose.onNodeWithTag(FOLDERS_TAB).assertDoesNotExist()
        compose.onNodeWithTag(SETTINGS_TAB).assertDoesNotExist()
    }

    @Test
    @InitialAccount("authorizationCodeGrant")
    fun testSampleTabsViewRetainedIllustrativeContent() {
        awaitTabs()
        compose.onNodeWithTag(FOLDERS_TAB).performClick()
        compose.onNodeWithTag("sample_folders_content").assertIsDisplayed()
        compose.onNodeWithText(string(R.string.sample_personal)).assertIsDisplayed()
        compose.onNodeWithTag(SETTINGS_TAB).performClick()
        compose.onNodeWithText(string(R.string.sample_languages)).assertIsDisplayed()
    }

    @Test
    @InitialAccount("authorizationCodeGrant")
    fun testSampleTabsUnrelatedSecondaryActionsRemainInactive() {
        awaitTabs()
        compose.onNodeWithTag(FOLDERS_TAB).performClick()
        compose.onNodeWithTag("sample_folders_item").assertHasNoClickAction()
        compose.onNodeWithTag(SETTINGS_TAB).performClick()
        compose.onNodeWithText(string(R.string.sample_languages)).assertHasNoClickAction()
    }

    @Test
    @InitialAccount("authorizationCodeGrant")
    fun testSampleTabsRemoveSignedOutAccountPlaceholders() {
        awaitTabs()
        openSettings()
        compose.onNodeWithTag(ACCOUNT_NAME).assertIsDisplayed()
        compose.onNodeWithTag(SIGN_OUT).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.settings_sign_out_action)).assertIsDisplayed()
    }

    @Test
    @InitialAccount("authorizationCodeGrant")
    fun testSampleTabsRemoveIllustrativeHomeNotes() {
        awaitTabs()
        compose.onNodeWithTag("sample_home_title").assertTextEquals(string(R.string.home_signed_in_title))
        compose.onNodeWithTag("sample_home_note").assertDoesNotExist()
    }

    @Test
    @InitialAccount("authorizationCodeGrant")
    fun testSettingsTabShowNameAndEmail() {
        val grants = Auth0Scenarios.load("auth0-token-grants.json")
        val profile = grants.case("authorizationCodeGrant").getJSONObject("profile")
        awaitTabs()
        openSettings()
        compose.onNodeWithTag(ACCOUNT_NAME).assertTextEquals(profile.getString("name"))
        compose.onNodeWithTag(ACCOUNT_EMAIL).assertTextEquals(profile.getString("email"))
        val nameTop = compose.onNodeWithTag(ACCOUNT_NAME).fetchSemanticsNode().boundsInRoot.top
        val emailTop = compose.onNodeWithTag(ACCOUNT_EMAIL).fetchSemanticsNode().boundsInRoot.top
        assertTrue("name is the primary value above the email", nameTop < emailTop)
    }

    @Test
    @InitialAccount("profileUnavailable")
    fun testSettingsTabProfileUnavailable() {
        awaitTabs()
        openSettings()
        compose.onNodeWithTag("settings_account_status")
            .assertTextEquals(string(R.string.settings_account_signed_in_status))
        compose.onNodeWithTag(ACCOUNT_NAME).assertDoesNotExist()
        compose.onNodeWithTag(ACCOUNT_EMAIL).assertDoesNotExist()
    }

    @Test
    @InitialAccount("profileNameOnly")
    fun testSettingsTabNameAvailableAlone() {
        val name = Auth0Scenarios.load("auth0-token-grants.json").case("profileNameOnly")
            .getJSONObject("profile").getString("name")
        awaitTabs()
        openSettings()
        compose.onNodeWithTag(ACCOUNT_NAME).assertTextEquals(name)
        compose.onNodeWithTag(ACCOUNT_EMAIL).assertDoesNotExist()
    }

    @Test
    @InitialAccount("profileEmailOnly")
    fun testSettingsTabEmailAvailableAlone() {
        val email = Auth0Scenarios.load("auth0-token-grants.json").case("profileEmailOnly")
            .getJSONObject("profile").getString("email")
        awaitTabs()
        openSettings()
        compose.onNodeWithTag(ACCOUNT_EMAIL).assertTextEquals(email)
        compose.onNodeWithTag(ACCOUNT_NAME).assertDoesNotExist()
    }

    @Test
    @InitialAccount("profileSameText")
    fun testSettingsTabNameAndEmailHaveTheSameText() {
        val value = Auth0Scenarios.load("auth0-token-grants.json").case("profileSameText")
            .getJSONObject("profile").getString("name")
        awaitTabs()
        openSettings()
        compose.onAllNodesWithText(value).assertCountEquals(1)
    }

    @Test
    @InitialAccount("authorizationCodeGrant")
    fun testSettingsTabSuccessfulSignOut() {
        signOutFromSettings(Auth0Scenarios.load("auth0-logout.json"), "logoutSuccess")
        compose.onNodeWithTag(HOME_TAB).assertDoesNotExist()
    }

    @Test
    @InitialAccount("authorizationCodeGrant")
    fun testSettingsTabSignOutIsPending() {
        val logout = Auth0Scenarios.load("auth0-logout.json")
        val release = CompletableDeferred<Unit>()
        val hosted = hostedLogout(logout, "logoutSuccess")
        gateway.logoutBehavior = {
            release.await()
            hosted()
        }
        awaitTabs()
        openSettings()
        compose.onNodeWithTag(SIGN_OUT).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("settings_sign_out_progress"), WAIT_MILLIS)
        compose.onNodeWithText(string(R.string.settings_sign_out_progress)).assertIsDisplayed()
        compose.onNodeWithTag(ACCOUNT_NAME).assertIsDisplayed()
        compose.onNodeWithTag(SIGN_OUT).assertDoesNotExist()
        release.complete(Unit)
        awaitOnboarding()
        assertEquals(1, gateway.logoutCalls.get())
    }

    private fun string(resId: Int): String = InstrumentationRegistry.getInstrumentation().targetContext.getString(resId)

    private fun awaitOnboarding() {
        compose.waitUntilAtLeastOneExists(hasTestTag(ONBOARDING), WAIT_MILLIS)
    }

    // The tab bar is present on every signed-in tab, so this holds whichever tab is currently selected.
    private fun awaitTabs() {
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_TAB), WAIT_MILLIS)
    }

    private fun awaitText(text: String) {
        compose.waitUntilAtLeastOneExists(hasText(text), WAIT_MILLIS)
    }

    private fun awaitLogins(count: Int) {
        compose.waitUntil(WAIT_MILLIS) { gateway.loginCalls.get() >= count }
    }

    private fun tapLogIn() {
        compose.onNodeWithTag("onboarding_log_in").performClick()
    }

    private fun tapCreateAccount() {
        compose.onNodeWithTag("onboarding_create_account").performClick()
    }

    // Home is the root of the signed-in host and nothing is above it, so back leaves the activity; onboarding is never
    // on the back stack. Observed: the activity leaves RESUMED and no onboarding route exists to return to.
    private fun assertBackDoesNotRevealOnboarding() {
        val scenario = compose.activityRule.scenario
        // A raw key event, not Espresso.pressBack: Espresso reports an app killed by back as a failure.
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        val deadline = SystemClock.uptimeMillis() + WAIT_MILLIS
        while (scenario.state == Lifecycle.State.RESUMED && SystemClock.uptimeMillis() < deadline) {
            SystemClock.sleep(50)
        }
        assertTrue("back from Home must leave the signed-in activity", scenario.state != Lifecycle.State.RESUMED)
    }

    private fun openSettings() {
        compose.onNodeWithTag(SETTINGS_TAB).performClick()
        compose.onNodeWithTag("sample_settings_content").assertIsDisplayed()
    }

    private fun signOutFromSettings(logout: JSONObject, caseId: String) {
        gateway.logoutBehavior = hostedLogout(logout, caseId)
        awaitTabs()
        openSettings()
        compose.onNodeWithTag(SIGN_OUT).performClick()
        awaitOnboarding()
    }
}
