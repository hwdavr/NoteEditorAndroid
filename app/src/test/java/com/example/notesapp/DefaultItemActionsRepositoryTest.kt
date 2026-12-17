package com.example.notesapp

import com.example.notesapp.data.notes.local.DeviceIdStore
import com.example.notesapp.data.notes.remote.CreateFolderRequestDto
import com.example.notesapp.data.notes.remote.CreateNoteRequestDto
import com.example.notesapp.data.notes.remote.DeleteItemRequestDto
import com.example.notesapp.data.notes.remote.FavoriteItemRequestDto
import com.example.notesapp.data.notes.remote.MoveItemRequestAdapter
import com.example.notesapp.data.notes.remote.MoveItemRequestDto
import com.example.notesapp.data.notes.remote.MutationResultDto
import com.example.notesapp.data.notes.remote.NoteItemDto
import com.example.notesapp.data.notes.remote.NotesConfigurationException
import com.example.notesapp.data.notes.remote.NotesService
import com.example.notesapp.data.notes.remote.RenameItemRequestDto
import com.example.notesapp.data.notes.remote.SaveNoteRequestDto
import com.example.notesapp.data.notes.remote.UpdateItemContentRequestDto
import com.example.notesapp.data.notes.repository.DefaultItemActionsRepository
import com.example.notesapp.domain.auth.repository.AccessSnapshot
import com.example.notesapp.domain.auth.repository.ProtectedRequestSession
import com.example.notesapp.domain.auth.repository.RenewalResult
import com.example.notesapp.domain.notes.model.ItemChange
import com.example.notesapp.domain.notes.model.ItemChangeResult
import com.squareup.moshi.JsonDataException
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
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

// Branch coverage for the five item changes: one request per call carrying the synced version, merged-only success,
// failure without a local change, one replay after renewal, and discarding an answer from an ended session.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DefaultItemActionsRepositoryTest {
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

    // Records "<operation> <itemId> <body>" per call; each call pops the next scripted outcome (a Throwable is thrown).
    private class ScriptedService(private vararg val outcomes: Any) : NotesService {
        val calls = mutableListOf<String>()
        val tokens = mutableListOf<String>()
        var beforeAnswer: () -> Unit = {}

        private fun next(call: String, token: String): MutationResultDto {
            calls.add(call)
            tokens.add(token)
            beforeAnswer()
            val outcome = outcomes[calls.size - 1]
            if (outcome is Throwable) throw outcome
            return outcome as MutationResultDto
        }

        override suspend fun listNotes(authorization: String, type: String?): List<NoteItemDto> =
            throw UnsupportedOperationException("not used by this test")

        override suspend fun listAllItems(authorization: String, includeDeleted: Boolean): List<NoteItemDto> =
            throw UnsupportedOperationException("not used by this test")

        override suspend fun createFolder(authorization: String, request: CreateFolderRequestDto): NoteItemDto =
            throw UnsupportedOperationException("not used by this test")

        override suspend fun createNote(authorization: String, request: CreateNoteRequestDto): NoteItemDto =
            throw UnsupportedOperationException("not used by this test")

        override suspend fun favoriteItem(authorization: String, itemId: String, request: FavoriteItemRequestDto) =
            next(
                "favorite $itemId ${request.isFavorite} v${request.lastSyncedVersion} ${request.deviceId}",
                authorization
            )

        override suspend fun renameItem(authorization: String, itemId: String, request: RenameItemRequestDto) =
            next("rename $itemId ${request.name} v${request.lastSyncedVersion}", authorization)

        override suspend fun updateItemContent(
            authorization: String,
            itemId: String,
            request: UpdateItemContentRequestDto
        ) = next("content $itemId ${request.content} v${request.lastSyncedVersion}", authorization)

        override suspend fun moveItem(authorization: String, itemId: String, request: MoveItemRequestDto) =
            next("move $itemId ${request.parentId} v${request.lastSyncedVersion}", authorization)

        override suspend fun saveNote(authorization: String, itemId: String, request: SaveNoteRequestDto) =
            next("save $itemId", authorization)

        override suspend fun archiveItem(authorization: String, itemId: String, request: DeleteItemRequestDto) =
            next("archive $itemId v${request.lastSyncedVersion}", authorization)
    }

    private fun httpError(code: Int): HttpException =
        HttpException(Response.error<Any>(code, "".toResponseBody("text/plain".toMediaType())))

    private fun repository(service: NotesService) =
        DefaultItemActionsRepository(Provider { service }, session, DeviceIdStore(RuntimeEnvironment.getApplication()))

    private fun merged() = MutationResultDto("merged", NoteItemDto("item_1", "Work"))

    private val generation = 7L
    private val original = AccessSnapshot(generation, "fixture-access-original")
    private val renewed = AccessSnapshot(generation, "fixture-access-renewed")
    private lateinit var session: FakeSession

    private fun change(service: ScriptedService, change: ItemChange): ItemChangeResult =
        runBlocking { repository(service).change(generation, "item_1", 4L, change) }

    @Test
    fun testEachChangeSendsOneRequestWithTheSyncedVersion() {
        session = FakeSession(original)
        val service = ScriptedService(merged(), merged(), merged(), merged(), merged())
        val changes = listOf(
            ItemChange.Favorite(true),
            ItemChange.Rename("Work 2"),
            ItemChange.Description("Notes about work"),
            ItemChange.Move("folder_9"),
            ItemChange.Archive
        )
        changes.forEach { assertEquals(ItemChangeResult.Applied, change(service, it)) }

        assertEquals(5, service.calls.size)
        assertTrue(service.calls[0].startsWith("favorite item_1 true v4 "))
        assertTrue(service.calls[0].substringAfterLast(' ').isNotBlank())
        assertEquals("rename item_1 Work 2 v4", service.calls[1])
        assertEquals("content item_1 Notes about work v4", service.calls[2])
        assertEquals("move item_1 folder_9 v4", service.calls[3])
        assertEquals("archive item_1 v4", service.calls[4])
        assertTrue(service.tokens.all { it == "Bearer fixture-access-original" })
    }

    @Test
    fun testMoveToTopLevelWritesAnExplicitNullParent() {
        val moshi = Moshi.Builder().add(MoveItemRequestAdapter()).addLast(KotlinJsonAdapterFactory()).build()
        val json = moshi.adapter(MoveItemRequestDto::class.java)
            .toJson(MoveItemRequestDto(parentId = null, deviceId = "dev", lastSyncedVersion = 4L))
        assertEquals("""{"parentId":null,"deviceId":"dev","lastSyncedVersion":4}""", json)
        val nested = moshi.adapter(MoveItemRequestDto::class.java)
            .toJson(MoveItemRequestDto(parentId = "folder_9", deviceId = "dev", lastSyncedVersion = 4L))
        assertEquals("""{"parentId":"folder_9","deviceId":"dev","lastSyncedVersion":4}""", nested)
    }

    @Test
    fun testConflictAnswerIsAFailure() {
        session = FakeSession(original)
        assertEquals(
            ItemChangeResult.Failed,
            change(ScriptedService(MutationResultDto("conflict", null)), ItemChange.Rename("x"))
        )
        assertEquals(0, session.renewCalls)
    }

    @Test
    fun testHttpErrorNoResponseBadConfigurationAndBadBodyAreFailures() {
        listOf<Throwable>(
            httpError(500),
            IOException("offline"),
            NotesConfigurationException("not configured"),
            JsonDataException("bad")
        ).forEach { error ->
            session = FakeSession(original)
            assertEquals(ItemChangeResult.Failed, change(ScriptedService(error), ItemChange.Favorite(false)))
            assertEquals(0, session.renewCalls)
        }
    }

    @Test
    fun testRejectedRequestRenewsAndReplaysOnce() {
        session = FakeSession(original).apply { renewal = RenewalResult.Renewed(renewed) }
        val service = ScriptedService(httpError(401), merged())
        assertEquals(ItemChangeResult.Applied, change(service, ItemChange.Archive))
        assertEquals(listOf("Bearer fixture-access-original", "Bearer fixture-access-renewed"), service.tokens)
        assertEquals(1, session.renewCalls)
    }

    @Test
    fun testSecondRejectionEndsTheSession() {
        session = FakeSession(original).apply { renewal = RenewalResult.Renewed(renewed) }
        val service = ScriptedService(httpError(401), httpError(401))
        assertEquals(ItemChangeResult.SessionEnded, change(service, ItemChange.Archive))
        assertEquals(listOf(renewed), session.rejections)
    }

    @Test
    fun testRenewalOutcomes() {
        mapOf(
            RenewalResult.SignInRequired to ItemChangeResult.SessionEnded,
            RenewalResult.SessionEnded to ItemChangeResult.SessionEnded,
            RenewalResult.Unavailable to ItemChangeResult.Failed
        ).forEach { (renewal, expected) ->
            session = FakeSession(original).apply { this.renewal = renewal }
            assertEquals(expected, change(ScriptedService(httpError(401)), ItemChange.Rename("x")))
        }
    }

    @Test
    fun testWrongOrMissingSessionSendsNothing() {
        session = FakeSession(null)
        val service = ScriptedService()
        assertEquals(ItemChangeResult.SessionEnded, change(service, ItemChange.Archive))
        session = FakeSession(AccessSnapshot(generation + 1, "other"))
        assertEquals(ItemChangeResult.SessionEnded, change(service, ItemChange.Archive))
        assertTrue(service.calls.isEmpty())
    }

    @Test
    fun testAnswerFromASessionThatChangedIsDiscarded() {
        session = FakeSession(original)
        val service = ScriptedService(merged())
        service.beforeAnswer = { session.access = AccessSnapshot(generation + 1, "other") }
        assertEquals(ItemChangeResult.SessionEnded, change(service, ItemChange.Archive))
    }
}
