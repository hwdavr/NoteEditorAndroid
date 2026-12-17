package com.example.notesapp

import com.example.notesapp.data.notes.local.DeviceIdStore
import com.example.notesapp.data.notes.remote.CreateNoteRequestDto
import com.example.notesapp.data.notes.remote.MutationResultDto
import com.example.notesapp.data.notes.remote.NoteItemDto
import com.example.notesapp.data.notes.remote.NotesService
import com.example.notesapp.data.notes.remote.SaveNoteRequestDto
import com.example.notesapp.data.notes.repository.DefaultNoteSyncRepository
import com.example.notesapp.domain.auth.repository.AccessSnapshot
import com.example.notesapp.domain.auth.repository.ProtectedRequestSession
import com.example.notesapp.domain.auth.repository.RenewalResult
import com.example.notesapp.domain.notes.editor.PendingSave
import com.example.notesapp.domain.notes.repository.RemoteRead
import com.example.notesapp.domain.notes.repository.RemoteWrite
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import javax.inject.Provider
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import retrofit2.HttpException
import retrofit2.Response

@RunWith(RobolectricTestRunner::class)
class DefaultNoteSyncRepositoryTest {
    private var access: AccessSnapshot? = AccessSnapshot(GENERATION, "token")
    private val session = object : ProtectedRequestSession {
        override fun currentAccess() = access

        override suspend fun renew(rejected: AccessSnapshot): RenewalResult {
            val renewed = AccessSnapshot(GENERATION, "renewed")
            access = renewed
            return RenewalResult.Renewed(renewed)
        }

        override suspend fun reject(rejected: AccessSnapshot) {
            access = null
        }
    }
    private val service = mockk<NotesService>()
    private val deviceIds = mockk<DeviceIdStore> { every { deviceId() } returns "device" }
    private val repository = DefaultNoteSyncRepository(Provider { service }, session, deviceIds)
    private val create = PendingSave(" Plan ", "Body", "content", emptyList(), expectedVersion = null, sortKey = "a0")
    private val save = PendingSave("Plan", "Body", "content", emptyList(), expectedVersion = 1)
    private val item = NoteItemDto("note", "Plan", type = "note", content = "content", version = 2, sortKey = "a0")

    @Test
    fun createSendsTheClientIdAndTrimmedTitle() = runBlocking {
        val expected = CreateNoteRequestDto(null, "Plan", "content", "a0", "device", "note")
        coEvery { service.createNote("Bearer token", expected) } returns item

        val result = repository.create(GENERATION, "note", create) as RemoteWrite.Saved

        assertEquals("Plan", result.note.title)
        assertEquals("content", result.note.content)
        assertEquals(2L, result.note.version)
    }

    @Test
    fun saveSendsTheExpectedVersionAndAcceptsOnlyAMergedAnswer() = runBlocking {
        val expected = SaveNoteRequestDto("Plan", "content", "device", 1)
        coEvery { service.saveNote("Bearer token", "note", expected) } returns MutationResultDto("merged", item)
        assertEquals(2L, (repository.save(GENERATION, "note", save) as RemoteWrite.Saved).note.version)

        coEvery { service.saveNote(any(), any(), any()) } returns MutationResultDto("conflict", item)
        assertEquals(RemoteWrite.Unknown, repository.save(GENERATION, "note", save))
    }

    @Test
    fun answerWithoutAVersionIsAnUnknownOutcome() = runBlocking {
        coEvery { service.createNote(any(), any()) } returns item.copy(version = null)

        assertEquals(RemoteWrite.Unknown, repository.create(GENERATION, "note", create))
    }

    @Test
    fun serviceStatusesAreClassified() = runBlocking {
        val expected = mapOf(
            409 to RemoteWrite.Conflict,
            400 to RemoteWrite.Rejected,
            403 to RemoteWrite.Rejected,
            404 to RemoteWrite.Rejected,
            500 to RemoteWrite.Unknown
        )
        expected.forEach { (status, outcome) ->
            coEvery { service.saveNote(any(), any(), any()) } throws failure(status)
            assertEquals("HTTP $status", outcome, repository.save(GENERATION, "note", save))
        }

        coEvery { service.saveNote(any(), any(), any()) } throws IOException("offline")
        assertEquals(RemoteWrite.Unknown, repository.save(GENERATION, "note", save))
    }

    @Test
    fun rejectedTokenIsRenewedAndTheWriteReplayed() = runBlocking {
        coEvery { service.createNote("Bearer token", any()) } throws failure(401)
        coEvery { service.createNote("Bearer renewed", any()) } returns item

        assertTrue(repository.create(GENERATION, "note", create) is RemoteWrite.Saved)

        coVerify(exactly = 1) { service.createNote("Bearer renewed", any()) }
    }

    @Test
    fun endedSessionSendsNothing() = runBlocking {
        access = null

        assertEquals(RemoteWrite.SessionEnded, repository.create(GENERATION, "note", create))
        assertEquals(RemoteWrite.SessionEnded, repository.save(GENERATION, "note", save))
        assertEquals(RemoteRead.SessionEnded, repository.read(GENERATION, "note"))
        assertNull(repository.nextRootSortKey(GENERATION))

        coVerify(exactly = 0) { service.createNote(any(), any()) }
        coVerify(exactly = 0) { service.listNotes(any(), any()) }
    }

    @Test
    fun readReturnsOnlyTheLiveNote() = runBlocking {
        coEvery { service.listNotes(any(), "note") } returns listOf(item)
        assertEquals(2L, (repository.read(GENERATION, "note") as RemoteRead.Found).note.version)
        assertEquals(RemoteRead.Failed, repository.read(GENERATION, "other"))

        coEvery { service.listNotes(any(), "note") } returns listOf(item.copy(deletedAt = "now"))
        assertEquals(RemoteRead.Failed, repository.read(GENERATION, "note"))

        coEvery { service.listNotes(any(), "note") } throws IOException("offline")
        assertEquals(RemoteRead.Failed, repository.read(GENERATION, "note"))
    }

    @Test
    fun sortKeyFollowsEveryTopLevelItem() = runBlocking {
        coEvery { service.listNotes(any(), null) } returns listOf(
            item,
            item.copy(id = "second", sortKey = "a00"),
            item.copy(id = "nested", parentId = "folder", sortKey = "z")
        )
        assertEquals("a000", repository.nextRootSortKey(GENERATION))

        coEvery { service.listNotes(any(), null) } throws IOException("offline")
        assertNull(repository.nextRootSortKey(GENERATION))
    }

    private fun failure(status: Int) = HttpException(Response.error<Any>(status, "".toResponseBody(null)))

    private companion object {
        const val GENERATION = 7L
    }
}
