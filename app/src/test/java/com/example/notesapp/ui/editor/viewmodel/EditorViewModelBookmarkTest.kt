package com.example.notesapp.ui.editor.viewmodel

import androidx.lifecycle.SavedStateHandle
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
import com.example.notesapp.domain.notes.editor.richtext.TextSelection
import com.example.notesapp.domain.notes.editor.richtext.parts
import com.example.notesapp.domain.notes.repository.EditorNoteRepository
import com.example.notesapp.domain.notes.repository.RemoteWrite
import com.example.notesapp.domain.notes.usecase.LoadEditorNoteUseCase
import com.example.notesapp.domain.notes.usecase.NoteSyncUseCase
import com.example.notesapp.moveTo
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private const val ID = "note"
private const val SITE = "https://example.com/guide"

// TC-US-1-02: bookmarks in the editor's state.
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class EditorViewModelBookmarkTest {
    private val store = InMemoryDraftStore()
    private val remote = ScriptedSyncRepository()
    private val repository = mockk<EditorNoteRepository>()
    private val saved = SavedStateHandle()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        // Saves stay unanswered for good, so the draft keeps every change for the assertions.
        remote.onSave = { RemoteWrite.Unknown }
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun open(access: EditorContentAccess = EditorContentAccess.EDITABLE): EditorViewModel {
        coEvery { repository.load(ID, 1) } returns EditorNote(
            ID,
            "Plan",
            "One\nTwo",
            access,
            version = 1,
            paragraphs = listOf(NoteParagraph("p1", "One"), NoteParagraph("p2", "Two"))
        )
        return EditorViewModel(
            EditorInitialNote(ID, access = EditorAccess.EDITABLE, isNew = false),
            store.bound(FakeDraftAccount()),
            LoadEditorNoteUseCase(repository),
            NoteSyncUseCase(remote, NoteContentJsonCodec(), ItemChangeBus()),
            NativeFormulaValidator,
            BlockEngines(FakeCodeHighlighter(), FakeDiagramRenderer(), FakeDiagramFiles(), FakePageDetailsLookup()),
            saved
        )
    }

    private fun EditorViewModel.add(address: String, bodyFocused: Boolean = true) {
        bookmarkActions.add(bodyFocused)
        bookmarkActions.draftChanged(address)
        bookmarkActions.save()
    }

    private val EditorViewModel.text get() = state.value.body.text
    private val EditorViewModel.bookmarks: List<CodeRange>
        get() = state.value.body.codes.filter { it.bookmark != null }

    // web-bookmarks#AC-005
    @Test
    fun aNewBookmarkFollowsTheLineThatHadTheCursor() {
        val model = open()
        model.moveTo(TextSelection.cursor(1))

        model.add("  $SITE ")

        assertEquals("One\n$SITE\nTwo", model.text)
        assertEquals("example.com", model.bookmarks.single().bookmark?.title)
        assertNull(model.state.value.bookmarkSession)
        assertEquals(model.bookmarks.single().id, store.records.getValue(ID).style.codes.single().id)
    }

    // web-bookmarks#AC-006
    @Test
    fun aBookmarkAddedWithNothingFocusedGoesToTheEnd() {
        val model = open()

        model.add(SITE, bodyFocused = false)

        assertEquals("One\nTwo\n$SITE", model.text)
    }

    // web-bookmarks#AC-007 web-bookmarks#AC-020
    @Test
    fun editingChangesTheBookmarkInPlaceAsOneStepOfHistory() {
        val model = open()
        model.moveTo(TextSelection.cursor(1))
        model.add(SITE)
        val id = model.bookmarks.single().id

        model.bookmarkActions.showActions(id)
        model.bookmarkActions.edit(id)
        assertEquals(SITE, model.state.value.bookmarkSession?.draft)
        model.bookmarkActions.draftChanged("http://example.org")
        model.bookmarkActions.save()

        assertEquals("One\nhttp://example.org\nTwo", model.text)
        assertEquals(id, model.bookmarks.single().id)
        assertEquals("example.org", model.bookmarks.single().bookmark?.title)
        model.replayHistory(false)
        assertEquals("One\n$SITE\nTwo", model.text)
        assertEquals("example.com", model.bookmarks.single().bookmark?.title)
        model.replayHistory(true)
        assertEquals("One\nhttp://example.org\nTwo", model.text)

        // An unchanged address is no step: one Undo still takes back the change before it.
        model.bookmarkActions.edit(id)
        model.bookmarkActions.save()
        model.replayHistory(false)
        assertEquals("One\n$SITE\nTwo", model.text)
    }

    // web-bookmarks#AC-012 web-bookmarks#AC-020
    @Test
    fun deletingAsksFirstAndIsOneStepOfHistory() {
        val model = open()
        model.moveTo(TextSelection.cursor(1))
        model.add(SITE)
        val id = model.bookmarks.single().id

        model.bookmarkActions.requestDelete(id)
        assertEquals(BookmarkPrompt.ConfirmDelete(id), model.state.value.bookmarkPrompt)
        model.bookmarkActions.dismissPrompt()
        assertEquals("One\n$SITE\nTwo", model.text)

        model.bookmarkActions.requestDelete(id)
        model.bookmarkActions.confirmDelete()
        assertEquals("One\nTwo", model.text)
        assertTrue(model.bookmarks.isEmpty())
        model.replayHistory(false)
        assertEquals("One\n$SITE\nTwo", model.text)
        assertEquals(id, model.bookmarks.single().id)
        model.replayHistory(true)
        assertEquals("One\nTwo", model.text)
    }

    // web-bookmarks#AC-026
    @Test
    fun typingAndDeletingBesideABookmarkLeaveIt() {
        val model = open()
        model.moveTo(TextSelection.cursor(1))
        model.add(SITE)
        val (above, below) = model.state.value.body.parts.filter { it.code == null }.map { it.id }

        // Everything a text field beside the card can do: replace its text, and delete across its edges.
        model.codeActions.partChanged(above, "Replaced", TextSelection.cursor(8), false)
        model.codeActions.deleteForwardAtEnd(above)
        model.codeActions.partChanged(below, "Pasted", TextSelection.cursor(6), true)
        model.codeActions.partSelected(below, TextSelection.cursor(0))
        model.codeActions.backspaceAtStart(below)

        assertEquals("Replaced\n$SITE\nPasted", model.text)
        assertEquals(1, model.bookmarks.size)
    }

    // web-bookmarks#AC-009
    @Test
    fun aReadOnlyNoteIsNeverChanged() {
        val model = open(EditorContentAccess.READ_ONLY)

        model.add(SITE)
        model.bookmarkActions.requestDelete("p1")
        model.bookmarkActions.confirmDelete()

        assertEquals("One\nTwo", model.text)
        assertNull(model.state.value.bookmarkSession)
        assertTrue(store.records.isEmpty())
    }

    // web-bookmarks#AC-008 web-bookmarks#AC-018
    @Test
    fun anUnfinishedAddressSurvivesRecreationUntilItIsCancelled() {
        val first = open()
        first.bookmarkActions.add(false)
        first.bookmarkActions.draftChanged("https://exa")

        val recreated = open()

        assertEquals("https://exa", recreated.state.value.bookmarkSession?.draft)
        assertEquals("One\nTwo", recreated.text)
        assertTrue(store.records.isEmpty())
        recreated.bookmarkActions.cancel()
        assertNull(open().state.value.bookmarkSession)
    }

    // web-bookmarks#AC-010 web-bookmarks#AC-011
    @Test
    fun aTapHandsTheSavedAddressToTheBrowserAndAFailureKeepsTheBookmark() = runBlocking {
        val model = open()
        model.add(SITE, bodyFocused = false)
        val id = model.bookmarks.single().id

        model.bookmarkActions.open(id)
        assertEquals(SITE, withTimeoutOrNull(1_000) { model.bookmarkActions.opened.first() })
        model.bookmarkActions.openFailed()

        assertEquals(BookmarkPrompt.BrowserError, model.state.value.bookmarkPrompt)
        assertEquals(id, model.bookmarks.single().id)
    }
}
