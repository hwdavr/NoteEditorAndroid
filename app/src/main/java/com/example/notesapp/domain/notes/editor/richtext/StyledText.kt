package com.example.notesapp.domain.notes.editor.richtext

/** Returns whether a LaTeX expression contains an excluded whole control word. */
internal fun containsExcludedFormulaCommand(source: String): Boolean {
    var position = 0
    while (position < source.length) {
        if (source[position++] != '\\' || position == source.length) continue
        val start = position
        while (position < source.length && (source[position] in 'a'..'z' || source[position] in 'A'..'Z')) {
            position++
        }
        if (position == start) {
            position++
        } else if (source.substring(start, position) == "ll" || source.substring(start, position) == "gg") {
            return true
        }
    }
    return false
}

// AndroidMath silently discards these literal characters, while iosMath rejects or interprets them.
// Escaped control symbols remain available to the native parsers.
internal fun formulaContainsUnsupportedLiteral(source: String): Boolean {
    var index = 0
    while (index < source.length) {
        val char = source[index++]
        if (char == '\\' && index < source.length) {
            if (source[index].code > 127) return true
            index++
        } else if (unsupportedFormulaLiteral(char)) {
            return true
        }
    }
    return false
}

private fun unsupportedFormulaLiteral(char: Char): Boolean =
    char.code > 127 || char in "\$%#~'" || (Character.isISOControl(char) && char !in "\t\n\r")

// Both native renderers accept the measured 64-level example; cap grouping before parsing untrusted input.
internal fun formulaExceedsNestingLimit(source: String): Boolean {
    var depth = 0
    var index = 0
    while (index < source.length) {
        when (source[index++]) {
            '\\' -> if (index < source.length && source[index] !in 'a'..'z' && source[index] !in 'A'..'Z') index++
            '{' -> if (++depth > 64) return true
            '}' -> if (depth > 0) depth--
        }
    }
    return false
}

// The result of a formatting or text edit: the new text, where the selection is and the marks typing would receive
// when they differ from the ones around the cursor (null means "as the surroundings").
data class StyledEdit(val text: StyledText, val selection: TextSelection, val typingOverride: MarkSet?)

private const val LINE_BREAK = '\n'
private val ALL_MARKS = MarkSet.of(Mark.entries)

/**
 * Text with marks, the single place formatting rules live. Spans are UTF-16 ranges, sorted, non-overlapping, merged
 * when adjacent with equal marks, and never cover a line break. Every instance is canonical; use [of] for raw input.
 */
data class FormulaElement(val offset: Int, val source: String, val originalPayload: String) {
    override fun toString(): String = "FormulaElement(offset=$offset)"
}

const val FORMULA_PLACEHOLDER: Char = '\uFFFC'

class StyledText private constructor(
    val text: String,
    val spans: List<MarkSpan>,
    val formulas: List<FormulaElement>,
    val links: List<LinkSpan>,
    val blocks: List<LineBlock>,
    val codes: List<CodeRange> = emptyList()
) {
    fun codeAt(offset: Int): CodeRange? = codes.firstOrNull { it.holds(offset) }

    val length: Int get() = text.length

    /** Clips spans to the requested range and returns offsets relative to the range start. */
    fun spansInRange(start: Int, end: Int): List<MarkSpan> =
        spans.clippedTo(start, end) { span, from, to -> span.copy(start = from, end = to) }

    // The marks of the character at index, or none for a plain character or a line break.
    fun marksAt(index: Int): MarkSet {
        val found = firstSpanEndingAfter(index)
        return spans.getOrNull(found)?.takeIf { it.start <= index }?.marks ?: MarkSet.EMPTY
    }

    // What typing at a cursor inherits: the character before it, or the one after it at the start of a line.
    fun inheritedMarks(cursor: Int): MarkSet {
        val at = cursor.coerceIn(0, length)
        return when {
            at > 0 && text[at - 1] != LINE_BREAK -> marksAt(at - 1)
            at < length && text[at] != LINE_BREAK -> marksAt(at)
            else -> MarkSet.EMPTY
        }
    }

    // A cursor shows the marks typing would receive; a selection shows only the marks every selected character has.
    fun activeMarks(selection: TextSelection, typingOverride: MarkSet?): MarkSet {
        val low = selection.low.coerceIn(0, length)
        return if (selection.isCollapsed) {
            typingOverride ?: inheritedMarks(low)
        } else {
            commonMarks(low, selection.high.coerceIn(0, length))
        }
    }

    // A cursor flips the mark for new typing and records nothing; a selection gets it, or loses it when every
    // character already has it.
    fun toggle(mark: Mark, selection: TextSelection, typingOverride: MarkSet?): StyledEdit {
        val low = selection.low.coerceIn(0, length)
        if (selection.isCollapsed && codeAt(low) == null) {
            val current = typingOverride ?: inheritedMarks(low)
            val flipped = if (mark in current) current - mark else current + mark
            return StyledEdit(this, selection, flipped.takeIf { it != inheritedMarks(low) })
        }
        val high = selection.high.coerceIn(0, length)
        // Code takes no formatting.
        if (codeAt(low) != null || letterCount(low, high) == 0) return StyledEdit(this, selection, null)
        val remove = mark in commonMarks(low, high)
        val changed = withMarks(low, high) { if (remove) it - mark else it + mark }
        return StyledEdit(changed, selection, null)
    }

    // Body style: no marks in a selection; at a cursor, typing starts unmarked.
    fun clear(selection: TextSelection): StyledEdit {
        if (codeAt(selection.low.coerceIn(0, length)) != null) return StyledEdit(this, selection, null)
        if (selection.isCollapsed) return StyledEdit(this, selection, MarkSet.EMPTY)
        val changed = withMarks(selection.low.coerceIn(0, length), selection.high.coerceIn(0, length)) { MarkSet.EMPTY }
        return StyledEdit(changed, selection, null)
    }

    // Derives the edit from the platform's value after a committed change and carries the marks across it.
    fun applyEdit(
        oldSelection: TextSelection,
        newText: String,
        newSelection: TextSelection,
        typingOverride: MarkSet?,
        pasted: Boolean = false
    ): StyledEdit {
        if (newText == text) {
            return StyledEdit(this, newSelection, typingOverride.takeIf { newSelection == oldSelection })
        }
        val change = fieldChange(oldSelection, newText, newSelection)
        val inserted = newText.substring(change.start, change.start + change.insertedLength)
        val insertedMarks = when {
            inserted.isEmpty() || codeAt(change.start) != null -> MarkSet.EMPTY
            change.removedEnd == change.start -> typingOverride ?: inheritedMarks(change.start)
            else -> marksAt(change.start)
        }
        val result = replace(change, newText, inserted, insertedMarks, pasted)
        val override = insertedMarks.takeIf { LINE_BREAK in inserted }
        return StyledEdit(result, newSelection, override)
    }

    /** Replaces a selection with a formula represented by one UTF-16 unit. */
    fun insertFormula(selection: TextSelection, source: String, payload: String): StyledEdit {
        val low = selection.low.coerceIn(0, length)
        val high = selection.high.coerceIn(low, length)
        val cursor = TextSelection.cursor(low + 1)
        val nextText = text.replaceRange(low, high, FORMULA_PLACEHOLDER.toString())
        val edited = applyEdit(TextSelection(low, high), nextText, cursor, null).text
        // Placed from the replaced range, not from the text diff: replacing one formula leaves the text unchanged.
        val kept = formulas.mapNotNull { formula ->
            when {
                formula.offset < low -> formula
                formula.offset >= high -> formula.copy(offset = formula.offset + 1 - (high - low))
                else -> null
            }
        }
        val placed = kept + FormulaElement(low, source, payload)
        val next = of(nextText, edited.spans, placed, edited.links, edited.blocks, edited.codes)
        return StyledEdit(next, cursor, null)
    }

    /** Replaces one formula's source and payload without changing its position or surrounding text. */
    fun updateFormula(offset: Int, source: String, payload: String): StyledText {
        require(formulas.any { it.offset == offset })
        val updated = formulas.map { if (it.offset == offset) FormulaElement(offset, source, payload) else it }
        return of(text, spans, updated, links, blocks, codes)
    }

    private fun commonMarks(from: Int, to: Int): MarkSet {
        val letters = letterCount(from, to)
        if (letters == 0) return MarkSet.EMPTY
        var covered = 0
        var common = ALL_MARKS
        var index = firstSpanEndingAfter(from)
        while (index < spans.size && spans[index].start < to) {
            val span = spans[index++]
            covered += minOf(span.end, to) - maxOf(span.start, from)
            common = common intersect span.marks
        }
        return if (covered < letters) MarkSet.EMPTY else common
    }

    // Characters in the range that can carry a mark.
    private fun letterCount(from: Int, to: Int): Int {
        var breaks = 0
        for (index in from until to) if (text[index] == LINE_BREAK) breaks++
        return to - from - breaks
    }

    // Spans end in increasing order, so the first one ending after the position is found by bisection.
    private fun firstSpanEndingAfter(position: Int): Int {
        var low = 0
        var high = spans.size
        while (low < high) {
            val middle = (low + high) ushr 1
            if (spans[middle].end > position) high = middle else low = middle + 1
        }
        return low
    }

    // Rebuilds only the spans touching [from, to): the marks of each piece (plain gaps included) go through change.
    private fun withMarks(from: Int, to: Int, change: (MarkSet) -> MarkSet): StyledText {
        val out = ArrayList<MarkSpan>(spans.size + 2)
        var index = firstSpanEndingAfter(from)
        out.addAll(spans.subList(0, index))
        var position = from
        while (index < spans.size && spans[index].start < to) {
            val span = spans[index++]
            if (span.start < from) out.addMerged(span.start, from, span.marks)
            val pieceStart = maxOf(span.start, from)
            if (pieceStart > position) out.addPiece(text, position, pieceStart, change(MarkSet.EMPTY))
            val pieceEnd = minOf(span.end, to)
            out.addPiece(text, pieceStart, pieceEnd, change(span.marks))
            if (span.end > to) out.addMerged(to, span.end, span.marks)
            position = pieceEnd
        }
        if (position < to) out.addPiece(text, position, to, change(MarkSet.EMPTY))
        out.addTail(spans.subList(index, spans.size), 0)
        return StyledText(text, out, formulas, links, blocks, codes)
    }

    // Replaces the changed range; only spans after it are rebuilt (shifted), the ones before are reused as they are.
    private fun replace(
        change: TextChange,
        newText: String,
        inserted: String,
        insertedMarks: MarkSet,
        pasted: Boolean
    ): StyledText {
        val delta = inserted.length - (change.removedEnd - change.start)
        val out = ArrayList<MarkSpan>(spans.size + 2)
        var index = firstSpanEndingAfter(change.start)
        out.addAll(spans.subList(0, index))
        var right: MarkSpan? = null
        while (index < spans.size && spans[index].start < change.removedEnd) {
            val span = spans[index++]
            if (span.start < change.start) out.add(MarkSpan(span.start, change.start, span.marks))
            if (span.end > change.removedEnd) {
                right = MarkSpan(maxOf(span.start, change.removedEnd) + delta, span.end + delta, span.marks)
            }
        }
        out.addPiece(newText, change.start, change.start + inserted.length, insertedMarks)
        right?.let { out.addMerged(it.start, it.end, it.marks) }
        out.addTail(spans.subList(index, spans.size), delta)
        val formulasAfterEdit = formulas.mapNotNull { formula ->
            when {
                formula.offset < change.start -> formula
                formula.offset >= change.removedEnd -> formula.copy(offset = formula.offset + delta)
                else -> null
            }
        }
        val movedLinks = normalizeLinks(newText, shiftLinks(links, change))
        val movedBlocks = normalizeBlocks(newText, shiftBlocks(this, change, inserted, pasted))
        val movedCodes = normalizeCodes(newText, shiftCodes(codes, change))
        return StyledText(newText, out, formulasAfterEdit, movedLinks, movedBlocks, movedCodes)
    }

    override fun equals(other: Any?): Boolean =
        other is StyledText && text == other.text && spans == other.spans && formulas == other.formulas &&
            links == other.links && blocks == other.blocks && codes == other.codes

    override fun hashCode(): Int = listOf(text, spans, formulas, links, blocks, codes).hashCode()

    // Never prints the text.
    override fun toString(): String = "StyledText(length=$length, spans=${spans.size})"

    companion object {
        val EMPTY = StyledText("", emptyList(), emptyList(), emptyList(), emptyList())

        fun plain(text: String) = StyledText(text, emptyList(), emptyList(), emptyList(), emptyList())

        // Restores every invariant: clamps to the text, splits at line breaks, combines overlaps, merges neighbours.
        fun of(
            text: String,
            spans: Collection<MarkSpan>,
            formulas: Collection<FormulaElement> = emptyList(),
            links: Collection<LinkSpan> = emptyList(),
            blocks: Collection<LineBlock> = emptyList(),
            codes: Collection<CodeRange> = emptyList()
        ): StyledText {
            val ordered = formulas.sortedBy { it.offset }
            require(ordered.zipWithNext().all { (left, right) -> left.offset != right.offset })
            require(ordered.all { it.offset in text.indices && text[it.offset] == FORMULA_PLACEHOLDER })
            val marks = if (spans.isEmpty()) emptyList() else normalize(text, spans)
            val ranges = normalizeCodes(text, codes)

            // Code holds no marks, formulas, links or line types.
            fun inText(offset: Int) = ranges.none { it.holds(offset) }
            return StyledText(
                text,
                marks.filter { inText(it.start) },
                ordered.filter { inText(it.offset) },
                normalizeLinks(text, links).filter { inText(it.start) },
                normalizeBlocks(text, blocks).filter { inText(it.start) },
                ranges
            )
        }
    }
}

// Marks a run of one piece as a span, splitting it so a line break is never covered.
private fun MutableList<MarkSpan>.addPiece(text: String, start: Int, end: Int, marks: MarkSet) {
    if (marks.isEmpty) return
    var runStart = start
    for (index in start..end) {
        if (index == end || text[index] == LINE_BREAK) {
            addMerged(runStart, index, marks)
            runStart = index + 1
        }
    }
}

private fun MutableList<MarkSpan>.addMerged(start: Int, end: Int, marks: MarkSet) {
    if (start >= end || marks.isEmpty) return
    addJoined(MarkSpan(start, end, marks), { it.marks == marks }) { last, to -> last.copy(end = to) }
}

private fun MutableList<MarkSpan>.addTail(tail: List<MarkSpan>, delta: Int) {
    tail.forEachIndexed { position, span ->
        val shifted = if (delta == 0) span else MarkSpan(span.start + delta, span.end + delta, span.marks)
        if (position == 0) addMerged(shifted.start, shifted.end, shifted.marks) else add(shifted)
    }
}

private class MarkEvent(val position: Int, val mark: Int, val delta: Int)

private fun normalize(text: String, raw: Collection<MarkSpan>): List<MarkSpan> {
    val events = ArrayList<MarkEvent>(raw.size * 2)
    raw.forEach { span ->
        val start = span.start.coerceAtMost(text.length)
        val end = span.end.coerceAtMost(text.length)
        span.marks.toList().forEach {
            if (start < end) {
                events.add(MarkEvent(start, it.ordinal, 1))
                events.add(MarkEvent(end, it.ordinal, -1))
            }
        }
    }
    events.sortBy { it.position }
    val counts = IntArray(Mark.entries.size)
    val out = ArrayList<MarkSpan>()
    var index = 0
    while (index < events.size) {
        val position = events[index].position
        while (index < events.size && events[index].position == position) {
            counts[events[index].mark] += events[index].delta
            index++
        }
        val next = events.getOrNull(index)?.position ?: break
        val marks = MarkSet.of(Mark.entries.filter { counts[it.ordinal] > 0 })
        out.addPiece(text, position, next, marks)
    }
    return out
}
