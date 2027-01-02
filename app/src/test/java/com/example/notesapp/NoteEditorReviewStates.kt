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
import androidx.compose.foundation.layout.ime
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
import com.example.notesapp.domain.notes.editor.richtext.FORMULA_PLACEHOLDER
import com.example.notesapp.domain.notes.editor.richtext.FormulaElement
import com.example.notesapp.domain.notes.editor.richtext.FormulaImage
import com.example.notesapp.domain.notes.editor.richtext.FormulaImageTile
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
import com.example.notesapp.ui.editor.viewmodel.FormulaSheetState
import com.example.notesapp.ui.editor.viewmodel.FormulaValidation
import com.example.notesapp.ui.theme.AppColors
import java.io.File
import org.json.JSONArray

// Review fixtures for the note editor conformance review (UI_contract.md UI-01 to UI-26). Shared by the
// review capture (roborazzi package) and the structural check so both render the same production screen.

internal val NOTE_EDITOR_REVIEW_SCREEN: Color
    get() = if (AppColors.isDark) AppColors.Background else Color(0xFFF4F7FF)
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

private fun formulaReviewBackgroundBody(): StyledText {
    val body = "Discuss roadmap for the next release."
    val start = body.indexOf("roadmap")
    return StyledText.of(body, listOf(MarkSpan(start, start + "roadmap".length, MarkSet.of(Mark.BOLD))))
}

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

internal val NO_OP = EditorCallbacks(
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
    val reducedMotion: Boolean = false,
    val formulaRenderFailure: Boolean = false,
    // A dialog window's dimming, which Robolectric does not draw; a sheet draws its own.
    val dialogScrim: Boolean = false
)

private fun editorState(
    title: String = REVIEW_TITLE,
    body: StyledText = StyledText.plain(REVIEW_PLAIN_BODY),
    selection: TextSelection = TextSelection.cursor(0),
    access: EditorAccess = EditorAccess.EDITABLE,
    status: DraftStatus = DraftStatus.NONE,
    loading: Boolean = false,
    formatRowOpen: Boolean = false,
    formulaSheet: FormulaSheetState? = null,
    canUndo: Boolean = false,
    canRedo: Boolean = false,
    conflict: ConflictUi? = null
): EditorUiState = EditorUiState(
    title = title,
    body = body,
    selection = selection,
    formatRowOpen = formatRowOpen,
    formulaSheet = formulaSheet,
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
    reducedMotion: Boolean = false,
    formulaRenderFailure: Boolean = false
) = NoteEditorReviewState(id, ui, requiredTags, keyboard, focusTag, reducedMotion, formulaRenderFailure)

private const val REVIEW_INLINE_FORMULA_PREFIX = "Energy is "
private const val REVIEW_INLINE_FORMULA_SUFFIX = " today."
private const val REVIEW_UNAVAILABLE_FORMULA_PREFIX = "The result is: "
private const val REVIEW_UNAVAILABLE_FORMULA_SUFFIX = " for the next review."
private const val REVIEW_MATRIX_FORMULA = "\\begin{pmatrix}\\sum_{i=1}^{n}x_i\\\\\\int_{0}^{1}f(x)\\,dx" +
    "\\\\\\frac{a}{b}\\end{pmatrix}"
private const val REVIEW_WIDE_FORMULA =
    "\\sum_{i=1}^{n}(a_i + b_i + c_i + d_i + e_i + f_i + g_i + h_i + i_i + j_i + k_i + l_i + m_i + n_i " +
        "+ a_i + b_i + c_i + d_i + e_i + f_i + g_i + h_i + i_i + j_i + k_i + l_i + m_i + n_i " +
        "+ a_i + b_i + c_i + d_i + e_i + f_i + g_i + h_i + i_i + j_i + k_i + l_i + m_i + n_i)"

private fun formulaBody(
    source: String,
    prefix: String = REVIEW_INLINE_FORMULA_PREFIX,
    suffix: String = REVIEW_INLINE_FORMULA_SUFFIX
): StyledText {
    val offset = prefix.length
    val text = "$prefix$FORMULA_PLACEHOLDER$suffix"
    val payload = "{\"type\":\"formula\",\"source\":\"${source.replace("\\", "\\\\")}\"}"
    return StyledText.of(text, emptyList(), listOf(FormulaElement(offset, source, payload)))
}

// The production renderer's own output, exported on a device by ReviewFormulaImagesExportTest.
private fun renderFormulaReviewFixture(source: String, fontSizePx: Float): FormulaImage {
    val images = JSONArray(formulaRenderResource("manifest.json").decodeToString())
    val image = (0 until images.length()).map(images::getJSONObject).firstOrNull {
        it.getString("source") == source && it.getDouble("fontSizePx").toFloat() == fontSizePx
    } ?: error("No exported render at $fontSizePx px for $source")
    val tiles = image.getJSONArray("tiles")
    return FormulaImage(
        (0 until tiles.length()).map(tiles::getJSONObject).map {
            FormulaImageTile(it.getInt("offsetPx"), formulaRenderResource(it.getString("file")), it.getInt("widthPx"))
        },
        image.getInt("widthPx"),
        image.getInt("heightPx"),
        image.getInt("baselinePx")
    )
}

private fun formulaRenderResource(name: String): ByteArray =
    checkNotNull(NoteEditorReviewState::class.java.getResourceAsStream("/formula-renders/$name")) {
        "Missing exported formula render $name"
    }.use { it.readBytes() }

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
        CHROME_TAGS + PAGE_TAGS + "editor_sync_status" + FORMAT_TAGS,
        focusTag = "editor_body"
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
    ),
    state(
        "formula-format-row",
        editorState(
            body = formulaReviewBackgroundBody(),
            selection = TextSelection.cursor("Discuss ".length),
            status = DraftStatus.SAVED,
            formatRowOpen = true,
            canUndo = true
        ),
        CHROME_TAGS + PAGE_TAGS + "editor_sync_status" + FORMAT_TAGS,
        focusTag = "editor_body"
    ),
    state(
        "formula-insert-empty",
        editorState(
            body = formulaReviewBackgroundBody(),
            formulaSheet = FormulaSheetState("", TextSelection.cursor(0)),
            status = DraftStatus.SAVED
        ),
        CHROME_TAGS + PAGE_TAGS + "editor_sync_status" + listOf(
            "formula_sheet", "formula_source", "formula_preview", "formula_cancel", "formula_confirm"
        )
    ),
    state(
        "formula-insert-keyboard",
        editorState(
            body = formulaReviewBackgroundBody(),
            formulaSheet = FormulaSheetState(
                REVIEW_MATRIX_FORMULA,
                TextSelection.cursor(0),
                validation = FormulaValidation.VALID
            ),
            status = DraftStatus.SAVED
        ),
        CHROME_TAGS + PAGE_TAGS + "editor_sync_status" + listOf(
            "formula_sheet", "formula_source", "formula_preview", "formula_cancel", "formula_confirm"
        ),
        keyboard = true,
        focusTag = "formula_source"
    ),
    state(
        "formula-invalid",
        editorState(
            body = formulaReviewBackgroundBody(),
            formulaSheet = FormulaSheetState(
                source = "\\frac{",
                selection = TextSelection.cursor(0),
                validation = FormulaValidation.INVALID
            ),
            status = DraftStatus.SAVED
        ),
        CHROME_TAGS + PAGE_TAGS + "editor_sync_status" + listOf(
            "formula_sheet", "formula_source", "formula_preview", "formula_error", "formula_cancel", "formula_confirm"
        ),
        keyboard = true,
        focusTag = "formula_source"
    ),
    state(
        "formula-edit-existing",
        editorState(
            body = formulaBody("x^2"),
            formulaSheet = FormulaSheetState(
                source = "x^2",
                selection = TextSelection.cursor(0),
                editingOffset = REVIEW_INLINE_FORMULA_PREFIX.length,
                validation = FormulaValidation.VALID
            ),
            status = DraftStatus.SAVED,
            canUndo = true
        ),
        CHROME_TAGS + PAGE_TAGS + "editor_sync_status" + listOf(
            "formula_sheet", "formula_source", "formula_preview", "formula_cancel", "formula_confirm"
        )
    ),
    state(
        "formula-rendered",
        editorState(
            body = formulaBody("x^2"),
            selection = TextSelection.cursor(REVIEW_INLINE_FORMULA_PREFIX.length + 1),
            status = DraftStatus.SAVED,
            canUndo = true
        ),
        CHROME_TAGS + PAGE_TAGS + "editor_sync_status" + TOOL_TAGS + "editor_formula_rendered"
    ),
    state(
        "formula-readonly",
        editorState(
            body = formulaBody("x^2"),
            access = EditorAccess.READ_ONLY,
            status = DraftStatus.SAVED
        ),
        CHROME_TAGS + PAGE_TAGS + "editor_sync_status" + FORMAT_TAGS + "editor_formula_rendered"
    ),
    state(
        "formula-title-keyboard",
        editorState(
            body = StyledText.plain(REVIEW_PLAIN_BODY),
            status = DraftStatus.SAVED
        ),
        CHROME_TAGS + PAGE_TAGS + "editor_sync_status",
        keyboard = true,
        focusTag = "editor_title"
    ),
    state(
        "formula-body-keyboard",
        editorState(
            body = formulaBody("x^2"),
            selection = TextSelection.cursor(
                REVIEW_INLINE_FORMULA_PREFIX.length + 1 + REVIEW_INLINE_FORMULA_SUFFIX.length
            ),
            status = DraftStatus.SAVED,
            canUndo = true,
            canRedo = true
        ),
        CHROME_TAGS + PAGE_TAGS + "editor_sync_status" + TOOL_TAGS + "editor_formula_rendered",
        keyboard = true,
        focusTag = "editor_body"
    ),
    state(
        "formula-unavailable",
        editorState(
            body = formulaBody(
                "\\therefore",
                REVIEW_UNAVAILABLE_FORMULA_PREFIX,
                REVIEW_UNAVAILABLE_FORMULA_SUFFIX
            ),
            status = DraftStatus.SAVED,
            canUndo = true
        ),
        CHROME_TAGS + PAGE_TAGS + "editor_sync_status" + TOOL_TAGS,
        formulaRenderFailure = true
    ),
    state(
        "formula-wide-scroll",
        editorState(
            body = formulaBody(REVIEW_WIDE_FORMULA, prefix = "", suffix = ""),
            selection = TextSelection.cursor(1),
            status = DraftStatus.SAVED,
            canUndo = true
        ),
        CHROME_TAGS + PAGE_TAGS + "editor_sync_status" + TOOL_TAGS + "editor_formula_rendered"
    )
).associateBy { it.id }

private fun keyboardImage() = runCatching {
    var dir: File? = File("").absoluteFile
    while (dir != null) {
        val candidate = File(dir, "UX/design-system/assets/reference_components/iPhone 16/keyboard_light.png")
        if (candidate.isFile) return@runCatching BitmapFactory.decodeFile(candidate.absolutePath).asImageBitmap()
        dir = dir.parentFile
    }
    null
}.getOrNull()

// The shared keyboard image is review chrome, never app UI. It is drawn over the bottom of the frame
// while the production screen receives the matching IME inset.
@Composable
internal fun BoxScope.KeyboardImage() {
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
                    .setVisible(android.view.WindowInsets.Type.ime(), true)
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
    val formulaRender: suspend (String, Float) -> FormulaImage? = { source, fontSize ->
        if (state.formulaRenderFailure) null else renderFormulaReviewFixture(source, fontSize)
    }
    val callbacks = NO_OP.copy(formulaRender = formulaRender)
    CompositionLocalProvider(LocalReducedMotion provides motion, LocalContext provides reviewContext) {
        Box(Modifier.fillMaxSize().background(NOTE_EDITOR_REVIEW_SCREEN)) {
            Box(
                Modifier.fillMaxSize()
                    .windowInsetsPadding(WindowInsets(top = NOTE_EDITOR_REVIEW_STATUS_BAR_DP.dp))
            ) {
                EditorScreenContent(
                    state.ui,
                    callbacks,
                    formulaImeInsets = if (state.keyboard && state.ui.hasInputSheet()) {
                        WindowInsets(bottom = NOTE_EDITOR_REVIEW_KEYBOARD_DP.dp)
                    } else {
                        WindowInsets.ime
                    },
                    // Robolectric has no navigation bar; the frame shows the 24 dp gesture bar.
                    formulaNavigationInsets = WindowInsets(bottom = 24.dp)
                )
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
            if (state.dialogScrim) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = REVIEW_SCRIM_ALPHA)))
            }
        }
    }
}

private fun EditorUiState.hasInputSheet() = formulaSheet != null || bookmarkSession != null

private const val REVIEW_SCRIM_ALPHA = 0.26f
