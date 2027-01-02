package com.example.notesapp.ui.editor.viewmodel

import com.example.notesapp.FakeDraftAccount
import com.example.notesapp.InMemoryDraftStore
import com.example.notesapp.ScriptedSyncRepository
import com.example.notesapp.bound
import com.example.notesapp.data.notes.formula.NativeFormulaValidator
import com.example.notesapp.data.notes.mapper.NoteContentJsonCodec
import com.example.notesapp.domain.notes.ItemChangeBus
import com.example.notesapp.domain.notes.editor.BlockEngines
import com.example.notesapp.domain.notes.editor.EditorContentAccess
import com.example.notesapp.domain.notes.editor.EditorNote
import com.example.notesapp.domain.notes.editor.NoteParagraph
import com.example.notesapp.domain.notes.editor.bookmark.FakePageDetailsLookup
import com.example.notesapp.domain.notes.editor.diagram.FakeDiagramFiles
import com.example.notesapp.domain.notes.editor.diagram.FakeDiagramRenderer
import com.example.notesapp.domain.notes.editor.highlight.FakeCodeHighlighter
import com.example.notesapp.domain.notes.editor.richtext.CodeRange
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.domain.notes.editor.richtext.TextSelection
import com.example.notesapp.domain.notes.editor.richtext.parts
import com.example.notesapp.domain.notes.repository.EditorNoteRepository
import com.example.notesapp.domain.notes.repository.RemoteNote
import com.example.notesapp.domain.notes.repository.RemoteRead
import com.example.notesapp.domain.notes.repository.RemoteWrite
import com.example.notesapp.domain.notes.usecase.LoadEditorNoteUseCase
import com.example.notesapp.domain.notes.usecase.NoteSyncUseCase
import com.example.notesapp.moveTo
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private const val ID = "note"

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class EditorViewModelCodeTest {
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

    private fun open(access: EditorContentAccess = EditorContentAccess.EDITABLE): EditorViewModel {
        coEvery { repository.load(ID, 1) } returns
            EditorNote(ID, "Plan", "One", access, version = 1, paragraphs = listOf(NoteParagraph("p1", "One")))
        return EditorViewModel(
            EditorInitialNote(ID, access = EditorAccess.EDITABLE, isNew = false),
            store.bound(FakeDraftAccount()),
            LoadEditorNoteUseCase(repository),
            NoteSyncUseCase(remote, NoteContentJsonCodec(), ItemChangeBus()),
            NativeFormulaValidator,
            BlockEngines(FakeCodeHighlighter(), FakeDiagramRenderer(), FakeDiagramFiles(), FakePageDetailsLookup())
        )
    }

    private fun withCode(model: EditorViewModel): String {
        model.moveTo(TextSelection.cursor(3))
        model.codeActions.insert(false)
        return model.state.value.body.codes.single().id
    }

    // code-blocks#AC-037
    @Test
    fun theCodeTileAddsABlockThatTakesTheCursorAsOneHistoryStep() {
        val model = open()
        model.checklistActions.showPanel(true)

        val id = withCode(model)

        val state = model.state.value
        assertEquals("One\n", state.body.text)
        assertEquals(TextSelection.cursor(4), state.selection)
        assertFalse(state.blocksPanelShown)
        assertFalse(state.textToolsEnabled)
        assertEquals(FocusRequest(id, openKeyboard = true), state.focusRequest)
        assertEquals(id, store.records.getValue(ID).style.codes.single().id)
        model.replayHistory(false)
        assertEquals("One", model.state.value.body.text)
        assertTrue(model.state.value.body.codes.isEmpty())
    }

    // code-blocks#AC-006 code-blocks#AC-007
    @Test
    fun aPartsFieldChangesOnlyItsOwnText() {
        val model = open()
        val id = withCode(model)

        model.codeActions.partChanged(id, "a\n\n", TextSelection.cursor(3), false)

        assertEquals("One\na\n\n", model.state.value.body.text)
        assertEquals(TextSelection.cursor(7), model.state.value.selection)
        val code = model.state.value.body.codes.single()
        assertEquals(4 to 7, code.start to code.end)
        model.codeActions.partChanged("text:head", "Once", TextSelection.cursor(4), false)
        assertEquals("Once\na\n\n", model.state.value.body.text)
        assertEquals(TextSelection.cursor(4), model.state.value.selection)
        assertTrue(model.state.value.textToolsEnabled)
    }

    // code-blocks#AC-016
    @Test
    fun theSpaceBelowABlockStartsATextLine() {
        val model = open()
        val id = withCode(model)

        model.codeActions.startBodyLine(id, above = false)

        assertEquals("One\n\n", model.state.value.body.text)
        assertEquals(TextSelection.cursor(5), model.state.value.selection)
        assertEquals(3, model.state.value.body.parts.size)
    }

    // code-blocks#AC-005
    @Test
    fun deletingABlockLeavesTheTextAndCanBeUndone() {
        val model = open()
        val id = withCode(model)
        model.codeActions.showOptions(id)

        model.codeActions.remove(id)

        assertNull(model.state.value.codeSheet)
        assertEquals("One", model.state.value.body.text)
        assertTrue(model.state.value.body.codes.isEmpty())
        model.replayHistory(false)
        assertEquals(id, model.state.value.body.codes.single().id)
    }

    // code-blocks#AC-004 code-blocks#AC-048
    @Test
    fun aCopiedCardSaysSoForAMoment() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val model = open()
        advance()

        model.codeActions.copied("a")
        assertEquals("a", model.state.value.copiedBlock)
        advanceTimeBy(1_999)
        assertEquals("a", model.state.value.copiedBlock)
        advanceTimeBy(2)
        assertNull(model.state.value.copiedBlock)
    }

    // code-blocks#AC-027
    @Test
    fun aReadOnlyNoteTakesNoCodeChange() {
        val model = open(EditorContentAccess.READ_ONLY)

        model.codeActions.insert(false)

        assertTrue(model.state.value.body.codes.isEmpty())
        assertEquals("One", model.state.value.body.text)
    }

    // code-blocks#AC-024
    @Test
    fun aCodeOnlyChangeIsSavedLikeATextChangeAndShowsTheSameStates() {
        remote.onSave = { remote.saved(it, checkNotNull(it.expectedVersion) + 1) }
        val model = open()
        val id = withCode(model)
        val saves = remote.saves.size

        model.codeActions.partChanged(id, "a", TextSelection.cursor(1), false)

        assertEquals(saves + 1, remote.saves.size)
        assertTrue(remote.saves.last().content.contains("\"code\""))
        assertFalse(model.state.value.saveError)
        assertTrue(model.state.value.synced)
    }

    // code-blocks#AC-024
    @Test
    fun aFailedSaveOfACodeOnlyChangeShowsAnErrorAndRetrySendsTheCode() {
        remote.onSave = { remote.saved(it, checkNotNull(it.expectedVersion) + 1) }
        val model = open()
        val id = withCode(model)
        val stored = remote.saves.last()
        val storedVersion = checkNotNull(stored.expectedVersion) + 1
        remote.onSave = { RemoteWrite.Unknown }

        model.codeActions.partChanged(id, "a", TextSelection.cursor(1), false)

        assertTrue(model.state.value.saveError)
        val failed = remote.saves.size

        remote.onSave = { remote.saved(it, checkNotNull(it.expectedVersion) + 1) }
        remote.onRead = { RemoteRead.Found(RemoteNote(stored.title, stored.content, storedVersion)) }
        model.retrySave()

        assertFalse(model.state.value.saveError)
        assertEquals(failed + 1, remote.saves.size)
        assertEquals(storedVersion, remote.saves.last().expectedVersion)
        assertTrue(remote.saves.last().content.contains("\"text\":\"a\""))
    }

    // code-blocks#AC-035
    @Test
    fun copyDraftPutsTheCodeOnTheClipboardAsPlainTextWithNoBlock() {
        val body = StyledText.of("Note\nval a = 1", emptyList(), codes = listOf(CodeRange("c1", 5, 14, "kotlin")))

        assertEquals("Plan\nNote\nval a = 1", ConflictUi(ConflictView.PROMPT, "Plan", body).copyText)
    }

    private fun TestScope.advance() = runCurrent()
}
