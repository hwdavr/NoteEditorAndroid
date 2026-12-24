package com.example.notesapp.ui.editor.screen

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.domain.notes.editor.richtext.FormulaElement
import com.example.notesapp.domain.notes.editor.richtext.FormulaImage
import com.example.notesapp.domain.notes.editor.richtext.LinkSpan
import com.example.notesapp.domain.notes.editor.richtext.Mark
import com.example.notesapp.domain.notes.editor.richtext.MarkSet
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.domain.notes.editor.richtext.linkOn
import com.example.notesapp.ui.theme.AppColors

// The look of a set of marks: bold, italic, underline and strikethrough as the type system has them, code monospace.
internal fun styleOf(marks: MarkSet, spaced: SpacedFont? = null): SpanStyle {
    val decorations = buildList {
        if (Mark.UNDERLINE in marks) add(TextDecoration.Underline)
        if (Mark.STRIKETHROUGH in marks) add(TextDecoration.LineThrough)
    }
    return SpanStyle(
        fontWeight = if (Mark.BOLD in marks) FontWeight.Bold else null,
        fontStyle = if (Mark.ITALIC in marks) FontStyle.Italic else null,
        fontFamily = when {
            Mark.CODE in marks -> FontFamily.Monospace
            Mark.BOLD in marks || Mark.ITALIC in marks -> spaced?.family(Mark.BOLD in marks, Mark.ITALIC in marks)
            else -> null
        },
        textDecoration = decorations.takeIf { it.isNotEmpty() }?.let { TextDecoration.combine(it) }
    )
}

// The marked text for display. Spans past the end of the text (the field can be one change ahead of the model for a
// frame) are cut so drawing never fails.
internal fun StyledText.toAnnotatedString(
    unavailableLabel: String,
    sourceOnly: Set<Int> = emptySet(),
    spaced: SpacedFont? = null
): AnnotatedString {
    val shown = StyledTextTransformation(this, unavailableLabel, sourceOnly = sourceOnly, spaced = spaced)
    return shown.filter(AnnotatedString(text)).text
}

private fun annotate(text: String, styled: StyledText, spaced: SpacedFont?) = AnnotatedString.Builder(text).apply {
    styled.spans.forEach { span ->
        val end = minOf(span.end, text.length)
        if (span.start < end) addStyle(styleOf(span.marks, spaced), span.start, end)
    }
    styled.linkStyles().forEach { (start, end, style) ->
        if (start < minOf(end, text.length)) addStyle(style, start, minOf(end, text.length))
    }
}.toAnnotatedString()

// A link is drawn in the accent colour and underlined. A decoration replaces the one below it, so a struck-through
// part of a label asks for both lines.
private fun StyledText.linkStyles(): List<Triple<Int, Int, SpanStyle>> = links.flatMap { link ->
    val struck = spans.filter { Mark.STRIKETHROUGH in it.marks && it.start < link.end && it.end > link.start }
    val both = TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
    val style = SpanStyle(color = AppColors.Primary, textDecoration = TextDecoration.Underline)
    listOf(Triple(link.start, link.end, style)) +
        struck.map {
            Triple(maxOf(it.start, link.start), minOf(it.end, link.end), SpanStyle(textDecoration = both))
        }
}

// How far the body font reaches from the baseline, as parts of its size.
private const val TEXT_ASCENT_EM = 0.92f
private const val TEXT_DESCENT_EM = 0.23f

private val SPACE_ABOVE = FontFamily(Font(R.font.formula_spacer_above))
private val SPACE_BELOW = FontFamily(Font(R.font.formula_spacer_below))

// Formula source is shown without changing the underlying one-character atomic edit range.
internal class StyledTextTransformation(
    private val styled: StyledText,
    private val unavailableLabel: String,
    private val formulaImages: Map<Int, FormulaImage> = emptyMap(),
    private val fieldWidthPx: Int = Int.MAX_VALUE,
    private val fontSizePx: Float = 14f,
    // Text units for a height in pixels. Android does not scale them in proportion at larger system text sizes.
    private val pxToSp: (Float) -> Float = { it / fontSizePx * 14f },
    // Room below a formula that is wider than the field, for its scroll bar.
    private val scrollBarPx: Float = 0f,
    // Room between lines, as a part of the text size; a line holding only a formula keeps it too.
    private val lineSpacingEm: Float = 0f,
    // The font the text is drawn in, when its lines are spaced.
    private val spaced: SpacedFont? = null,
    // Offsets of formulas shown as their source alone, without an image or the unavailable label.
    private val sourceOnly: Set<Int> = emptySet()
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

    // The link drawn under a point of the laid out text, found by the boxes of the characters beside it.
    fun linkUnder(layout: TextLayoutResult, point: Offset): LinkSpan? {
        val nearest = layout.getOffsetForPosition(point)
        val shown = listOf(nearest - 1, nearest).firstOrNull {
            it >= 0 && it < layout.layoutInput.text.length && layout.getBoundingBox(it).contains(point)
        } ?: return null
        return styled.linkOn(FormulaOffsetMapping(styled.formulas.map(::displayFor)).transformedToOriginal(shown))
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
            return TransformedText(annotate(text.text, styled, spaced), OffsetMapping.Identity)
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
                styleOf(span.marks, spaced),
                mapping.originalToTransformed(span.start),
                mapping.originalToTransformed(span.end)
            )
        }
        styled.linkStyles().forEach { (start, end, style) ->
            builder.addStyle(style, mapping.originalToTransformed(start), mapping.originalToTransformed(end))
        }
        segments.forEach { segment ->
            if (segment.image != null) {
                val first = mapping.originalToTransformed(segment.offset)
                reserve(builder, first, segment.image)
            }
        }
        return TransformedText(builder.toAnnotatedString(), mapping)
    }

    // The first placeholder is as tall as the image above its baseline and as wide as the image, the second as tall as
    // the part below it and without width, so the line is no taller than the image needs on either side.
    private fun reserve(builder: AnnotatedString.Builder, first: Int, image: FormulaImage) {
        // Never less than the text's own reach, so a low formula alone on a line keeps the line and cursor height.
        val scrollBar = if (image.widthPx > fieldWidthPx) scrollBarPx else 0f
        val above = maxOf(image.baselinePx.toFloat(), fontSizePx * TEXT_ASCENT_EM)
        val below = maxOf(image.heightPx - image.baselinePx + scrollBar, fontSizePx * (TEXT_DESCENT_EM + lineSpacingEm))
        val width = minOf(image.widthPx, fieldWidthPx.coerceAtLeast(1))
        builder.addStyle(
            SpanStyle(
                color = AppColors.Surface,
                fontFamily = SPACE_ABOVE,
                fontSize = pxToSp(above).sp,
                // The font's one glyph is as wide as its size.
                textGeometricTransform = TextGeometricTransform(scaleX = width / above)
            ),
            first,
            first + 1
        )
        builder.addStyle(SpanStyle(fontFamily = SPACE_BELOW, fontSize = pxToSp(below).sp), first + 1, first + 2)
    }

    private fun displayFor(formula: FormulaElement): FormulaDisplay {
        val image = formulaImages[formula.offset]
        val display = if (formula.offset in sourceOnly) {
            formula.source
        } else if (image == null) {
            "\n$unavailableLabel\n${formula.source}\n"
        } else {
            "\u202F\u202F"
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
            val firstHalf = offset - start < maxOf(1, segment.display.length / 2)
            if (offset < end) return segment.offset + if (firstHalf) 0 else 1
            added += segment.display.length - 1
        }
        return offset - added
    }
}
