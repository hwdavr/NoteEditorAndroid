package com.example.notesapp.domain.notes.editor.richtext

// The old range [start, removedEnd) became insertedLength new units starting at start.
internal data class TextChange(val start: Int, val removedEnd: Int, val insertedLength: Int)

// Reads the edit out of the values a text field reports (data-model.md section 2): an insertion at the cursor, a
// replacement of the selection, or else the smallest change around the cursor so repeated characters resolve the
// same way on every platform.
internal fun deriveTextChange(
    old: String,
    oldSelection: TextSelection,
    new: String,
    newSelection: TextSelection
): TextChange {
    val low = oldSelection.low.coerceIn(0, old.length)
    val high = oldSelection.high.coerceIn(0, old.length)
    val growth = new.length - old.length
    val typedAtCursor = oldSelection.isCollapsed && newSelection.isCollapsed && newSelection.start == low + growth
    if (typedAtCursor && growth > 0 && keeps(old, new, low, low)) return TextChange(low, low, growth)
    val inserted = new.length - (old.length - (high - low))
    if (!oldSelection.isCollapsed && inserted >= 0 && keeps(old, new, low, high)) {
        return TextChange(low, high, inserted)
    }
    val shorter = minOf(old.length, new.length)
    val limit = minOf(shorter, low, newSelection.low.coerceAtLeast(0))
    var prefix = 0
    while (prefix < limit && old[prefix] == new[prefix]) prefix++
    var suffix = 0
    while (suffix < shorter - prefix && old[old.length - 1 - suffix] == new[new.length - 1 - suffix]) suffix++
    return TextChange(prefix, old.length - suffix, new.length - suffix - prefix)
}

// True when the text before oldStart and the text from oldEnd on are unchanged at both ends of the new text.
private fun keeps(old: String, new: String, oldStart: Int, oldEnd: Int): Boolean {
    val tail = old.length - oldEnd
    return new.regionMatches(0, old, 0, oldStart) && new.regionMatches(new.length - tail, old, oldEnd, tail)
}
