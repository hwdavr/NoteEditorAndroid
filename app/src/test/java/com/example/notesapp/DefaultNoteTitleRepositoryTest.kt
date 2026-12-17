package com.example.notesapp

import com.example.notesapp.data.notes.remote.CreateFolderRequestDto
import com.example.notesapp.data.notes.remote.CreateNoteRequestDto
import com.example.notesapp.data.notes.remote.DeleteItemRequestDto
import com.example.notesapp.data.notes.remote.MutationResultDto
import com.example.notesapp.data.notes.remote.NoteItemDto
import com.example.notesapp.data.notes.remote.NotesConfigurationException
import com.example.notesapp.data.notes.remote.NotesService
import com.example.notesapp.data.notes.remote.SaveNoteRequestDto
import com.example.notesapp.data.notes.repository.DefaultNoteTitleRepository
import com.example.notesapp.domain.auth.repository.AccessSnapshot
import com.example.notesapp.domain.auth.repository.ProtectedRequestSession
import com.example.notesapp.domain.auth.repository.RenewalResult
import com.example.notesapp.domain.notes.model.FolderPreview
import com.example.notesapp.domain.notes.model.HomePreview
import com.example.notesapp.domain.notes.model.HomePreviewResult
import com.example.notesapp.domain.notes.model.NoteTitle
import com.example.notesapp.domain.notes.model.NoteTitleResult
import com.squareup.moshi.JsonDataException
import java.io.IOException
import javax.inject.Provider
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.HttpException
import retrofit2.Response

// Branch coverage for the Notes title load: mapping, HTTP status handling, one replay after renewal, and discarding
// results from a session that ended. Transport behavior against the loopback fixture is in NotesSessionIntegrationTest.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DefaultNoteTitleRepositoryTest {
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

        override suspend fun favoriteItem(
            authorization: String,
            itemId: String,
            request: com.example.notesapp.data.notes.remote.FavoriteItemRequestDto
        ): MutationResultDto = throw UnsupportedOperationException("not used by this test")

        override suspend fun renameItem(
            authorization: String,
            itemId: String,
            request: com.example.notesapp.data.notes.remote.RenameItemRequestDto
        ): MutationResultDto = throw UnsupportedOperationException("not used by this test")

        override suspend fun updateItemContent(
            authorization: String,
            itemId: String,
            request: com.example.notesapp.data.notes.remote.UpdateItemContentRequestDto
        ): MutationResultDto = throw UnsupportedOperationException("not used by this test")

        override suspend fun moveItem(
            authorization: String,
            itemId: String,
            request: com.example.notesapp.data.notes.remote.MoveItemRequestDto
        ): MutationResultDto = throw UnsupportedOperationException("not used by this test")
        var calls = 0
        val tokens = mutableListOf<String>()

        override suspend fun createFolder(authorization: String, request: CreateFolderRequestDto): NoteItemDto =
            throw UnsupportedOperationException("not used by this test")

        override suspend fun createNote(authorization: String, request: CreateNoteRequestDto): NoteItemDto =
            throw UnsupportedOperationException("not used by this test")

        override suspend fun saveNote(
            authorization: String,
            itemId: String,
            request: SaveNoteRequestDto
        ): MutationResultDto = throw UnsupportedOperationException("not used by title loads")

        override suspend fun archiveItem(
            authorization: String,
            itemId: String,
            request: DeleteItemRequestDto
        ): MutationResultDto = throw UnsupportedOperationException("not used by title loads")

        override suspend fun listAllItems(authorization: String, includeDeleted: Boolean): List<NoteItemDto> =
            throw UnsupportedOperationException("not used by this test")

        override suspend fun listNotes(authorization: String, type: String?): List<NoteItemDto> {
            tokens.add(authorization)
            val outcome = outcomes[calls++]
            if (outcome is Throwable) throw outcome
            @Suppress("UNCHECKED_CAST")
            return outcome as List<NoteItemDto>
        }
    }

    private fun httpError(code: Int): HttpException =
        HttpException(Response.error<Any>(code, "".toResponseBody("text/plain".toMediaType())))

    private fun repository(session: FakeSession, service: NotesService) =
        DefaultNoteTitleRepository(Provider { service }, session)

    private val generation = 7L
    private val original = AccessSnapshot(generation, "fixture-access-original")
    private val renewed = AccessSnapshot(generation, "fixture-access-renewed")

    @Test
    fun testLoadMapsTitlesAndDropsItemsWithoutIdentity() {
        val session = FakeSession(original)
        val service = ScriptedService(
            listOf(
                NoteItemDto("note_1", "Groceries"),
                NoteItemDto("note_2", "   "),
                NoteItemDto("  ", "No identity"),
                NoteItemDto(null, "Missing identity"),
                NoteItemDto("note_3", null)
            )
        )
        val result = runBlocking { repository(session, service).loadTitles(generation) }
        val expected = listOf(NoteTitle("note_1", "Groceries"), NoteTitle("note_2", null), NoteTitle("note_3", null))
        assertEquals(NoteTitleResult.Loaded(expected), result)
        assertEquals(listOf("Bearer fixture-access-original"), service.tokens)
    }

    @Test
    fun testLoadWithoutACurrentSessionEnds() {
        val session = FakeSession(access = null)
        val service = ScriptedService()
        assertEquals(NoteTitleResult.SessionEnded, runBlocking { repository(session, service).loadTitles(generation) })
        assertEquals(0, service.calls)
    }

    @Test
    fun testLoadForAnotherGenerationEnds() {
        val session = FakeSession(AccessSnapshot(generation + 1, "fixture-access-other"))
        val service = ScriptedService()
        assertEquals(NoteTitleResult.SessionEnded, runBlocking { repository(session, service).loadTitles(generation) })
        assertEquals(0, service.calls)
    }

    @Test
    fun testSessionChangeWhileRequestRunsDiscardsTheResult() {
        val session = FakeSession(original)
        val service = object : NotesService {
            override suspend fun favoriteItem(
                authorization: String,
                itemId: String,
                request: com.example.notesapp.data.notes.remote.FavoriteItemRequestDto
            ): MutationResultDto = throw UnsupportedOperationException("not used by this test")

            override suspend fun renameItem(
                authorization: String,
                itemId: String,
                request: com.example.notesapp.data.notes.remote.RenameItemRequestDto
            ): MutationResultDto = throw UnsupportedOperationException("not used by this test")

            override suspend fun updateItemContent(
                authorization: String,
                itemId: String,
                request: com.example.notesapp.data.notes.remote.UpdateItemContentRequestDto
            ): MutationResultDto = throw UnsupportedOperationException("not used by this test")

            override suspend fun moveItem(
                authorization: String,
                itemId: String,
                request: com.example.notesapp.data.notes.remote.MoveItemRequestDto
            ): MutationResultDto = throw UnsupportedOperationException("not used by this test")

            override suspend fun listAllItems(authorization: String, includeDeleted: Boolean): List<NoteItemDto> =
                throw UnsupportedOperationException("not used by this test")

            override suspend fun createFolder(authorization: String, request: CreateFolderRequestDto): NoteItemDto =
                throw UnsupportedOperationException("not used by this test")

            override suspend fun createNote(authorization: String, request: CreateNoteRequestDto): NoteItemDto =
                throw UnsupportedOperationException("not used by this test")

            override suspend fun saveNote(
                authorization: String,
                itemId: String,
                request: SaveNoteRequestDto
            ): MutationResultDto = throw UnsupportedOperationException("not used by title loads")

            override suspend fun archiveItem(
                authorization: String,
                itemId: String,
                request: DeleteItemRequestDto
            ): MutationResultDto = throw UnsupportedOperationException("not used by title loads")

            override suspend fun listNotes(authorization: String, type: String?): List<NoteItemDto> {
                session.access = null
                return listOf(NoteItemDto("note_1", "Late"))
            }
        }
        assertEquals(NoteTitleResult.SessionEnded, runBlocking { repository(session, service).loadTitles(generation) })
    }

    @Test
    fun testServerErrorFailsWithoutRenewal() {
        val session = FakeSession(original)
        val service = ScriptedService(httpError(500))
        assertEquals(NoteTitleResult.Failed, runBlocking { repository(session, service).loadTitles(generation) })
        assertEquals(0, session.renewCalls)
    }

    @Test
    fun testTransportErrorFails() {
        val session = FakeSession(original)
        val service = ScriptedService(IOException("network down"))
        assertEquals(NoteTitleResult.Failed, runBlocking { repository(session, service).loadTitles(generation) })
    }

    @Test
    fun testUndecodableBodyFails() {
        val session = FakeSession(original)
        val service = ScriptedService(JsonDataException("unexpected shape"))
        assertEquals(NoteTitleResult.Failed, runBlocking { repository(session, service).loadTitles(generation) })
    }

    @Test
    fun testMissingNotesConfigurationFailsWithoutSendingARequest() {
        val session = FakeSession(original)
        val service = ScriptedService(NotesConfigurationException("Notes service is not configured"))
        assertEquals(NoteTitleResult.Failed, runBlocking { repository(session, service).loadTitles(generation) })
    }

    @Test
    fun testUnauthorizedWithRenewalReplaysOnceWithTheRenewedToken() {
        val session = FakeSession(original).apply { renewal = RenewalResult.Renewed(renewed) }
        val service = ScriptedService(httpError(401), listOf(NoteItemDto("note_1", "Groceries")))
        assertEquals(
            NoteTitleResult.Loaded(listOf(NoteTitle("note_1", "Groceries"))),
            runBlocking { repository(session, service).loadTitles(generation) }
        )
        assertEquals(listOf("Bearer fixture-access-original", "Bearer fixture-access-renewed"), service.tokens)
        assertEquals(1, session.renewCalls)
        assertEquals(emptyList<AccessSnapshot>(), session.rejections)
    }

    @Test
    fun testReplayRejectedAgainEndsTheSession() {
        val session = FakeSession(original).apply { renewal = RenewalResult.Renewed(renewed) }
        val service = ScriptedService(httpError(401), httpError(401))
        assertEquals(NoteTitleResult.SessionEnded, runBlocking { repository(session, service).loadTitles(generation) })
        assertEquals(listOf(renewed), session.rejections)
        assertEquals(2, service.calls)
    }

    @Test
    fun testReplayServerErrorFailsWithoutAnotherAttempt() {
        val session = FakeSession(original).apply { renewal = RenewalResult.Renewed(renewed) }
        val service = ScriptedService(httpError(401), httpError(500))
        assertEquals(NoteTitleResult.Failed, runBlocking { repository(session, service).loadTitles(generation) })
        assertEquals(2, service.calls)
    }

    @Test
    fun testRenewalRequiringSignInEndsWithoutReplay() {
        val session = FakeSession(original).apply { renewal = RenewalResult.SignInRequired }
        val service = ScriptedService(httpError(401))
        assertEquals(NoteTitleResult.SessionEnded, runBlocking { repository(session, service).loadTitles(generation) })
        assertEquals(1, service.calls)
    }

    @Test
    fun testRenewalForAnEndedSessionEndsWithoutReplay() {
        val session = FakeSession(original).apply { renewal = RenewalResult.SessionEnded }
        val service = ScriptedService(httpError(401))
        assertEquals(NoteTitleResult.SessionEnded, runBlocking { repository(session, service).loadTitles(generation) })
        assertEquals(1, service.calls)
    }

    @Test
    fun testTemporaryRenewalFailureFailsWithoutReplay() {
        val session = FakeSession(original).apply { renewal = RenewalResult.Unavailable }
        val service = ScriptedService(httpError(401))
        assertEquals(NoteTitleResult.Failed, runBlocking { repository(session, service).loadTitles(generation) })
        assertEquals(1, service.calls)
    }

    @Test
    fun testLoadPreviewMapsUniqueFoldersAndRecursiveNoteCounts() {
        val session = FakeSession(original)
        val service = ScriptedService(
            listOf(
                NoteItemDto("root", " Root ", "folder", updatedAt = "2026-01-01T00:00:00Z"),
                NoteItemDto("child", "Child", "folder", parentId = "root", updatedAt = "2026-02-01T00:00:00Z"),
                NoteItemDto("leaf", "Leaf", "folder", parentId = "child", updatedAt = "2026-03-01T00:00:00Z"),
                NoteItemDto("note-1", " First ", "note", parentId = "leaf"),
                NoteItemDto("note-2", null, "note", parentId = "root"),
                NoteItemDto("note-1", "Duplicate ignored", "note", parentId = "root"),
                NoteItemDto("deleted", "Deleted", "note", parentId = "root", deletedAt = "2026-04-01T00:00:00Z"),
                NoteItemDto("bad-date", "Bad date", "folder", updatedAt = "invalid"),
                NoteItemDto("blank-name", "  ", "folder", updatedAt = "2026-04-01T00:00:00Z"),
                NoteItemDto("unknown", "Unknown", "tag", updatedAt = "2026-04-01T00:00:00Z"),
                NoteItemDto("  ", "No id", "note")
            )
        )

        val result = runBlocking { repository(session, service).loadPreview(generation) }

        assertEquals(
            HomePreviewResult.Loaded(
                HomePreview(
                    listOf(
                        FolderPreview("leaf", "Leaf", 1),
                        FolderPreview("child", "Child", 1),
                        FolderPreview("root", "Root", 2)
                    ),
                    listOf(
                        NoteTitle("note-1", "First", folderIds = setOf("leaf", "child", "root"), parentId = "leaf"),
                        NoteTitle("note-2", null, folderIds = setOf("root"), parentId = "root")
                    )
                )
            ),
            result
        )
    }

    @Test
    fun testLoadPreviewWithoutMatchingSessionReturnsSessionEnded() {
        val service = ScriptedService()

        assertEquals(
            HomePreviewResult.SessionEnded,
            runBlocking { repository(FakeSession(null), service).loadPreview(generation) }
        )
        assertEquals(0, service.calls)
    }

    @Test
    fun testLoadPreviewDiscardsResponseWhenSessionEndsDuringRequest() {
        val session = FakeSession(original)
        val service = object : NotesService {
            override suspend fun favoriteItem(
                authorization: String,
                itemId: String,
                request: com.example.notesapp.data.notes.remote.FavoriteItemRequestDto
            ): MutationResultDto = throw UnsupportedOperationException("not used by this test")

            override suspend fun renameItem(
                authorization: String,
                itemId: String,
                request: com.example.notesapp.data.notes.remote.RenameItemRequestDto
            ): MutationResultDto = throw UnsupportedOperationException("not used by this test")

            override suspend fun updateItemContent(
                authorization: String,
                itemId: String,
                request: com.example.notesapp.data.notes.remote.UpdateItemContentRequestDto
            ): MutationResultDto = throw UnsupportedOperationException("not used by this test")

            override suspend fun moveItem(
                authorization: String,
                itemId: String,
                request: com.example.notesapp.data.notes.remote.MoveItemRequestDto
            ): MutationResultDto = throw UnsupportedOperationException("not used by this test")

            override suspend fun listAllItems(authorization: String, includeDeleted: Boolean): List<NoteItemDto> =
                throw UnsupportedOperationException("not used by this test")

            override suspend fun createFolder(authorization: String, request: CreateFolderRequestDto): NoteItemDto =
                throw UnsupportedOperationException("not used by this test")

            override suspend fun createNote(authorization: String, request: CreateNoteRequestDto): NoteItemDto =
                throw UnsupportedOperationException("not used by this test")

            override suspend fun saveNote(
                authorization: String,
                itemId: String,
                request: SaveNoteRequestDto
            ): MutationResultDto = throw UnsupportedOperationException("not used by title loads")

            override suspend fun archiveItem(
                authorization: String,
                itemId: String,
                request: DeleteItemRequestDto
            ): MutationResultDto = throw UnsupportedOperationException("not used by title loads")

            override suspend fun listNotes(authorization: String, type: String?): List<NoteItemDto> {
                session.access = null
                return listOf(NoteItemDto("note-1", "Late", "note"))
            }
        }

        assertEquals(
            HomePreviewResult.SessionEnded,
            runBlocking { repository(session, service).loadPreview(generation) }
        )
    }

    @Test
    fun testLoadPreviewUnauthorizedWithRenewalReplaysOnce() {
        val session = FakeSession(original).apply { renewal = RenewalResult.Renewed(renewed) }
        val service = ScriptedService(
            httpError(401),
            listOf(NoteItemDto("folder-1", "Folder", "folder", updatedAt = "2026-01-01T00:00:00Z"))
        )

        assertEquals(
            HomePreviewResult.Loaded(HomePreview(listOf(FolderPreview("folder-1", "Folder", 0)), emptyList())),
            runBlocking { repository(session, service).loadPreview(generation) }
        )
        assertEquals(listOf("Bearer fixture-access-original", "Bearer fixture-access-renewed"), service.tokens)
    }

    @Test
    fun testLoadPreviewRejectedReplayEndsSession() {
        val session = FakeSession(original).apply { renewal = RenewalResult.Renewed(renewed) }
        val service = ScriptedService(httpError(401), httpError(401))

        assertEquals(
            HomePreviewResult.SessionEnded,
            runBlocking { repository(session, service).loadPreview(generation) }
        )
        assertEquals(listOf(renewed), session.rejections)
    }

    @Test
    fun testLoadPreviewUnavailableRenewalFails() {
        val session = FakeSession(original).apply { renewal = RenewalResult.Unavailable }
        val service = ScriptedService(httpError(401))

        assertEquals(HomePreviewResult.Failed, runBlocking { repository(session, service).loadPreview(generation) })
        assertEquals(1, service.calls)
    }
}
