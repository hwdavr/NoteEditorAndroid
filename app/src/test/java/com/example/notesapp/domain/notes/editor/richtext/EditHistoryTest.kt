package com.example.notesapp.domain.notes.editor.richtext

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditHistoryTest {
    private val shared = JSONObject(
        File("../../sharedContracts/test-scenarios/note-editor-formatting-model.json").readText()
    ).getJSONObject("history")

    // note-editor#AC-080
    @Test
    fun mergesTypingAndRestoresMarks() {
        assertTrue(File("../../sharedContracts/test-scenarios/note-editor-formatting-model.json").isFile)
        var now = 0L
        val history = EditHistory { now }
        val empty = StyledText.EMPTY
        val one = StyledText.of("a", listOf(MarkSpan(0, 1, MarkSet.of(Mark.BOLD))))
        val two = StyledText.of("ab", listOf(MarkSpan(0, 2, MarkSet.of(Mark.BOLD))))
        history.record(empty, TextSelection.cursor(0), one, TextSelection.cursor(1), EditHistory.Kind.TYPING)
        now = shared.getLong("typingIntervalMilliseconds")
        history.record(one, TextSelection.cursor(1), two, TextSelection.cursor(2), EditHistory.Kind.TYPING)
        assertEquals(empty, history.undo(two)?.text)
        assertFalse(history.canUndo)
        assertEquals(two, history.redo(empty)?.text)
    }

    @Test
    fun selectionMovementAndPasteBreakTypingRuns() {
        val history = EditHistory { 0 }
        val a = StyledText.plain("a")
        val ab = StyledText.plain("ab")
        val abc = StyledText.plain("abc")
        history.record(StyledText.EMPTY, TextSelection.cursor(0), a, TextSelection.cursor(1), EditHistory.Kind.TYPING)
        history.breakTypingRun()
        history.record(a, TextSelection.cursor(1), ab, TextSelection.cursor(2), EditHistory.Kind.TYPING)
        history.record(ab, TextSelection.cursor(2), abc, TextSelection.cursor(3), EditHistory.Kind.PASTE)
        assertEquals(ab, history.undo(abc)?.text)
        assertEquals(a, history.undo(ab)?.text)
        assertEquals(StyledText.EMPTY, history.undo(a)?.text)
    }

    @Test
    fun restoresFormattingWithoutChangingTextOutsideSelection() {
        val history = EditHistory { 0 }
        val before = StyledText.of("abcdef", listOf(MarkSpan(0, 6, MarkSet.of(Mark.ITALIC))))
        val selection = TextSelection(2, 4)
        val after = before.toggle(Mark.BOLD, selection, null).text
        history.record(before, selection, after, selection, EditHistory.Kind.FORMAT)
        assertEquals(before, history.undo(after)?.text)
        assertEquals(after, history.redo(before)?.text)
    }

    @Test
    fun restoresDeletedMarkedTextAndSelection() {
        val history = EditHistory { 0 }
        val original = StyledText.of("a😀bc", listOf(MarkSpan(1, 4, MarkSet.of(Mark.BOLD))))
        val selection = TextSelection(4, 1)
        val edited = original.applyEdit(selection, "ac", TextSelection.cursor(1), null).text
        history.record(original, selection, edited, TextSelection.cursor(1), EditHistory.Kind.DELETE)
        val restored = requireNotNull(history.undo(edited))
        assertEquals(original, restored.text)
        assertEquals(selection, restored.selection)
        val redone = requireNotNull(history.redo(restored.text))
        assertEquals(edited, redone.text)
        assertEquals(TextSelection.cursor(1), redone.selection)
    }

    // note-editor#AC-081
    @Test
    fun dropsOldStepsAndDiscardsRedoAfterNewEdit() {
        assertTrue(File("../../sharedContracts/test-scenarios/note-editor-formatting-model.json").isFile)
        var now = 0L
        val history = EditHistory { now }
        var text = StyledText.EMPTY
        repeat(shared.getInt("recordedSteps")) { index ->
            val next = StyledText.plain("x".repeat(index + 1))
            history.record(
                text,
                TextSelection.cursor(index),
                next,
                TextSelection.cursor(index + 1),
                EditHistory.Kind.TYPING
            )
            text = next
            now += shared.getLong("separateIntervalMilliseconds")
        }
        repeat(shared.getInt("expectedUndoSteps")) { text = requireNotNull(history.undo(text)).text }
        assertEquals(shared.getString("expectedRemainingText"), text.text)
        assertFalse(history.canUndo)
        assertTrue(history.canRedo)
        history.record(
            text,
            TextSelection.cursor(1),
            StyledText.plain("xy"),
            TextSelection.cursor(2),
            EditHistory.Kind.PASTE
        )
        assertFalse(history.canRedo)
    }
}
