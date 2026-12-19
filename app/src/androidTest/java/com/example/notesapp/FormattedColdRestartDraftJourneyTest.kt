package com.example.notesapp

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import com.example.notesapp.auth.Auth0Scenarios
import com.example.notesapp.auth.InitialAccount
import com.example.notesapp.auth.InitialAccountRule
import com.example.notesapp.auth.RetainEditorDrafts
import com.example.notesapp.auth.SessionStorage
import com.example.notesapp.auth.case
import com.example.notesapp.auth.targetContext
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
private const val DRAFT = "Restart formatted draft"
private const val BOLD_WEIGHT = 700

// Two invocations with a force-stop between (as ColdRestartDraftJourneyTest): the first leaves a formatted unsaved
// draft in the real encrypted store, the second is a new process that recovers its text and marks.
@HiltAndroidTest
@OptIn(ExperimentalTestApi::class)
class FormattedColdRestartDraftJourneyTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val initialAccount = InitialAccountRule(hiltRule)

    @get:Rule(order = 2)
    val notes = NotesFixtureRule()

    @get:Rule(order = 3)
    val compose = createAndroidComposeRule<MainActivity>()

    // note-editor#AC-074 intent#SC-008
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @RetainEditorDrafts
    @NotesScenario("titlesLoaded")
    fun createFormattedDeviceDraftForColdRestartJourney() {
        // Shared scenario: notes-authenticated-titles.json (fixture base)
        targetContext().noBackupFilesDir.resolve("editor-drafts-v2").deleteRecursively()
        Auth0Scenarios.load("notes-authenticated-titles.json").case("titlesLoaded")
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.onNodeWithTag(HOME_ADD).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(BODY), WAIT_MILLIS)
        compose.onNodeWithTag(BODY).performTextInput(DRAFT)
        compose.onNodeWithTag(BODY).performTextInputSelection(TextRange(0, 7))
        compose.onNodeWithTag("editor_tool_format").performClick()
        compose.onNodeWithTag("editor_format_bold").performClick()
        compose.waitUntilAtLeastOneExists(hasText("Pending sync"), WAIT_MILLIS)
        compose.onNodeWithTag(BACK).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        assertEquals(emptyList<String>(), notes.createBodies())
    }

    // note-editor#AC-074 intent#SC-008
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @RetainEditorDrafts
    @NotesScenario("titlesLoaded")
    fun originalAccountRecoversTheFormattedDraftAfterColdRestart() {
        // Shared scenario: notes-authenticated-titles.json (fixture base)
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.onNodeWithText(DRAFT).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(BODY), WAIT_MILLIS)

        val layouts = mutableListOf<TextLayoutResult>()
        val node = compose.onNodeWithTag(BODY).fetchSemanticsNode()
        assertTrue(node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts))
        val spans = layouts.single().layoutInput.text.spanStyles
        assertTrue(
            spans.toString(),
            spans.any { it.start == 0 && it.end == 7 && it.item.fontWeight?.weight == BOLD_WEIGHT }
        )
    }
}
