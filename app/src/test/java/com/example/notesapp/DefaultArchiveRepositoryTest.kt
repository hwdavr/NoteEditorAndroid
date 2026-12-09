package com.example.notesapp

import com.example.notesapp.data.notes.local.DeviceIdStore
import com.example.notesapp.data.notes.remote.CreateFolderRequestDto
import com.example.notesapp.data.notes.remote.CreateNoteRequestDto
import com.example.notesapp.data.notes.remote.DeleteItemRequestDto
import com.example.notesapp.data.notes.remote.MutationResultDto
import com.example.notesapp.data.notes.remote.NoteItemDto
import com.example.notesapp.data.notes.remote.NotesService
import com.example.notesapp.data.notes.repository.DefaultArchiveRepository
import com.example.notesapp.domain.auth.repository.AccessSnapshot
import com.example.notesapp.domain.auth.repository.ProtectedRequestSession
import com.example.notesapp.domain.auth.repository.RenewalResult
import com.example.notesapp.domain.notes.model.ArchiveResult
import com.example.notesapp.domain.notes.model.NoteTitle
import com.squareup.moshi.JsonDataException
import com.squareup.moshi.JsonEncodingException
import java.io.IOException
import javax.inject.Provider
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import retrofit2.HttpException
import retrofit2.Response

// Branch coverage for Archive: the one archive request per call, merged-only success, failure without a local archive,
// one replay after renewal, and discarding an answer from a session that ended.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DefaultArchiveRepositoryTest {
    private class FakeSession(var access: AccessSnapshot?) : ProtectedRequestSession {
        var renewal: RenewalResult = RenewalResult.SignInRequired
        var renewCalls = 0
        val rejections = mutableListOf<AccessSnapshot>()

        override fun currentAccess(): AccessSnapshot? = access

        override suspend fun renew(rejected: AccessSnapshot): RenewalResult {
            renewCalls++
            return renewal
        }

        override suspend fun reject(rejected: AccessSnapshot) {
            rejections.add(rejected)
        }
    }

    // Each call pops the next scripted outcome; a Throwable outcome is thrown from the service.
    private class ScriptedService(private vararg val outcomes: Any) : NotesService {
        var calls = 0
        val tokens = mutableListOf<String>()
        val requests = mutableListOf<Pair<String, DeleteItemRequestDto>>()
        var beforeAnswer: () -> Unit = {}

        override suspend fun listAllItems(authorization: String, includeDeleted: Boolean): List<NoteItemDto> =
            throw UnsupportedOperationException("not used by this test")

        override suspend fun listNotes(authorization: String, type: String?): List<NoteItemDto> =
            throw UnsupportedOperationException("not used by Archive")

        override suspend fun createFolder(authorization: String, request: CreateFolderRequestDto): NoteItemDto =
            throw UnsupportedOperationException("not used by this test")

        override suspend fun createNote(authorization: String, request: CreateNoteRequestDto): NoteItemDto =
            throw UnsupportedOperationException("not used by this test")

        override suspend fun archiveItem(
            authorization: String,
            itemId: String,
            request: DeleteItemRequestDto
        ): MutationResultDto {
            tokens.add(authorization)
            requests.add(itemId to request)
            beforeAnswer()
            val outcome = outcomes[calls++]
            if (outcome is Throwable) throw outcome
            return outcome as MutationResultDto
        }
    }

    private fun httpError(code: Int): HttpException =
        HttpException(Response.error<Any>(code, "".toResponseBody("text/plain".toMediaType())))

    private fun repository(service: NotesService) =
        DefaultArchiveRepository(Provider { service }, session, DeviceIdStore(RuntimeEnvironment.getApplication()))

    private fun note(editable: Boolean = true, version: Long? = 4L) =
        NoteTitle("note_1", "Groceries", folderIds = setOf("folder_1"), version = version, editable = editable)

    private val generation = 7L
    private val original = AccessSnapshot(generation, "fixture-access-original")
    private val renewed = AccessSnapshot(generation, "fixture-access-renewed")
    private lateinit var session: FakeSession

    private fun merged() =
        MutationResultDto("merged", NoteItemDto("note_1", "Groceries", deletedAt = "2026-12-08T00:00:00Z"))

    @Test
    fun testMergedAnswerArchivesWithTheSyncedVersionAndStableDeviceId() {
        session = FakeSession(original)
        val service = ScriptedService(merged(), merged())
        val archive = repository(service)

        assertEquals(ArchiveResult.Archived("note_1"), runBlocking { archive.archive(generation, note()) })
        assertEquals(ArchiveResult.Archived("note_1"), runBlocking { archive.archive(generation, note()) })

        assertEquals(listOf("Bearer fixture-access-original", "Bearer fixture-access-original"), service.tokens)
        val first = service.requests[0].second
        assertEquals(4L, first.lastSyncedVersion)
        assertTrue(first.deviceId.isNotBlank())
        assertEquals(first.deviceId, service.requests[1].second.deviceId)
        assertEquals("note_1", service.requests[0].first)
    }

    @Test
    fun testConflictAnswerIsAFailureAndAppliesNothing() {
        session = FakeSession(original)
        val service = ScriptedService(MutationResultDto("conflict", null))
        assertEquals(ArchiveResult.Failed, runBlocking { repository(service).archive(generation, note()) })
        assertEquals(0, session.renewCalls)
    }

    @Test
    fun testHttpErrorIsAFailureWithoutRenewal() {
        session = FakeSession(original)
        val service = ScriptedService(httpError(500))
        assertEquals(ArchiveResult.Failed, runBlocking { repository(service).archive(generation, note()) })
        assertEquals(0, session.renewCalls)
    }

    @Test
    fun testNoResponseIsAFailure() {
        session = FakeSession(original)
        val service = ScriptedService(IOException("no response"))
        assertEquals(ArchiveResult.Failed, runBlocking { repository(service).archive(generation, note()) })
    }

    @Test
    fun testClientErrorIsAFailure() {
        session = FakeSession(original)
        val service = ScriptedService(httpError(404))
        assertEquals(ArchiveResult.Failed, runBlocking { repository(service).archive(generation, note()) })
        assertEquals(0, session.renewCalls)
    }

    @Test
    fun testUndecodableAnswerIsAFailure() {
        session = FakeSession(original)
        val service = ScriptedService(JsonDataException("not a mutation result"), JsonEncodingException("not JSON"))
        val archive = repository(service)
        assertEquals(ArchiveResult.Failed, runBlocking { archive.archive(generation, note()) })
        assertEquals(ArchiveResult.Failed, runBlocking { archive.archive(generation, note()) })
    }

    @Test
    fun testUnknownStatusIsAFailure() {
        session = FakeSession(original)
        val service = ScriptedService(MutationResultDto("queued", null))
        assertEquals(ArchiveResult.Failed, runBlocking { repository(service).archive(generation, note()) })
    }

    @Test
    fun testUnauthorizedWithUnavailableRenewalIsAFailure() {
        session = FakeSession(original).apply { renewal = RenewalResult.Unavailable }
        val service = ScriptedService(httpError(401))
        assertEquals(ArchiveResult.Failed, runBlocking { repository(service).archive(generation, note()) })
        assertEquals(1, service.calls)
    }

    @Test
    fun testReadOnlyNoteOrMissingVersionSendsNothing() {
        session = FakeSession(original)
        val service = ScriptedService()
        val archive = repository(service)
        assertEquals(ArchiveResult.Failed, runBlocking { archive.archive(generation, note(editable = false)) })
        assertEquals(ArchiveResult.Failed, runBlocking { archive.archive(generation, note(version = null)) })
        assertEquals(0, service.calls)
    }

    @Test
    fun testUnauthorizedRenewsAndReplaysOnce() {
        session = FakeSession(original).apply { renewal = RenewalResult.Renewed(renewed) }
        val service = ScriptedService(httpError(401), merged())
        assertEquals(ArchiveResult.Archived("note_1"), runBlocking { repository(service).archive(generation, note()) })
        assertEquals(listOf("Bearer fixture-access-original", "Bearer fixture-access-renewed"), service.tokens)
        assertEquals(1, session.renewCalls)
    }

    @Test
    fun testUnauthorizedWithSignInRequiredEndsTheSession() {
        session = FakeSession(original).apply { renewal = RenewalResult.SignInRequired }
        val service = ScriptedService(httpError(401))
        assertEquals(ArchiveResult.SessionEnded, runBlocking { repository(service).archive(generation, note()) })
        assertEquals(1, service.calls)
    }

    @Test
    fun testRejectedReplayEndsTheSession() {
        session = FakeSession(original).apply { renewal = RenewalResult.Renewed(renewed) }
        val service = ScriptedService(httpError(401), httpError(401))
        assertEquals(ArchiveResult.SessionEnded, runBlocking { repository(service).archive(generation, note()) })
        assertEquals(listOf(renewed), session.rejections)
    }

    @Test
    fun testAnswerFromAnEndedSessionIsDiscarded() {
        session = FakeSession(original)
        val service = ScriptedService(merged())
        service.beforeAnswer = { session.access = AccessSnapshot(generation + 1, "fixture-access-other") }
        assertEquals(ArchiveResult.SessionEnded, runBlocking { repository(service).archive(generation, note()) })
    }

    @Test
    fun testArchiveWithoutACurrentSessionEnds() {
        session = FakeSession(access = null)
        val service = ScriptedService()
        assertEquals(ArchiveResult.SessionEnded, runBlocking { repository(service).archive(generation, note()) })
        assertEquals(0, service.calls)
    }
}
