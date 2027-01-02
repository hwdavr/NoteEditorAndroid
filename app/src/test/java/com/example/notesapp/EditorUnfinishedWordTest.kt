package com.example.notesapp

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalTextInputService
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.input.CommitTextCommand
import androidx.compose.ui.text.input.EditCommand
import androidx.compose.ui.text.input.SetComposingTextCommand
import androidx.compose.ui.text.input.SetSelectionCommand
import androidx.compose.ui.text.input.TextInputService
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
import com.example.notesapp.domain.notes.editor.richtext.FormulaImage
import com.example.notesapp.domain.notes.repository.EditorNoteRepository
import com.example.notesapp.domain.notes.repository.RemoteWrite
import com.example.notesapp.domain.notes.usecase.LoadEditorNoteUseCase
import com.example.notesapp.domain.notes.usecase.NoteSyncUseCase
import com.example.notesapp.ui.editor.screen.EditorScreenContent
import com.example.notesapp.ui.editor.viewmodel.EditorAccess
import com.example.notesapp.ui.editor.viewmodel.EditorInitialNote
import com.example.notesapp.ui.editor.viewmodel.EditorViewModel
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

private const val ID = "note"

// The screen and its view model together: what the toolbar does while the keyboard's word is unfinished.
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditorUnfinishedWordTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    private val store = InMemoryDraftStore()
    private val keyboard = RecordingInput()
    private lateinit var model: EditorViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val remote = ScriptedSyncRepository()
        remote.onSave = { RemoteWrite.Unknown }
        val repository = mockk<EditorNoteRepository>()
        coEvery { repository.load(ID, 1) } returns EditorNote(
            ID,
            "Plan",
            "Saved",
            EditorContentAccess.EDITABLE,
            version = 1,
            paragraphs = listOf(NoteParagraph("p1", "Saved"))
        )
        model = EditorViewModel(
            EditorInitialNote(ID, access = EditorAccess.EDITABLE, isNew = false),
            store.bound(FakeDraftAccount()),
            LoadEditorNoteUseCase(repository),
            NoteSyncUseCase(remote, NoteContentJsonCodec(), ItemChangeBus()),
            NativeFormulaValidator,
            BlockEngines(FakeCodeHighlighter(), FakeDiagramRenderer(), FakeDiagramFiles(), FakePageDetailsLookup())
        )
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    // note-editor#AC-005
    @Test
    fun aFormulaInsertedMidWordComesAfterTheWord() {
        show()
        compose.runOnUiThread { model.setFormatRowOpen(true) }
        typeUnfinished(at = 5, word = "word")

        compose.onNodeWithTag("editor_format_formula").performClick()
        compose.waitForIdle()
        compose.runOnUiThread { model.formulaActions.sourceChanged("x^2") }
        compose.waitUntil(5_000) { model.state.value.formulaSheet?.validation?.name == "VALID" }
        compose.runOnUiThread { model.formulaActions.confirm() }
        compose.waitForIdle()

        assertEquals("Savedword\uFFFC", model.state.value.body.text)
    }

    // note-editor#AC-009 note-editor#AC-053
    @Test
    fun undoMidWordRemovesTheWordAndRedoBringsItBack() {
        show()
        typeFirst()
        typeUnfinished(at = 11, word = "word")

        tapTool("editor_tool_undo")
        assertEquals("Saved first", model.state.value.body.text)

        tapTool("editor_tool_redo")
        assertEquals("Saved firstword", model.state.value.body.text)
        assertEquals("Saved firstword", store.records.getValue(ID).body)
    }

    // note-editor#AC-052
    @Test
    fun redoMidWordKeepsTheWordAndLeavesNothingToRedo() {
        show()
        typeFirst()
        tapTool("editor_tool_undo")
        typeUnfinished(at = 5, word = "word")

        tapTool("editor_tool_redo")

        assertEquals("Savedword", model.state.value.body.text)
        assertFalse(model.state.value.canRedo)
    }

    private fun show() {
        val image = FormulaImage(emptyList(), 40, 60, 40)
        compose.setContent {
            val state by model.state.collectAsState()
            CompositionLocalProvider(LocalTextInputService provides TextInputService(keyboard)) {
                EditorScreenContent(
                    state,
                    NO_OP.copy(
                        body = { text, selection -> model.bodyEdited(text, selection) },
                        history = model::replayHistory,
                        formulaOpen = model.formulaActions::open,
                        formulaRender = { _, _ -> image }
                    )
                )
            }
        }
        compose.onNodeWithTag("editor_body").performClick()
        compose.waitForIdle()
    }

    // A finished step to undo back to. Moving the cursor keeps it apart from the typing that follows.
    private fun typeFirst() {
        type(SetSelectionCommand(5, 5), CommitTextCommand(" first", 1))
        type(SetSelectionCommand(0, 0))
    }

    private fun typeUnfinished(at: Int, word: String) {
        type(SetSelectionCommand(at, at))
        type(SetComposingTextCommand(word, 1))
    }

    private fun type(vararg commands: EditCommand) {
        compose.runOnUiThread { checkNotNull(keyboard.type)(commands.toList()) }
        compose.waitForIdle()
    }

    // Undo and Redo sit at the end of the toolbar, past the edge of a narrow screen.
    private fun tapTool(tag: String) {
        compose.onNodeWithTag(tag).performScrollTo().performClick()
        compose.waitForIdle()
    }
}
