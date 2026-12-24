package com.example.notesapp.ui.editor.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.domain.notes.editor.richtext.FormulaImage
import com.example.notesapp.ui.components.SheetHeading
import com.example.notesapp.ui.editor.viewmodel.FormulaSheetState
import com.example.notesapp.ui.editor.viewmodel.FormulaValidation
import com.example.notesapp.ui.items.screen.OptionsBottomSheet
import com.example.notesapp.ui.items.screen.SheetPrimaryButton
import com.example.notesapp.ui.items.screen.SheetPrimaryLabel
import com.example.notesapp.ui.tabs.screen.SheetActionRow
import com.example.notesapp.ui.tabs.screen.SheetErrorText
import com.example.notesapp.ui.theme.AppColors

private val FIELD_SHAPE = RoundedCornerShape(14.dp)
private val PREVIEW_FONT_SIZE = 20.sp

// The renderer refuses larger sizes, which very large system text would reach.
private const val MAX_PREVIEW_FONT_PX = 192f

/** What the Preview section shows. */
internal sealed interface FormulaPreview {
    data object Empty : FormulaPreview
    data object Pending : FormulaPreview
    data class Source(val source: String) : FormulaPreview
    data class Rendered(val image: FormulaImage) : FormulaPreview
    data object Unavailable : FormulaPreview
}

// While a check is running the last preview stays, so typing does not make it flicker.
internal suspend fun formulaPreview(
    sheet: FormulaSheetState,
    previous: FormulaPreview,
    render: suspend (String) -> FormulaImage?
): FormulaPreview = when (sheet.validation) {
    FormulaValidation.EMPTY -> FormulaPreview.Empty
    FormulaValidation.CHECKING -> previous
    FormulaValidation.INVALID -> FormulaPreview.Source(sheet.source)
    FormulaValidation.VALID ->
        render(sheet.source)?.let { FormulaPreview.Rendered(it) } ?: FormulaPreview.Unavailable
}

@Composable
internal fun FormulaSheet(
    sheet: FormulaSheetState,
    callbacks: EditorCallbacks,
    imeInsets: WindowInsets,
    navigationInsets: WindowInsets
) {
    // Read outside the sheet, whose window does not receive the navigation bar on every Android version.
    val navigationBarHeight = navigationInsets.asPaddingValues().calculateBottomPadding()
    // A tall preview stops the sheet below the status bar; the 26 dp are the drag handle above the content.
    val statusBarHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val keyboardHeight = imeInsets.asPaddingValues().calculateBottomPadding()
    val windowHeight = with(LocalDensity.current) { LocalView.current.rootView.height.toDp() }
    val maxContentHeight = if (windowHeight > 0.dp) {
        windowHeight - statusBarHeight - keyboardHeight - 26.dp
    } else {
        Dp.Unspecified
    }
    val invalid = sheet.validation == FormulaValidation.INVALID
    val editing = sheet.editingOffset != null
    OptionsBottomSheet(
        busy = false,
        tag = "formula_sheet",
        onDismiss = callbacks.formulaCancel,
        windowInsets = imeInsets,
        topCornerRadius = 16.dp,
        minBottomInset = navigationBarHeight,
        maxContentHeight = maxContentHeight
    ) {
        // The content scrolls; the buttons stay in view above the keyboard.
        Column(
            Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            val titleId = if (editing) {
                R.string.editor_formula_sheet_edit_title
            } else {
                R.string.editor_formula_sheet_title
            }
            SheetHeading(
                title = stringResource(titleId),
                subtitle = null,
                tag = "formula_sheet_heading",
                horizontalAlignment = Alignment.Start,
                titleTextAlign = TextAlign.Start,
                titleFontSize = 18.sp,
                bottomSpacing = 8.dp
            )
            FormulaSourceField(sheet, callbacks.formulaSource)
            if (invalid) SheetErrorText(stringResource(R.string.editor_formula_validation_error), "formula_error")
            FormulaPreviewSection(sheet, callbacks.formulaRender)
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            SheetActionRow(
                topPadding = 16.dp,
                onCancel = callbacks.formulaCancel,
                cancelEnabled = true,
                cancelTag = "formula_cancel"
            ) {
                SheetPrimaryButton(
                    callbacks.formulaConfirm,
                    sheet.validation == FormulaValidation.VALID,
                    Modifier.weight(1f).testTag("formula_confirm")
                ) {
                    SheetPrimaryLabel(
                        if (editing) R.string.editor_formula_update else R.string.editor_formula_insert
                    )
                }
            }
        }
    }
}

// An outlined field whose label sits on its top border.
@Composable
private fun FormulaSourceField(sheet: FormulaSheetState, onChange: (String) -> Unit) {
    val invalid = sheet.validation == FormulaValidation.INVALID
    val label = stringResource(R.string.editor_formula_input_label)
    val errorText = stringResource(R.string.editor_formula_validation_error)
    Box(Modifier.fillMaxWidth()) {
        BasicTextField(
            value = sheet.source,
            onValueChange = onChange,
            modifier = Modifier.padding(top = 8.dp).fillMaxWidth().heightIn(min = 96.dp, max = 144.dp)
                .background(AppColors.Background, FIELD_SHAPE)
                .border(
                    if (invalid) 2.dp else 1.dp,
                    if (invalid) AppColors.Error else AppColors.Border,
                    FIELD_SHAPE
                )
                .testTag("formula_source").semantics {
                    contentDescription = label
                    if (invalid) error(errorText)
                },
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrect = false,
                imeAction = ImeAction.Default
            ),
            textStyle = TextStyle(color = AppColors.Text, fontSize = 14.sp),
            cursorBrush = SolidColor(AppColors.Primary),
            decorationBox = { field ->
                Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 16.dp)) {
                    if (sheet.source.isEmpty()) {
                        Text(
                            stringResource(R.string.editor_formula_source_hint),
                            color = AppColors.Secondary,
                            fontSize = 14.sp
                        )
                    }
                    field()
                }
            }
        )
        // The field already carries the label for screen readers.
        Text(
            label,
            modifier = Modifier.padding(start = 8.dp).background(AppColors.Background)
                .padding(horizontal = 4.dp).clearAndSetSemantics {},
            color = if (invalid) AppColors.Error else AppColors.Secondary,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun FormulaPreviewSection(sheet: FormulaSheetState, render: suspend (String, Float) -> FormulaImage?) {
    val fontSizePx = with(LocalDensity.current) { PREVIEW_FONT_SIZE.toPx() }.coerceAtMost(MAX_PREVIEW_FONT_PX)
    var preview by remember { mutableStateOf<FormulaPreview>(FormulaPreview.Pending) }
    LaunchedEffect(sheet.source, sheet.validation, fontSizePx) {
        preview = formulaPreview(sheet, preview) { render(it, fontSizePx) }
    }
    Spacer(Modifier.height(12.dp))
    Text(
        stringResource(R.string.editor_formula_preview),
        color = AppColors.Secondary,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold
    )
    Box(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(top = 8.dp).testTag("formula_preview"),
        contentAlignment = Alignment.CenterStart
    ) {
        when (val shown = preview) {
            FormulaPreview.Empty -> PreviewNote(R.string.editor_formula_preview_empty)
            FormulaPreview.Unavailable -> PreviewNote(R.string.editor_formula_preview_unavailable)
            FormulaPreview.Pending -> Unit
            is FormulaPreview.Source -> Text(
                shown.source.replace('\n', ' '),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                color = AppColors.Secondary,
                fontSize = PREVIEW_FONT_SIZE,
                maxLines = 1,
                softWrap = false
            )
            is FormulaPreview.Rendered -> {
                val description = stringResource(R.string.editor_inline_formula_description)
                FormulaTiles(
                    shown.image,
                    Modifier.horizontalScroll(rememberScrollState()).testTag("formula_preview_image")
                        .semantics { contentDescription = "$description, ${sheet.source}" }
                )
            }
        }
    }
}

@Composable
private fun PreviewNote(message: Int) {
    Text(stringResource(message), color = AppColors.Secondary, fontSize = 14.sp)
}
