package com.example.notesapp.ui.editor.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.ui.components.SheetHeading
import com.example.notesapp.ui.editor.viewmodel.FormulaSheetState
import com.example.notesapp.ui.editor.viewmodel.FormulaValidation
import com.example.notesapp.ui.items.screen.OptionsBottomSheet
import com.example.notesapp.ui.items.screen.SheetPrimaryButton
import com.example.notesapp.ui.items.screen.SheetPrimaryLabel
import com.example.notesapp.ui.tabs.screen.SheetActionRow
import com.example.notesapp.ui.tabs.screen.SheetErrorText
import com.example.notesapp.ui.theme.AppColors

@Composable
internal fun FormulaSheet(
    sheet: FormulaSheetState,
    callbacks: EditorCallbacks,
    imeInsets: WindowInsets,
    navigationInsets: WindowInsets
) {
    // Read outside the sheet, whose window does not receive the navigation bar on every Android version.
    val navigationBarHeight = navigationInsets.asPaddingValues().calculateBottomPadding()
    val invalid = sheet.validation == FormulaValidation.INVALID
    val label = stringResource(R.string.editor_formula_source_label)
    val errorText = stringResource(R.string.editor_formula_invalid)
    OptionsBottomSheet(
        busy = false,
        tag = "formula_sheet",
        onDismiss = callbacks.formulaCancel,
        windowInsets = imeInsets,
        topCornerRadius = 16.dp,
        minBottomInset = navigationBarHeight
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)
        ) {
            SheetHeading(
                title = stringResource(R.string.editor_formula_title),
                subtitle = label,
                tag = "formula_sheet_heading",
                horizontalAlignment = Alignment.Start,
                titleTextAlign = TextAlign.Start,
                titleFontSize = 18.sp,
                subtitleTextAlign = TextAlign.Start,
                subtitleFontSize = 14.sp,
                subtitleFontWeight = FontWeight.SemiBold,
                subtitleColor = AppColors.Text,
                subtitleTopSpacing = 12.dp,
                bottomSpacing = 16.dp
            )
            BasicTextField(
                value = sheet.source,
                onValueChange = callbacks.formulaSource,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp, max = 144.dp)
                    .background(AppColors.Background, RoundedCornerShape(14.dp))
                    .border(1.dp, if (invalid) AppColors.Error else AppColors.Border, RoundedCornerShape(14.dp))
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
                    Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp)) {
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
            if (invalid) SheetErrorText(errorText, "formula_error")
            SheetActionRow(
                topPadding = if (invalid) 18.dp else 42.dp,
                onCancel = callbacks.formulaCancel,
                cancelEnabled = true,
                cancelTag = "formula_cancel"
            ) {
                SheetPrimaryButton(
                    callbacks.formulaConfirm,
                    sheet.validation == FormulaValidation.VALID,
                    Modifier.weight(1f).testTag("formula_confirm")
                ) {
                    val labelId = if (sheet.editingOffset == null) {
                        R.string.editor_formula_insert
                    } else {
                        R.string.item_save_action
                    }
                    SheetPrimaryLabel(labelId)
                }
            }
        }
    }
}
