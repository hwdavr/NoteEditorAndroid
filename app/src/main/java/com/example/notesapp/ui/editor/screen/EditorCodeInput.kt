package com.example.notesapp.ui.editor.screen

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import com.example.notesapp.domain.notes.editor.highlight.CodeToken
import com.example.notesapp.domain.notes.editor.highlight.CodeTokenKind
import com.example.notesapp.ui.theme.AppColors

/**
 * The text of one code block, with the platform's own selection and input. Lines never wrap: the field grows as wide as
 * its longest line, at least as wide as the card, and scrolls sideways inside it. The keyboard is asked not to
 * capitalize or correct, and its automatic period is undone. [modifier] reaches the field itself, for focus and key handling.
 */
@Composable
internal fun CodeInput(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    editable: Boolean,
    modifier: Modifier = Modifier,
    tokens: List<CodeToken> = emptyList(),
    kind: CodeInputKind = CodeInputKind()
) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cardWidth = maxWidth
        Box(Modifier.horizontalScroll(rememberScrollState())) {
            BasicTextField(
                value = value,
                onValueChange = { onValueChange(keepTypedSpaces(value, it)) },
                modifier = modifier.widthIn(min = cardWidth).followingCursor(value.selection, layout)
                    .testTag(kind.tag),
                onTextLayout = { layout = it },
                readOnly = !editable,
                textStyle = codeTextStyle(),
                visualTransformation = remember(tokens, AppColors.isDark) { codeColors(tokens) },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrect = false,
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Default
                ),
                cursorBrush = SolidColor(AppColors.Primary),
                decorationBox = { field ->
                    if (value.text.isEmpty() && kind.hint != null) {
                        Text(kind.hint, style = codeTextStyle().copy(color = AppColors.Secondary))
                    }
                    field()
                }
            )
        }
    }
}

/** Colors the ranges of the code. The text and every offset in it stay as they are (code-blocks#AC-043). */
internal fun codeColors(tokens: List<CodeToken>): VisualTransformation = VisualTransformation { text ->
    val colored = AnnotatedString.Builder(text)
    tokens.filter { it.end <= text.length }.forEach {
        colored.addStyle(SpanStyle(color = it.kind.color), it.start, it.end)
    }
    TransformedText(colored.toAnnotatedString(), OffsetMapping.Identity)
}

private val CodeTokenKind.color: Color
    get() = when (this) {
        CodeTokenKind.KEYWORD -> AppColors.IconGlobe
        CodeTokenKind.STRING -> AppColors.IconPlane
        CodeTokenKind.COMMENT -> AppColors.Secondary
    }

/** The look of code and of its line numbers: every line is exactly the line height, whatever it holds. */
internal fun codeTextStyle(): TextStyle = TextStyle(
    color = AppColors.Text,
    fontFamily = FontFamily.Monospace,
    fontSize = 13.sp,
    lineHeight = 20.sp,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
)

/**
 * A keyboard may turn a second space into ". " whatever the field asks for. That arrives as one change that puts ". "
 * where the space before the cursor was, which no single key of the user's own does, so both typed spaces are put back.
 * A period the user types arrives as a change of its own and stays.
 */
internal fun keepTypedSpaces(before: TextFieldValue, after: TextFieldValue): TextFieldValue {
    val cursor = before.selection.start
    val replaced = before.selection.collapsed && cursor > 0 && before.text[cursor - 1] == ' ' &&
        after.selection == TextRange(cursor + 1) &&
        after.text == before.text.replaceRange(cursor - 1, cursor, ". ")
    return if (replaced) after.copy(text = before.text.replaceRange(cursor, cursor, " "), composition = null) else after
}

/**
 * Scrolls every scrolling parent, sideways and down, so the cursor of this focused field is shown after it moves or the
 * text changes. A scroll by the user is left as it is.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Modifier.followingCursor(selection: TextRange, layout: TextLayoutResult?): Modifier {
    val requester = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    // Keyed by the laid-out text: the same text is also laid out again while the user scrolls.
    LaunchedEffect(selection, layout?.layoutInput?.text?.text, focused) {
        if (focused && layout != null) {
            requester.bringIntoView(layout.getCursorRect(selection.end.coerceAtMost(layout.layoutInput.text.length)))
        }
    }
    return bringIntoViewRequester(requester).onFocusChanged { focused = it.isFocused }
}
