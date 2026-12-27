package com.example.notesapp

import android.graphics.drawable.ColorDrawable
import android.os.SystemClock
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.notesapp.auth.Auth0Scenarios
import com.example.notesapp.auth.FakeAuth0Gateway
import com.example.notesapp.auth.InitialAccount
import com.example.notesapp.auth.InitialAccountRule
import com.example.notesapp.auth.SessionStorage
import com.example.notesapp.auth.case
import com.example.notesapp.ui.theme.AppColors
import com.example.notesapp.ui.theme.DarkPalette
import com.example.notesapp.ui.theme.LightPalette
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test

private const val WAIT_MILLIS = 15_000L
private const val ROW = "settings_theme"
private const val OPTION = "theme_option"

// The theme choice of the shipped app, held against the real device setting.
@HiltAndroidTest
@OptIn(ExperimentalTestApi::class)
class ThemeChoiceJourneyTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val initialAccount = InitialAccountRule(hiltRule)

    @get:Rule(order = 2)
    val notes = OptionalNotesFixtureRule()

    @get:Rule(order = 3)
    val night = NightModeRule()

    @get:Rule(order = 4)
    val theme = ThemeChoiceRule()

    @get:Rule(order = 5)
    val compose = createEmptyComposeRule()

    @Inject
    lateinit var gateway: FakeAuth0Gateway

    private lateinit var scenario: ActivityScenario<MainActivity>

    // settings-tab#AC-014 settings-tab#AC-015 settings-tab#AC-017 settings-tab#FR-007
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    fun theThemeRowOffersTheThreeChoicesAndLeavingChangesNothing() = launched {
        openSettings()
        compose.onNodeWithTag(ROW).performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        assertEquals(listOf("Theme", "System"), textsOf(ROW))

        click(ROW)
        compose.waitUntilAtLeastOneExists(hasTestTag(OPTION), WAIT_MILLIS)
        assertEquals(listOf("Light", "Dark", "System"), optionNames())
        compose.onAllNodesWithTag(OPTION)[2].assertIsSelected()
        click("theme_cancel")
        awaitSheetGone()

        click(ROW)
        compose.waitUntilAtLeastOneExists(hasTestTag("theme_sheet"), WAIT_MILLIS)
        InstrumentationRegistry.getInstrumentation().uiAutomation.performGlobalAction(GLOBAL_BACK)
        awaitSheetGone()

        assertEquals(listOf("Theme", "System"), textsOf(ROW))
        assertNull(theme.saved())
        assertTheme(dark = false)
    }

    // settings-tab#AC-016 settings-tab#AC-019
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    fun aPickedThemeAppliesAtOnceAndHoldsAgainstTheDevice() = launched {
        openSettings()
        var activity: MainActivity? = null
        scenario.onActivity { activity = it }

        choose(1)
        assertTheme(dark = true)
        assertEquals(listOf("Theme", "Dark"), textsOf(ROW))
        compose.onNodeWithTag("sample_settings_content").assertIsDisplayed()
        scenario.onActivity { assertSame("the activity was recreated", activity, it) }
        night.setNight(true)
        night.setNight(false)
        assertTheme(dark = true)

        night.setNight(true)
        choose(0)
        assertTheme(dark = false)
        night.setNight(false)
        night.setNight(true)
        assertTheme(dark = false)

        choose(2)
        assertTheme(dark = true)
        night.setNight(false)
        assertTheme(dark = false)
        assertEquals("system", theme.saved())
    }

    // settings-tab#AC-020 settings-tab#AC-021 intent#SC-008
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    fun theChosenThemeIsKeptAfterRestartAndSignOut() {
        launched {
            openSettings()
            choose(1)
            assertTheme(dark = true)
        }
        // The palette outlives the activity in this process, so the next start has to set it again.
        AppColors.isDark = false

        launched {
            compose.waitUntilAtLeastOneExists(hasTestTag("sample_tab_settings"), WAIT_MILLIS)
            assertTheme(dark = true)
            openSettings()
            assertEquals(listOf("Theme", "Dark"), textsOf(ROW))

            click("settings_sign_out")
            compose.waitUntilAtLeastOneExists(hasTestTag("onboarding_content"), WAIT_MILLIS)
            assertTheme(dark = true)

            val grants = Auth0Scenarios.load("auth0-token-grants.json")
            gateway.loginBehavior = { Auth0Scenarios.session(grants.case("secondAccountGrant")) }
            click("onboarding_log_in")
            openSettings()
            assertEquals(listOf("Theme", "Dark"), textsOf(ROW))
            assertTheme(dark = true)
        }
    }

    private fun launched(body: () -> Unit) {
        ActivityScenario.launch(MainActivity::class.java).use {
            scenario = it
            body()
        }
    }

    private fun openSettings() {
        click("sample_tab_settings")
        compose.waitUntilAtLeastOneExists(hasTestTag(ROW), WAIT_MILLIS)
    }

    private fun choose(option: Int) {
        compose.onNodeWithTag(ROW).performScrollTo()
        click(ROW)
        compose.waitUntilAtLeastOneExists(hasTestTag(OPTION), WAIT_MILLIS)
        compose.onAllNodesWithTag(OPTION)[option].performClick()
        awaitSheetGone()
    }

    private fun click(tag: String) {
        compose.waitUntilAtLeastOneExists(hasTestTag(tag), WAIT_MILLIS)
        compose.onNodeWithTag(tag).performClick()
        compose.waitForIdle()
    }

    private fun awaitSheetGone() =
        compose.waitUntil(WAIT_MILLIS) { compose.onAllNodesWithTag(OPTION).fetchSemanticsNodes().isEmpty() }

    private fun textsOf(tag: String): List<String> = compose.onNodeWithTag(tag).fetchSemanticsNode()
        .config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }

    private fun optionNames(): List<String> = compose.onAllNodesWithTag(OPTION).fetchSemanticsNodes()
        .map { node -> node.config[SemanticsProperties.Text].joinToString { it.text } }

    // The palette, the window behind the screens and the system bar icons all belong to the theme in effect. A device
    // change takes a moment to arrive, so the state is awaited and then has to hold.
    private fun assertTheme(dark: Boolean) {
        compose.waitUntil(WAIT_MILLIS) { AppColors.isDark == dark }
        SystemClock.sleep(SETTLE_MILLIS)
        compose.waitForIdle()
        assertEquals(dark, AppColors.isDark)
        scenario.onActivity { activity ->
            val window = activity.window
            val background = (window.decorView.background as ColorDrawable).color
            assertEquals((if (dark) DarkPalette else LightPalette).background.toArgb(), background)
            val bars = WindowCompat.getInsetsController(window, window.decorView)
            assertEquals("status bar icons", !dark, bars.isAppearanceLightStatusBars)
            assertEquals("navigation bar icons", !dark, bars.isAppearanceLightNavigationBars)
        }
    }
}

private const val SETTLE_MILLIS = 700L
private const val GLOBAL_BACK = android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK
