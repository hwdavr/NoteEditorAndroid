package com.example.notesapp.roborazzi

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import com.example.notesapp.NoteEditorReviewFrame
import com.example.notesapp.NoteEditorReviewState
import com.example.notesapp.bookmarkReviewState
import com.example.notesapp.withRobolectricComposeHost
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val BOOKMARK_EVIDENCE = "../../.scratch/2027-01-01-web-bookmarks/evidence/android/ui"

/** Review captures of the bookmark states (UI_contract.md of web-bookmarks), reviewed beside the design. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class, ExperimentalRoborazziApi::class)
class BookmarkReviewCaptureTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    // state:bookmark-panel
    @Test
    fun bookmarkPanel() = capture("bookmark-panel") {
        compose.onNodeWithTag("basic_blocks_panel").performScrollToNode(hasTestTag("editor_block_pie_chart"))
    }

    // state:bookmark-add-empty-keyboard
    @Test
    fun bookmarkAddEmptyKeyboard() = capture("bookmark-add-empty-keyboard", typing = "bookmark_address")

    // state:bookmark-address-invalid-keyboard
    @Test
    fun bookmarkAddressInvalidKeyboard() = capture("bookmark-address-invalid-keyboard", typing = "bookmark_address")

    // state:bookmark-address-ready
    @Test
    fun bookmarkAddressReady() = capture("bookmark-address-ready")

    // state:bookmark-preview
    @Test
    fun bookmarkPreview() = capture("bookmark-preview")

    // state:bookmark-card-saved
    @Test
    fun bookmarkCardSaved() = capture("bookmark-card-saved")

    // state:bookmark-actions
    @Test
    fun bookmarkActions() = capture("bookmark-actions")

    // state:bookmark-delete
    @Test
    fun bookmarkDelete() = capture("bookmark-delete", dialog = true)

    // state:bookmark-readonly
    @Test
    fun bookmarkReadOnly() = capture("bookmark-readonly")

    // state:bookmark-browser-error
    @Test
    fun bookmarkBrowserError() = capture("bookmark-browser-error", dialog = true)

    // state:bookmark-unsupported
    @Test
    fun bookmarkUnsupported() = capture("bookmark-unsupported")

    // state:bookmark-body-keyboard
    @Test
    fun bookmarkBodyKeyboard() = capture("bookmark-body-keyboard", typing = "editor_body")

    // state:bookmark-title-keyboard
    @Test
    fun bookmarkTitleKeyboard() = capture("bookmark-title-keyboard", typing = "editor_title")

    // state:bookmark-save-error
    @Test
    fun bookmarkSaveError() = capture("bookmark-save-error", dialog = true)

    // state:bookmark-conflict
    @Test
    fun bookmarkConflict() = capture("bookmark-conflict")

    private fun capture(name: String, typing: String? = null, dialog: Boolean = false, before: () -> Unit = {}) {
        val ui = bookmarkReviewState(name)
        val state = NoteEditorReviewState(name, ui, emptyList(), keyboard = typing != null, dialogScrim = dialog)
        compose.mainClock.autoAdvance = false
        compose.setContent { NoteEditorReviewFrame(state) }
        compose.mainClock.advanceTimeBy(100)
        compose.waitForIdle()
        typing?.let { tag ->
            val field = compose.onAllNodesWithTag(tag)[0]
            field.performSemanticsAction(SemanticsActions.RequestFocus)
            compose.mainClock.advanceTimeBy(100)
            compose.waitForIdle()
            // Focus is requested rather than tapped, so no selection handle is drawn over the note.
            val caret = when (tag) {
                "editor_title" -> ui.title.length
                "editor_body" -> ui.selection.start
                else -> ui.bookmarkSession?.draft?.length ?: 0
            }
            field.performTextInputSelection(TextRange(caret))
        }
        compose.mainClock.autoAdvance = true
        before()
        compose.mainClock.autoAdvance = false
        // A focused field is captured early, while its caret is still in the visible half of the blink.
        compose.mainClock.advanceTimeBy(if (typing == null) 500 else 100)
        val directory = File(BOOKMARK_EVIDENCE).canonicalFile.apply { mkdirs() }
        captureScreenRoboImage(File(directory, "$name.png").absolutePath)
    }
}
