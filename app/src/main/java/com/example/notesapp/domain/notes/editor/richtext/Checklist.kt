package com.example.notesapp.domain.notes.editor.richtext

private const val LINE_BREAK = '\n'

/** One checklist item: [start] is the offset where its line starts. A line without one is plain. */
data class ChecklistItem(val start: Int, val checked: Boolean)

// Sorted, one per line, and only where a line starts.
internal fun normalizeItems(text: String, raw: Collection<ChecklistItem>): List<ChecklistItem> =
    raw.filter { it.start in 0..text.length && (it.start == 0 || text[it.start - 1] == LINE_BREAK) }
        .distinctBy { it.start }
        .sortedBy { it.start }

// Carries items across a text change. A joined line stays what its first line was; lines added inside an item are new
// unticked items, except that a break at an item's very start adds the blank item above it.
internal fun shiftItems(old: StyledText, change: TextChange, inserted: String, pasted: Boolean): List<ChecklistItem> {
    val lineStart = old.lineStart(change.start)
    val edited = old.items.firstOrNull { it.start == lineStart }
    val delta = change.insertedLength - (change.removedEnd - change.start)
    val out = old.items.filter { it.start <= change.start }.toMutableList()
    if (edited != null) {
        inserted.forEachIndexed { index, char ->
            if (char == LINE_BREAK) out.add(ChecklistItem(change.start + index + 1, checked = false))
        }
        val pushedDown = !pasted && inserted == LINE_BREAK.toString() && change.start == lineStart &&
            change.removedEnd == change.start
        if (pushedDown) {
            out.removeAll { it.start == lineStart || it.start == lineStart + 1 }
            out.add(ChecklistItem(lineStart, checked = false))
            out.add(ChecklistItem(lineStart + 1, edited.checked))
        }
    }
    old.items.filter { it.start > change.removedEnd }.mapTo(out) { it.copy(start = it.start + delta) }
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

/** True for a place in a ticked item. */
fun StyledText.isTicked(offset: Int): Boolean = lineStart(offset).let { start ->
    items.any { it.start == start && it.checked }
}

// The starts of the lines the cursor or selection touches. A selection that ends where a line starts has none of it.
private fun StyledText.touchedLines(selection: TextSelection): List<Int> {
    val low = selection.low.coerceIn(0, length)
    val high = selection.high.coerceIn(low, length)
    return (listOf(lineStart(low)) + (low + 1..high).filter { text[it - 1] == LINE_BREAK && it < high }).distinct()
}

/** True when every line the cursor or selection touches is an item. */
fun StyledText.isChecklist(selection: TextSelection): Boolean {
    val starts = items.mapTo(HashSet()) { it.start }
    return touchedLines(selection).all { it in starts }
}

/** Turns every touched line into an item, keeping the ticks of those that are; or back to text when all are items. */
fun StyledText.toggleChecklist(selection: TextSelection): StyledText {
    val touched = touchedLines(selection).toSet()
    val others = items.filter { it.start !in touched }
    if (isChecklist(selection)) return withItems(others)
    val ticks = items.associate { it.start to it.checked }
    return withItems(others + touched.map { ChecklistItem(it, ticks[it] ?: false) })
}

/** Ticks the item whose line starts at [start], or unticks it. */
fun StyledText.toggleTick(start: Int): StyledText =
    withItems(items.map { if (it.start == start) it.copy(checked = !it.checked) else it })

/** Backspace with the cursor before the first character, which no text change reports. Null when nothing changes. */
fun StyledText.endItemAtStart(selection: TextSelection): StyledText? =
    if (selection.isCollapsed && selection.start == 0 && items.firstOrNull()?.start == 0) withoutItem(0) else null

/**
 * The text when a typed change ends an item instead of changing the text: Enter in a blank item, or Backspace at an
 * item's start. Null for any other change.
 */
fun StyledText.endItem(selection: TextSelection, newText: String, newSelection: TextSelection): StyledText? {
    val cursor = selection.start
    if (!selection.isCollapsed || cursor !in 0..length || items.none { it.start == cursor }) return null
    val change = deriveTextChange(text, selection, newText, newSelection)
    val enter = change == TextChange(cursor, cursor, 1) && newText[cursor] == LINE_BREAK && lineEnd(cursor) == cursor
    val backspace = cursor > 0 && change == TextChange(cursor - 1, cursor, 0)
    return if (enter || backspace) withoutItem(cursor) else null
}

private fun StyledText.withoutItem(start: Int) = withItems(items.filterNot { it.start == start })

private fun StyledText.withItems(items: List<ChecklistItem>) = StyledText.of(text, spans, formulas, links, items)
