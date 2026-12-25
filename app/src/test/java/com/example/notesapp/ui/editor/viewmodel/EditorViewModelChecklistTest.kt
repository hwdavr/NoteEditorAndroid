package com.example.notesapp.ui.editor.viewmodel

import com.example.notesapp.FakeDraftAccount
import com.example.notesapp.InMemoryDraftStore
import com.example.notesapp.ScriptedSyncRepository
import com.example.notesapp.bound
import com.example.notesapp.data.notes.formula.NativeFormulaValidator
import com.example.notesapp.data.notes.mapper.NoteContentJsonCodec
import com.example.notesapp.domain.notes.ItemChangeBus
import com.example.notesapp.domain.notes.editor.EditorContentAccess
import com.example.notesapp.domain.notes.editor.EditorNote
import com.example.notesapp.domain.notes.editor.NoteParagraph
import com.example.notesapp.domain.notes.editor.richtext.BlockType
import com.example.notesapp.domain.notes.editor.richtext.LineBlock
import com.example.notesapp.domain.notes.editor.richtext.TextSelection
import com.example.notesapp.domain.notes.editor.richtext.blockType
import com.example.notesapp.domain.notes.repository.EditorNoteRepository
import com.example.notesapp.domain.notes.repository.RemoteWrite
import com.example.notesapp.domain.notes.usecase.LoadEditorNoteUseCase
import com.example.notesapp.domain.notes.usecase.NoteSyncUseCase
import com.example.notesapp.moveTo
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private const val ID = "note"

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class EditorViewModelChecklistTest {
    private val store = InMemoryDraftStore()
    private val remote = ScriptedSyncRepository()
    private val repository = mockk<EditorNoteRepository>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        remote.onSave = { RemoteWrite.Unknown }
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun note(id: String, access: EditorContentAccess, second: Boolean?) = EditorNote(
        id,
        "Plan",
        "One\nTwo",
        access,
        version = 1,
        paragraphs = listOf(
            NoteParagraph("p1", "One"),
            NoteParagraph("p2", "Two", block = second?.let { LineBlock(0, it) })
        )
    )

    private fun open(
        access: EditorContentAccess = EditorContentAccess.EDITABLE,
        second: Boolean? = false
    ): EditorViewModel {
        coEvery { repository.load(ID, 1) } returns note(ID, access, second)
        return EditorViewModel(
            EditorInitialNote(ID, access = EditorAccess.EDITABLE, isNew = false),
            store.bound(FakeDraftAccount()),
            LoadEditorNoteUseCase(repository),
            NoteSyncUseCase(remote, NoteContentJsonCodec(), ItemChangeBus()),
            NativeFormulaValidator
        )
    }

    private fun items(model: EditorViewModel) = model.state.value.body.blocks

    // note-editor#AC-142 note-editor#AC-143 note-editor#AC-144 note-editor#AC-155
    @Test
    fun theToolConvertsTheLineAndBackAsHistorySteps() {
        val model = open(second = null)
        model.moveTo(TextSelection.cursor(5))
        assertFalse(model.state.value.checklistActive)

        model.checklistActions.toggle()

        assertEquals(listOf(LineBlock(4, false)), items(model))
        assertEquals(TextSelection.cursor(5), model.state.value.selection)
        assertTrue(model.state.value.checklistActive)
        model.checklistActions.toggle()
        assertTrue(items(model).isEmpty())
        model.replayHistory(false)
        assertEquals(listOf(LineBlock(4, false)), items(model))
        model.replayHistory(false)
        assertTrue(items(model).isEmpty())
        assertFalse(model.state.value.canUndo)
    }

    // note-editor#AC-145 note-editor#AC-156 note-editor#AC-158
    @Test
    fun aTickAloneIsKeptInTheDraftAndLeavesTheCursor() {
        val model = open()
        model.moveTo(TextSelection.cursor(1))
        val token = model.state.value.replaceToken

        model.checklistActions.tick(4)

        assertEquals(TextSelection.cursor(1), model.state.value.selection)
        assertEquals(token, model.state.value.replaceToken)
        assertEquals(listOf(LineBlock(4, true)), store.records.getValue(ID).bodyBlocks)
    }

    // note-editor#AC-161 note-editor#AC-162
    @Test
    fun aPanelTileChangesTheTouchedLinesAndClosesThePanel() {
        val model = open()
        model.moveTo(TextSelection(0, 5))
        model.checklistActions.showPanel(true)
        assertTrue(model.state.value.blocksPanelShown)

        model.checklistActions.setType(BlockType.HEADING_2)

        assertFalse(model.state.value.blocksPanelShown)
        assertEquals(BlockType.HEADING_2, model.state.value.body.blockType(TextSelection(0, 5)))
        assertEquals("One\nTwo", model.state.value.body.text)
        model.checklistActions.setType(null)
        assertTrue(model.state.value.body.blocks.isEmpty())
        model.replayHistory(false)
        assertEquals(2, model.state.value.body.blocks.size)
    }

    // note-editor#AC-163
    @Test
    fun aReadOnlyNoteShowsNoPanelAndKeepsItsLines() {
        val model = open(EditorContentAccess.READ_ONLY)
        val before = model.state.value.body.blocks
        model.checklistActions.showPanel(true)

        model.checklistActions.setType(BlockType.QUOTE)

        assertFalse(model.state.value.blocksPanelShown)
        assertEquals(before, model.state.value.body.blocks)
    }

    // note-editor#AC-150 note-editor#AC-151
    @Test
    fun enterContinuesTheListAndEndsItOnABlankItem() {
        val model = open()
        model.moveTo(TextSelection.cursor(7))

        model.bodyEdited("One\nTwo\n", TextSelection.cursor(8))
        assertEquals(listOf(4, 8), items(model).map { it.start })
        val token = model.state.value.replaceToken

        model.bodyEdited("One\nTwo\n\n", TextSelection.cursor(9))
        assertEquals("One\nTwo\n", model.state.value.body.text)
        assertEquals(TextSelection.cursor(8), model.state.value.selection)
        assertEquals(listOf(4), items(model).map { it.start })
        assertTrue("the field shows the model's text again", model.state.value.replaceToken > token)
    }

    // note-editor#AC-152
    @Test
    fun backspaceAtTheStartEndsAnItemAlsoOnTheFirstLine() {
        val model = open(second = true)
        model.moveTo(TextSelection.cursor(4))
        model.bodyEdited("OneTwo", TextSelection.cursor(3))
        assertEquals("One\nTwo", model.state.value.body.text)
        assertTrue(items(model).isEmpty())

        model.moveTo(TextSelection.cursor(0))
        assertFalse(model.checklistActions.backspaceAtStart())
        model.checklistActions.toggle()
        assertTrue(model.checklistActions.backspaceAtStart())
        assertTrue(items(model).isEmpty())
    }

    // note-editor#AC-148
    @Test
    fun aReadOnlyChecklistCannotChange() {
        val model = open(EditorContentAccess.READ_ONLY, second = true)
        val before = items(model)

        model.checklistActions.tick(4)
        model.checklistActions.toggle()

        assertEquals(listOf(LineBlock(4, true)), before)
        assertEquals(before, items(model))
        assertFalse(model.state.value.checklistActive)
    }
}
