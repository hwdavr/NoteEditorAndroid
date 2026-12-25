package com.example.notesapp.domain.notes.editor.richtext

import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

// Runs the shared block type rows against this platform's StyledText and history.
class BlockModelTest {
    private class Row(val name: String, val before: StyledText, val selection: TextSelection, val after: StyledEdit)

    private val cases: JSONArray =
        JSONObject(File("../../sharedContracts/test-scenarios/note-editor-block-model.json").readText())
            .getJSONArray("cases")

    private val rows = List(cases.length()) { row(cases.getJSONObject(it)) }

    // note-editor#AC-004 note-editor#AC-051 note-editor#AC-168 note-editor#AC-169 note-editor#AC-170
    // note-editor#AC-171 note-editor#AC-172 note-editor#AC-173 note-editor#AC-181 note-editor#AC-182
    // note-editor#AC-187
    @Test
    fun sharedBlockRowsHold() {
        assertEquals(32, rows.size)
        rows.forEachIndexed { index, row ->
            val expected = cases.getJSONObject(index).getJSONObject("expected")
            assertEquals(row.name, expected.getString("text"), row.after.text.text)
            assertEquals(row.name, blocks(expected.getJSONArray("blocks")), row.after.text.blocks)
            assertEquals(row.name, selection(expected.getJSONObject("selection")), row.after.selection)
        }
    }

    // note-editor#AC-182
    @Test
    fun everySharedChangeIsUndoneAndRedoneInOneStep() {
        rows.filter { it.before != it.after.text }.forEach { row ->
            val history = EditHistory { 0 }
            history.record(row.before, row.selection, row.after.text, row.after.selection, EditHistory.Kind.FORMAT)
            val undone = history.undo(row.after.text)
            assertEquals(row.name, row.before, undone?.text)
            assertEquals(row.name, row.selection, undone?.selection)
            assertFalse(row.name, history.canUndo)
            assertEquals(row.name, row.after.text, history.redo(row.before)?.text)
        }
    }

    // note-editor#AC-165
    @Test
    fun numbersCountUpAndStartAgainAfterAnyOtherLine() {
        val text = "a\nb\nc\nd\ne"
        val numbered = listOf(0, 2, 6, 8).map { LineBlock(it, type = BlockType.NUMBERED) }
        val styled = StyledText.of(text, emptyList(), blocks = numbered)

        assertEquals(mapOf(0 to 1, 2 to 2, 6 to 1, 8 to 2), styled.lineNumbers())
    }

    private fun row(case: JSONObject): Row {
        val before = StyledText.of(case.getString("text"), emptyList(), blocks = blocks(case.getJSONArray("blocks")))
        val selection = selection(case.getJSONObject("selection"))
        val args = case.getJSONObject("args")
        val after = when (case.getString("op")) {
            "setType" -> {
                val type = if (args.isNull("type")) null else BlockType.fromStoredName(args.getString("type"))
                StyledEdit(before.withBlockType(selection, type), selection, null)
            }
            "backspaceAtStart" ->
                StyledEdit(checkNotNull(before.endBlockAtStart(selection)), selection, null)
            else -> {
                val newText = args.getString("newText")
                val newSelection = selection(args.getJSONObject("newSelection"))
                before.endBlock(selection, newText, newSelection)?.let { StyledEdit(it, selection, null) }
                    ?: before.applyEdit(selection, newText, newSelection, null, args.optBoolean("pasted"))
            }
        }
        return Row(case.getString("name"), before, selection, after)
    }

    private fun blocks(array: JSONArray) = List(array.length()) {
        val block = array.getJSONObject(it)
        val type = checkNotNull(BlockType.fromStoredName(block.getString("type")))
        LineBlock(block.getInt("start"), block.optBoolean("checked"), type, block.optBoolean("open", true))
    }

    private fun selection(value: JSONObject) = TextSelection(value.getInt("start"), value.getInt("end"))
}
