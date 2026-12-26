package com.example.notesapp.domain.notes.editor.richtext

private const val LINE_BREAK = '\n'

/** The block type of a line that is not plain body text. [continues] types carry on to the next line on Enter. */
enum class BlockType(val storedName: String, val continues: Boolean) {
    HEADING_1("heading_1", false),
    HEADING_2("heading_2", false),
    HEADING_3("heading_3", false),
    HEADING_4("heading_4", false),
    BULLETED("bulleted", true),
    NUMBERED("numbered", true),
    TODO("checkbox", true),
    TOGGLE("toggle", false),
    CALLOUT("callout", true),
    QUOTE("quote", true);

    companion object {
        // The earlier app also wrote "heading" for the first level.
        fun fromStoredName(name: String): BlockType? =
            if (name == "heading") HEADING_1 else entries.firstOrNull { it.storedName == name }
    }
}

/**
 * The type of one line: [start] is the offset where the line starts, and a line without one is body text. [checked] is
 * the tick of a to-do and [open] the state of a toggle.
 */
data class LineBlock(
    val start: Int,
    val checked: Boolean = false,
    val type: BlockType = BlockType.TODO,
    val open: Boolean = true
)

// Sorted, one per line, only where a line starts, and with only the state its type has.
internal fun normalizeBlocks(text: String, raw: Collection<LineBlock>): List<LineBlock> =
    raw.filter { it.start in 0..text.length && (it.start == 0 || text[it.start - 1] == LINE_BREAK) }
        .distinctBy { it.start }
        .sortedBy { it.start }
        .map {
            val checked = it.checked && it.type == BlockType.TODO
            val open = it.open || it.type != BlockType.TOGGLE
            if (checked == it.checked && open == it.open) it else it.copy(checked = checked, open = open)
        }

// Carries line types across a text change. A joined line stays what its first line was. Lines added inside a line that
// continues take its type, unticked, and are body text otherwise; a break at a line's very start adds a blank line above.
internal fun shiftBlocks(old: StyledText, change: TextChange, inserted: String, pasted: Boolean): List<LineBlock> {
    val lineStart = old.lineStart(change.start)
    val edited = old.blocks.firstOrNull { it.start == lineStart }
    val delta = change.insertedLength - (change.removedEnd - change.start)
    val out = old.blocks.filter { it.start <= change.start }.toMutableList()
    if (edited != null) {
        val pushedDown = !pasted && inserted == LINE_BREAK.toString() && change.start == lineStart &&
            change.removedEnd == change.start
        if (pushedDown) {
            out.removeAll { it.start == lineStart }
            if (edited.type.continues) out.add(LineBlock(lineStart, type = edited.type))
            out.add(edited.copy(start = lineStart + 1))
        } else if (edited.type.continues) {
            inserted.forEachIndexed { index, char ->
                if (char == LINE_BREAK) out.add(LineBlock(change.start + index + 1, type = edited.type))
            }
        }
    }
    old.blocks.filter { it.start > change.removedEnd }.mapTo(out) { it.copy(start = it.start + delta) }
    return out
}

internal fun StyledText.lineStart(offset: Int): Int = text.lastIndexOf(LINE_BREAK, offset - 1) + 1

private fun StyledText.lineEnd(offset: Int): Int = text.indexOf(LINE_BREAK, offset).let { if (it < 0) length else it }

/** The text of the line that starts at [start]. */
fun StyledText.lineText(start: Int): String = text.substring(start, lineEnd(start))

/** The line that starts at [start] as it is read aloud, with each formula as its source. */
fun StyledText.spokenLine(start: Int): String {
    val line = StringBuilder(lineText(start))
    val end = start + line.length
    formulas.filter { it.offset in start until end }.asReversed().forEach {
        line.replace(it.offset - start, it.offset - start + 1, it.source)
    }
    return line.toString()
}

/** The lines that carry a checkbox. */
val StyledText.todos: List<LineBlock> get() = blocks.filter { it.type == BlockType.TODO }

/** The number shown before each numbered line, by its start. Numbering starts again after any other line. */
fun StyledText.lineNumbers(): Map<Int, Int> {
    val numbers = LinkedHashMap<Int, Int>()
    blocks.filter { it.type == BlockType.NUMBERED }.forEach {
        numbers[it.start] = if (it.start == 0) 1 else (numbers[lineStart(it.start - 1)] ?: 0) + 1
    }
    return numbers
}

/** True for a place in a ticked to-do. */
fun StyledText.isTicked(offset: Int): Boolean = lineStart(offset).let { start ->
    blocks.any { it.start == start && it.checked }
}

// The starts of the lines the cursor or selection touches. A selection that ends where a line starts has none of it.
private fun StyledText.touchedLines(selection: TextSelection): List<Int> {
    val low = selection.low.coerceIn(0, length)
    val high = selection.high.coerceIn(low, length)
    return (listOf(lineStart(low)) + (low + 1..high).filter { text[it - 1] == LINE_BREAK && it < high }).distinct()
}

/** The type every touched line has: null for body text, and also when they differ. */
fun StyledText.blockType(selection: TextSelection): BlockType? {
    val types = blocks.associate { it.start to it.type }
    return touchedLines(selection).map { types[it] }.distinct().singleOrNull()
}

/** True when every line the cursor or selection touches is a to-do. */
fun StyledText.isChecklist(selection: TextSelection): Boolean = blockType(selection) == BlockType.TODO

/** Gives every touched line [type], or body text when null. A line that already has the type keeps its state. */
fun StyledText.withBlockType(selection: TextSelection, type: BlockType?): StyledText {
    val touched = touchedLines(selection).toSet()
    val others = blocks.filter { it.start !in touched }
    if (type == null) return withBlocks(others)
    val current = blocks.associateBy { it.start }
    val typed = touched.map { start -> current[start]?.takeIf { it.type == type } ?: LineBlock(start, type = type) }
    return withBlocks(others + typed)
}

/** The Checklist tool: every touched line becomes a to-do, or body text when all are to-dos. */
fun StyledText.toggleChecklist(selection: TextSelection): StyledText =
    withBlockType(selection, BlockType.TODO.takeUnless { isChecklist(selection) })

/** Ticks the to-do whose line starts at [start], or unticks it. */
fun StyledText.toggleTick(start: Int): StyledText =
    withBlocks(blocks.map { if (it.start == start) it.copy(checked = !it.checked) else it })

/** Backspace with the cursor before the first character, which no text change reports. Null when nothing changes. */
fun StyledText.endBlockAtStart(selection: TextSelection): StyledText? =
    if (selection.isCollapsed && selection.start == 0 && blocks.firstOrNull()?.start == 0) withoutBlock(0) else null

/**
 * The text when a typed change ends a line's type instead of changing the text: Enter in a blank typed line, or
 * Backspace at its start. Null for any other change.
 */
fun StyledText.endBlock(selection: TextSelection, newText: String, newSelection: TextSelection): StyledText? {
    val cursor = selection.start
    if (!selection.isCollapsed || cursor !in 0..length || blocks.none { it.start == cursor }) return null
    val change = deriveTextChange(text, selection, newText, newSelection)
    val enter = change == TextChange(cursor, cursor, 1) && newText[cursor] == LINE_BREAK && lineEnd(cursor) == cursor
    val backspace = cursor > 0 && change == TextChange(cursor - 1, cursor, 0)
    return if (enter || backspace) withoutBlock(cursor) else null
}

private fun StyledText.withoutBlock(start: Int) = withBlocks(blocks.filterNot { it.start == start })

private fun StyledText.withBlocks(blocks: List<LineBlock>) = StyledText.of(text, spans, formulas, links, blocks, codes)
