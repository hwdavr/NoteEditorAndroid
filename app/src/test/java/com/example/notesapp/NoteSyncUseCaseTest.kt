package com.example.notesapp

import com.example.notesapp.data.notes.mapper.NoteContentJsonCodec
import com.example.notesapp.domain.notes.ItemChangeBus
import com.example.notesapp.domain.notes.ItemsChanged
import com.example.notesapp.domain.notes.editor.BodyStyle
import com.example.notesapp.domain.notes.editor.DraftFailure
import com.example.notesapp.domain.notes.editor.DraftStoreException
import com.example.notesapp.domain.notes.editor.DraftSync
import com.example.notesapp.domain.notes.editor.EditorDraft
import com.example.notesapp.domain.notes.editor.KeptDraft
import com.example.notesapp.domain.notes.editor.NoteParagraph
import com.example.notesapp.domain.notes.editor.PendingSave
import com.example.notesapp.domain.notes.editor.richtext.FormulaElement
import com.example.notesapp.domain.notes.editor.richtext.Mark
import com.example.notesapp.domain.notes.editor.richtext.MarkSet
import com.example.notesapp.domain.notes.editor.richtext.MarkSpan
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.domain.notes.editor.richtext.TextSelection
import com.example.notesapp.domain.notes.editor.styledBody
import com.example.notesapp.domain.notes.editor.toStyledText
import com.example.notesapp.domain.notes.repository.RemoteNote
import com.example.notesapp.domain.notes.repository.RemoteRead
import com.example.notesapp.domain.notes.repository.RemoteWrite
import com.example.notesapp.domain.notes.usecase.NoteSyncUseCase
import com.example.notesapp.domain.notes.usecase.SyncOutcome
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class NoteSyncUseCaseTest {
    private val account = FakeDraftAccount()
    private val store = InMemoryDraftStore()
    private val drafts = store.bound(account)
    private val remote = ScriptedSyncRepository()
    private val bus = ItemChangeBus()
    private val syncer = NoteSyncUseCase(remote, NoteContentJsonCodec(), bus)
    private val loaded = DraftSync(1, listOf(NoteParagraph("p1", "Saved body")), dirty = false)

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun blankNewNoteIsNeverStoredOrSent() = runBlocking {
        assertFalse(syncer.write(drafts, ID, "", StyledText.plain(" "), DraftSync()))
        assertTrue(syncer.write(drafts, ID, "Typed", StyledText.plain(""), DraftSync()))
        assertFalse(syncer.write(drafts, ID, "", StyledText.plain(""), DraftSync()))

        assertTrue(store.records.isEmpty())
        assertEquals(SyncOutcome.Saved(null), syncer.sync(drafts, ID).await())
        assertTrue(remote.creates.isEmpty())
    }

    @Test
    fun newNoteIsCreatedOnceAndItsDraftRemoved() = runBlocking {
        val changes = async(start = CoroutineStart.UNDISPATCHED) { bus.changes.first() }
        syncer.write(drafts, ID, "Plan", StyledText.plain("First\nSecond"), DraftSync())

        val outcome = syncer.sync(drafts, ID).await() as SyncOutcome.Saved

        assertEquals(1L, outcome.sync?.baseVersion)
        assertEquals("a0", remote.creates.single().sortKey)
        assertEquals(listOf("First", "Second"), syncer.paragraphs(remote.creates.single().content)?.map { it.text })
        assertTrue(store.records.isEmpty())
        assertEquals(ItemsChanged(), changes.await())
        assertEquals(outcome, syncer.sync(drafts, ID).await())
    }

    @Test
    fun blankTitleStaysAPendingLocalDraft() = runBlocking {
        syncer.write(drafts, ID, " ", StyledText.plain("Body only"), DraftSync())

        assertEquals(SyncOutcome.Held, syncer.sync(drafts, ID).await())

        assertTrue(remote.creates.isEmpty())
        assertEquals("Body only", store.records.getValue(ID).body)
        assertTrue(store.records.getValue(ID).sync.dirty)
    }

    @Test
    fun missingSortKeyFailsAndKeepsTheDraft() = runBlocking {
        remote.sortKey = null
        syncer.write(drafts, ID, "Plan", StyledText.plain(""), DraftSync())

        assertEquals(SyncOutcome.Failed, syncer.sync(drafts, ID).await())

        assertTrue(remote.creates.isEmpty())
        assertNull(store.records.getValue(ID).sync.pending)
    }

    @Test
    fun createWithUnknownOutcomeReplaysTheIdenticalRequest() = runBlocking {
        remote.onCreate = { RemoteWrite.Unknown }
        syncer.write(drafts, ID, "Plan", StyledText.plain("Body"), DraftSync())
        assertEquals(SyncOutcome.Failed, syncer.sync(drafts, ID).await())

        remote.sortKey = "b0"
        remote.onCreate = { remote.saved(it, 1) }
        syncer.sync(drafts, ID).await()

        assertEquals(2, remote.creates.size)
        assertEquals(remote.creates[0], remote.creates[1])
        assertEquals(0, remote.reads)
        assertTrue(store.records.isEmpty())
    }

    @Test
    fun editDuringSaveIsKeptAndSentNext() = runBlocking {
        val first = CompletableDeferred<RemoteWrite>()
        remote.onSave = { if (remote.saves.size == 1) first.await() else remote.saved(it, 3) }
        syncer.write(drafts, ID, "Plan", StyledText.plain("One"), loaded)
        val running = syncer.sync(drafts, ID)

        syncer.write(drafts, ID, "Plan", StyledText.plain("One\nTwo"), loaded)
        first.complete(remote.saved(remote.saves.single(), 2))
        val outcome = running.await() as SyncOutcome.Saved

        assertEquals(listOf(1L, 2L), remote.saves.map { it.expectedVersion })
        assertEquals("One\nTwo", remote.saves[1].body)
        assertEquals(3L, outcome.sync?.baseVersion)
        assertTrue(store.records.isEmpty())
    }

    @Test
    fun savesKeepTheIdentityOfRemainingParagraphs() = runBlocking {
        syncer.write(drafts, ID, "Plan", StyledText.plain("Saved body\nAdded"), loaded)

        syncer.sync(drafts, ID).await()

        val sent = syncer.paragraphs(remote.saves.single().content).orEmpty()
        assertEquals("p1", sent[0].id)
        assertEquals("Added", sent[1].text)
    }

    @Test
    fun resumedSaveAlreadyStoredIsAcknowledgedWithoutResending() = runBlocking {
        val request = interruptedSave()
        remote.onRead = { RemoteRead.Found(RemoteNote("Plan", request.content, 2)) }

        val outcome = syncer.sync(drafts, ID).await() as SyncOutcome.Saved

        assertEquals(2L, outcome.sync?.baseVersion)
        assertEquals(1, remote.saves.size)
        assertTrue(store.records.isEmpty())
    }

    @Test
    fun resumedSaveNotYetStoredIsSentAgain() = runBlocking {
        interruptedSave()
        remote.onRead = { RemoteRead.Found(RemoteNote("Plan", "Saved body", 1)) }
        remote.onSave = { remote.saved(it, 2) }

        syncer.sync(drafts, ID).await()

        assertEquals(2, remote.saves.size)
        assertEquals(remote.saves[0], remote.saves[1])
        assertTrue(store.records.isEmpty())
    }

    @Test
    fun resumedSaveOverANewerVersionConflictsAndKeepsTheDraft() = runBlocking {
        interruptedSave()
        remote.onRead = { RemoteRead.Found(RemoteNote("Theirs", "Their body", 5)) }

        assertEquals(SyncOutcome.Conflict, syncer.sync(drafts, ID).await())
        assertEquals(SyncOutcome.Conflict, syncer.sync(drafts, ID).await())

        val draft = store.records.getValue(ID)
        assertEquals("Edited", draft.body)
        assertTrue(draft.sync.conflict)
        assertNull(draft.sync.pending)
        assertEquals(1, remote.saves.size)
    }

    @Test
    fun resumedSaveThatCannotBeComparedIsNotResent() = runBlocking {
        interruptedSave()

        assertEquals(SyncOutcome.Failed, syncer.sync(drafts, ID).await())
        remote.onRead = { RemoteRead.SessionEnded }
        assertEquals(SyncOutcome.SessionEnded, syncer.sync(drafts, ID).await())

        assertEquals(1, remote.saves.size)
        assertTrue(store.records.getValue(ID).sync.pending != null)
    }

    @Test
    fun refusedSaveDropsTheRequestButKeepsTheText() = runBlocking {
        remote.onSave = { RemoteWrite.Rejected }
        syncer.write(drafts, ID, "Plan", StyledText.plain("Edited"), loaded)

        assertEquals(SyncOutcome.Failed, syncer.sync(drafts, ID).await())

        assertNull(store.records.getValue(ID).sync.pending)
        assertEquals("Edited", store.records.getValue(ID).body)
    }

    @Test
    fun endedSessionIsReportedForWritesAndStorage() = runBlocking {
        remote.onSave = { RemoteWrite.SessionEnded }
        syncer.write(drafts, ID, "Plan", StyledText.plain("Edited"), loaded)
        assertEquals(SyncOutcome.SessionEnded, syncer.sync(drafts, ID).await())

        store.loadFailure = DraftFailure.STORAGE
        assertEquals(SyncOutcome.Failed, syncer.sync(drafts, ID).await())

        account.identityChanges.value = null
        assertEquals(SyncOutcome.SessionEnded, syncer.sync(drafts, ID).await())
    }

    @Test
    fun latestVersionIsReadForTheBoundSession() = runBlocking {
        val note = RemoteNote("Theirs", "Their body", 5)
        remote.onRead = { RemoteRead.Found(note) }

        assertEquals(RemoteRead.Found(note), syncer.latest(drafts, ID))
    }

    @Test
    fun editingTheLatestVersionKeepsTheConflictingDraftUntilItIsSaved() = runBlocking {
        conflictedDraft("Mine")
        val latest = RemoteNote("Theirs", "Their body", 5)

        val kept = syncer.editLatest(drafts, ID, "Theirs", StyledText.plain("Their body and mine"), latest)

        assertEquals("Plan", kept?.title)
        assertEquals("Mine", kept?.body)
        assertFalse(store.records.getValue(ID).sync.conflict)

        syncer.sync(drafts, ID).await()

        assertEquals(5L, remote.saves.last().expectedVersion)
        assertEquals("Mine", store.history.single().body)
        assertTrue(store.records.isEmpty())
    }

    @Test
    fun aSecondConflictKeepsBothDraftBodies() = runBlocking {
        val earlier = KeptDraft("Plan", "First loss")
        store.records[ID] = EditorDraft("Plan", "Second loss", 1, DraftSync(1, conflict = true, kept = earlier))

        val kept = syncer.editLatest(
            drafts,
            ID,
            "Theirs",
            StyledText.plain("New"),
            RemoteNote("Theirs", "Their body", 5)
        )

        assertEquals("First loss\n\nSecond loss", kept?.body)
    }

    @Test
    fun anAlreadyKeptDraftSurvivesAnotherEditOfTheLatestVersion() = runBlocking {
        val earlier = KeptDraft("Plan", "First loss")
        store.records[ID] = EditorDraft("Theirs", "Edit", 1, DraftSync(5, kept = earlier))

        val kept = syncer.editLatest(
            drafts,
            ID,
            "Theirs",
            StyledText.plain("Edit 2"),
            RemoteNote("Theirs", "Their body", 5)
        )

        assertEquals("First loss", kept?.body)
    }

    @Test
    fun failureToMoveTheKeptDraftToHistoryLeavesTheRequestPending() = runBlocking {
        conflictedDraft("Mine")
        syncer.editLatest(drafts, ID, "Theirs", StyledText.plain("Merged"), RemoteNote("Theirs", "Their body", 5))
        store.archiveFailure = DraftFailure.STORAGE

        assertEquals(SyncOutcome.Failed, syncer.sync(drafts, ID).await())

        assertEquals("Mine", store.records.getValue(ID).sync.kept?.body)
        assertEquals("Merged", store.records.getValue(ID).sync.pending?.body)
    }

    // note-editor#AC-072
    @Test
    fun aFormattedDraftIsSentWithItsMarksAndTheParagraphsKeepTheirIds() = runBlocking {
        val body = StyledText.of("Saved body", listOf(MarkSpan(0, 5, MarkSet.of(Mark.BOLD))))

        syncer.write(drafts, ID, "Plan", body, loaded)
        syncer.sync(drafts, ID).await()

        val request = remote.saves.single()
        assertEquals(listOf("p1"), request.paragraphs.map { it.id })
        assertEquals(body.spans, request.paragraphs.single().spans)
        assertEquals(body.spans, request.style.marks)
        assertTrue(request.content.contains("\"marks\":[\"bold\"]"))
        assertTrue(store.records.isEmpty())
    }

    // note-editor#AC-072
    @Test
    fun aFormattingOnlyChangeMadeWhileSendingIsStillSentAfterwards() = runBlocking {
        val formatted = StyledText.of("Saved body", listOf(MarkSpan(0, 5, MarkSet.of(Mark.BOLD))))
        remote.onSave = {
            if (remote.saves.size == 1) syncer.write(drafts, ID, "Plan", formatted, loaded)
            remote.saved(it, checkNotNull(it.expectedVersion) + 1)
        }

        syncer.write(drafts, ID, "Plan", StyledText.plain("Saved body"), loaded)
        syncer.sync(drafts, ID).await()

        assertEquals(2, remote.saves.size)
        assertTrue(remote.saves.first().style.marks.isEmpty())
        assertEquals(formatted.spans, remote.saves.last().style.marks)
        assertTrue(store.records.isEmpty())
    }

    @Test
    fun writingDraftKeepsFormulaMetadataAndPayload() = runBlocking {
        val formula = FormulaElement(1, "x^2", "original payload")
        val body = StyledText.of("a\uFFFCb", emptyList(), listOf(formula))
        syncer.write(drafts, ID, "Plan", body, loaded)
        assertEquals(body, store.records.getValue(ID).styledBody)
    }

    @Test
    fun savedFormulaKeepsItsOriginalPayloadAndDoesNotSendThePlaceholder() = runBlocking {
        val payload = """{"type":"formula","source":"x^2","extra":12345678901234567890}"""
        val formula = FormulaElement(1, "x^2", payload)
        val body = StyledText.of("a\uFFFCb", emptyList(), listOf(formula))
        syncer.write(drafts, ID, "Plan", body, loaded)
        assertTrue(syncer.sync(drafts, ID).await() is SyncOutcome.Saved)
        assertTrue(remote.saves.single().content.contains(payload))
        assertFalse(remote.saves.single().content.contains("\uFFFC"))
    }

    // note-editor#AC-113
    @Test
    fun editingAroundAnUnavailableFormulaKeepsItsPayloadDuringSave() = runBlocking {
        val payload = """{"type":"formula","source":"a \\ll b","extra":12345678901234567890}"""
        val content = """{"version":1,"blocks":[{"id":"p1","type":"paragraph","children":[""" +
            """{"text":"Before "},$payload,{"text":" after"}],"checked":false}]}"""
        val document = checkNotNull(syncer.paragraphs(content))
        val original = document.toStyledText()
        val edited = original.applyEdit(
            TextSelection.cursor(0),
            "Revised " + original.text,
            TextSelection.cursor(8),
            null
        ).text
        syncer.write(drafts, ID, "Plan", edited, DraftSync(1, document))
        assertTrue(syncer.sync(drafts, ID).await() is SyncOutcome.Saved)
        val saved = remote.saves.single().content
        assertTrue(saved.contains(payload))
        assertEquals(edited, checkNotNull(syncer.paragraphs(saved)).toStyledText())
    }

    @Test
    fun malformedFormulaPayloadFailsSaveWithoutDiscardingTheDraft() = runBlocking {
        val formula = FormulaElement(1, "x^2", "not JSON")
        val body = StyledText.of("a\uFFFCb", emptyList(), listOf(formula))
        syncer.write(drafts, ID, "Plan", body, loaded)
        assertEquals(SyncOutcome.Failed, syncer.sync(drafts, ID).await())
        assertEquals(body, store.records.getValue(ID).styledBody)
        assertTrue(remote.saves.isEmpty())
    }

    @Test
    fun combiningConflictDraftsShiftsAndRetainsBothFormulas() = runBlocking {
        val first = FormulaElement(0, "x", "first")
        val second = FormulaElement(0, "y", "second")
        val earlier = KeptDraft("Plan", "\uFFFC", style = BodyStyle(formulas = listOf(first)))
        val sync = DraftSync(1, conflict = true, kept = earlier)
        store.records[ID] = EditorDraft("Plan", "\uFFFC", 1, sync, style = BodyStyle(formulas = listOf(second)))
        val kept = syncer.editLatest(drafts, ID, "Theirs", StyledText.plain("New"), RemoteNote("T", "New", 5))
        assertEquals(listOf(first, second.copy(offset = 3)), kept?.style?.formulas)
    }

    // note-editor#AC-079
    @Test
    fun keptDraftsKeepTheirOwnFormattingWhenTwoAreCombined() = runBlocking {
        val first = MarkSpan(0, 5, MarkSet.of(Mark.BOLD))
        val second = MarkSpan(0, 6, MarkSet.of(Mark.ITALIC))
        val earlier = KeptDraft("Plan", "First loss", style = BodyStyle(marks = listOf(first)))
        val sync = DraftSync(1, conflict = true, kept = earlier)
        store.records[ID] = EditorDraft("Plan", "Second loss", 1, sync, style = BodyStyle(marks = listOf(second)))

        val kept = syncer.editLatest(
            drafts,
            ID,
            "Theirs",
            StyledText.plain("New"),
            RemoteNote("Theirs", "Their body", 5)
        )

        assertEquals("First loss\n\nSecond loss", kept?.body)
        assertEquals(listOf(first, MarkSpan(12, 18, MarkSet.of(Mark.ITALIC))), kept?.style?.marks)
    }

    @Test
    fun discardRefusedForAStaleRecordIsReported() = runBlocking {
        store.records[ID] = EditorDraft("Typed", "", 1, DraftSync())
        store.writeFailure = DraftFailure.STORAGE

        val error = assertThrows(DraftStoreException::class.java) {
            runBlocking { syncer.write(drafts, ID, "", StyledText.plain(""), DraftSync()) }
        }

        assertEquals(DraftFailure.STORAGE, error.failure)
    }

    private fun conflictedDraft(body: String) {
        store.records[ID] = EditorDraft("Plan", body, 1, DraftSync(1, loaded.paragraphs, conflict = true))
    }

    private suspend fun interruptedSave(): PendingSave {
        remote.onSave = { RemoteWrite.Unknown }
        syncer.write(drafts, ID, "Plan", StyledText.plain("Edited"), loaded)
        assertEquals(SyncOutcome.Failed, syncer.sync(drafts, ID).await())
        return remote.saves.single()
    }

    private companion object {
        const val ID = "note"
    }
}
