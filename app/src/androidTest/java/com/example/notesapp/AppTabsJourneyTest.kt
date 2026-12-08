package com.example.notesapp

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import com.example.notesapp.auth.InitialAccount
import com.example.notesapp.auth.InitialAccountRule
import com.example.notesapp.auth.SwitchableSessionStore
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import org.junit.Rule
import org.junit.Test

// The retained tabs are reached only from a signed-in session; the session is seeded before MainActivity launches.
@HiltAndroidTest
@OptIn(ExperimentalTestApi::class)
@InitialAccount("authorizationCodeGrant")
class AppTabsJourneyTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val initialAccount = InitialAccountRule(hiltRule)

    @get:Rule(order = 2)
    val notes = OptionalNotesFixtureRule()

    @get:Rule(order = 3)
    val compose = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var store: SwitchableSessionStore

    @Test
    fun launchShowsHome() {
        compose.waitUntilAtLeastOneExists(hasTestTag("sample_home_content"), 5_000L)
        compose.onNodeWithTag("sample_home_content").assertIsDisplayed()
        compose.onNodeWithTag("sample_tab_home").assertIsSelected()
    }

    @Test
    fun switchTabsAndReturn() {
        compose.waitUntilAtLeastOneExists(hasTestTag("sample_home_content"), 5_000L)
        compose.onNodeWithTag("sample_tab_folders").performClick()
        compose.onNodeWithTag("sample_folders_content").assertIsDisplayed()
        compose.onNodeWithTag("sample_tab_folders").assertIsSelected()
        compose.onNodeWithTag("sample_tab_settings").performClick()
        compose.onNodeWithTag("sample_settings_content").assertIsDisplayed()
        compose.onNodeWithTag("sample_tab_settings").assertIsSelected()
        compose.onNodeWithTag("sample_tab_home").performClick()
        compose.onNodeWithTag("sample_home_content").assertIsDisplayed()
    }

    @Test
    fun reselectCurrentTab() {
        compose.waitUntilAtLeastOneExists(hasTestTag("sample_home_content"), 5_000L)
        compose.onNodeWithTag("sample_tab_home").performClick()
        compose.onNodeWithTag("sample_home_content").assertIsDisplayed()
        compose.onNodeWithTag("sample_tab_home").assertIsSelected()
    }

    @Test
    @NotesScenario("home-preview-items")
    fun sampleContentIsVisible() {
        compose.waitUntilAtLeastOneExists(hasTestTag("home_notes_heading"), 5_000L)
        compose.onNodeWithTag("home_notes_heading").assertIsDisplayed()
        compose.onNodeWithTag("sample_tab_folders").performClick()
        compose.onNodeWithTag("sample_folders_item").assertIsDisplayed()
        compose.onNodeWithTag("sample_tab_settings").performClick()
        compose.onNodeWithTag("sample_settings_row").assertIsDisplayed()
    }

    @Test
    @NotesScenario("home-preview-items")
    fun secondaryContentIsNotInteractive() {
        compose.waitUntilAtLeastOneExists(hasTestTag("home_notes_heading"), 5_000L)
        compose.onNodeWithTag("home_notes_heading").assertHasNoClickAction()
        compose.onNodeWithTag("sample_tab_folders").performClick()
        compose.onNodeWithTag("sample_folders_item").assertHasNoClickAction()
        compose.onNodeWithTag("sample_tab_settings").performClick()
        compose.onNodeWithTag("sample_settings_row").assertHasNoClickAction()
    }
}
