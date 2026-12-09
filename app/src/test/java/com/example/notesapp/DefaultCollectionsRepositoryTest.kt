package com.example.notesapp

import com.example.notesapp.data.notes.remote.DeleteItemRequestDto
import com.example.notesapp.data.notes.remote.MutationResultDto
import com.example.notesapp.data.notes.remote.NoteItemDto
import com.example.notesapp.data.notes.remote.NotesConfigurationException
import com.example.notesapp.data.notes.remote.NotesService
import com.example.notesapp.data.notes.repository.DefaultCollectionsRepository
import com.example.notesapp.domain.auth.repository.AccessSnapshot
import com.example.notesapp.domain.auth.repository.ProtectedRequestSession
import com.example.notesapp.domain.auth.repository.RenewalResult
import com.example.notesapp.domain.notes.model.CollectionItem
import com.example.notesapp.domain.notes.model.CollectionItemType
import com.example.notesapp.domain.notes.model.Collections
import com.example.notesapp.domain.notes.model.CollectionsResult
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DefaultCollectionsRepositoryTest {
    private class FakeSession(var access: AccessSnapshot?) : ProtectedRequestSession {
        var renewal: RenewalResult = RenewalResult.SignInRequired
        val rejections = mutableListOf<AccessSnapshot>()

        override fun currentAccess(): AccessSnapshot? = access

        override suspend fun renew(rejected: AccessSnapshot): RenewalResult = renewal

        override suspend fun reject(rejected: AccessSnapshot) {
            rejections.add(rejected)
        }
    }

    // Each call pops the next scripted outcome; a Throwable outcome is thrown from the service.
    private class ScriptedService(private vararg val outcomes: Any) : NotesService {
        var calls = 0

        override suspend fun listNotes(authorization: String, type: String?): List<NoteItemDto> =
            throw UnsupportedOperationException("not used by collections")

        override suspend fun archiveItem(
            authorization: String,
            itemId: String,
            request: DeleteItemRequestDto
        ): MutationResultDto = throw UnsupportedOperationException("not used by collections")

        override suspend fun listAllItems(authorization: String, includeDeleted: Boolean): List<NoteItemDto> {
            assertEquals(true, includeDeleted)
            val outcome = outcomes[calls++]
            if (outcome is Throwable) throw outcome
            return (outcome as List<*>).filterIsInstance<NoteItemDto>()
        }
    }

    private val access = AccessSnapshot(1, "token")

    private fun load(service: NotesService, session: FakeSession = FakeSession(access)) = runBlocking {
        DefaultCollectionsRepository(Provider { service }, session).loadCollections(1)
    }

    private fun httpError(code: Int) =
        HttpException(Response.error<Any>(code, "".toResponseBody("text/plain".toMediaType())))

    private fun item(id: String?, type: String, updated: String?, favorite: Boolean = false, deleted: Boolean = false) =
        NoteItemDto(
            id = id,
            name = " ",
            type = type,
            content = "Body",
            updatedAt = updated,
            deletedAt = if (deleted) "2026-01-01T00:00:00Z" else null,
            isFavorite = favorite
        )

    @Test
    fun mapsCollectionsNewestFirst() {
        val result = load(
            ScriptedService(
                listOf(
                    item("old", "note", "not a date"),
                    item("new", "note", "2026-03-01T00:00:00Z", favorite = true),
                    item("new", "note", "2026-03-01T00:00:00Z"),
                    item("folder", "folder", "2026-02-01T00:00:00Z", favorite = true),
                    item("gone", "note", "2026-04-01T00:00:00Z", favorite = true, deleted = true),
                    item(" ", "note", null),
                    item("other", "page", null)
                )
            )
        )

        val new = CollectionItem("new", CollectionItemType.NOTE, null, "Body")
        assertEquals(
            CollectionsResult.Loaded(
                Collections(
                    allNotes = listOf(new, CollectionItem("old", CollectionItemType.NOTE, null, "Body")),
                    favorites = listOf(new, CollectionItem("folder", CollectionItemType.FOLDER, null)),
                    archive = listOf(CollectionItem("gone", CollectionItemType.NOTE, null, "Body"))
                )
            ),
            result
        )
    }

    @Test
    fun failuresKeepTheSession() {
        listOf(httpError(500), IOException(), JsonDataException(), NotesConfigurationException("none")).forEach {
            assertEquals(CollectionsResult.Failed, load(ScriptedService(it)))
        }
    }

    @Test
    fun renewsAndReplaysOnce() {
        val session = FakeSession(access)
        session.renewal = RenewalResult.Renewed(access)
        assertEquals(
            CollectionsResult.Loaded(Collections()),
            load(ScriptedService(httpError(401), emptyList<NoteItemDto>()), session)
        )
        assertEquals(CollectionsResult.Failed, load(ScriptedService(httpError(401), IOException()), session))
        assertEquals(CollectionsResult.SessionEnded, load(ScriptedService(httpError(401), httpError(401)), session))
        assertEquals(1, session.rejections.size)
    }

    @Test
    fun renewalOutcomes() {
        val session = FakeSession(access)
        assertEquals(CollectionsResult.SessionEnded, load(ScriptedService(httpError(401)), session))
        session.renewal = RenewalResult.Unavailable
        assertEquals(CollectionsResult.Failed, load(ScriptedService(httpError(401)), session))
    }

    @Test
    fun anotherSessionSendsNothing() {
        val service = ScriptedService()
        assertEquals(CollectionsResult.SessionEnded, load(service, FakeSession(AccessSnapshot(2, "token"))))
        assertEquals(0, service.calls)
    }
}
