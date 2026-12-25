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
import com.example.notesapp.domain.notes.editor.richtext.LineBlock
import com.example.notesapp.domain.notes.editor.richtext.LinkSpan
import com.example.notesapp.domain.notes.editor.richtext.Mark
import com.example.notesapp.domain.notes.editor.richtext.MarkSet
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.domain.notes.editor.richtext.hiddenLines
import com.example.notesapp.domain.notes.editor.richtext.hidesCharacter
import com.example.notesapp.domain.notes.editor.richtext.lineStart
import com.example.notesapp.domain.notes.editor.richtext.lineText
import com.example.notesapp.domain.notes.editor.richtext.linkOn
import com.example.notesapp.ui.theme.AppColors

// The look of a set of marks: bold, italic, underline and strikethrough as the type system has them, code monospace.
internal fun styleOf(marks: MarkSet, spaced: SpacedFont? = null, lineWeight: FontWeight? = null): SpanStyle {
    val decorations = buildList {
        if (Mark.UNDERLINE in marks) add(TextDecoration.Underline)
        if (Mark.STRIKETHROUGH in marks) add(TextDecoration.LineThrough)
    }
    return SpanStyle(
        fontWeight = if (Mark.BOLD in marks) FontWeight.Bold else lineWeight,
        fontStyle = if (Mark.ITALIC in marks) FontStyle.Italic else null,
        fontFamily = when {
            Mark.CODE in marks -> FontFamily.Monospace
            Mark.BOLD in marks || Mark.ITALIC in marks -> spaced?.family(
                if (Mark.BOLD in marks) FontWeight.Bold else lineWeight ?: FontWeight.Normal,
                Mark.ITALIC in marks
            )
            else -> null
        },
        textDecoration = decorations.takeIf { it.isNotEmpty() }?.let { TextDecoration.combine(it) }
    )
}

// Spans past the end of the text (the field can be one change ahead of the model for a frame) are cut so drawing never
// fails.
private fun annotate(text: String, styled: StyledText, spaced: SpacedFont?) = AnnotatedString.Builder(text).apply {
    styled.lineStyles(spaced).forEach { (start, end, style) ->
        if (start < minOf(end, text.length)) addStyle(style, start, minOf(end, text.length))
    }
    styled.spans.forEach { span ->
        val end = minOf(span.end, text.length)
        if (span.start < end) addStyle(styleOf(span.marks, spaced, styled.weightAt(span.start)), span.start, end)
    }
    (styled.linkStyles() + styled.tickStyles()).forEach { (start, end, style) ->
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

// A ticked item is dimmed and struck through, whatever its text already wears. An underlined part keeps its line.
private fun StyledText.tickStyles(): List<Triple<Int, Int, SpanStyle>> = blocks.filter { it.checked }.flatMap { item ->
    val end = item.start + lineText(item.start).length
    val underlined = spans.filter { Mark.UNDERLINE in it.marks }.map { it.start to it.end } +
        links.map { it.start to it.end }
    val both = TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
    val style = SpanStyle(color = AppColors.Secondary, textDecoration = TextDecoration.LineThrough)
    listOf(Triple(item.start, end, style)) + underlined.filter { it.first < end && it.second > item.start }.map {
        Triple(maxOf(it.first, item.start), minOf(it.second, end), SpanStyle(textDecoration = both))
    }
}

// How far the body font reaches from the baseline, as parts of its size.
private const val TEXT_ASCENT_EM = 0.92f
private const val TEXT_DESCENT_EM = 0.23f
private const val TEXT_EM = TEXT_ASCENT_EM + TEXT_DESCENT_EM

// Two blank characters: one as tall as a line's part above the baseline, one as its part below.
private const val INDENT = "\u202F\u202F"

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
    private val sourceOnly: Set<Int> = emptySet(),
    // Room for the markers of typed lines; without it they are drawn as plain lines.
    private val room: BlockRoom? = null
) : VisualTransformation {
    private val formulaMapping by lazy(LazyThreadSafetyMode.NONE) {
        FormulaOffsetMapping(styled.formulas.map(::displayFor))
    }
    private val shown by lazy(LazyThreadSafetyMode.NONE) {
        withoutHidden(indented(withFormulas()))
    }

    // Room above and below a typed line's text, so a one-line block is as tall as its row.
    private fun padding(metrics: BlockMetrics): Float =
        maxOf((metrics.rowPx - metrics.fontPx * TEXT_EM) / 2, metrics.fontPx * lineSpacingEm)

    // Where the room for a line's marker is in the shown text.
    fun itemSpacer(start: Int): Int? = if (room == null) null else transformedOffset(start) - INDENT.length

    // The middle of a line's first shown row, below its top. A row made tall by a formula is centred as a whole.
    fun firstLineCenter(block: LineBlock, height: Float): Float {
        val metrics = room?.metrics(block.type) ?: return height / 2
        val text = metrics.fontPx * TEXT_EM
        val above = padding(metrics) + room.marginAbove(styled, block)
        return if (height > text + above + padding(metrics) + 1) height / 2 else above + text / 2
    }

    fun formulaAt(displayOffset: Int): Int? = styled.formulas.firstOrNull { formula ->
        val start = transformedOffset(formula.offset)
        !styled.hidesCharacter(formula.offset) &&
            displayOffset in start until maxOf(start + 1, transformedOffset(formula.offset + 1))
    }?.offset

    // The link drawn under a point of the laid out text, found by the boxes of the characters beside it.
    fun linkUnder(layout: TextLayoutResult, point: Offset): LinkSpan? {
        val nearest = layout.getOffsetForPosition(point)
        val touched = listOf(nearest - 1, nearest).firstOrNull {
            it >= 0 && it < layout.layoutInput.text.length && layout.getBoundingBox(it).contains(point)
        } ?: return null
        return styled.linkOn(shown.offsetMapping.transformedToOriginal(touched))
    }

    fun transformedOffset(formulaOffset: Int): Int = shown.offsetMapping.originalToTransformed(formulaOffset)

    override fun filter(text: AnnotatedString): TransformedText = if (text.text == styled.text) {
        shown
    } else {
        TransformedText(
            annotate(text.text, styled, spaced),
            OffsetMapping.Identity
        )
    }

    private fun withFormulas(): AnnotatedString {
        if (styled.formulas.isEmpty()) return annotate(styled.text, styled, spaced)
        val builder = AnnotatedString.Builder()
        var start = 0
        styled.formulas.forEach { formula ->
            builder.append(styled.text.substring(start, formula.offset))
            builder.append(displayFor(formula).display)
            start = formula.offset + 1
        }
        builder.append(styled.text.substring(start))
        styled.lineStyles(spaced).forEach { (from, to, style) ->
            builder.addStyle(
                style,
                formulaMapping.originalToTransformed(from),
                formulaMapping.originalToTransformed(to)
            )
        }
        styled.spans.forEach { span ->
            builder.addStyle(
                styleOf(span.marks, spaced, styled.weightAt(span.start)),
                formulaMapping.originalToTransformed(span.start),
                formulaMapping.originalToTransformed(span.end)
            )
        }
        (styled.linkStyles() + styled.tickStyles()).forEach { (from, to, style) ->
            builder.addStyle(
                style,
                formulaMapping.originalToTransformed(from),
                formulaMapping.originalToTransformed(to)
            )
        }
        styled.formulas.forEach { formula ->
            val image = displayFor(formula).image ?: return@forEach
            val lineStart = styled.lineStart(formula.offset)
            val block = styled.blocks.firstOrNull { it.start == lineStart }
            val metrics = block?.let { room?.metrics(it.type) }
            val width = metrics?.let { fieldWidthPx - (it.indentPx + it.endPx).toInt() - 1 } ?: fieldWidthPx
            reserve(builder, formulaMapping.originalToTransformed(formula.offset), image, width)
        }
        return builder.toAnnotatedString()
    }

    // Sets every shown line of a typed line in. A paragraph style would add a line of its own at each break, so the
    // lines are broken here where they wrap in the narrower width, and each begins with blank room as wide as the marker.
    private fun indented(text: AnnotatedString): TransformedText {
        if (room == null || styled.blocks.isEmpty()) return TransformedText(text, formulaMapping)
        val builder = AnnotatedString.Builder()
        val inserted = ArrayList<Insertion>()
        var copied = 0
        styled.blocks.forEach { block ->
            val metrics = room.metrics(block.type)
            val start = formulaMapping.originalToTransformed(block.start)
            val end = formulaMapping.originalToTransformed(block.start + styled.lineText(block.start).length)
            val starts = listOf(0) + room.lineStarts(text.subSequence(start, end), metrics)
            starts.forEachIndexed { index, lineStart ->
                val at = start + lineStart
                builder.append(text.subSequence(copied, at))
                copied = at
                val wrapped = index > 0 && text.text[at - 1] != '\n'
                val added = builder.length
                if (wrapped) builder.append('\n')
                val top = if (index == 0) padding(metrics) + room.marginAbove(styled, block) else 0f
                val bottom = if (index == starts.lastIndex) {
                    padding(metrics) + room.marginBelow(styled, block)
                } else {
                    metrics.fontPx * lineSpacingEm
                }
                builder.appendRoom(
                    metrics.indentPx,
                    metrics.fontPx * TEXT_ASCENT_EM + top,
                    metrics.fontPx * TEXT_DESCENT_EM + bottom
                )
                builder.addStringAnnotation(ROOM, "", added, builder.length)
                inserted.add(Insertion(at, INDENT.length + if (wrapped) 1 else 0))
            }
        }
        builder.append(text.subSequence(copied, text.length))
        return TransformedText(builder.toAnnotatedString(), IndentOffsetMapping(formulaMapping, inserted))
    }

    // Takes the lines a closed toggle hides out of the shown text. The field's own text keeps them.
    private fun withoutHidden(shown: TransformedText): TransformedText {
        val cuts = styled.hiddenLines.map {
            shown.offsetMapping.originalToTransformed(it.start) to shown.offsetMapping.originalToTransformed(it.end)
        }
        if (cuts.isEmpty()) return shown
        val builder = AnnotatedString.Builder()
        var copied = 0
        cuts.forEach { (from, to) ->
            builder.append(shown.text.subSequence(copied, from))
            copied = to
        }
        builder.append(shown.text.subSequence(copied, shown.text.length))
        return TransformedText(builder.toAnnotatedString(), CutOffsetMapping(shown.offsetMapping, cuts))
    }

    private fun AnnotatedString.Builder.appendRoom(width: Float, above: Float, below: Float) {
        val start = length
        append(INDENT)
        addRoom(this, start, width, above, below)
    }

    // The first placeholder is as tall as the image above its baseline and as wide as the image, the second as tall as
    // the part below it and without width, so the line is no taller than the image needs on either side.
    private fun reserve(builder: AnnotatedString.Builder, first: Int, image: FormulaImage, availablePx: Int) {
        // Never less than the text's own reach, so a low formula alone on a line keeps the line and cursor height.
        val scrollBar = if (image.widthPx > availablePx) scrollBarPx else 0f
        val above = maxOf(image.baselinePx.toFloat(), fontSizePx * TEXT_ASCENT_EM)
        val below = maxOf(image.heightPx - image.baselinePx + scrollBar, fontSizePx * (TEXT_DESCENT_EM + lineSpacingEm))
        addRoom(builder, first, minOf(image.widthPx, availablePx.coerceAtLeast(1)).toFloat(), above, below)
    }

    private fun addRoom(builder: AnnotatedString.Builder, first: Int, width: Float, above: Float, below: Float) {
        builder.addStyle(
            SpanStyle(
                color = AppColors.Surface,
                fontFamily = SPACE_ABOVE,
                fontSize = pxToSp(above).sp,
                // The font's one glyph is as wide as its size.
                textGeometricTransform = TextGeometricTransform(scaleX = maxOf(width, MIN_ROOM_PX) / above)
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
            INDENT
        }
        return FormulaDisplay(formula.offset, display, image)
    }
}

private data class FormulaDisplay(
    val offset: Int,
    val display: String,
    val image: FormulaImage? = null
)

private const val ROOM = "room"

// A heading has no marker, but its room still sets how tall its row is.
private const val MIN_ROOM_PX = 0.01f

/** The text without the room and line breaks that were added to draw typed lines. */
internal fun AnnotatedString.withoutRoom(): AnnotatedString {
    val builder = AnnotatedString.Builder()
    var copied = 0
    getStringAnnotations(ROOM, 0, length).sortedBy { it.start }.forEach {
        builder.append(subSequence(copied, maxOf(copied, it.start)))
        copied = maxOf(copied, it.end)
    }
    return builder.apply { append(subSequence(copied, this@withoutRoom.length)) }.toAnnotatedString()
}

private class Insertion(val at: Int, val length: Int)

// Room put into the shown text. The cursor at a place where room was added is after it.
private class IndentOffsetMapping(
    private val inner: OffsetMapping,
    private val added: List<Insertion>
) : OffsetMapping {
    override fun originalToTransformed(offset: Int): Int {
        val shown = inner.originalToTransformed(offset)
        return shown + added.sumOf { if (it.at <= shown) it.length else 0 }
    }

    override fun transformedToOriginal(offset: Int): Int {
        var before = 0
        added.forEach {
            if (offset - before < it.at) return inner.transformedToOriginal(offset - before)
            if (offset - before < it.at + it.length) return inner.transformedToOriginal(it.at)
            before += it.length
        }
        return inner.transformedToOriginal(offset - before)
    }
}

// Ranges taken out of the shown text. A place inside one is shown where it began.
private class CutOffsetMapping(
    private val inner: OffsetMapping,
    private val cuts: List<Pair<Int, Int>>
) : OffsetMapping {
    override fun originalToTransformed(offset: Int): Int {
        val shown = inner.originalToTransformed(offset)
        return shown - cuts.sumOf { (from, to) -> (minOf(shown, to) - from).coerceAtLeast(0) }
    }

    override fun transformedToOriginal(offset: Int): Int {
        var removed = 0
        cuts.forEach { (from, to) -> if (offset > from - removed) removed += to - from }
        return inner.transformedToOriginal(offset + removed)
    }
}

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
