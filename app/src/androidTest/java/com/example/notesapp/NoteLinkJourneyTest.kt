package com.example.notesapp

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import com.example.notesapp.auth.Auth0Scenarios
import com.example.notesapp.auth.InitialAccount
import com.example.notesapp.auth.InitialAccountRule
import com.example.notesapp.auth.SessionStorage
import com.example.notesapp.auth.case
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Rule
import org.junit.Test

private const val WAIT_MILLIS = 15_000L

@HiltAndroidTest
@OptIn(ExperimentalTestApi::class)
class NoteLinkJourneyTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val initialAccount = InitialAccountRule(hiltRule)

    @get:Rule(order = 2)
    val notes = NotesFixtureRule()

    @get:Rule(order = 3)
    val compose = createAndroidComposeRule<MainActivity>()

    // note-editor#AC-006 note-editor#AC-008 note-editor#AC-124 note-editor#AC-135 note-editor#AC-136
    // keyboard-open:editor_body keyboard-open:link_picker_search
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("noteLinkJourney")
    fun linkANoteOpenItAndComeBack() {
        Auth0Scenarios.load("notes-authenticated-titles.json").case("noteLinkJourney")
        compose.waitUntilAtLeastOneExists(hasTestTag("home_floating_add"), WAIT_MILLIS)
        compose.onNodeWithTag("home_floating_add").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_body"), WAIT_MILLIS)
        compose.onNodeWithTag("editor_body").performClick().performTextInput("See ")

        compose.onNodeWithTag("editor_tool_link").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("link_picker_note"), WAIT_MILLIS)
        compose.onNodeWithTag("link_picker_search").performClick().performTextInput("groc")
        compose.waitUntil(WAIT_MILLIS) {
            compose.onAllNodesWithTag("link_picker_note").fetchSemanticsNodes().size == 1
        }
        compose.onNodeWithTag("link_picker_note").performClick()

        compose.waitUntilAtLeastOneExists(hasTestTag("editor_body"), WAIT_MILLIS)
        compose.onNodeWithTag("editor_body").assertTextContains("See Groceries")
        compose.onNodeWithTag("editor_body").performClick()
        compose.onNodeWithTag("editor_body").performTextInputSelection(TextRange(6))
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_link_open"), WAIT_MILLIS)
        compose.onNodeWithTag("editor_link_open").performClick()

        compose.waitUntilAtLeastOneExists(hasText("Milk, eggs, bread"), WAIT_MILLIS)
        compose.onNodeWithTag("editor_back").performClick()
        compose.waitUntilAtLeastOneExists(hasText("See Groceries"), WAIT_MILLIS)
    }
}
