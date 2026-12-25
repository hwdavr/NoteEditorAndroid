package com.example.notesapp.domain.notes.editor.richtext

import com.example.notesapp.domain.notes.editor.NoteParagraph
import com.example.notesapp.domain.notes.editor.reconcileParagraphs
import com.example.notesapp.domain.notes.editor.toStyledText
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Runs the shared checklist rows against this platform's StyledText and history.
class ChecklistModelTest {
    private class Row(
        val name: String,
        val before: StyledText,
        val selection: TextSelection,
        val after: StyledEdit,
        val replacesField: Boolean?
    )

    private val rows: List<Row> = run {
        val file = File("../../sharedContracts/test-scenarios/note-editor-checklist-model.json")
        val cases = JSONObject(file.readText()).getJSONArray("cases")
        List(cases.length()) { cases.getJSONObject(it) }.map(::row)
    }

    // note-editor#AC-142 note-editor#AC-143 note-editor#AC-145 note-editor#AC-146 note-editor#AC-150
    // note-editor#AC-151 note-editor#AC-152 note-editor#AC-153 note-editor#AC-154
    @Test
    fun sharedChecklistRowsHold() {
        assertEquals(27, rows.size)
        val file = File("../../sharedContracts/test-scenarios/note-editor-checklist-model.json")
        val cases = JSONObject(file.readText()).getJSONArray("cases")
        rows.forEachIndexed { index, row ->
            val expected = cases.getJSONObject(index).getJSONObject("expected")
            assertEquals(row.name, expected.getString("text"), row.after.text.text)
            assertEquals(row.name, items(expected.getJSONArray("items")), row.after.text.blocks)
            assertEquals(row.name, selection(expected.getJSONObject("selection")), row.after.selection)
            if (expected.has("replacesField")) {
                assertEquals(row.name, expected.getBoolean("replacesField"), row.replacesField)
            }
        }
    }

    // note-editor#AC-155
    @Test
    fun everySharedChangeIsUndoneAndRedoneInOneStep() {
        rows.filter { it.before != it.after.text }.forEach { row ->
            val history = EditHistory { 0 }
            history.record(row.before, row.selection, row.after.text, row.after.selection, EditHistory.Kind.TYPING)
            val undone = history.undo(row.after.text)
            assertEquals(row.name, row.before, undone?.text)
            assertEquals(row.name, row.selection, undone?.selection)
            assertFalse(row.name, history.canUndo)
            assertEquals(row.name, row.after.text, history.redo(row.before)?.text)
        }
    }

    // note-editor#AC-155
    @Test
    fun typedLineBreaksInOneRunRestoreEveryTick() {
        val history = EditHistory { 0 }
        val first = StyledText.of("abc", emptyList(), blocks = listOf(LineBlock(0, true)))
        val second = first.applyEdit(cursor(0), "\nabc", cursor(1), null).text
        val third = second.applyEdit(cursor(1), "\n\nabc", cursor(2), null).text
        history.record(first, cursor(0), second, cursor(1), EditHistory.Kind.TYPING)
        history.record(second, cursor(1), third, cursor(2), EditHistory.Kind.TYPING)

        assertEquals(listOf(false, false, true), third.blocks.map { it.checked })
        assertEquals(first, history.undo(third)?.text)
        assertEquals(third, history.redo(first)?.text)
    }

    // note-editor#AC-142 note-editor#AC-143 note-editor#AC-147
    @Test
    fun convertingAndTickingLeaveMarksLinksAndFormulasAlone() {
        val body = StyledText.of(
            "ab\uFFFC",
            listOf(MarkSpan(0, 1, MarkSet.of(Mark.STRIKETHROUGH))),
            listOf(FormulaElement(2, "x", "{}")),
            listOf(LinkSpan(0, 2, "n"))
        )
        val ticked = body.toggleChecklist(cursor(1)).toggleTick(0)

        assertEquals(listOf(LineBlock(0, true)), ticked.blocks)
        assertEquals(body.spans, ticked.spans)
        assertEquals(MarkSet.EMPTY, ticked.activeMarks(cursor(2), null))
        assertEquals(body, ticked.toggleChecklist(cursor(1)))
    }

    // note-editor#AC-157
    @Test
    fun formulaAndLinkChangesKeepItems() {
        val item = listOf(LineBlock(0, true))
        val body = StyledText.of("ab", emptyList(), blocks = item)
        val formula = body.insertFormula(cursor(2), "x", "{}").text
        val linked = body.insertLink(cursor(2), "Plan", "n").text

        assertEquals(item, formula.blocks)
        assertEquals(item, formula.updateFormula(2, "y", "{}").blocks)
        assertEquals(item, linked.blocks)
        assertEquals(item, linked.removeLink(2).blocks)
        assertEquals(item, body.toggle(Mark.BOLD, TextSelection(0, 2), null).text.blocks)
    }

    // note-editor#AC-144
    @Test
    fun aChecklistIsActiveOnlyWhenEveryTouchedLineIsAnItem() {
        val body = StyledText.of(
            "a\nb\nc",
            emptyList(),
            blocks = listOf(LineBlock(0, true), LineBlock(2, false))
        )

        assertTrue(body.isChecklist(TextSelection(0, 3)))
        assertTrue(body.isChecklist(TextSelection(0, 4)))
        assertFalse(body.isChecklist(TextSelection(0, 5)))
        assertFalse(body.isChecklist(cursor(4)))
    }

    // note-editor#AC-041
    @Test
    fun aLineKeepsItsIdentityWhenItBecomesAnItem() {
        val previous = listOf(NoteParagraph("a", "one"), NoteParagraph("b", "two", block = LineBlock(0, true)))
        val body = previous.toStyledText()
        val changed = body.toggleChecklist(cursor(0))

        val saved = reconcileParagraphs(previous, changed) { error("no new line") }

        assertEquals(listOf(LineBlock(4, true)), body.blocks)
        assertEquals(listOf(NoteParagraph("a", "one", block = LineBlock(0, false)), previous[1]), saved)
        assertEquals(changed, saved.toStyledText())
    }

    private fun row(case: JSONObject): Row {
        val before = StyledText.of(case.getString("text"), emptyList(), blocks = items(case.getJSONArray("items")))
        val selection = selection(case.getJSONObject("selection"))
        val args = case.getJSONObject("args")
        var replacesField: Boolean? = null
        val after = when (case.getString("op")) {
            "toggle" -> StyledEdit(before.toggleChecklist(selection), selection, null)
            "tick" -> StyledEdit(before.toggleTick(args.getInt("start")), selection, null)
            "backspaceAtStart" -> {
                val ended = before.endBlockAtStart(selection)
                replacesField = ended != null
                StyledEdit(ended ?: before, selection, null)
            }
            else -> {
                val text = args.getString("newText")
                val next = selection(args.getJSONObject("newSelection"))
                val pasted = args.getBoolean("pasted")
                val ended = if (pasted) null else before.endBlock(selection, text, next)
                replacesField = ended != null
                ended?.let { StyledEdit(it, selection, null) } ?: before.applyEdit(selection, text, next, null, pasted)
            }
        }
        assertNull(after.typingOverride?.takeIf { !it.isEmpty })
        return Row(case.getString("name"), before, selection, after, replacesField)
    }

    private fun cursor(at: Int) = TextSelection.cursor(at)

    private fun selection(value: JSONObject) = TextSelection(value.getInt("start"), value.getInt("end"))

    private fun items(array: JSONArray) = List(array.length()) {
        LineBlock(array.getJSONObject(it).getInt("start"), array.getJSONObject(it).getBoolean("checked"))
    }
}
