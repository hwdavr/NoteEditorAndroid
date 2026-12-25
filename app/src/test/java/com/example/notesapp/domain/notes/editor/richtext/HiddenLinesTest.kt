package com.example.notesapp.domain.notes.editor.richtext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// "Past\none\n\nSteps": a closed toggle over a Body line and a blank one, then a typed line.
class HiddenLinesTest {
    private val closed = LineBlock(0, type = BlockType.TOGGLE, open = false)
    private val heading = LineBlock(10, type = BlockType.HEADING_2)
    private val note = text("Past\none\n\nSteps", closed, heading)

    private fun text(value: String, vararg blocks: LineBlock) =
        StyledText.of(value, emptyList(), blocks = blocks.toList())

    // note-editor#AC-174 note-editor#AC-175
    @Test
    fun aClosedToggleHidesTheBodyLinesUpToTheNextTypedLine() {
        assertEquals(listOf(HiddenLines(0, 4, 9)), note.hiddenLines)
        val open = note.toggleOpen(0)
        assertTrue(open.hiddenLines.isEmpty())
        assertEquals(note.text, open.text)
        assertEquals(note, open.toggleOpen(0))
    }

    // note-editor#AC-176
    @Test
    fun aToggleWithNoBodyLineBelowHidesNothing() {
        assertTrue(text("Past", closed).hiddenLines.isEmpty())
        assertTrue(text("Past\nSteps", closed, LineBlock(5, type = BlockType.QUOTE)).hiddenLines.isEmpty())
    }

    // note-editor#AC-178
    @Test
    fun aChangeThatWouldDeleteOrJoinHiddenTextOpensTheToggleInstead() {
        val opened = note.toggleOpen(0)
        // Backspace after the hidden lines, a forward delete before them, and a selection that spans them.
        val backspace = note.revealInstead(TextSelection.cursor(10), "Past\none\nSteps", TextSelection.cursor(9))
        assertEquals(opened, backspace)
        val forward = note.revealInstead(TextSelection.cursor(4), "Pastone\n\nSteps", TextSelection.cursor(4))
        assertEquals(opened, forward)
        assertEquals(opened, note.revealInstead(TextSelection(2, 12), "Paeps", TextSelection.cursor(2)))
        // The toggle's own text is edited as usual.
        assertNull(note.revealInstead(TextSelection.cursor(4), "Pas\none\n\nSteps", TextSelection.cursor(3)))
        assertNull(note.revealInstead(TextSelection.cursor(4), "Pasta\none\n\nSteps", TextSelection.cursor(5)))
    }

    // note-editor#AC-178
    @Test
    fun theCursorLeavesHiddenLinesAndASelectionOverThemOpensTheToggle() {
        assertEquals(TextSelection.cursor(4), note.outOfHiddenLines(TextSelection.cursor(7)))
        assertEquals(TextSelection.cursor(10), note.outOfHiddenLines(TextSelection.cursor(10)))
        assertEquals(note, note.revealing(TextSelection.cursor(4)))
        assertEquals(note.toggleOpen(0), note.revealing(TextSelection(2, 6)))
    }
}
