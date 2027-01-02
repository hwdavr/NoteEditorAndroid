package com.example.notesapp.ui.editor.screen

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Mood
import androidx.compose.material.icons.outlined.Redo
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalTextInputService
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.domain.notes.editor.richtext.BlockType
import com.example.notesapp.domain.notes.editor.richtext.FormulaImage
import com.example.notesapp.domain.notes.editor.richtext.LineBlock
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.domain.notes.editor.richtext.TextSelection
import com.example.notesapp.domain.notes.editor.richtext.hidesCharacter
import com.example.notesapp.domain.notes.editor.richtext.isTicked
import com.example.notesapp.ui.editor.viewmodel.ConflictView
import com.example.notesapp.ui.editor.viewmodel.EditorAccess
import com.example.notesapp.ui.editor.viewmodel.EditorStatus
import com.example.notesapp.ui.editor.viewmodel.EditorUiState
import com.example.notesapp.ui.items.viewmodel.BusyAction
import com.example.notesapp.ui.tabs.screen.AppIcon
import com.example.notesapp.ui.tabs.screen.isKeyboardShown
import com.example.notesapp.ui.theme.AppColors
import kotlin.math.roundToInt

@Composable
internal fun EditorScreenContent(
    state: EditorUiState,
    callbacks: EditorCallbacks,
    busy: BusyAction? = null,
    formulaImeInsets: WindowInsets = WindowInsets.ime,
    formulaNavigationInsets: WindowInsets = WindowInsets.navigationBars
) {
    val display = state.display
    // The toolbar follows the body's focus while the keyboard is open: the body keeps it, the title dismisses it.
    var bodyFocused by remember { mutableStateOf(false) }
    val word = remember { UnfinishedWord() }
    val keyboard = LocalSoftwareKeyboardController.current
    // The panel takes the keyboard's place. The body keeps its focus, and so its selection.
    LaunchedEffect(state.blocksPanelShown) { if (state.blocksPanelShown) keyboard?.hide() }
    // A type picked there also brings back a keyboard that Add replaced (note-editor#AC-161).
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    var keyboardBeforePanel by remember { mutableStateOf(false) }
    BackHandler(enabled = state.blocksPanelShown) { callbacks.blocksPanel(false) }
    // The insets keep the whole screen, and so the toolbar at its bottom, directly above the keyboard.
    Column(
        Modifier.fillMaxSize().background(AppColors.Background).statusBarsPadding().navigationBarsPadding()
            .imePadding().testTag("editor_screen")
    ) {
        EditorTopBar(state, display.status, callbacks)
        if (display.showBanner) DraftBanner({ callbacks.recover(EditorRecovery.RETRY_SAVE) })
        // The skeleton sits on the screen background; the note page on the surface.
        val pageColor = if (state.loading) AppColors.Background else AppColors.Surface
        Column(Modifier.weight(1f).fillMaxWidth().background(pageColor)) {
            val focusManager = LocalFocusManager.current
            val wrapped = callbacks.after(word)
            val blocksPanel = { open: Boolean ->
                if (open) keyboardBeforePanel = ime.getBottom(density) > 0
                wrapped.blocksPanel(open)
            }
            val blockType = { type: BlockType? ->
                wrapped.blockType(type)
                if (keyboardBeforePanel) keyboard?.show()
            }
            // The options and language sheets close the keyboard, and it stays closed.
            val closeKeyboard = {
                focusManager.clearFocus()
                keyboard?.hide()
            }
            val code = wrapped.code.copy(
                showOptions = {
                    wrapped.code.showOptions(it)
                    closeKeyboard()
                },
                languages = {
                    wrapped.code.languages(it)
                    closeKeyboard()
                }
            )
            // Leaving for the sheet, the card's actions or the browser closes the keyboard, and it stays closed.
            val bookmark = wrapped.bookmark.copy(
                add = { held ->
                    wrapped.bookmark.add(held)
                    closeKeyboard()
                },
                open = {
                    closeKeyboard()
                    wrapped.bookmark.open(it)
                },
                actions = {
                    wrapped.bookmark.actions(it)
                    closeKeyboard()
                }
            )
            val own = wrapped.copy(blocksPanel = blocksPanel, blockType = blockType, code = code, bookmark = bookmark)
            EditorBody(state, own, word, bodyFocused) { bodyFocused = it }
        }
    }
    if (state.formulaSheet != null && !state.sessionEnded) {
        FormulaSheet(state.formulaSheet, callbacks, formulaImeInsets, formulaNavigationInsets)
    }
    if (state.more && !state.sessionEnded) MoreSheet(state, busy, callbacks)
    if (state.codeSheet != null && !state.sessionEnded) CodeOptionsSheet(state, callbacks.code)
    if (!state.sessionEnded) DiagramViewer(state, callbacks.code)
    if (state.languageSheet != null && !state.sessionEnded) CodeLanguageSheet(state, callbacks.code)
    if (!state.sessionEnded) {
        state.addressSession?.let {
            BookmarkAddressSheet(it, callbacks.bookmark, formulaImeInsets, formulaNavigationInsets)
        }
        BookmarkActionsSheet(state, callbacks.bookmark)
    }
    if (!state.sessionEnded) EditorDialogs(state, callbacks)
}

// Back and More keep their 48 dp boxes at the edges; the status takes the space between and may be empty.
@Composable
private fun EditorTopBar(state: EditorUiState, status: EditorStatus, callbacks: EditorCallbacks) {
    Row(
        Modifier.fillMaxWidth().padding(start = 3.dp, end = 3.dp, top = 4.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val backLabel = stringResource(R.string.editor_back_description)
        // Back closes an open blocks panel before it leaves.
        val goBack = { if (state.blocksPanelShown) callbacks.blocksPanel(false) else callbacks.back() }
        IconButton(onClick = goBack, modifier = Modifier.size(48.dp).testTag("editor_back")) {
            AppIcon(
                R.drawable.ic_chevron_left,
                AppColors.Text,
                Modifier.size(22.dp).semantics {
                    contentDescription = backLabel
                }
            )
        }
        Box(Modifier.weight(1f).height(48.dp)) { EditorSyncStatus(status) }
        if (!state.sessionEnded) {
            // More is visible but inert while the note loads.
            IconButton(
                onClick = callbacks.more,
                modifier = Modifier.size(48.dp).testTag("editor_more"),
                enabled = !state.loading
            ) {
                val moreLabel = stringResource(R.string.editor_more_description)
                AppIcon(
                    R.drawable.ic_more_horizontal,
                    AppColors.Text,
                    Modifier.semantics { contentDescription = moreLabel }
                )
            }
        }
    }
}

@Composable
private fun ColumnScope.EditorBody(
    state: EditorUiState,
    callbacks: EditorCallbacks,
    word: UnfinishedWord,
    bodyFocused: Boolean,
    onBodyFocus: (Boolean) -> Unit
) {
    when {
        state.sessionEnded -> Text(
            stringResource(R.string.editor_session_ended),
            Modifier.padding(24.dp),
            color = AppColors.Text
        )
        state.loading -> EditorSkeleton()
        state.loadError -> LoadErrorContent(callbacks.retryLoad, Modifier.weight(1f))
        state.conflict?.view == ConflictView.DRAFT -> ConflictDraft(
            state.conflict,
            callbacks.recover,
            callbacks.formulaRender,
            Modifier.weight(1f),
            callbacks.openLink,
            DraftCards(
                state.copiedBlock,
                state.highlights,
                callbacks.code.showOptions,
                callbacks.code.copied,
                callbacks.bookmark.open
            )
        )
        else -> {
            NotePage(state, callbacks, word, BodyFocus(bodyFocused, onBodyFocus), Modifier.weight(1f))
            val keyboardElsewhere = isKeyboardShown() && !bodyFocused && !state.blocksPanelShown
            if (state.conflict?.view != ConflictView.ERROR && !keyboardElsewhere) {
                val link = state.linkAtCursor
                if (link != null && bodyFocused) {
                    EditorLinkBar({ callbacks.openLink(link.targetId) }, callbacks.removeLink)
                }
                EditorToolbar(state, callbacks)
                if (state.blocksPanelShown) {
                    val addBookmark = { callbacks.bookmark.add(bodyFocused) }
                    EditorBlocksPanel(callbacks.blockType, callbacks.code.insert, addBookmark)
                }
            }
        }
    }
}

@Composable
private fun LoadErrorContent(retry: () -> Unit, modifier: Modifier) {
    Column(
        modifier.fillMaxWidth().padding(bottom = 15.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(stringResource(R.string.editor_load_error), color = AppColors.Text, fontSize = 16.sp)
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.editor_load_error_help), color = AppColors.Secondary, fontSize = 14.sp)
        Spacer(Modifier.height(12.dp))
        DialogActionButton(
            retry,
            R.string.editor_retry_label,
            "editor_retry",
            ActionStyle.PRIMARY,
            Modifier.width(96.dp)
        )
    }
}

// The title box is 48 dp with its 29 dp line centred, so the 3 dp gaps draw the approved 12 dp between texts.
@Composable
private fun NotePage(
    state: EditorUiState,
    callbacks: EditorCallbacks,
    word: UnfinishedWord,
    focus: BodyFocus,
    modifier: Modifier
) {
    val latest = state.conflict?.view == ConflictView.LATEST
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = if (latest) 20.dp else 10.dp, bottom = 24.dp)
    ) {
        if (latest) {
            LatestHeading()
            Spacer(Modifier.height(3.dp))
        }
        val editable = state.access == EditorAccess.EDITABLE && !state.actionRunning &&
            state.conflict?.view.let { it == null || it == ConflictView.LATEST }
        TitleField(state.title, callbacks.title, editable) { callbacks.blocksPanel(false) }
        Spacer(Modifier.height(3.dp))
        NoteBody(state, callbacks, word, editable, focus)
        if (latest) {
            Spacer(Modifier.height(12.dp))
            ViewDraftButton { callbacks.recover(EditorRecovery.VIEW_DRAFT) }
        }
    }
}

@Composable
private fun TitleField(value: String, onChange: (String) -> Unit, editable: Boolean, onFocus: () -> Unit) {
    val style = TextStyle(color = AppColors.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
    BasicTextField(
        value = value, onValueChange = onChange, readOnly = !editable, singleLine = true,
        textStyle = style, cursorBrush = SolidColor(AppColors.Primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("editor_title")
            .onFocusChanged { if (it.isFocused) onFocus() },
        decorationBox = { inner ->
            Box(Modifier.heightIn(min = 48.dp), Alignment.CenterStart) {
                if (value.isEmpty()) {
                    Text(
                        stringResource(R.string.editor_title_placeholder),
                        style = style.copy(color = AppColors.Secondary)
                    )
                }
                inner()
            }
        }
    )
}

// The body is edited through the platform's own text input. The field holds the text, the selection and the input
// method's composing range; the model owns the marks, which a visual transformation draws over the same text without
// moving a character. A change from the user is reported with its text and selection, and the field is reset only when
// the model replaces the text itself (replaceToken). Pasted text arrives as plain text: only its characters are kept.
@Composable
internal fun BodyField(
    state: EditorUiState,
    callbacks: EditorCallbacks,
    word: UnfinishedWord,
    editable: Boolean,
    place: FieldPlace
) {
    // The latest version shown beside a kept draft is spaced as the recovery frames set it.
    val spacing = if (state.conflict?.view == ConflictView.LATEST) LineSpacing.RECOVERY else LineSpacing.EDITOR
    val spaced = rememberSpacedFont(spacing)
    val style = TextStyle(color = AppColors.Text, fontSize = 14.sp, fontFamily = spaced.family())
    var field by remember(state.replaceToken) {
        mutableStateOf(TextFieldValue(state.body.text, TextRange(state.selection.start, state.selection.end)))
    }
    val density = LocalDensity.current
    val fontSizePx = with(density) { style.fontSize.toPx() }
    val unavailableLabel = stringResource(R.string.editor_formula_unavailable)
    var fieldWidthPx by remember { mutableStateOf(0) }
    // The model learns of typing only when the input method ends its word, so until then what is drawn follows the
    // field: each formula stays at its own character however the word around it grows.
    val shown = remember(state.body, field.text) {
        val typed = TextSelection(field.selection.start, field.selection.end)
        state.body.applyEdit(state.selection, field.text, typed, state.typingOverride).text
    }
    // Images are kept by source, so an edit that only moves a formula renders nothing again.
    var renderedSources by remember(fontSizePx) { mutableStateOf<Map<String, FormulaImage>>(emptyMap()) }
    val sources = state.body.formulas.map { it.source }.distinct()
    LaunchedEffect(sources, fontSizePx) {
        renderedSources = renderedSources.filterKeys { it in sources }
        sources.filter { it !in renderedSources }.forEach { source ->
            callbacks.formulaRender(source, fontSizePx)?.let { renderedSources = renderedSources + (source to it) }
        }
    }
    val formulaImages = remember(shown.formulas, renderedSources) {
        shown.formulas.mapNotNull { formula ->
            renderedSources[formula.source]?.let { formula.offset to it }
        }.toMap()
    }
    val room = rememberBlockRoom(style, fieldWidthPx)
    val marks = remember(shown, unavailableLabel, formulaImages, fieldWidthPx, fontSizePx, room, AppColors.isDark) {
        StyledTextTransformation(
            shown,
            unavailableLabel,
            formulaImages,
            fieldWidthPx,
            fontSizePx,
            pxToSp = { px -> with(density) { px.toSp().value } },
            scrollBarPx = with(density) { FORMULA_SCROLL_BAR.toPx() },
            lineSpacingEm = spacing.extraEm,
            spaced = spaced,
            room = room
        )
    }
    val part = place.part
    var focused by remember { mutableStateOf(false) }
    // Clearing the composing range keeps a second action from handing the same word over again.
    // Of the fields of a note with code, only the one with the cursor has a word to hand over.
    HandOverUnfinished(word, part == null || focused) {
        val cursor = TextRange(state.selection.start, state.selection.end)
        val ahead = field.text != state.body.text || field.selection != cursor
        if (editable && field.composition != null && ahead) {
            callbacks.body(field.text, TextSelection(field.selection.start, field.selection.end))
            field = field.copy(composition = null)
        }
    }
    var bodyLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val clipboard = LocalClipboardManager.current
    val pasteTracker = remember(clipboard) { EditorPasteTracker(clipboard) }
    val edges = rememberFieldEdges(state, callbacks, word, FieldEdge(part != null, editable)) { field }
    CompositionLocalProvider(LocalClipboardManager provides pasteTracker, LocalTextInputService provides edges.input) {
        BasicTextField(
            value = field,
            onValueChange = { next ->
                // A field without the cursor compares with its own last selection, not the model's.
                val held = part == null || part.held
                val previous = field.selection
                field = if (next.annotatedString.spanStyles.isEmpty()) next else next.copy(AnnotatedString(next.text))
                // A change of only the composing range is neither a text change nor a selection change.
                val pasted = pasteTracker.consume()
                val modelSelection = if (held) TextRange(state.selection.start, state.selection.end) else previous
                if (next.composition == null && (next.text != state.body.text || next.selection != modelSelection)) {
                    val selection = TextSelection(next.selection.start, next.selection.end)
                    if (pasted) callbacks.paste(next.text, selection) else callbacks.body(next.text, selection)
                }
            },
            readOnly = !editable, singleLine = false, textStyle = style, cursorBrush = SolidColor(AppColors.Primary),
            visualTransformation = marks,
            onTextLayout = { bodyLayout = it },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
            modifier = Modifier.fillMaxWidth().then(place.spacing).focusRequester(place.focus).testTag("editor_body")
                .bodyTaps(marks, shown.withMarkerButtons, state.formatEnabled, editable, callbacks) { bodyLayout }
                .onFocusChanged {
                    if (it.isFocused != focused) {
                        focused = it.isFocused
                        place.onFocus(it.isFocused)
                        if (it.isFocused) part?.selected?.invoke(field.selection)
                    }
                }
                .onPreviewKeyEvent {
                    val available = editable && field.composition == null
                    edges.handles(it) || handleEditorHistoryKey(it, callbacks, available)
                },
            decorationBox = { inner ->
                Box(
                    Modifier.heightIn(min = place.minHeight).fillMaxWidth().onSizeChanged { fieldWidthPx = it.width },
                    Alignment.TopStart
                ) {
                    if (part == null && field.text.isEmpty() && shown.blocks.isEmpty()) {
                        Text(
                            stringResource(R.string.editor_start_writing),
                            style = style.copy(color = AppColors.Secondary)
                        )
                    }
                    BlockDecorations(shown, marks, bodyLayout, fieldWidthPx)
                    inner()
                    FormulaPreviewOverlays(
                        shown,
                        formulaImages,
                        marks,
                        bodyLayout,
                        fieldWidthPx,
                        callbacks.formulaOpen
                    )
                    ChecklistBoxes(shown, marks, bodyLayout, state.formatEnabled, callbacks.tick)
                    BlockAccessibilityNodes(shown, marks, bodyLayout, fieldWidthPx)
                    ToggleArrows(shown, marks, bodyLayout) {
                        word.handOver()
                        callbacks.toggleOpen(it)
                    }
                    if (!state.formatEnabled) {
                        LinkAccessibilityNodes(shown, marks, bodyLayout, callbacks.openLink)
                    }
                }
            }
        )
    }
}

// A tap that is not on a checkbox: a note that cannot be changed opens a tapped link; an editable one places the cursor
// and opens a tapped formula.
private fun Modifier.bodyTaps(
    marks: StyledTextTransformation,
    items: List<LineBlock>,
    formatEnabled: Boolean,
    editable: Boolean,
    callbacks: EditorCallbacks,
    layout: () -> TextLayoutResult?
): Modifier = pointerInput(marks, editable, formatEnabled) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val up = waitForUpOrCancellation(PointerEventPass.Initial) ?: return@awaitEachGesture
        val shown = layout() ?: return@awaitEachGesture
        val moved = (up.position - down.position).getDistance() >= viewConfiguration.touchSlop
        if (moved || marks.isOnCheckbox(items, shown, up.position, this)) return@awaitEachGesture
        // A tap on the text closes the blocks panel and places the cursor.
        callbacks.blocksPanel(false)
        val link = if (formatEnabled) null else marks.linkUnder(shown, up.position)
        if (link != null) {
            callbacks.openLink(link.targetId)
        } else if (editable) {
            marks.formulaAt(shown.getOffsetForPosition(up.position))?.let(callbacks.formulaOpen)
        }
    }
}

// The layout gives no baseline for a given line, and a line is as tall as its largest text, so the line's own text is
// laid out again on its own: one line of the same spans, ending one descent below where the whole line sits.
private fun lineBaseline(layout: TextLayoutResult, line: Int, measurer: TextMeasurer): Float {
    val text = layout.layoutInput.text.subSequence(layout.getLineStart(line), layout.getLineEnd(line, true))
    val alone = measurer.measure(text, layout.layoutInput.style, softWrap = false)
    return layout.getLineBottom(line) - (alone.size.height - alone.firstBaseline)
}

// The typed lines whose marker takes a tap of its own.
private val StyledText.withMarkerButtons: List<LineBlock>
    get() = blocks.filter { it.type == BlockType.TODO || it.type == BlockType.TOGGLE }

private val FORMULA_SCROLL_BAR = 6.dp

@Composable
private fun FormulaPreviewOverlays(
    styled: StyledText,
    images: Map<Int, FormulaImage>,
    transformation: StyledTextTransformation,
    layout: TextLayoutResult?,
    fieldWidthPx: Int,
    onFormulaOpen: (Int?) -> Unit
) {
    val density = LocalDensity.current
    val formulaLabel = stringResource(R.string.editor_formula_action)
    val measurer = rememberTextMeasurer()
    styled.formulas.forEach { formula ->
        val image = images[formula.offset]?.takeIf { !styled.hidesCharacter(formula.offset) } ?: return@forEach
        val transformedOffset = transformation.transformedOffset(formula.offset)
        val textLayout = layout?.takeIf { transformedOffset < it.layoutInput.text.length } ?: return@forEach
        val bounds = textLayout.getBoundingBox(transformedOffset)
        val baselinePx = lineBaseline(textLayout, textLayout.getLineForOffset(transformedOffset), measurer)
        val viewportWidthPx = (fieldWidthPx - bounds.left.roundToInt()).coerceAtLeast(1).coerceAtMost(image.widthPx)
        val topPx = baselinePx - image.baselinePx
        key(formula.offset) {
            val scrollState = rememberScrollState()
            val viewportWidth = with(density) { viewportWidthPx.toDp() }
            val imageHeight = with(density) { image.heightPx.toDp() }
            Box(
                Modifier.offset { IntOffset(bounds.left.roundToInt(), topPx.roundToInt()) }
                    .width(viewportWidth)
                    .height(imageHeight + FORMULA_SCROLL_BAR)
                    .clipToBounds()
                    .clickable { onFormulaOpen(formula.offset) }
                    .semantics { contentDescription = "$formulaLabel, ${formula.source}" }
                    .testTag("editor_formula_rendered")
            ) {
                Box(
                    Modifier.width(viewportWidth).height(imageHeight).clipToBounds().horizontalScroll(scrollState)
                ) {
                    FormulaTiles(image, dimmed = styled.isTicked(formula.offset))
                }
                if (image.widthPx > viewportWidthPx) {
                    Canvas(
                        Modifier.align(Alignment.BottomStart).fillMaxWidth().height(FORMULA_SCROLL_BAR)
                            .testTag("editor_formula_scroll_indicator")
                    ) {
                        val maxScroll = scrollState.maxValue.toFloat()
                        val thumbWidth = (size.width * size.width / (size.width + maxScroll))
                            .coerceAtLeast(24.dp.toPx()).coerceAtMost(size.width)
                        val progress = if (maxScroll > 0f) scrollState.value / maxScroll else 0f
                        val startX = (size.width - thumbWidth) * progress
                        drawLine(
                            color = AppColors.Secondary,
                            start = Offset(startX, size.height / 2f),
                            end = Offset(startX + thumbWidth, size.height / 2f),
                            strokeWidth = 2.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }
            }
        }
    }
}

/** A rendered formula at its own size; a wide one arrives as tiles drawn side by side. */
@Composable
internal fun FormulaTiles(image: FormulaImage, modifier: Modifier = Modifier, dimmed: Boolean = false) {
    val density = LocalDensity.current
    Row(modifier) {
        image.tiles.forEach { tile ->
            val bitmap = remember(tile) {
                BitmapFactory.decodeByteArray(tile.png, 0, tile.png.size)?.asImageBitmap()
            } ?: return@forEach
            Image(
                bitmap,
                contentDescription = null,
                modifier = Modifier.width(with(density) { tile.widthPx.toDp() })
                    .height(with(density) { image.heightPx.toDp() }),
                contentScale = ContentScale.FillBounds,
                colorFilter = formulaTint(dimmed)
            )
        }
    }
}

// The renderer draws formulas black on nothing, which only a light background shows.
private fun formulaTint(dimmed: Boolean): ColorFilter? = when {
    dimmed -> ColorFilter.tint(AppColors.Secondary)
    AppColors.isDark -> ColorFilter.tint(AppColors.Text)
    else -> null
}

internal data class EditorAction(val icon: ImageVector, val label: Int, val tag: String)

internal object EditorActions {
    private val icons = with(Icons.Outlined) {
        listOf(
            Add, FormatSize, Checklist, Link, AlternateEmail, ChatBubbleOutline, Mood, Undo, Redo,
            StarBorder, Share, AddComment, Forum, DriveFileMove, Edit, Download, Archive
        )
    }
    private val labels = listOf(
        R.string.editor_tool_add, R.string.editor_tool_format, R.string.editor_tool_checklist,
        R.string.editor_link_description, R.string.editor_mention_description, R.string.editor_add_comment_action,
        R.string.editor_emoticon_description, R.string.editor_undo_description, R.string.editor_redo_description,
        R.string.folders_sheet_add_to_favorites, R.string.editor_share_action, R.string.editor_add_comment_action,
        R.string.editor_view_comments, R.string.folders_move_to_action, R.string.folders_rename_action,
        R.string.editor_export_action, R.string.folders_sheet_archive
    )
    private val tags = listOf(
        "editor_tool_add", "editor_tool_format", "editor_tool_checklist", "editor_tool_link",
        "editor_tool_mention", "editor_tool_comment", "editor_tool_smile", "editor_tool_undo", "editor_tool_redo",
        "editor_more_favorite", "editor_more_share", "editor_more_comment", "editor_more_comments",
        "editor_more_move", "editor_more_rename", "editor_more_export", "editor_more_archive"
    )
    private val all = icons.zip(labels).zip(tags).map { (iconAndLabel, tag) ->
        EditorAction(iconAndLabel.first, iconAndLabel.second, tag)
    }
    val toolbar = all.take(9)
    val more = all.drop(9)
}
