package com.example.notesapp.ui.editor.viewmodel

import androidx.lifecycle.SavedStateHandle
import com.example.notesapp.FakeDraftAccount
import com.example.notesapp.InMemoryDraftStore
import com.example.notesapp.ScriptedSyncRepository
import com.example.notesapp.bound
import com.example.notesapp.data.notes.formula.NativeFormulaValidator
import com.example.notesapp.data.notes.mapper.NoteContentJsonCodec
import com.example.notesapp.data.notes.page.readPageHead
import com.example.notesapp.domain.notes.ItemChangeBus
import com.example.notesapp.domain.notes.editor.BlockEngines
import com.example.notesapp.domain.notes.editor.DraftAccountIdentity
import com.example.notesapp.domain.notes.editor.EditorContentAccess
import com.example.notesapp.domain.notes.editor.EditorNote
import com.example.notesapp.domain.notes.editor.NoteParagraph
import com.example.notesapp.domain.notes.editor.bookmark.FakePageDetailsLookup
import com.example.notesapp.domain.notes.editor.bookmark.PAGE_DEADLINE_MILLIS
import com.example.notesapp.domain.notes.editor.bookmark.PageDetails
import com.example.notesapp.domain.notes.editor.diagram.FakeDiagramFiles
import com.example.notesapp.domain.notes.editor.diagram.FakeDiagramRenderer
import com.example.notesapp.domain.notes.editor.highlight.FakeCodeHighlighter
import com.example.notesapp.domain.notes.editor.richtext.CodeRange
import com.example.notesapp.domain.notes.repository.EditorNoteRepository
import com.example.notesapp.domain.notes.repository.RemoteWrite
import com.example.notesapp.domain.notes.usecase.LoadEditorNoteUseCase
import com.example.notesapp.domain.notes.usecase.NoteSyncUseCase
import com.example.notesapp.sharedScenario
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private const val ID = "note"
private const val SITE = "https://example.com/guide"
private val FOUND = PageDetails("Field notes", "A short guide")

// A bookmark's page lookup in the editor's state, on virtual time.
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class EditorViewModelBookmarkLookupTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val store = InMemoryDraftStore()
    private val remote = ScriptedSyncRepository()
    private val repository = mockk<EditorNoteRepository>()
    private val account = FakeDraftAccount()
    private val pages = FakePageDetailsLookup()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        remote.onSave = { RemoteWrite.Unknown }
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun open(): EditorViewModel {
        coEvery { repository.load(ID, 1) } returns EditorNote(
            ID,
            "Plan",
            "One",
            EditorContentAccess.EDITABLE,
            version = 1,
            paragraphs = listOf(NoteParagraph("p1", "One"))
        )
        return EditorViewModel(
            EditorInitialNote(ID, access = EditorAccess.EDITABLE, isNew = false),
            store.bound(account),
            LoadEditorNoteUseCase(repository),
            NoteSyncUseCase(remote, NoteContentJsonCodec(), ItemChangeBus()),
            NativeFormulaValidator,
            BlockEngines(FakeCodeHighlighter(), FakeDiagramRenderer(), FakeDiagramFiles(), pages),
            SavedStateHandle()
        )
    }

    private fun EditorViewModel.add(address: String) {
        bookmarkActions.add(bodyFocused = false)
        bookmarkActions.draftChanged(address)
        bookmarkActions.save()
    }

    private val EditorViewModel.bookmarks: List<CodeRange>
        get() = state.value.body.codes.filter { it.bookmark != null }

    private fun CodeRange.details() = checkNotNull(bookmark).let { it.title to it.description }

    private fun advance(millis: Long) {
        dispatcher.scheduler.advanceTimeBy(millis)
        dispatcher.scheduler.runCurrent()
    }

    private fun assertNothingAdded(model: EditorViewModel) {
        assertTrue(model.bookmarks.isEmpty())
        assertTrue(store.records[ID]?.style?.codes.orEmpty().isEmpty())
        assertFalse(model.state.value.canUndo)
    }

    // web-bookmarks#AC-003
    @Test
    fun aLookupThatFindsNothingUsableSavesTheBookmarkOnceUnderItsHost() {
        val cases = sharedScenario("web-bookmarks-page-details.json").getJSONArray("cases")
        val empty = (0 until cases.length()).map(cases::getJSONObject)
            .filter { it.isNull("title") && it.isNull("description") }
        assertTrue(empty.isNotEmpty())
        val outcomes = empty.map { readPageHead(it.getString("html")).details } + null

        outcomes.forEach { outcome ->
            store.records.clear()
            pages.found = outcome
            val model = open()

            model.add(SITE)

            assertEquals("example.com" to "", model.bookmarks.single().details())
            assertNull(model.state.value.bookmarkSession)
        }
    }

    // Details that were found go into the note with the address as entered.
    @Test
    fun detailsThatWereFoundAreSavedWithTheEnteredAddress() {
        pages.found = FOUND
        val model = open()

        model.add(SITE)

        assertEquals("Field notes" to "A short guide", model.bookmarks.single().details())
        assertEquals("One\n$SITE", model.state.value.body.text)
    }

    // web-bookmarks#AC-004
    @Test
    fun savingAnUnchangedAddressKeepsItsDetailsAndLooksNothingUp() {
        pages.found = FOUND
        val model = open()
        model.add(SITE)
        val id = model.bookmarks.single().id
        pages.found = PageDetails("Changed", null)

        model.bookmarkActions.edit(id)
        model.bookmarkActions.save()

        assertNull(model.state.value.bookmarkSession)
        assertEquals("Field notes" to "A short guide", model.bookmarks.single().details())
        assertEquals(listOf(SITE), pages.requested)
        // The one step of history is still the insertion.
        model.replayHistory(false)
        assertTrue(model.bookmarks.isEmpty())
        assertFalse(model.state.value.canUndo)
    }

    // web-bookmarks#AC-015
    @Test
    fun theWaitEndsAtThreeSecondsAndTheBookmarkIsSavedUnderItsHost() {
        pages.hold()
        val model = open()
        model.add(SITE)

        advance(PAGE_DEADLINE_MILLIS - 1)
        assertEquals(true, model.state.value.bookmarkSession?.lookingUp)
        assertTrue(model.bookmarks.isEmpty())

        advance(1)
        assertNull(model.state.value.bookmarkSession)
        assertEquals("example.com" to "", model.bookmarks.single().details())
    }

    // web-bookmarks#AC-017
    @Test
    fun aResultAfterTheDeadlineCancelOrSessionEndChangesNothing() {
        pages.hold()
        val late = open()
        late.add(SITE)
        advance(PAGE_DEADLINE_MILLIS)
        val kept = late.bookmarks.single().details()
        pages.answer(FOUND)
        assertEquals(kept, late.bookmarks.single().details())

        store.records.clear()
        pages.hold()
        val cancelled = open()
        cancelled.add(SITE)
        cancelled.bookmarkActions.cancel()
        pages.answer(FOUND)
        advance(PAGE_DEADLINE_MILLIS)
        assertNothingAdded(cancelled)
        assertNull(cancelled.state.value.bookmarkSession)

        pages.hold()
        val ended = open()
        ended.add(SITE)
        account.identityChanges.value = null
        pages.answer(FOUND)
        advance(PAGE_DEADLINE_MILLIS)
        assertTrue(ended.state.value.sessionEnded)
        assertNothingAdded(ended)
    }

    // web-bookmarks#AC-025
    @Test
    fun savingAgainWhileTheLookupIsOutStartsNothingMore() {
        pages.hold()
        val model = open()
        model.add(SITE)

        model.bookmarkActions.save()
        model.bookmarkActions.draftChanged("https://example.org/other")
        model.bookmarkActions.save()
        assertEquals(SITE, model.state.value.bookmarkSession?.draft)
        pages.answer(FOUND)

        assertEquals(listOf(SITE), pages.requested)
        assertEquals("Field notes" to "A short guide", model.bookmarks.single().details())
        model.replayHistory(false)
        assertNothingAdded(model)
    }

    // web-bookmarks#AC-032
    @Test
    fun losingEditAccessWhileTheLookupIsOutCommitsNothing() {
        val model = open()
        pages.hold()
        // A save of earlier typing that meets a newer version leaves the note waiting for recovery.
        var answer: RemoteWrite = RemoteWrite.Unknown
        remote.onSave = { answer }
        model.bookmarkActions.add(bodyFocused = false)
        model.bookmarkActions.draftChanged(SITE)
        model.bookmarkActions.save()
        answer = RemoteWrite.Conflict

        model.titleChanged("Plan B")
        pages.answer(FOUND)
        advance(PAGE_DEADLINE_MILLIS)

        assertFalse(model.state.value.formatEnabled)
        assertTrue(model.bookmarks.isEmpty())
        assertNull(model.state.value.bookmarkSession)
        assertTrue(store.records.values.all { it.style.codes.isEmpty() })
    }

    // web-bookmarks#AC-032
    @Test
    fun anotherAccountGetsNothingFromALookupStartedBeforeIt() {
        pages.hold()
        val model = open()
        model.add(SITE)

        account.identityChanges.value = DraftAccountIdentity("other", 2)
        pages.answer(FOUND)

        assertTrue(model.state.value.sessionEnded)
        assertNothingAdded(model)
    }
}
