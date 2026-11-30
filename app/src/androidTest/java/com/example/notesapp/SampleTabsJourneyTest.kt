package com.example.notesapp

import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

class SampleTabsJourneyTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun launchShowsHome() {
        compose.onNodeWithTag("sample_home_content").assertIsDisplayed()
        compose.onNodeWithTag("sample_tab_home").assertIsSelected()
    }

    @Test
    fun switchTabsAndReturn() {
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
        compose.onNodeWithTag("sample_tab_home").performClick()
        compose.onNodeWithTag("sample_home_content").assertIsDisplayed()
        compose.onNodeWithTag("sample_tab_home").assertIsSelected()
    }

    @Test
    fun sampleContentIsVisible() {
        compose.onNodeWithTag("sample_home_note").assertIsDisplayed()
        compose.onNodeWithTag("sample_tab_folders").performClick()
        compose.onNodeWithTag("sample_folders_item").assertIsDisplayed()
        compose.onNodeWithTag("sample_tab_settings").performClick()
        compose.onNodeWithTag("sample_settings_row").assertIsDisplayed()
    }

    @Test
    fun secondaryContentIsNotInteractive() {
        compose.onNodeWithTag("sample_home_note").assertHasNoClickAction()
        compose.onNodeWithTag("sample_tab_folders").performClick()
        compose.onNodeWithTag("sample_folders_item").assertHasNoClickAction()
        compose.onNodeWithTag("sample_tab_settings").performClick()
        compose.onNodeWithTag("sample_settings_row").assertHasNoClickAction()
    }
}
