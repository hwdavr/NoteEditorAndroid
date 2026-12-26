package com.example.notesapp.domain.notes.editor.richtext

/** A bounded session history. Entries retain only the changed text and marks, never a full document. */
class EditHistory(private val clockMillis: () -> Long = System::currentTimeMillis) {
    enum class Kind { TYPING, PASTE, DELETE, FORMAT, REPLACE }

    private data class Slice(
        val text: String,
        val spans: List<MarkSpan>,
        val formulas: List<FormulaElement>,
        val links: List<LinkSpan>,
        // Both ends count: an item starts at an offset, so one may sit on either edge of the change.
        val blocks: List<LineBlock>
    )

    private data class Step(
        val start: Int,
        val removed: Slice,
        val inserted: Slice,
        val before: TextSelection,
        val after: TextSelection,
        val kind: Kind,
        val time: Long,
        val formatLength: Int? = null,
        // Every code range before and after the step; there are few of them and they move with any edit above.
        val codesBefore: List<CodeRange> = emptyList(),
        val codesAfter: List<CodeRange> = emptyList()
    )

    private val undo = ArrayList<Step>()
    private val redo = ArrayList<Step>()
    private var mergeAllowed = false
    val canUndo: Boolean get() = undo.isNotEmpty()
    val canRedo: Boolean get() = redo.isNotEmpty()

    fun clear() {
        undo.clear()
        redo.clear()
        mergeAllowed = false
    }

    /** A selection movement ends a typing run even if the caret later returns to its old position. */
    fun breakTypingRun() {
        mergeAllowed = false
    }

    fun record(old: StyledText, before: TextSelection, new: StyledText, after: TextSelection, kind: Kind) {
        if (old == new) return
        val change = if (old.text == new.text) {
            val differences = (old.formulas - new.formulas.toSet()) + (new.formulas - old.formulas.toSet())
            val relinked = (old.links - new.links.toSet()) + (new.links - old.links.toSet())
            val relisted = ((old.blocks - new.blocks.toSet()) + (new.blocks - old.blocks.toSet())).map { it.start }
            val starts = differences.map { it.offset } + relinked.map { it.start } + relisted + before.low
            val ends = differences.map { it.offset + 1 } + relinked.map { it.end } + relisted + before.high
            val start = starts.min()
            val end = ends.max()
            TextChange(start, end, end - start)
        } else {
            deriveTextChange(old.text, before, new.text, after)
        }
        val formatLength = (change.removedEnd - change.start).takeIf { old.text == new.text }
        val removed = slice(old, change.start, change.removedEnd, formatLength != null)
        val inserted = slice(new, change.start, change.start + change.insertedLength, formatLength != null)
        val now = clockMillis()
        val step = Step(change.start, removed, inserted, before, after, kind, now, formatLength, old.codes, new.codes)
        val previous = undo.lastOrNull()
        val merge = mergeAllowed && kind == Kind.TYPING && previous?.kind == Kind.TYPING && redo.isEmpty() &&
            removed.text.isEmpty() && previous.removed.text.isEmpty() && before == previous.after &&
            change.start == previous.start + previous.inserted.text.length &&
            now >= previous.time && now - previous.time < 1000
        if (merge) {
            val shift = previous.inserted.text.length
            val combined = Slice(
                previous.inserted.text + inserted.text,
                previous.inserted.spans + inserted.spans.map {
                    MarkSpan(it.start + shift, it.end + shift, it.marks)
                },
                previous.inserted.formulas + inserted.formulas.map { it.copy(offset = it.offset + shift) },
                previous.inserted.links + inserted.links.map {
                    LinkSpan(it.start + shift, it.end + shift, it.targetId)
                },
                previous.inserted.blocks.filter { it.start < shift } +
                    inserted.blocks.map { it.copy(start = it.start + shift) }
            )
            undo[undo.lastIndex] =
                previous.copy(inserted = combined, after = after, time = now, codesAfter = new.codes)
        } else {
            undo.add(step)
            if (undo.size > 100) undo.removeAt(0)
        }
        redo.clear()
        mergeAllowed = kind == Kind.TYPING
    }

    fun undo(current: StyledText): StyledEdit? {
        val step = undo.removeLastOrNull() ?: return null
        redo.add(step)
        mergeAllowed = false
        return StyledEdit(apply(current, step, false), step.before, null)
    }

    fun redo(current: StyledText): StyledEdit? {
        val step = redo.removeLastOrNull() ?: return null
        undo.add(step)
        mergeAllowed = false
        return StyledEdit(apply(current, step, true), step.after, null)
    }

    private fun slice(value: StyledText, start: Int, end: Int, marksOnly: Boolean): Slice = Slice(
        if (marksOnly) "" else value.text.substring(start, end),
        value.spansInRange(start, end),
        value.formulas.filter { it.offset in start until end }.map { it.copy(offset = it.offset - start) },
        value.linksInRange(start, end),
        value.blocks.filter { it.start in start..end }.map { it.copy(start = it.start - start) }
    )

    private fun apply(value: StyledText, step: Step, forward: Boolean): StyledText {
        val selected = if (forward) step.inserted else step.removed
        val start = step.start
        val length = step.formatLength ?: if (forward) step.removed.text.length else step.inserted.text.length
        val end = start + length
        val shift = if (step.formatLength == null) selected.text.length - length else 0
        val spans = mutableListOf<MarkSpan>()
        value.spans.forEach { span ->
            if (span.start < start) {
                val right = minOf(span.end, start)
                if (span.start < right) spans.add(MarkSpan(span.start, right, span.marks))
            }
            if (span.end > end) {
                val left = maxOf(span.start, end)
                if (left < span.end) spans.add(MarkSpan(left + shift, span.end + shift, span.marks))
            }
        }
        spans.addAll(selected.spans.map { MarkSpan(it.start + start, it.end + start, it.marks) })
        val text = if (step.formatLength == null) value.text.replaceRange(start, end, selected.text) else value.text
        val formulas = value.formulas.mapNotNull {
            when {
                it.offset < start -> it
                it.offset >= end -> it.copy(offset = it.offset + shift)
                else -> null
            }
        } + selected.formulas.map { it.copy(offset = it.offset + start) }
        val links = value.linksInRange(0, start) +
            value.linksInRange(end, value.length).map {
                LinkSpan(it.start + end + shift, it.end + end + shift, it.targetId)
            } +
            selected.links.map { LinkSpan(it.start + start, it.end + start, it.targetId) }
        val blocks = value.blocks.filter { it.start < start } +
            value.blocks.filter { it.start > end }.map { it.copy(start = it.start + shift) } +
            selected.blocks.map { it.copy(start = it.start + start) }
        val codes = if (forward) step.codesAfter else step.codesBefore
        return StyledText.of(text, spans, formulas, links, blocks, codes)
    }
}
