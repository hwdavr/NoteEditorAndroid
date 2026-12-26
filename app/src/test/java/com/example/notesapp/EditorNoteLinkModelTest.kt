package com.example.notesapp

import com.example.notesapp.data.notes.local.editor.DraftRecordJson
import com.example.notesapp.domain.notes.editor.BodyStyle
import com.example.notesapp.domain.notes.editor.DraftSync
import com.example.notesapp.domain.notes.editor.EditorDraft
import com.example.notesapp.domain.notes.editor.KeptDraft
import com.example.notesapp.domain.notes.editor.richtext.EditHistory
import com.example.notesapp.domain.notes.editor.richtext.LinkSpan
import com.example.notesapp.domain.notes.editor.richtext.Mark
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.domain.notes.editor.richtext.TextSelection
import com.example.notesapp.domain.notes.editor.richtext.canLink
import com.example.notesapp.domain.notes.editor.richtext.insertLink
import com.example.notesapp.domain.notes.editor.richtext.linkAt
import com.example.notesapp.domain.notes.editor.richtext.removeLink
import com.example.notesapp.domain.notes.editor.styledBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class EditorNoteLinkModelTest {
    private val body = StyledText.of("See Roadmap today", emptyList(), links = listOf(LinkSpan(4, 11, "n-1")))

    private fun StyledText.type(old: TextSelection, text: String, new: Int) =
        applyEdit(old, text, TextSelection.cursor(new), null).text

    private fun StyledText.labels() = links.map { text.substring(it.start, it.end) }

    // note-editor#AC-129
    @Test
    fun editingInsideALabelKeepsTheLinkAndRemovingTheLabelDropsIt() {
        val longer = body.type(TextSelection.cursor(8), "See Road map today", 9)
        assertEquals(listOf("Road map"), longer.labels())
        val shorter = body.type(TextSelection.cursor(11), "See Roadma today", 10)
        assertEquals(listOf("Roadma"), shorter.labels())
        val gone = body.type(TextSelection(4, 11), "See  today", 4)
        assertTrue(gone.links.isEmpty())
    }

    // note-editor#AC-130
    @Test
    fun typingAgainstEitherEdgeOfALabelStaysOutsideTheLink() {
        val before = body.type(TextSelection.cursor(4), "See xRoadmap today", 5)
        assertEquals(listOf("Roadmap"), before.labels())
        val after = body.type(TextSelection.cursor(11), "See Roadmaps today", 12)
        assertEquals(listOf("Roadmap"), after.labels())
    }

    // note-editor#AC-007
    @Test
    fun linkingASelectionKeepsItsTextAndMarks() {
        val bold = StyledText.plain("See the plan").toggle(Mark.BOLD, TextSelection(8, 12), null).text
        val edit = bold.insertLink(TextSelection(8, 12), "Release plan", "n-2")
        assertEquals("See the plan", edit.text.text)
        assertEquals(listOf("plan"), edit.text.labels())
        assertEquals(bold.spans, edit.text.spans)
        assertEquals(TextSelection.cursor(12), edit.selection)
    }

    // note-editor#AC-008
    @Test
    fun linkingAtACursorInsertsTheTitle() {
        val edit = StyledText.plain("See ").insertLink(TextSelection.cursor(4), "Release plan", "n-2")
        assertEquals("See Release plan", edit.text.text)
        assertEquals(listOf("Release plan"), edit.text.labels())
        assertEquals(TextSelection.cursor(16), edit.selection)
    }

    // note-editor#AC-128
    @Test
    fun aLinkNeedsOneLineWithoutAFormulaOrAnotherLink() {
        val text = StyledText.plain("ab\ncd")
        assertTrue(text.canLink(TextSelection(0, 2)))
        assertFalse(text.canLink(TextSelection(1, 4)))
        assertFalse(body.canLink(TextSelection(0, 5)))
        assertFalse(body.canLink(TextSelection.cursor(6)))
        assertTrue(body.canLink(TextSelection.cursor(11)))
        val formula = StyledText.plain("x y").insertFormula(TextSelection(2, 3), "a", "{}").text
        assertFalse(formula.canLink(TextSelection(0, 3)))
    }

    // note-editor#AC-132
    @Test
    fun insertingAndRemovingALinkAreEachOneHistoryStep() {
        val history = EditHistory()
        val start = StyledText.plain("See ")
        val linked = start.insertLink(TextSelection.cursor(4), "Plan", "n-2")
        history.record(start, TextSelection.cursor(4), linked.text, linked.selection, EditHistory.Kind.REPLACE)
        val removed = linked.text.removeLink(4)
        history.record(linked.text, linked.selection, removed, linked.selection, EditHistory.Kind.FORMAT)

        val restored = checkNotNull(history.undo(removed)).text
        assertEquals(linked.text, restored)
        val original = checkNotNull(history.undo(restored)).text
        assertEquals(start, original)
        assertEquals(linked.text, checkNotNull(history.redo(original)).text)
    }

    // note-editor#AC-135
    @Test
    fun onlyACursorInsideALabelBelongsToIt() {
        assertEquals("n-1", body.linkAt(6)?.targetId)
        assertNull(body.linkAt(4))
        assertNull(body.linkAt(11))
    }

    // note-editor#AC-134
    @Test
    fun draftsAndKeptConflictTextKeepTheirLinks() {
        val draft = EditorDraft(
            "T",
            body.text,
            1,
            DraftSync(kept = KeptDraft("Old", body.text, style = BodyStyle(links = body.links))),
            style = BodyStyle(links = body.links)
        )

        val restored = DraftRecordJson.decode(DraftRecordJson.encode(draft))

        assertEquals(body, restored.styledBody)
        assertEquals(body, restored.sync.kept?.styledBody)
    }
}
