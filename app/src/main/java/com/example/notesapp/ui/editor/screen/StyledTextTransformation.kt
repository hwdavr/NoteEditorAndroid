package com.example.notesapp.ui.editor.screen

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp
import com.example.notesapp.domain.notes.editor.richtext.FormulaElement
import com.example.notesapp.domain.notes.editor.richtext.FormulaImage
import com.example.notesapp.domain.notes.editor.richtext.Mark
import com.example.notesapp.domain.notes.editor.richtext.MarkSet
import com.example.notesapp.domain.notes.editor.richtext.MarkSpan
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.ui.theme.AppColors
import kotlin.math.ceil

// The look of a set of marks: bold, italic, underline and strikethrough as the type system has them, code monospace.
internal fun styleOf(marks: MarkSet): SpanStyle {
    val decorations = buildList {
        if (Mark.UNDERLINE in marks) add(TextDecoration.Underline)
        if (Mark.STRIKETHROUGH in marks) add(TextDecoration.LineThrough)
    }
    return SpanStyle(
        fontWeight = if (Mark.BOLD in marks) FontWeight.Bold else null,
        fontStyle = if (Mark.ITALIC in marks) FontStyle.Italic else null,
        fontFamily = if (Mark.CODE in marks) FontFamily.Monospace else null,
        textDecoration = decorations.takeIf { it.isNotEmpty() }?.let { TextDecoration.combine(it) }
    )
}

// The marked text for display. Spans past the end of the text (the field can be one change ahead of the model for a
// frame) are cut so drawing never fails.
internal fun StyledText.toAnnotatedString(unavailableLabel: String): AnnotatedString =
    StyledTextTransformation(this, unavailableLabel).filter(AnnotatedString(text)).text

private fun annotate(text: String, spans: List<MarkSpan>) = AnnotatedString.Builder(text).apply {
    spans.forEach { span ->
        val end = minOf(span.end, text.length)
        if (span.start < end) addStyle(styleOf(span.marks), span.start, end)
    }
}.toAnnotatedString()

// Formula source is shown without changing the underlying one-character atomic edit range.
internal class StyledTextTransformation(
    private val styled: StyledText,
    private val unavailableLabel: String,
    private val formulaImages: Map<Int, FormulaImage> = emptyMap(),
    private val fieldWidthPx: Int = Int.MAX_VALUE,
    private val fontSizePx: Float = 14f,
    private val formulaPlaceholderWidthPx: Float = fontSizePx * 0.24f
) : VisualTransformation {
    fun formulaAt(displayOffset: Int): Int? {
        var added = 0
        styled.formulas.forEach { formula ->
            val length = displayFor(formula).display.length
            val start = formula.offset + added
            if (displayOffset in start until start + length) return formula.offset
            added += length - 1
        }
        return null
    }

    fun transformedOffset(formulaOffset: Int): Int {
        var added = 0
        styled.formulas.forEach { formula ->
            if (formula.offset == formulaOffset) return formula.offset + added
            if (formula.offset < formulaOffset) {
                added += displayFor(formula).display.length - 1
            }
        }
        return formulaOffset + added
    }

    override fun filter(text: AnnotatedString): TransformedText {
        if (text.text != styled.text || styled.formulas.isEmpty()) {
            return TransformedText(annotate(text.text, styled.spans), OffsetMapping.Identity)
        }
        val segments = styled.formulas.map(::displayFor)
        val mapping = FormulaOffsetMapping(segments)
        val builder = AnnotatedString.Builder()
        var start = 0
        segments.forEach { segment ->
            builder.append(text.text.substring(start, segment.offset))
            builder.append(segment.display)
            start = segment.offset + 1
        }
        builder.append(text.text.substring(start))
        styled.spans.forEach { span ->
            builder.addStyle(
                styleOf(span.marks),
                mapping.originalToTransformed(span.start),
                mapping.originalToTransformed(span.end)
            )
        }
        segments.forEach { segment ->
            if (segment.image != null) {
                val lineSize = (segment.image.heightPx / fontSizePx * 14f).coerceIn(14f, 96f)
                builder.addStyle(
                    SpanStyle(color = AppColors.Surface, fontSize = lineSize.sp),
                    mapping.originalToTransformed(segment.offset),
                    mapping.originalToTransformed(segment.offset + 1)
                )
            }
        }
        return TransformedText(builder.toAnnotatedString(), mapping)
    }

    private fun displayFor(formula: FormulaElement): FormulaDisplay {
        val image = formulaImages[formula.offset]
        val display = if (image == null) {
            "\n$unavailableLabel\n${formula.source}\n"
        } else {
            val reservedWidth = minOf(image.widthPx, fieldWidthPx.coerceAtLeast(1))
            val lineScale = (image.heightPx / fontSizePx * 14f).coerceIn(14f, 96f) / 14f
            val placeholderWidth = formulaPlaceholderWidthPx.coerceAtLeast(1f) * lineScale
            "\u202F".repeat(ceil(reservedWidth / placeholderWidth).toInt().coerceAtLeast(1))
        }
        return FormulaDisplay(formula.offset, display, image)
    }
}

private data class FormulaDisplay(
    val offset: Int,
    val display: String,
    val image: FormulaImage? = null
)

private class FormulaOffsetMapping(private val segments: List<FormulaDisplay>) : OffsetMapping {
    override fun originalToTransformed(offset: Int): Int {
        var added = 0
        segments.forEach { if (it.offset < offset) added += it.display.length - 1 }
        return offset + added
    }

    override fun transformedToOriginal(offset: Int): Int {
        var added = 0
        segments.forEach { segment ->
            val start = segment.offset + added
            val end = start + segment.display.length
            if (offset < start) return offset - added
            if (offset < end) return segment.offset + if (offset - start < segment.display.length / 2) 0 else 1
            added += segment.display.length - 1
        }
        return offset - added
    }
}
