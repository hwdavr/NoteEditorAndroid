package com.example.notesapp

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import com.example.notesapp.domain.notes.editor.richtext.LinkSpan
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.domain.notes.editor.richtext.TextSelection
import com.example.notesapp.ui.editor.screen.EditorCallbacks
import com.example.notesapp.ui.editor.screen.EditorScreenContent
import com.example.notesapp.ui.editor.viewmodel.ConflictUi
import com.example.notesapp.ui.editor.viewmodel.ConflictView
import com.example.notesapp.ui.editor.viewmodel.EditorAccess
import com.example.notesapp.ui.editor.viewmodel.EditorUiState
import com.example.notesapp.ui.editor.viewmodel.LinkNotice
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditorLinkScreenTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    private val opened = mutableListOf<String>()
    private var removed = 0
    private var dismissed = 0
    private val body = StyledText.of("Roadmap and dates", emptyList(), emptyList(), listOf(LinkSpan(0, 7, "other")))
    private val editable = EditorUiState(loading = false, access = EditorAccess.EDITABLE, body = body)

    private fun show(state: EditorUiState) {
        val callbacks = EditorCallbacks(
            {}, { _, _ -> }, {}, {}, {}, {}, {}, {}, {}, {},
            openLink = { opened += it },
            removeLink = { removed++ },
            dismissLinkNotice = { dismissed++ }
        )
        compose.setContent { EditorScreenContent(state, callbacks) }
    }

    private fun bars() = compose.onAllNodesWithTag("editor_link_bar").fetchSemanticsNodes().size

    // state:editor-link-cursor note-editor#AC-135 note-editor#AC-136 note-editor#AC-137
    @Test
    fun theCursorInsideALinkOffersRemoveAndOpen() {
        show(editable.copy(selection = TextSelection.cursor(3)))
        compose.onNodeWithTag("editor_body").performClick()

        compose.onNodeWithTag("editor_link_remove").performClick()
        compose.onNodeWithTag("editor_link_open").performClick()

        assertEquals(1, removed)
        assertEquals(listOf("other"), opened)
    }

    // state:editor-link-ready note-editor#AC-135
    @Test
    fun noBarAwayFromALink() {
        show(editable.copy(selection = TextSelection.cursor(12)))
        compose.onNodeWithTag("editor_body").performClick()

        assertEquals(0, bars())
    }

    // note-editor#AC-138
    @Test
    fun tappingALinkInAReadOnlyNoteOpensIt() {
        show(editable.copy(access = EditorAccess.READ_ONLY))

        compose.onNodeWithTag("editor_body").performTouchInput { click(Offset(10f, 8f)) }
        compose.waitForIdle()

        assertEquals(listOf("other"), opened)
        assertEquals(0, bars())
    }

    // state:editor-link-unavailable note-editor#AC-139
    @Test
    fun aLostTargetIsReported() {
        show(editable.copy(linkNotice = LinkNotice.UNAVAILABLE))

        compose.onNodeWithText("Note unavailable").assertIsDisplayed()
        compose.onNodeWithText("It was archived, deleted or is no longer shared with you.").assertIsDisplayed()
        compose.onNodeWithTag("editor_link_unavailable_ok").performClick()
        assertEquals(1, dismissed)
    }

    // note-editor#AC-140
    @Test
    fun aTargetThatCannotBeCheckedIsNotCalledUnavailable() {
        show(editable.copy(linkNotice = LinkNotice.UNREACHABLE))

        compose.onNodeWithText("Couldn’t open note").assertIsDisplayed()
        compose.onNodeWithText("Check your connection and try again.").assertIsDisplayed()
    }

    // note-editor#AC-141
    @Test
    fun aScreenReaderFindsAndOpensEachLinkInAReadOnlyNote() {
        val two = StyledText.of(
            "Roadmap and dates",
            emptyList(),
            emptyList(),
            listOf(LinkSpan(0, 7, "other"), LinkSpan(12, 17, "second"))
        )
        show(editable.copy(access = EditorAccess.READ_ONLY, body = two))

        compose.onNodeWithContentDescription("Link, Roadmap").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithContentDescription("Link, dates").performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(listOf("other", "second"), opened)
    }

    // note-editor#AC-141
    @Test
    fun aScreenReaderFindsAndOpensALinkInTheKeptDraft() {
        val conflict = ConflictUi(ConflictView.DRAFT, "Plan", body)
        show(editable.copy(conflict = conflict))

        compose.onNodeWithContentDescription("Link, Roadmap").performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(listOf("other"), opened)
    }

    // note-editor#AC-141
    @Test
    fun anEditableNoteAddsNoLinkNodes() {
        show(editable)

        compose.onAllNodesWithTag("editor_link_node").assertCountEquals(0)
    }
}
