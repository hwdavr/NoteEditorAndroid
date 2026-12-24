package com.example.notesapp.domain.notes.editor.richtext

// Sorted, inside the text, never over a line break or a formula, not overlapping, and merged when two touching
// ranges name the same note.
internal fun normalizeLinks(text: String, raw: Collection<LinkSpan>): List<LinkSpan> {
    val out = ArrayList<LinkSpan>(raw.size)
    var covered = 0
    raw.sortedBy { it.start }.forEach { link ->
        var runStart = maxOf(link.start, covered)
        val end = minOf(link.end, text.length)
        for (index in runStart..end) {
            if (index == end || text[index] == '\n' || text[index] == FORMULA_PLACEHOLDER) {
                out.addLink(runStart, index, link.targetId)
                runStart = index + 1
            }
        }
        covered = maxOf(covered, end)
    }
    return out
}

private fun MutableList<LinkSpan>.addLink(start: Int, end: Int, targetId: String) {
    if (start >= end) return
    val last = lastOrNull()
    if (last != null && last.end == start && last.targetId == targetId) {
        this[lastIndex] = LinkSpan(last.start, end, targetId)
    } else {
        add(LinkSpan(start, end, targetId))
    }
}

// Carries links across a text change. Text typed strictly inside a label, or replacing part of it, belongs to the
// link; text typed against either edge does not; replacing or deleting the whole label removes the link.
internal fun shiftLinks(links: List<LinkSpan>, change: TextChange): List<LinkSpan> = links.mapNotNull { link ->
    val removed = change.removedEnd - change.start
    val delta = change.insertedLength - removed
    val inserted = change.start + change.insertedLength
    val wholeLabel = removed > 0 && change.start <= link.start && change.removedEnd >= link.end
    val withinLabel = removed > 0 && change.start >= link.start && change.removedEnd <= link.end
    val start: Int
    val end: Int
    when {
        wholeLabel -> return@mapNotNull null
        withinLabel -> {
            start = link.start
            end = link.end + delta
        }
        else -> {
            start = when {
                link.start >= change.removedEnd -> link.start + delta
                link.start >= change.start -> inserted
                else -> link.start
            }
            end = when {
                link.end <= change.start -> link.end
                link.end >= change.removedEnd -> link.end + delta
                else -> change.start
            }
        }
    }
    if (start < end) LinkSpan(start, end, link.targetId) else null
}

/** Clips links to the requested range and returns offsets relative to the range start. */
fun StyledText.linksInRange(start: Int, end: Int): List<LinkSpan> = links.mapNotNull { link ->
    val left = maxOf(start, link.start)
    val right = minOf(end, link.end)
    if (left < right) LinkSpan(left - start, right - start, link.targetId) else null
}

// The link whose label the cursor is inside. A one-character label has no inside, so touching it counts.
fun StyledText.linkAt(cursor: Int): LinkSpan? = links.firstOrNull { link ->
    if (link.end - link.start == 1) cursor in link.start..link.end else cursor > link.start && cursor < link.end
}

// The link on the character at index, for a tap on the label.
fun StyledText.linkOn(index: Int): LinkSpan? = links.firstOrNull { index >= it.start && index < it.end }

// A link can be added inside one line, where the range holds no formula and touches no other link.
fun StyledText.canLink(selection: TextSelection): Boolean {
    val low = selection.low.coerceIn(0, length)
    val high = selection.high.coerceIn(low, length)
    if (low == high) return links.none { low > it.start && low < it.end }
    return text.substring(low, high).none { it == '\n' || it == FORMULA_PLACEHOLDER } &&
        links.none { it.start < high && it.end > low }
}

/** Links the selected text, or inserts [title] at the cursor as a new label. The cursor lands after the label. */
fun StyledText.insertLink(selection: TextSelection, title: String, targetId: String): StyledEdit {
    require(canLink(selection)) { "No link can be added here" }
    val low = selection.low.coerceIn(0, length)
    val high = selection.high.coerceIn(low, length)
    val labelled = if (low == high) {
        val label = title.replace('\n', ' ').replace(FORMULA_PLACEHOLDER, ' ')
        val nextText = text.substring(0, low) + label + text.substring(low)
        applyEdit(selection, nextText, TextSelection.cursor(low + label.length), null).text
    } else {
        this
    }
    val end = if (low == high) low + (labelled.length - length) else high
    val links = labelled.links + LinkSpan(low, end, targetId)
    val linked = StyledText.of(labelled.text, labelled.spans, labelled.formulas, links)
    return StyledEdit(linked, TextSelection.cursor(end), null)
}

/** Removes the link that starts at [start]; its text and marks stay. */
fun StyledText.removeLink(start: Int): StyledText =
    StyledText.of(text, spans, formulas, links.filterNot { it.start == start })
