package com.example.notesapp.domain.notes.editor.richtext

import com.example.notesapp.domain.notes.editor.bookmark.BookmarkDetails

private const val LINE_BREAK = '\n'

/**
 * One protected block, code, a Mermaid [diagram] or a [bookmark]: a range of whole lines, [end] excluding the line
 * break after its last line. A bookmark's text is its address and no field edits it. [language] is null except for a
 * code block that stores one.
 */
data class CodeRange(
    val id: String,
    val start: Int,
    val end: Int,
    val language: String?,
    val diagram: Boolean = false,
    val bookmark: BookmarkDetails? = null
) {
    /** A code block proper, with a language and colored lines. */
    val isCode: Boolean get() = !diagram && bookmark == null

    fun holds(offset: Int): Boolean = offset in start..end

    fun shifted(delta: Int): CodeRange = copy(start = start + delta, end = end + delta)

    companion object {
        /** The language a new block stores. */
        const val PLAIN_TEXT = "plaintext"
    }
}

/**
 * A part of the body that has its own field: one run of text lines between blocks, or one code block. The cursor and a
 * selection stay inside one part. The line breaks between parts belong to none.
 */
data class BodyPart(val id: String, val start: Int, val end: Int, val code: CodeRange? = null) {
    fun holds(offset: Int): Boolean = offset in start..end
}

/** Sorted, not overlapping, each with its own identity and each covering whole lines. */
internal fun normalizeCodes(text: String, raw: Collection<CodeRange>): List<CodeRange> {
    var covered = -1
    val identities = HashSet<String>()
    return raw.sortedBy { it.start }.filter { code ->
        val whole = code.start > covered && code.start >= 0 && code.end >= code.start && code.end <= text.length &&
            (code.start == 0 || text[code.start - 1] == LINE_BREAK) &&
            (code.end == text.length || text[code.end] == LINE_BREAK)
        val kept = whole && identities.add(code.id)
        if (kept) covered = code.end
        kept
    }
}

/**
 * Code ranges after a change that stayed inside one part. A range the change crosses is dropped, which keeps its lines
 * as text.
 */
internal fun shiftCodes(codes: List<CodeRange>, change: TextChange): List<CodeRange> {
    val delta = change.insertedLength - (change.removedEnd - change.start)
    return codes.mapNotNull { code ->
        when {
            code.holds(change.start) && change.removedEnd <= code.end -> code.copy(end = code.end + delta)
            code.end < change.start -> code
            code.start >= change.removedEnd -> code.shifted(delta)
            else -> null
        }
    }
}

val StyledText.parts: List<BodyPart>
    get() {
        val result = ArrayList<BodyPart>()
        var cursor = 0
        var previous = "head"
        codes.forEach { code ->
            if (code.start > cursor) result.add(BodyPart("text:$previous", cursor, code.start - 1))
            result.add(BodyPart(code.id, code.start, code.end, code))
            cursor = code.end + 1
            previous = code.id
        }
        if (cursor <= length) result.add(BodyPart("text:$previous", cursor, length))
        return result
    }

fun StyledText.partAt(offset: Int): BodyPart? = parts.firstOrNull { it.holds(offset) }

/**
 * [at] or, inside a bookmark, which has no field, the nearest place in the text before it, else after it. A note of
 * bookmarks alone has no such place and keeps [at].
 */
fun StyledText.textPosition(at: Int): Int {
    if (codeAt(at)?.bookmark == null) return at
    val text = parts.filter { it.code == null }
    return text.lastOrNull { it.end < at }?.end ?: text.firstOrNull { it.start > at }?.start ?: at
}

/** Both ends of a selection moved to where a field can hold them. */
fun StyledText.textSelection(selection: TextSelection): TextSelection =
    TextSelection(textPosition(selection.start), textPosition(selection.end))

/** The text of one code block. */
fun StyledText.codeText(code: CodeRange): String = text.substring(code.start, code.end)

/** What lies in one part, with offsets from the part's start, for the field that edits or shows it. */
fun StyledText.slice(part: BodyPart): StyledText = StyledText.of(
    text.substring(part.start, part.end),
    spansInRange(part.start, part.end),
    formulas.filter { it.offset >= part.start && it.offset < part.end }
        .map { it.copy(offset = it.offset - part.start) },
    linksInRange(part.start, part.end),
    blocks.filter { it.start in part.start..part.end }.map { it.copy(start = it.start - part.start) }
)

/** The selection, cut to the part it starts in. */
fun StyledText.inOnePart(selection: TextSelection): TextSelection {
    if (codes.isEmpty()) return selection
    val part = partAt(selection.low) ?: return selection
    return if (selection.high <= part.end) selection else TextSelection(selection.low, part.end)
}

/**
 * The change a field made. In a body with code only the part that held the cursor is compared, so a repeated line can
 * never move the change across a block.
 */
internal fun StyledText.fieldChange(
    oldSelection: TextSelection,
    newText: String,
    newSelection: TextSelection
): TextChange {
    val part = partAt(oldSelection.low)?.takeIf { codes.isNotEmpty() && oldSelection.high <= it.end }
    val tail = length - (part?.end ?: 0)
    val samePartOnly = part != null && newText.length - tail >= part.start &&
        newText.regionMatches(0, text, 0, part.start) &&
        newText.regionMatches(newText.length - tail, text, part.end, tail)
    if (part == null || !samePartOnly) return deriveTextChange(text, oldSelection, newText, newSelection)
    fun local(selection: TextSelection) = TextSelection(selection.start - part.start, selection.end - part.start)
    val change = deriveTextChange(
        text.substring(part.start, part.end),
        local(oldSelection),
        newText.substring(part.start, newText.length - tail),
        local(newSelection)
    )
    return TextChange(change.start + part.start, change.removedEnd + part.start, change.insertedLength)
}

// Keeps what lies before the replaced units, moves what lies after them and drops what they held.
private fun <T> List<T>.around(replaced: IntRange, start: (T) -> Int, end: (T) -> Int, move: (T) -> T): List<T> =
    mapNotNull {
        when {
            end(it) <= replaced.first -> it
            start(it) > replaced.last -> move(it)
            else -> null
        }
    }

// Replaces the units [at, at + removed), which begin and end on line boundaries, moving what follows; codes are given
// as they stand afterwards.
private fun StyledText.spliced(at: Int, removed: Int, inserted: String, codes: List<CodeRange>): StyledText {
    val replaced = at until at + removed
    val delta = inserted.length - removed
    return StyledText.of(
        text.replaceRange(at, at + removed, inserted),
        spans.around(replaced, MarkSpan::start, MarkSpan::end) {
            MarkSpan(it.start + delta, it.end + delta, it.marks)
        },
        formulas.around(replaced, FormulaElement::offset, { it.offset + 1 }) { it.copy(offset = it.offset + delta) },
        links.around(replaced, LinkSpan::start, LinkSpan::end) {
            LinkSpan(it.start + delta, it.end + delta, it.targetId)
        },
        blocks.around(replaced, LineBlock::start, { it.start + 1 }) { it.copy(start = it.start + delta) },
        codes
    )
}

/**
 * An empty code or diagram block for its tile: in place of a blank line, else after the last line the cursor or selection
 * touches, opening it first when it is a closed toggle. A cursor in code puts the block after that one.
 */
fun StyledText.insertCodeBlock(selection: TextSelection, id: String, diagram: Boolean = false): StyledEdit {
    val low = selection.low.coerceIn(0, length)
    val high = selection.high.coerceIn(low, length)
    val last = if (low == high) low else maxOf(high - 1, low)
    val inside = codeAt(last)
    val start = lineStart(last)
    val end = inside?.end ?: text.indexOf(LINE_BREAK, start).let { if (it < 0) length else it }
    if (low == high && inside == null && start == end) {
        val added = newBlock(id, start, diagram)
        val body = StyledText.of(text, spans, formulas, links, blocks, codes + added)
        return StyledEdit(body, TextSelection.cursor(start), null)
    }
    val closed = blocks.any { it.start == start && it.type == BlockType.TOGGLE && !it.open }
    val open = if (closed) toggleOpen(start) else this
    val added = newBlock(id, end + 1, diagram)
    val moved = codes.map { if (it.start > end) it.shifted(1) else it }
    return StyledEdit(open.spliced(end, 0, "\n", moved + added), TextSelection.cursor(end + 1), null)
}

private fun newBlock(id: String, at: Int, diagram: Boolean) =
    CodeRange(id, at, at, CodeRange.PLAIN_TEXT.takeUnless { diagram }, diagram)

/** The block with other source and the cursor at its end; null when there is no such block or nothing changes. */
fun StyledText.withBlockSource(id: String, source: String): StyledEdit? {
    val block = codes.firstOrNull { it.id == id }?.takeIf { codeText(it) != source } ?: return null
    val delta = source.length - (block.end - block.start)
    val moved = codes.map {
        when {
            it.id == id -> it.copy(end = it.end + delta)
            it.start > block.end -> it.shifted(delta)
            else -> it
        }
    }
    val body = spliced(block.start, block.end - block.start, source, moved)
    return StyledEdit(body, TextSelection.cursor(block.start + source.length), null)
}

/** The block in another language; null when there is no such code block or it already stores that name. */
fun StyledText.withCodeLanguage(id: String, language: String): StyledText? {
    codes.firstOrNull { it.id == id }?.takeIf { it.isCode && it.language != language } ?: return null
    val changed = codes.map { if (it.id == id) it.copy(language = language) else it }
    return StyledText.of(text, spans, formulas, links, blocks, changed)
}

/** Deletes a block with its lines; null when there is no such block. */
fun StyledText.removeCodeBlock(id: String): StyledEdit? {
    val code = codes.firstOrNull { it.id == id } ?: return null
    val lines = code.end - code.start
    val (at, removed) = when {
        code.end < length -> code.start to lines + 1
        code.start > 0 -> code.start - 1 to lines + 1
        else -> 0 to length
    }
    val others = codes.filter { it.id != id }.map { if (it.start > code.end) it.shifted(-removed) else it }
    val body = spliced(at, removed, "", others)
    return StyledEdit(body, TextSelection.cursor(body.textPosition(at)), null)
}

/** A blank Body line with the cursor in the empty space above a block; null where a text line is already there. */
fun StyledText.bodyLineBefore(id: String): StyledEdit? {
    val code = codes.firstOrNull { it.id == id }?.takeIf { it.start == 0 || codeAt(it.start - 1) != null }
        ?: return null
    val moved = codes.map { if (it.start >= code.start) it.shifted(1) else it }
    return StyledEdit(spliced(code.start, 0, "\n", moved), TextSelection.cursor(code.start), null)
}

/** As [bodyLineBefore], in the empty space below a block. */
fun StyledText.bodyLineAfter(id: String): StyledEdit? {
    val code = codes.firstOrNull { it.id == id }?.takeIf { it.end == length || codeAt(it.end + 1) != null }
        ?: return null
    val moved = codes.map { if (it.start > code.end) it.shifted(1) else it }
    return StyledEdit(spliced(code.end, 0, "\n", moved), TextSelection.cursor(code.end + 1), null)
}

/**
 * Backspace before the first character of a part, which changes no text in its field. A typed line loses its type; a
 * blank Body line after a block is removed and the cursor goes to the end of the code. Null otherwise: a block is never
 * removed and text is never joined to code.
 */
fun StyledText.backspaceAtPartStart(selection: TextSelection): StyledEdit? {
    val part = partAt(selection.start)
        ?.takeIf { selection.isCollapsed && it.code == null && it.start == selection.start } ?: return null
    if (blocks.any { it.start == part.start }) {
        val body = StyledText.of(text, spans, formulas, links, blocks.filter { it.start != part.start }, codes)
        return StyledEdit(body, selection, null)
    }
    val blank = part.start == length || text[part.start] == LINE_BREAK
    if (part.start == 0 || !blank) return null
    val above = part.start - 1
    val moved = codes.map { if (it.start > above) it.shifted(-1) else it }
    val body = spliced(above, 1, "", moved)
    // Below a card, the cursor stays in the lines that follow the removed one, if any.
    val cursor = if (part.end > part.start && codeAt(above)?.bookmark != null) part.start else body.textPosition(above)
    return StyledEdit(body, TextSelection.cursor(cursor), null)
}

/** Forward Delete at the end of a part: only a blank Body line directly before a block is removed. */
fun StyledText.deleteForwardAtPartEnd(selection: TextSelection): StyledEdit? {
    val at = selection.start
    val part = partAt(at)?.takeIf { selection.isCollapsed && it.code == null && it.end == at && at < length }
    val blankLine = part != null && lineStart(at) == at && blocks.none { it.start == at }
    if (!blankLine) return null
    val moved = codes.map { if (it.start > at) it.shifted(-1) else it }
    val body = spliced(at, 1, "", moved)
    return StyledEdit(body, body.textSelection(selection), null)
}

/**
 * A bookmark after the block that holds [focus], opening it first when it is a closed toggle, or at the end of the note
 * when no block had focus. A blank focused line is kept and the cursor stays where it was (web-bookmarks#AC-005,
 * AC-006).
 */
fun StyledText.insertBookmark(focus: Int?, id: String, address: String, details: BookmarkDetails): StyledEdit {
    val at = focus?.coerceIn(0, length)
    val inside = at?.let(::codeAt)
    val start = at?.let(::lineStart)
    val end = when {
        at == null -> length
        inside != null -> inside.end
        else -> text.indexOf(LINE_BREAK, at).let { if (it < 0) length else it }
    }
    val closed = inside == null && blocks.any { it.start == start && it.type == BlockType.TOGGLE && !it.open }
    val open = if (closed && start != null) toggleOpen(start) else this
    val added = CodeRange(id, end + 1, end + 1 + address.length, null, bookmark = details)
    val moved = codes.map { if (it.start > end) it.shifted(address.length + 1) else it }
    val body = open.spliced(end, 0, "\n$address", moved + added)
    return StyledEdit(body, TextSelection.cursor(body.textPosition(at ?: end)), null)
}

/** The bookmark with another address and its details, in place; null when it is gone or the address is the same. */
fun StyledText.withBookmark(id: String, address: String, details: BookmarkDetails): StyledEdit? {
    val changed = codes.firstOrNull { it.id == id && it.bookmark != null } ?: return null
    val edit = withBlockSource(changed.id, address) ?: return null
    val codes = edit.text.codes.map { if (it.id == id) it.copy(bookmark = details) else it }
    val body = edit.text
    val next = StyledText.of(body.text, body.spans, body.formulas, body.links, body.blocks, codes)
    return StyledEdit(next, TextSelection.cursor(next.textPosition(changed.start)), null)
}
