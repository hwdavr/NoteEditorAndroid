package com.example.notesapp.roborazzi

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import com.example.notesapp.KeyboardImage
import com.example.notesapp.NOTE_EDITOR_REVIEW_KEYBOARD_DP
import com.example.notesapp.NOTE_EDITOR_REVIEW_SCREEN
import com.example.notesapp.NO_OP
import com.example.notesapp.domain.notes.editor.richtext.LinkSpan
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.domain.notes.editor.richtext.TextSelection
import com.example.notesapp.domain.notes.model.NoteTitle
import com.example.notesapp.ui.editor.screen.EditorScreenContent
import com.example.notesapp.ui.editor.screen.LinkPickerCallbacks
import com.example.notesapp.ui.editor.screen.LinkPickerScreenContent
import com.example.notesapp.ui.editor.viewmodel.DraftStatus
import com.example.notesapp.ui.editor.viewmodel.EditorAccess
import com.example.notesapp.ui.editor.viewmodel.EditorUiState
import com.example.notesapp.ui.editor.viewmodel.LinkCandidates
import com.example.notesapp.ui.editor.viewmodel.LinkNotice
import com.example.notesapp.ui.editor.viewmodel.LinkPickerUiState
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

// Review captures for the note link states (UI_contract.md of note-editor-links) at the design frame viewport.
private const val LINK_EVIDENCE = "../../.scratch/2026-12-24-note-editor-links/evidence/android/ui"
private const val STATUS_BAR_DP = 57
private const val DIALOG_SCRIM_ALPHA = 0.4f

internal val ALL_NOTES = listOf(
    NoteTitle(
        "a",
        "Hong Kong Itinerary",
        "Day 1: arrive at HKG, check in at Central, evening walk along the Victoria Harbour promenade."
    ),
    NoteTitle(
        "b",
        "Quarterly roadmap",
        "Q3 goals: ship note links and search, then offline drafts and sharing before the end of September."
    ),
    NoteTitle(
        "c",
        "Release plan",
        "Freeze on Friday. QA sign-off before the store submission, then a staged rollout next week."
    ),
    NoteTitle(
        "d",
        "Travel budget",
        "Flights 4,200, hotel for three nights, transit pass and a day trip to Macau if the weather holds."
    ),
    NoteTitle("e", null, "Call the clinic about the appointment next week.")
)
private val PLAN_MATCHES = listOf(
    ALL_NOTES[2],
    NoteTitle(
        "f",
        "Day 1 plan",
        "Morning: Peak Tram. Afternoon plan: Sheung Wan markets, then the Star Ferry back to Central."
    )
)

private const val LINKED_TEXT = "See Quarterly roadmap for dates."
internal val LINKED = EditorUiState(
    loading = false,
    access = EditorAccess.EDITABLE,
    title = "Meeting notes",
    body = StyledText.of(LINKED_TEXT, emptyList(), emptyList(), listOf(LinkSpan(4, 21, "b"))),
    selection = TextSelection.cursor(LINKED_TEXT.length),
    status = DraftStatus.SAVED
)

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class, ExperimentalRoborazziApi::class)
class NoteLinkReviewCaptureTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    // state:link-picker-results
    @Test
    fun linkPickerResults() = picker("link-picker-results", LinkCandidates.Ready(ALL_NOTES, none = false))

    // state:link-picker-search-keyboard
    @Test
    fun linkPickerSearchKeyboard() = picker(
        "link-picker-search-keyboard",
        LinkCandidates.Ready(PLAN_MATCHES, none = false),
        "plan",
        keyboard = true
    )

    // state:link-picker-no-matches
    @Test
    fun linkPickerNoMatches() = picker(
        "link-picker-no-matches",
        LinkCandidates.Ready(emptyList(), none = false),
        "zebra",
        keyboard = true
    )

    // state:link-picker-loading
    @Test
    fun linkPickerLoading() = picker("link-picker-loading", LinkCandidates.Loading)

    // state:link-picker-empty
    @Test
    fun linkPickerEmpty() = picker("link-picker-empty", LinkCandidates.Ready(emptyList(), none = true))

    // state:link-picker-failed
    @Test
    fun linkPickerFailed() = picker("link-picker-failed", LinkCandidates.Failed)

    // state:editor-link-ready
    @Test
    fun editorLinkReady() = editor("editor-link-ready", LINKED)

    // state:editor-link-cursor
    @Test
    fun editorLinkCursor() =
        editor("editor-link-cursor", LINKED.copy(selection = TextSelection.cursor(14)), keyboard = true)

    // state:editor-link-unavailable
    @Test
    fun editorLinkUnavailable() = editor("editor-link-unavailable", LINKED.copy(linkNotice = LinkNotice.UNAVAILABLE))

    private fun picker(name: String, candidates: LinkCandidates, query: String = "", keyboard: Boolean = false) {
        val callbacks = LinkPickerCallbacks(back = {}, search = {}, retry = {}, pick = {})
        show(keyboard) { LinkPickerScreenContent(LinkPickerUiState(query, candidates), "Meeting notes", callbacks) }
        if (keyboard) focus("link_picker_search", query.length..query.length)
        capture(name)
    }

    private fun editor(name: String, state: EditorUiState, keyboard: Boolean = false) {
        show(keyboard, dimmed = state.linkNotice != null) { EditorScreenContent(state, NO_OP) }
        if (keyboard) focus("editor_body", state.selection.start..state.selection.end)
        capture(name)
    }

    private fun focus(tag: String, selection: IntRange) {
        compose.onNodeWithTag(tag).performClick()
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithTag(tag).performTextInputSelection(TextRange(selection.first, selection.last))
    }

    private fun show(keyboard: Boolean, dimmed: Boolean = false, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent { LinkReviewFrame(keyboard, dimmed, content = content) }
        compose.mainClock.advanceTimeBy(100)
        compose.waitForIdle()
    }

    private fun capture(name: String) {
        compose.mainClock.advanceTimeBy(200)
        compose.waitForIdle()
        val directory = File(LINK_EVIDENCE).canonicalFile.apply { mkdirs() }
        captureScreenRoboImage(File(directory, "$name.png").absolutePath)
    }
}

// Review chrome around the production content: the status bar and, for keyboard states, the keyboard and its inset.
@Composable
internal fun LinkReviewFrame(
    keyboard: Boolean,
    dimmed: Boolean,
    statusBar: Int = STATUS_BAR_DP,
    content: @Composable () -> Unit
) {
    val view = LocalView.current
    val density = LocalDensity.current
    LaunchedEffect(keyboard) {
        if (keyboard && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bottom = with(density) { NOTE_EDITOR_REVIEW_KEYBOARD_DP.dp.roundToPx() }
            view.post {
                val insets = android.view.WindowInsets.Builder()
                    .setInsets(android.view.WindowInsets.Type.ime(), android.graphics.Insets.of(0, 0, 0, bottom))
                    .setVisible(android.view.WindowInsets.Type.ime(), true)
                    .build()
                view.dispatchApplyWindowInsets(insets)
            }
        }
    }
    val chrome = remember { Modifier.fillMaxSize().background(NOTE_EDITOR_REVIEW_SCREEN) }
    Box(chrome) {
        Box(Modifier.fillMaxSize().padding(top = statusBar.dp)) { content() }
        if (keyboard) KeyboardImage()
        Row(
            Modifier.fillMaxWidth().height(statusBar.dp).background(NOTE_EDITOR_REVIEW_SCREEN)
                .padding(start = 16.dp, end = 16.dp, top = 18.dp)
        ) {
            Text("9:41", Modifier.weight(1f))
            Icon(Icons.Filled.SignalCellularAlt, contentDescription = null, modifier = Modifier.size(16.dp))
            Icon(Icons.Filled.Wifi, contentDescription = null, modifier = Modifier.size(16.dp))
            Icon(Icons.Filled.BatteryFull, contentDescription = null, modifier = Modifier.size(16.dp))
        }
        // The dialog window's scrim, which Robolectric does not draw.
        if (dimmed) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = DIALOG_SCRIM_ALPHA)))
    }
}
