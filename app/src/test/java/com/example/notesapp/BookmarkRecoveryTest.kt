package com.example.notesapp

import com.example.notesapp.data.notes.local.editor.DraftRecordJson
import com.example.notesapp.data.notes.mapper.NoteContentJsonCodec
import com.example.notesapp.domain.notes.ItemChangeBus
import com.example.notesapp.domain.notes.editor.DraftSync
import com.example.notesapp.domain.notes.editor.NoteParagraph
import com.example.notesapp.domain.notes.editor.bookmark.BookmarkDetails
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.domain.notes.editor.richtext.insertBookmark
import com.example.notesapp.domain.notes.editor.styledBody
import com.example.notesapp.domain.notes.repository.RemoteNote
import com.example.notesapp.domain.notes.repository.RemoteRead
import com.example.notesapp.domain.notes.repository.RemoteWrite
import com.example.notesapp.domain.notes.usecase.NoteSyncUseCase
import com.example.notesapp.domain.notes.usecase.SyncOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private const val ID = "note"
private const val SITE = "https://example.com/guide"

// TC-US-1-04: a committed bookmark edit in the local draft, over restarts, failed saves and conflicts.
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class BookmarkRecoveryTest {
    private val store = InMemoryDraftStore()
    private val drafts = store.bound(FakeDraftAccount())
    private val remote = ScriptedSyncRepository()
    private val syncer = NoteSyncUseCase(remote, NoteContentJsonCodec(), ItemChangeBus())
    private val loaded = DraftSync(1, listOf(NoteParagraph("p1", "Saved body")), dirty = false)
    private val edited = StyledText.plain("Saved body")
        .insertBookmark(0, "b1", SITE, BookmarkDetails("Guide", "A short guide")).text

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun bookmarks(body: StyledText) = body.codes.map {
        listOf(it.id, body.text.substring(it.start, it.end), it.bookmark?.title, it.bookmark?.description)
    }

    private val expected = listOf(listOf("b1", SITE, "Guide", "A short guide"))

    // web-bookmarks#AC-021
    @Test
    fun aDraftReadBackAfterARestartKeepsTheBookmarkAndItsSurroundings() = runBlocking {
        syncer.write(drafts, ID, "Plan", edited, loaded)

        val restored = DraftRecordJson.decode(DraftRecordJson.encode(store.records.getValue(ID)))

        assertEquals("Saved body\n$SITE", restored.body)
        assertEquals(expected, bookmarks(restored.styledBody))
    }

    // web-bookmarks#AC-022
    @Test
    fun anUnknownSaveIsKeptPendingAndSentAgainWithoutASecondBlock() = runBlocking {
        remote.onSave = { RemoteWrite.Unknown }
        syncer.write(drafts, ID, "Plan", edited, loaded)

        assertEquals(SyncOutcome.Failed, syncer.sync(drafts, ID).await())
        val pending = DraftRecordJson.decode(DraftRecordJson.encode(store.records.getValue(ID)))
        assertEquals(expected, bookmarks(pending.styledBody))
        assertTrue(pending.sync.pending != null)

        remote.onRead = { RemoteRead.Found(RemoteNote("Plan", "Saved body", 1)) }
        remote.onSave = { remote.saved(it, 2) }
        syncer.sync(drafts, ID).await()

        assertEquals(remote.saves[0], remote.saves[1])
        assertEquals(1, Regex("\"web_bookmark\"").findAll(remote.saves[1].content).count())
        assertTrue(store.records.isEmpty())
    }

    // web-bookmarks#AC-023
    @Test
    fun aConflictingDraftKeepsItsBookmarkAndTheSavedVersionStays() = runBlocking {
        remote.onSave = { RemoteWrite.Conflict }
        syncer.write(drafts, ID, "Plan", edited, loaded)
        assertEquals(SyncOutcome.Conflict, syncer.sync(drafts, ID).await())

        val latest = RemoteNote("Theirs", "Their body", 5)
        val kept = checkNotNull(syncer.editLatest(drafts, ID, "Theirs", StyledText.plain("Their body"), latest))

        assertEquals(expected, bookmarks(kept.styledBody))
        val stored = DraftRecordJson.decode(DraftRecordJson.encode(store.records.getValue(ID)))
        assertEquals("Their body", stored.body)
        assertEquals(expected, bookmarks(checkNotNull(stored.sync.kept).styledBody))
    }
}
