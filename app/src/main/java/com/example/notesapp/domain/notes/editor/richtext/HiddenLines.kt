package com.example.notesapp.domain.notes.editor.richtext

/**
 * The lines a closed toggle hides: the Body lines after it, up to the next typed line. [start] is the end of the toggle's
 * own text and [end] that of the last hidden line.
 */
data class HiddenLines(val toggle: Int, val start: Int, val end: Int)

val StyledText.hiddenLines: List<HiddenLines>
    get() = blocks.mapIndexedNotNull { index, block ->
        if (block.open) return@mapIndexedNotNull null
        val start = block.start + lineText(block.start).length
        val nextLine = blocks.getOrNull(index + 1)?.let { it.start - 1 } ?: length
        // A code block is not a body line, so a toggle hides nothing from it on.
        val code = codes.firstOrNull { it.start > block.start }
        val end = if (code == null) nextLine else minOf(nextLine, code.start - 1)
        HiddenLines(block.start, start, end).takeIf { end > start }
    }

/** True when the character at [offset] is not shown. */
fun StyledText.hidesCharacter(offset: Int): Boolean = hiddenLines.any { offset >= it.start && offset < it.end }

/** Opens the closed toggle whose line starts at [start], or closes it. */
fun StyledText.toggleOpen(start: Int): StyledText =
    withOpen(blocks.map { if (it.start == start && it.type == BlockType.TOGGLE) it.copy(open = !it.open) else it })

/** The cursor or selection, moved to the end of a toggle's text when it reaches lines that the toggle hides. */
fun StyledText.outOfHiddenLines(selection: TextSelection): TextSelection {
    val hidden = hiddenLines.firstOrNull { selection.touches(it) } ?: return selection
    return TextSelection(hidden.start, hidden.start)
}

/** Opens every toggle that hides the cursor or part of the selection. */
fun StyledText.revealing(selection: TextSelection): StyledText = opened(hiddenLines.filter { selection.touches(it) })

/**
 * The text to show instead of a typed change that would delete or join hidden text: the same text with those toggles
 * open. Null for a change that leaves hidden text alone.
 */
fun StyledText.revealInstead(selection: TextSelection, newText: String, newSelection: TextSelection): StyledText? {
    if (hiddenLines.isEmpty()) return null
    val change = deriveTextChange(text, selection, newText, newSelection)
    if (change.removedEnd == change.start) return null
    val touched = hiddenLines.filter { change.removedEnd > it.start && change.start <= it.end }
    return if (touched.isEmpty()) null else opened(touched)
}

private fun TextSelection.touches(hidden: HiddenLines) = high > hidden.start && low <= hidden.end

private fun StyledText.opened(hidden: List<HiddenLines>): StyledText {
    if (hidden.isEmpty()) return this
    val starts = hidden.map { it.toggle }.toSet()
    return withOpen(blocks.map { if (it.start in starts) it.copy(open = true) else it })
}

private fun StyledText.withOpen(blocks: List<LineBlock>) = StyledText.of(text, spans, formulas, links, blocks, codes)
