package com.example.notesapp

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Resources
import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.example.notesapp.domain.notes.editor.richtext.Mark
import com.example.notesapp.domain.notes.editor.richtext.MarkSet
import com.example.notesapp.domain.notes.editor.richtext.MarkSpan
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.domain.notes.editor.richtext.TextSelection
import com.example.notesapp.ui.components.LocalReducedMotion
import com.example.notesapp.ui.components.ReducedMotionReader
import com.example.notesapp.ui.editor.screen.EditorCallbacks
import com.example.notesapp.ui.editor.screen.EditorScreenContent
import com.example.notesapp.ui.editor.viewmodel.ConflictUi
import com.example.notesapp.ui.editor.viewmodel.ConflictView
import com.example.notesapp.ui.editor.viewmodel.DraftStatus
import com.example.notesapp.ui.editor.viewmodel.EditorAccess
import com.example.notesapp.ui.editor.viewmodel.EditorUiState
import java.io.File

// Review fixtures for the note editor conformance review (UI_contract.md UI-01 to UI-26). Shared by the
// review capture (roborazzi package) and the structural check so both render the same production screen.

internal val NOTE_EDITOR_REVIEW_SCREEN: Color = Color(0xFFF4F7FF)
internal const val NOTE_EDITOR_REVIEW_STATUS_BAR_DP = 62
internal const val NOTE_EDITOR_REVIEW_KEYBOARD_DP = 305.9f

// Review-only copy for the truncated status state: the contract says that frame uses a long-text test string,
// not product copy. The production status Text still measures and ellipsizes it.
private const val REVIEW_LONG_STATUS =
    "Long-text test, not product copy: this sync status is cut with an ellipsis"

private class TruncatedStatusResources(base: Resources) :
    Resources(base.assets, base.displayMetrics, base.configuration) {
    override fun getString(id: Int): String =
        if (id == R.string.editor_status_pending_sync) REVIEW_LONG_STATUS else super.getString(id)
}

private class TruncatedStatusContext(base: Context) : ContextWrapper(base) {
    private val custom by lazy { TruncatedStatusResources(base.resources) }
    override fun getResources(): Resources = custom
}

internal const val REVIEW_TITLE = "Meeting notes"
internal const val REVIEW_PLAIN_BODY =
    "Discuss roadmap for the next release.\nConfirm priorities and share the updated timeline."
internal const val REVIEW_FORMATTED_BODY =
    "Discuss roadmap for the next release.\n" +
        "Confirm priorities and share the updated timeline.\nRun release-check before shipping."

private val REVIEW_MARKS = listOf(
    "roadmap" to Mark.BOLD,
    "priorities" to Mark.ITALIC,
    "updated" to Mark.UNDERLINE,
    "timeline" to Mark.STRIKETHROUGH,
    "release-check" to Mark.CODE
)

internal fun reviewFormattedBody(): StyledText {
    val spans = REVIEW_MARKS.mapNotNull { (word, mark) ->
        val start = REVIEW_FORMATTED_BODY.indexOf(word)
        if (start < 0) null else MarkSpan(start, start + word.length, MarkSet.of(mark))
    }
    return StyledText.of(REVIEW_FORMATTED_BODY, spans)
}

internal fun reviewSelection(word: String): TextSelection {
    val start = REVIEW_FORMATTED_BODY.indexOf(word)
    return TextSelection(start, start + word.length)
}

internal fun reviewCursor(word: String, offset: Int = 0): TextSelection {
    val start = REVIEW_FORMATTED_BODY.indexOf(word)
    return TextSelection.cursor(start + offset)
}

private val NO_OP = EditorCallbacks(
    title = {},
    body = { _, _ -> },
    paste = { _, _ -> },
    back = {},
    more = {},
    dismissMore = {},
    retryLoad = {},
    retryLeave = {},
    discard = {},
    recover = {},
    manage = {},
    formatRow = {},
    toggleMark = {},
    clearFormatting = {},
    history = {}
)

private val TOOL_TAGS = listOf(
    "editor_tool_add", "editor_tool_format", "editor_tool_checklist", "editor_tool_link",
    "editor_tool_mention", "editor_tool_comment", "editor_tool_smile", "editor_tool_undo",
    "editor_tool_redo"
)

private val FORMAT_TAGS = listOf(
    "editor_format_body", "editor_format_bold", "editor_format_italic", "editor_format_underline",
    "editor_format_strike", "editor_format_link", "editor_format_code", "editor_format_formula",
    "editor_format_collapse"
)

private val CHROME_TAGS = listOf("editor_back", "editor_more")
private val PAGE_TAGS = listOf("editor_title", "editor_body")

internal data class NoteEditorReviewState(
    val id: String,
    val ui: EditorUiState,
    val requiredTags: List<String>,
    val keyboard: Boolean = false,
    val focusTag: String? = null,
    val reducedMotion: Boolean = false
)

private fun editorState(
    title: String = REVIEW_TITLE,
    body: StyledText = StyledText.plain(REVIEW_PLAIN_BODY),
    selection: TextSelection = TextSelection.cursor(0),
    access: EditorAccess = EditorAccess.EDITABLE,
    status: DraftStatus = DraftStatus.NONE,
    loading: Boolean = false,
    formatRowOpen: Boolean = false,
    canUndo: Boolean = false,
    canRedo: Boolean = false,
    conflict: ConflictUi? = null
): EditorUiState = EditorUiState(
    title = title,
    body = body,
    selection = selection,
    formatRowOpen = formatRowOpen,
    canUndo = canUndo,
    canRedo = canRedo,
    access = access,
    loading = loading,
    status = status,
    conflict = conflict
)

private fun state(
    id: String,
    ui: EditorUiState,
    requiredTags: List<String>,
    keyboard: Boolean = false,
    focusTag: String? = null,
    reducedMotion: Boolean = false
) = NoteEditorReviewState(id, ui, requiredTags, keyboard, focusTag, reducedMotion)

internal val NOTE_EDITOR_REVIEW_STATES: Map<String, NoteEditorReviewState> = listOf(
    state(
        "editor-skeleton-shimmer",
        editorState(loading = true, title = "", body = StyledText.EMPTY),
        CHROME_TAGS + "editor_loading_skeleton"
    ),
    state(
        "editor-skeleton-static",
        editorState(loading = true, title = "", body = StyledText.EMPTY),
        CHROME_TAGS + "editor_loading_skeleton",
        reducedMotion = true
    ),
    state(
        "editor-status-saving",
        editorState(status = DraftStatus.WRITING),
        CHROME_TAGS + PAGE_TAGS + "editor_sync_status" + TOOL_TAGS
    ),
    state(
        "editor-status-pending",
        editorState(status = DraftStatus.SAVED),
        CHROME_TAGS + PAGE_TAGS + "editor_sync_status" + TOOL_TAGS
    ),
    state(
        "editor-status-none",
        editorState(),
        CHROME_TAGS + PAGE_TAGS + TOOL_TAGS
    ),
    state(
        "editor-status-truncated",
        editorState(status = DraftStatus.SAVED),
        CHROME_TAGS + PAGE_TAGS + "editor_sync_status" + TOOL_TAGS
    ),
    state(
        "editor-new-status-pending",
        editorState(title = "", body = StyledText.EMPTY, status = DraftStatus.SAVED),
        CHROME_TAGS + PAGE_TAGS + "editor_sync_status" + TOOL_TAGS
    ),
    state(
        "editor-status-readonly",
        editorState(access = EditorAccess.READ_ONLY),
        CHROME_TAGS + PAGE_TAGS + "editor_sync_status" + TOOL_TAGS
    ),
    state(
        "editor-status-unsupported",
        editorState(access = EditorAccess.UNSUPPORTED),
        CHROME_TAGS + PAGE_TAGS + "editor_sync_status" + TOOL_TAGS
    ),
    state(
        "editor-draft-banner",
        editorState(status = DraftStatus.ERROR),
        CHROME_TAGS + PAGE_TAGS + listOf("editor_draft_banner", "editor_retry") + TOOL_TAGS
    ),
    state(
        "editor-title-kb",
        editorState(status = DraftStatus.SAVED),
        CHROME_TAGS + PAGE_TAGS + "editor_sync_status",
        keyboard = true,
        focusTag = "editor_title"
    ),
    state(
        "editor-body-kb-dismissed",
        editorState(
            selection = TextSelection.cursor(
                REVIEW_PLAIN_BODY.indexOf("release.") + "release.".length
            ),
            status = DraftStatus.SAVED
        ),
        CHROME_TAGS + PAGE_TAGS + "editor_sync_status",
        keyboard = true,
        focusTag = "editor_body"
    ),
    state(
        "editor-draft-banner-kb",
        editorState(status = DraftStatus.ERROR),
        CHROME_TAGS + PAGE_TAGS + listOf("editor_draft_banner", "editor_retry"),
        keyboard = true,
        focusTag = "editor_body"
    ),
    state(
        "editor-toolbar-format",
        editorState(status = DraftStatus.SAVED),
        CHROME_TAGS + PAGE_TAGS + "editor_sync_status" + TOOL_TAGS
    ),
    state(
        "editor-format-row-cursor",
        editorState(
            body = reviewFormattedBody(),
            selection = reviewCursor("roadmap"),
            status = DraftStatus.SAVED,
            formatRowOpen = true
        ),
        CHROME_TAGS + PAGE_TAGS + "editor_sync_status" + FORMAT_TAGS,
        focusTag = "editor_body"
    ),
    state(
        "editor-format-row-bold-cursor",
        editorState(
            body = reviewFormattedBody(),
            selection = reviewCursor("roadmap", 3),
            status = DraftStatus.SAVED,
            formatRowOpen = true
        ),
        CHROME_TAGS + PAGE_TAGS + "editor_sync_status" + FORMAT_TAGS,
        focusTag = "editor_body"
    ),
    state(
        "editor-format-row-selection",
        editorState(
            body = reviewFormattedBody(),
            selection = reviewSelection("updated"),
            status = DraftStatus.SAVED,
            formatRowOpen = true
        ),
        CHROME_TAGS + PAGE_TAGS + "editor_sync_status" + FORMAT_TAGS,
        focusTag = "editor_body"
    ),
    state(
        "editor-format-row-disabled",
        editorState(
            body = reviewFormattedBody(),
            access = EditorAccess.READ_ONLY,
            formatRowOpen = true
        ),
        CHROME_TAGS + PAGE_TAGS + "editor_sync_status" + FORMAT_TAGS
    ),
    state(
        "editor-formatted-body",
        editorState(body = reviewFormattedBody(), status = DraftStatus.SAVED),
        CHROME_TAGS + PAGE_TAGS + "editor_sync_status" + TOOL_TAGS
    ),
    state(
        "editor-conflict-draft-formatted",
        editorState(
            conflict = ConflictUi(ConflictView.DRAFT, REVIEW_TITLE, reviewFormattedBody())
        ),
        CHROME_TAGS + listOf("editor_conflict_draft", "editor_copy_draft", "editor_view_latest")
    ),
    state(
        "editor-body-kb-toolbar",
        editorState(
            body = reviewFormattedBody(),
            selection = TextSelection.cursor(REVIEW_FORMATTED_BODY.length),
            status = DraftStatus.SAVED
        ),
        CHROME_TAGS + PAGE_TAGS + "editor_sync_status" + TOOL_TAGS,
        keyboard = true,
        focusTag = "editor_body"
    ),
    state(
        "editor-format-kb-cursor",
        editorState(
            body = reviewFormattedBody(),
            selection = reviewCursor("roadmap"),
            status = DraftStatus.SAVED,
            formatRowOpen = true
        ),
        CHROME_TAGS + PAGE_TAGS + "editor_sync_status" + FORMAT_TAGS,
        keyboard = true,
        focusTag = "editor_body"
    ),
    state(
        "editor-format-kb-selection",
        editorState(
            body = reviewFormattedBody(),
            selection = reviewSelection("roadmap"),
            status = DraftStatus.SAVED,
            formatRowOpen = true
        ),
        CHROME_TAGS + PAGE_TAGS + "editor_sync_status" + FORMAT_TAGS,
        keyboard = true,
        focusTag = "editor_body"
    ),
    state(
        "editor-history-undo",
        editorState(
            body = reviewFormattedBody(),
            status = DraftStatus.SAVED,
            canUndo = true,
            canRedo = false
        ),
        CHROME_TAGS + PAGE_TAGS + "editor_sync_status" + TOOL_TAGS
    ),
    state(
        "editor-history-undo-redo",
        editorState(
            body = reviewFormattedBody(),
            status = DraftStatus.SAVED,
            canUndo = true,
            canRedo = true
        ),
        CHROME_TAGS + PAGE_TAGS + "editor_sync_status" + TOOL_TAGS
    ),
    state(
        "editor-history-kb",
        editorState(
            body = reviewFormattedBody(),
            selection = TextSelection.cursor(REVIEW_FORMATTED_BODY.length),
            status = DraftStatus.SAVED,
            canUndo = true,
            canRedo = true
        ),
        CHROME_TAGS + PAGE_TAGS + "editor_sync_status" + TOOL_TAGS,
        keyboard = true,
        focusTag = "editor_body"
    )
).associateBy { it.id }

private fun keyboardImage() = runCatching {
    var dir: File? = File("").absoluteFile
    while (dir != null) {
        val candidate = File(dir, "docs/product/reference_components/iPhone 16/keyboard_light.png")
        if (candidate.isFile) return@runCatching BitmapFactory.decodeFile(candidate.absolutePath).asImageBitmap()
        dir = dir.parentFile
    }
    null
}.getOrNull()

// The shared keyboard image is review chrome, never app UI. It is drawn over the bottom of the frame
// while the production screen receives the matching IME inset.
@Composable
private fun BoxScope.KeyboardImage() {
    val bitmap = remember { keyboardImage() } ?: return
    Image(
        bitmap = bitmap,
        contentDescription = null,
        contentScale = ContentScale.FillWidth,
        modifier = Modifier.fillMaxWidth().height(NOTE_EDITOR_REVIEW_KEYBOARD_DP.dp)
            .align(Alignment.BottomCenter)
    )
}

// Review-only chrome around the production screen. Robolectric supplies no window insets, so the 62 dp status bar
// inset that production gets from statusBarsPadding() is reproduced as top padding; the band and clock are not app UI.
// Keyboard-open states receive an IME inset of 305.9 dp so the production imePadding() resizes the content area.
@Composable
internal fun NoteEditorReviewFrame(state: NoteEditorReviewState) {
    val view = LocalView.current
    val density = LocalDensity.current
    LaunchedEffect(state.keyboard) {
        if (state.keyboard && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bottom = with(density) { NOTE_EDITOR_REVIEW_KEYBOARD_DP.dp.roundToPx() }
            view.post {
                val insets = android.view.WindowInsets.Builder()
                    .setInsets(
                        android.view.WindowInsets.Type.ime(),
                        android.graphics.Insets.of(0, 0, 0, bottom)
                    )
                    .build()
                view.dispatchApplyWindowInsets(insets)
            }
        }
    }
    val motion = if (state.reducedMotion) ReducedMotionReader { false } else null
    val baseContext = LocalContext.current
    val reviewContext = remember(state.id, baseContext) {
        if (state.id == "editor-status-truncated") TruncatedStatusContext(baseContext) else baseContext
    }
    CompositionLocalProvider(LocalReducedMotion provides motion, LocalContext provides reviewContext) {
        Box(Modifier.fillMaxSize().background(NOTE_EDITOR_REVIEW_SCREEN)) {
            Box(
                Modifier.fillMaxSize()
                    .windowInsetsPadding(WindowInsets(top = NOTE_EDITOR_REVIEW_STATUS_BAR_DP.dp))
            ) {
                EditorScreenContent(state.ui, NO_OP)
            }
            if (state.keyboard) KeyboardImage()
            Row(
                Modifier.fillMaxWidth().height(NOTE_EDITOR_REVIEW_STATUS_BAR_DP.dp)
                    .background(NOTE_EDITOR_REVIEW_SCREEN)
                    .padding(start = 16.dp, end = 16.dp, top = 18.dp)
            ) {
                Text("9:41", Modifier.weight(1f))
                Icon(Icons.Filled.SignalCellularAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                Icon(Icons.Filled.Wifi, contentDescription = null, modifier = Modifier.size(16.dp))
                Icon(Icons.Filled.BatteryFull, contentDescription = null, modifier = Modifier.size(16.dp))
            }
        }
    }
}
