package com.example.notesapp.ui.editor.screen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.notesapp.domain.notes.editor.richtext.LineBlock
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.domain.notes.editor.richtext.spokenLine
import com.example.notesapp.domain.notes.editor.richtext.todos
import com.example.notesapp.ui.theme.AppColors
import kotlin.math.roundToInt

private val CHECKBOX = 20.dp
private val CHECKBOX_GAP = 8.dp

// The approved target (design-system exception, 2026-12-24): from the screen edge to the text, one row high.
private val TARGET_WIDTH = 44.dp
private val ROW_HEIGHT = 32.dp
private const val MAX_KEPT_WRAPS = 1000

/**
 * Room for the checkboxes: how far item text is set in, how tall a one-line item is, and where an item's text wraps in
 * the width that is left. Wraps are kept by text, so an edit measures only the item it changes.
 */
internal class ChecklistRoom(
    private val measurer: TextMeasurer,
    private val style: TextStyle,
    density: Density,
    private val fieldWidthPx: Int
) {
    val indentPx = with(density) { (CHECKBOX + CHECKBOX_GAP).toPx() }
    val rowPx = with(density) { ROW_HEIGHT.toPx() }
    private val wraps = object : LinkedHashMap<AnnotatedString, List<Int>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<AnnotatedString, List<Int>>) =
            size > MAX_KEPT_WRAPS
    }

    // Where each shown line of an item begins, the first left out. Nothing wraps before the field has a width.
    fun lineStarts(text: AnnotatedString): List<Int> {
        val width = (fieldWidthPx - indentPx - 1).toInt()
        if (width <= 0 || text.isEmpty()) return emptyList()
        return wraps.getOrPut(text) {
            val layout = measurer.measure(text, style, constraints = Constraints(maxWidth = width))
            (1 until layout.lineCount).map(layout::getLineStart)
        }
    }
}

@Composable
internal fun rememberChecklistRoom(style: TextStyle, fieldWidthPx: Int): ChecklistRoom {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(measurer, style, density, fieldWidthPx) { ChecklistRoom(measurer, style, density, fieldWidthPx) }
}

/** The checkbox of every item, over the room left for it. A checkbox that cannot be changed is dimmed. */
@Composable
internal fun ChecklistBoxes(
    styled: StyledText,
    transformation: StyledTextTransformation,
    layout: TextLayoutResult?,
    enabled: Boolean,
    onTick: (Int) -> Unit
) {
    val density = LocalDensity.current
    styled.todos.forEach { item ->
        val target = layout?.let { transformation.checkboxTarget(item, it, density) } ?: return@forEach
        key(item.start) {
            ItemCheckbox(item, styled.spokenLine(item.start), target, enabled) { onTick(item.start) }
        }
    }
}

/** True when a point of the text is on a checkbox, so a tap there is not also a tap on the text. */
internal fun StyledTextTransformation.isOnCheckbox(
    items: List<LineBlock>,
    layout: TextLayoutResult,
    point: Offset,
    density: Density
): Boolean = items.any { checkboxTarget(it, layout, density)?.contains(point) == true }

// From the edge of the screen to the item's text, centred on the item's first line.
private fun StyledTextTransformation.checkboxTarget(
    item: LineBlock,
    layout: TextLayoutResult,
    density: Density
): Rect? {
    val spacer = itemSpacer(item.start)?.takeIf { it < layout.layoutInput.text.length } ?: return null
    val room = layout.getBoundingBox(spacer)
    val center = room.top + firstLineCenter(room.height)
    return with(density) {
        val width = TARGET_WIDTH.toPx()
        val top = center - ROW_HEIGHT.toPx() / 2
        val rtl = layout.getParagraphDirection(spacer) == ResolvedTextDirection.Rtl
        val left = if (rtl) room.left else room.right - width
        Rect(left, top, left + width, top + ROW_HEIGHT.toPx())
    }
}

@Composable
private fun ItemCheckbox(item: LineBlock, text: String, target: Rect, enabled: Boolean, onTick: () -> Unit) {
    val density = LocalDensity.current
    // The box is at the outer edge of the text; what is left of the target reaches the edge of the screen.
    val rtl = target.left > 0
    val inset = TARGET_WIDTH - CHECKBOX - CHECKBOX_GAP
    Box(
        Modifier.absoluteOffset { IntOffset(target.left.roundToInt(), target.top.roundToInt()) }
            .size(with(density) { target.width.toDp() }, with(density) { target.height.toDp() })
            .toggleable(
                value = item.checked,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                role = Role.Checkbox,
                onValueChange = { onTick() }
            )
            .semantics { contentDescription = text }
            .testTag("editor_checkbox"),
        contentAlignment = AbsoluteAlignment.CenterLeft
    ) {
        val box = Modifier.absoluteOffset(x = if (rtl) CHECKBOX_GAP else inset).size(CHECKBOX)
            .alpha(if (enabled) 1f else DISABLED_CONTENT_ALPHA)
        val shape = RoundedCornerShape(6.dp)
        if (item.checked) {
            Canvas(box.background(AppColors.Primary, shape)) {
                // The design's check: 14 of the box's 20, drawn on a 24 grid.
                val unit = size.width * 14f / 20f / 24f
                val start = size.width * 3f / 20f
                val check = Path().apply {
                    moveTo(start + 5 * unit, start + 12 * unit)
                    lineTo(start + 10 * unit, start + 17 * unit)
                    lineTo(start + 19 * unit, start + 7 * unit)
                }
                val stroke = Stroke(3 * unit, cap = StrokeCap.Round, join = StrokeJoin.Round)
                drawPath(check, AppColors.Surface, style = stroke)
            }
        } else {
            Box(box.border(2.dp, AppColors.Secondary, shape))
        }
    }
}
