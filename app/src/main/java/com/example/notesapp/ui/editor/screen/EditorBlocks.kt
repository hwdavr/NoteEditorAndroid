package com.example.notesapp.ui.editor.screen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.domain.notes.editor.richtext.BlockType
import com.example.notesapp.domain.notes.editor.richtext.LineBlock
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.domain.notes.editor.richtext.lineNumbers
import com.example.notesapp.domain.notes.editor.richtext.lineStart
import com.example.notesapp.domain.notes.editor.richtext.lineText
import com.example.notesapp.domain.notes.editor.richtext.spokenLine
import com.example.notesapp.ui.theme.AppColors
import kotlin.math.roundToInt

// The approved sizes: a 20 marker column and an 8 gap before the text; a callout also has 8 around its icon.
private val MARKER = 20.dp
private val MARKER_GAP = 8.dp
private val LIST_INDENT = MARKER + MARKER_GAP
private val CALLOUT_INDENT = 36.dp
private val CALLOUT_END = 8.dp
private val CALLOUT_INSET = 8.dp
private val CALLOUT_ICON_TOP = 5.dp
private val CALLOUT_CORNER = 8.dp
private val BLOCK_MARGIN = 8.dp
private val QUOTE_BAR = 3.dp
private val QUOTE_BAR_X = 2.dp
private const val MAX_KEPT_WRAPS = 1000

/** How a block type's lines look. */
internal enum class BlockLook(
    val fontSize: TextUnit,
    val weight: FontWeight?,
    val indent: Dp,
    val row: Dp,
    val label: Int,
    val tag: String
) {
    HEADING_1(22.sp, FontWeight.Bold, 0.dp, 40.dp, R.string.editor_block_heading_1, "editor_line_heading_1"),
    HEADING_2(19.sp, FontWeight.Bold, 0.dp, 36.dp, R.string.editor_block_heading_2, "editor_line_heading_2"),
    HEADING_3(16.sp, FontWeight.SemiBold, 0.dp, 32.dp, R.string.editor_block_heading_3, "editor_line_heading_3"),
    HEADING_4(14.sp, FontWeight.SemiBold, 0.dp, 32.dp, R.string.editor_block_heading_4, "editor_line_heading_4"),
    BULLETED(14.sp, null, LIST_INDENT, 32.dp, R.string.editor_block_bulleted, "editor_line_bulleted"),
    NUMBERED(14.sp, null, LIST_INDENT, 32.dp, R.string.editor_block_numbered, "editor_line_numbered"),
    TODO(14.sp, null, LIST_INDENT, 32.dp, R.string.editor_block_todo, "editor_line_checkbox"),
    TOGGLE(14.sp, FontWeight.SemiBold, LIST_INDENT, 32.dp, R.string.editor_block_toggle, "editor_line_toggle"),
    CALLOUT(14.sp, null, CALLOUT_INDENT, 31.dp, R.string.editor_block_callout, "editor_line_callout"),
    QUOTE(14.sp, null, LIST_INDENT, 29.dp, R.string.editor_block_quote, "editor_line_quote")
}

internal val BlockType.look: BlockLook get() = BlockLook.valueOf(name)

/** The size and weight of every typed line's text. */
internal fun StyledText.lineStyles(spaced: SpacedFont?): List<Triple<Int, Int, SpanStyle>> =
    blocks.mapNotNull { block ->
        val look = block.type.look
        val weight = look.weight
        if (weight == null) return@mapNotNull null
        val style = SpanStyle(
            fontSize = look.fontSize,
            fontWeight = weight,
            fontFamily = spaced?.family(weight)
        )
        Triple(block.start, block.start + lineText(block.start).length, style)
    }

internal fun StyledText.weightAt(offset: Int): FontWeight? {
    if (blocks.isEmpty()) return null
    val start = lineStart(offset.coerceIn(0, length))
    return blocks.firstOrNull { it.start == start }?.type?.look?.weight
}

internal class BlockMetrics(val indentPx: Float, val endPx: Float, val rowPx: Float, val fontPx: Float)

/**
 * Room for the markers of typed lines: how far their text is set in, how tall a one-line block is, and where its text
 * wraps in the width that is left. Wraps are kept by text, so an edit measures only the line it changes.
 */
internal class BlockRoom(
    private val measurer: TextMeasurer,
    private val style: TextStyle,
    private val density: Density,
    private val fieldWidthPx: Int
) {
    private val metrics = BlockType.entries.associateWith { type ->
        with(density) {
            val look = type.look
            val end = if (type == BlockType.CALLOUT) CALLOUT_END.toPx() else 0f
            BlockMetrics(look.indent.toPx(), end, look.row.toPx(), look.fontSize.toPx())
        }
    }
    private val marginPx = with(density) { BLOCK_MARGIN.toPx() }
    private val wraps = object : LinkedHashMap<Pair<AnnotatedString, BlockType?>, List<Int>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Pair<AnnotatedString, BlockType?>, List<Int>>) =
            size > MAX_KEPT_WRAPS
    }

    fun metrics(type: BlockType): BlockMetrics = checkNotNull(metrics[type])

    // Where each shown line of a block begins, the first left out. Nothing wraps before the field has a width.
    fun lineStarts(text: AnnotatedString, block: BlockMetrics): List<Int> {
        val width = (fieldWidthPx - block.indentPx - block.endPx - 1).toInt()
        if (width <= 0 || text.isEmpty()) return emptyList()
        val key = text to metrics.entries.firstOrNull { it.value === block }?.key
        return wraps.getOrPut(key) {
            val layout = measurer.measure(text, style, constraints = Constraints(maxWidth = width))
            (1 until layout.lineCount).map(layout::getLineStart)
        }
    }

    fun marginAbove(styled: StyledText, block: LineBlock): Float = marginAbove(styled, block, marginPx)

    fun marginBelow(styled: StyledText, block: LineBlock): Float = marginBelow(styled, block, marginPx)
}

// A callout or a quote stands apart from a different line above or below it.
private fun marginAbove(styled: StyledText, block: LineBlock, margin: Float): Float {
    if (!standsApart(block.type) || block.start == 0) return 0f
    val previous = styled.lineStart(block.start - 1)
    return if (styled.blocks.any { it.start == previous && it.type == block.type }) 0f else margin
}

private fun marginBelow(styled: StyledText, block: LineBlock, margin: Float): Float {
    val next = block.start + styled.lineText(block.start).length + 1
    if (!standsApart(block.type) || next > styled.length) return 0f
    return if (styled.blocks.any { it.start == next && it.type == block.type }) 0f else margin
}

private fun standsApart(type: BlockType) = type == BlockType.CALLOUT || type == BlockType.QUOTE

@Composable
internal fun rememberBlockRoom(style: TextStyle, fieldWidthPx: Int): BlockRoom {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(measurer, style, density, fieldWidthPx) { BlockRoom(measurer, style, density, fieldWidthPx) }
}

// Where a typed line is in the laid out text: its whole height, without the space that keeps it apart, and the middle
// of its first row.
private class PlacedBlock(
    val block: LineBlock,
    val top: Float,
    val bottom: Float,
    val center: Float,
    val rtl: Boolean
) {
    val look: BlockLook = block.type.look
    val isCallout = block.type == BlockType.CALLOUT
    val isQuote = block.type == BlockType.QUOTE
    val readAsLine = block.type != BlockType.TODO
}

// What stands in a line's marker column.
private enum class Marker { BULLET, NUMBER, OPEN, CLOSED, INFO, NONE }

private fun marker(line: PlacedBlock, startsRun: Boolean): Marker = when (line.block.type) {
    BlockType.BULLETED -> Marker.BULLET
    BlockType.NUMBERED -> Marker.NUMBER
    BlockType.TOGGLE -> if (line.block.open) Marker.OPEN else Marker.CLOSED
    BlockType.CALLOUT -> if (startsRun) Marker.INFO else Marker.NONE
    else -> Marker.NONE
}

private fun StyledTextTransformation.place(
    styled: StyledText,
    layout: TextLayoutResult,
    density: Density
): List<PlacedBlock> {
    val margin = with(density) { BLOCK_MARGIN.toPx() }
    val length = layout.layoutInput.text.length
    return styled.blocks.mapNotNull { block ->
        val spacer = itemSpacer(block.start)?.takeIf { it < length } ?: return@mapNotNull null
        val room = layout.getBoundingBox(spacer)
        val end = transformedOffset(block.start + styled.lineText(block.start).length).coerceAtMost(length)
        val bottom = layout.getLineBottom(layout.getLineForOffset(end))
        PlacedBlock(
            block,
            room.top + marginAbove(styled, block, margin),
            bottom - marginBelow(styled, block, margin),
            room.top + firstLineCenter(block, room.height),
            layout.getParagraphDirection(spacer) == ResolvedTextDirection.Rtl
        )
    }
}

/** What is drawn behind and beside typed lines. It is read with the lines, not on its own. */
@Composable
internal fun BlockDecorations(
    styled: StyledText,
    transformation: StyledTextTransformation,
    layout: TextLayoutResult?,
    fieldWidthPx: Int
) {
    if (layout == null || styled.blocks.isEmpty()) return
    val density = LocalDensity.current
    val placed = transformation.place(styled, layout, density)
    val numbers = styled.lineNumbers()
    Box(Modifier.clearAndSetSemantics {}) {
        BlockBackgrounds(placed, fieldWidthPx)
        placed.forEachIndexed { index, line ->
            BlockMarker(line, marker(line, startsRun(placed, index)), numbers[line.block.start], fieldWidthPx)
        }
    }
}

private fun startsRun(placed: List<PlacedBlock>, index: Int): Boolean =
    index == 0 || placed[index - 1].block.type != placed[index].block.type ||
        placed[index - 1].bottom < placed[index].top - 1

// A callout's background and a quote's bar run through every line of the same kind that follows.
@Composable
private fun BlockBackgrounds(placed: List<PlacedBlock>, fieldWidthPx: Int) {
    val density = LocalDensity.current
    val height = placed.maxOfOrNull { it.bottom } ?: return
    Canvas(Modifier.size(with(density) { fieldWidthPx.toDp() }, with(density) { height.toDp() })) {
        var index = 0
        while (index < placed.size) {
            var last = index
            while (last + 1 < placed.size && !startsRun(placed, last + 1)) last++
            val first = placed[index]
            val bottom = placed[last].bottom
            if (first.isCallout) {
                drawRoundRect(
                    AppColors.Purple,
                    Offset(0f, first.top),
                    Size(size.width, bottom - first.top),
                    CornerRadius(CALLOUT_CORNER.toPx())
                )
            } else if (first.isQuote) {
                val x = if (first.rtl) size.width - (QUOTE_BAR_X + QUOTE_BAR).toPx() else QUOTE_BAR_X.toPx()
                drawRect(AppColors.Secondary, Offset(x, first.top), Size(QUOTE_BAR.toPx(), bottom - first.top))
            }
            index = last + 1
        }
    }
}

@Composable
private fun BlockMarker(line: PlacedBlock, marker: Marker, number: Int?, fieldWidthPx: Int) {
    val density = LocalDensity.current
    val inset = if (line.isCallout) CALLOUT_INSET else 0.dp
    val left = with(density) {
        if (line.rtl) fieldWidthPx - (inset + MARKER).toPx() else inset.toPx()
    }
    // The callout icon sits at the top of the whole callout; other markers on their line's first row.
    val top = with(density) {
        if (line.isCallout) {
            line.top + CALLOUT_ICON_TOP.toPx()
        } else {
            line.center - MARKER.toPx() / 2
        }
    }
    val box = Modifier.absoluteOffset { IntOffset(left.roundToInt(), top.roundToInt()) }.size(MARKER)
    Box(box, contentAlignment = Alignment.Center) {
        when (marker) {
            Marker.BULLET -> Text(
                stringResource(R.string.editor_bullet_marker),
                fontSize = 18.sp,
                color = AppColors.Text
            )
            Marker.NUMBER -> Text(
                stringResource(R.string.editor_number_marker, number ?: 1),
                fontSize = 14.sp,
                color = AppColors.Text,
                softWrap = false
            )
            Marker.OPEN -> Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = null, tint = AppColors.Text)
            Marker.CLOSED -> Icon(
                Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = AppColors.Text
            )
            Marker.INFO -> Icon(Icons.Outlined.Info, contentDescription = null, tint = AppColors.Primary)
            Marker.NONE -> Unit
        }
    }
}

/** A node per typed line that a screen reader reads as its block type and its text. A to-do is read by its checkbox. */
@Composable
internal fun BlockAccessibilityNodes(
    styled: StyledText,
    transformation: StyledTextTransformation,
    layout: TextLayoutResult?,
    fieldWidthPx: Int
) {
    if (layout == null || styled.blocks.isEmpty()) return
    val density = LocalDensity.current
    transformation.place(styled, layout, density).filter { it.readAsLine }.forEach { line ->
        val description = stringResource(
            R.string.editor_block_line_description,
            stringResource(line.look.label),
            styled.spokenLine(line.block.start)
        )
        Box(
            Modifier.absoluteOffset { IntOffset(0, line.top.roundToInt()) }
                .size(with(density) { fieldWidthPx.toDp() }, with(density) { (line.bottom - line.top).toDp() })
                .semantics(mergeDescendants = true) { contentDescription = description }
                .testTag(line.look.tag)
        )
    }
}

/** The arrow of every toggle, over the one drawn for it: as large as a checkbox's target, and never disabled. */
@Composable
internal fun ToggleArrows(
    styled: StyledText,
    transformation: StyledTextTransformation,
    layout: TextLayoutResult?,
    onToggle: (Int) -> Unit
) {
    val density = LocalDensity.current
    styled.blocks.filter { it.type == BlockType.TOGGLE }.forEach { block ->
        val target = layout?.let { transformation.checkboxTarget(block, it, density) } ?: return@forEach
        val text = styled.spokenLine(block.start)
        val state = stringResource(if (block.open) R.string.editor_toggle_open else R.string.editor_toggle_closed)
        key(block.start) {
            Box(
                Modifier.absoluteOffset { IntOffset(target.left.roundToInt(), target.top.roundToInt()) }
                    .size(with(density) { target.width.toDp() }, with(density) { target.height.toDp() })
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button
                    ) { onToggle(block.start) }
                    .semantics {
                        contentDescription = text
                        stateDescription = state
                    }
                    .testTag("editor_toggle")
            )
        }
    }
}
