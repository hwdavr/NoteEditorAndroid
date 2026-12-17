package com.example.notesapp

import com.example.notesapp.data.notes.local.DeviceIdStore
import com.example.notesapp.data.notes.remote.CreateFolderRequestDto
import com.example.notesapp.data.notes.remote.CreateNoteRequestDto
import com.example.notesapp.data.notes.remote.DeleteItemRequestDto
import com.example.notesapp.data.notes.remote.MutationResultDto
import com.example.notesapp.data.notes.remote.NoteItemDto
import com.example.notesapp.data.notes.remote.NotesConfigurationException
import com.example.notesapp.data.notes.remote.NotesService
import com.example.notesapp.data.notes.remote.SaveNoteRequestDto
import com.example.notesapp.data.notes.repository.DefaultCollectionsRepository
import com.example.notesapp.domain.auth.repository.AccessSnapshot
import com.example.notesapp.domain.auth.repository.ProtectedRequestSession
import com.example.notesapp.domain.auth.repository.RenewalResult
import com.example.notesapp.domain.notes.model.CollectionItem
import com.example.notesapp.domain.notes.model.CollectionItemType
import com.example.notesapp.domain.notes.model.Collections
import com.example.notesapp.domain.notes.model.CollectionsResult
import com.example.notesapp.domain.notes.model.CreateItemResult
import com.example.notesapp.domain.notes.model.SortKeys
import com.example.notesapp.domain.notes.model.TreeItem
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
import org.robolectric.RuntimeEnvironment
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
        val createdFolders = mutableListOf<CreateFolderRequestDto>()
        val createdNotes = mutableListOf<CreateNoteRequestDto>()

        override suspend fun createFolder(authorization: String, request: CreateFolderRequestDto): NoteItemDto {
            assertEquals("Bearer token", authorization)
            createdFolders.add(request)
            return answer()
        }

        override suspend fun createNote(authorization: String, request: CreateNoteRequestDto): NoteItemDto {
            assertEquals("Bearer token", authorization)
            createdNotes.add(request)
            return answer()
        }

        private fun answer(): NoteItemDto {
            val outcome = outcomes[calls++]
            if (outcome is Throwable) throw outcome
            return outcome as NoteItemDto
        }

        override suspend fun listNotes(authorization: String, type: String?): List<NoteItemDto> =
            throw UnsupportedOperationException("not used by collections")

        override suspend fun saveNote(
            authorization: String,
            itemId: String,
            request: SaveNoteRequestDto
        ): MutationResultDto = throw UnsupportedOperationException("not used by collections")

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

    private fun repository(service: NotesService, session: FakeSession) =
        DefaultCollectionsRepository(Provider { service }, session, DeviceIdStore(RuntimeEnvironment.getApplication()))

    private fun load(service: NotesService, session: FakeSession = FakeSession(access)) = runBlocking {
        repository(service, session).loadCollections(1)
    }

    private fun create(
        service: NotesService,
        type: CollectionItemType = CollectionItemType.FOLDER,
        session: FakeSession = FakeSession(access)
    ) = runBlocking { repository(service, session).createItem(1, type, "parent", "Projects", "a10", "client-id") }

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
                    archive = listOf(CollectionItem("gone", CollectionItemType.NOTE, null, "Body")),
                    tree = listOf(
                        TreeItem(
                            "folder",
                            CollectionItemType.FOLDER,
                            null,
                            null,
                            "",
                            isFavorite = true,
                            description = "Body"
                        ),
                        TreeItem("new", CollectionItemType.NOTE, null, null, "", body = "Body", isFavorite = true),
                        TreeItem("old", CollectionItemType.NOTE, null, null, "", body = "Body")
                    )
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

    @Test
    fun buildsOwnedActiveTree() {
        fun dto(
            id: String,
            type: String,
            parent: String?,
            key: String?,
            shared: Boolean = false,
            deleted: Boolean = false
        ) = NoteItemDto(
            id = id,
            name = id,
            type = type,
            parentId = parent,
            sortKey = key,
            isShared = shared,
            deletedAt = if (deleted) "2026-01-01T00:00:00Z" else null
        )
        val loaded = load(
            ScriptedService(
                listOf(
                    dto("b", "folder", null, "a1"),
                    dto("a", "folder", null, "a0"),
                    dto("child", "note", "a", "a0"),
                    dto("orphan", "note", "missing", "a2"),
                    dto("shared", "note", null, "a3", shared = true),
                    dto("archived", "folder", null, "a4", deleted = true),
                    dto("in-archived", "note", "archived", "a0", deleted = true)
                )
            )
        ) as CollectionsResult.Loaded
        // Stored key first, then identity; the orphan's missing parent leaves it at the top level.
        assertEquals(
            listOf("a" to null, "child" to "a", "b" to null, "orphan" to null),
            loaded.collections.tree.map { it.id to it.parentId }
        )
    }

    @Test
    fun createBodies() {
        val folderService = ScriptedService(NoteItemDto("f", "Projects"))
        assertEquals(CreateItemResult.Created("f"), create(folderService))
        val folder = folderService.createdFolders.single()
        assertEquals("parent", folder.parentId)
        assertEquals("Projects", folder.name)
        assertEquals("a10", folder.sortKey)
        assertEquals(true, folder.deviceId.isNotBlank())

        val noteService = ScriptedService(NoteItemDto("n", "Projects"))
        assertEquals(CreateItemResult.Created("n"), create(noteService, CollectionItemType.NOTE))
        val note = noteService.createdNotes.single()
        assertEquals("", note.content)
        assertEquals("parent", note.parentId)
        assertEquals(0, noteService.createdFolders.size)
    }

    @Test
    fun createFailuresKeepTheSession() {
        listOf(httpError(409), httpError(500), IOException(), JsonDataException(), NotesConfigurationException("none"))
            .forEach { assertEquals(CreateItemResult.Failed, create(ScriptedService(it))) }
    }

    @Test
    fun createRenewsAndReplaysOnce() {
        val session = FakeSession(access)
        session.renewal = RenewalResult.Renewed(access)
        val service = ScriptedService(httpError(401), NoteItemDto("f", "Projects"))
        assertEquals(CreateItemResult.Created("f"), create(service, session = session))
        assertEquals(2, service.createdFolders.size)
        assertEquals(
            CreateItemResult.SessionEnded,
            create(ScriptedService(httpError(401), httpError(401)), session = session)
        )
    }

    @Test
    fun createFromAnotherSessionSendsNothing() {
        val service = ScriptedService()
        assertEquals(
            CreateItemResult.SessionEnded,
            create(service, session = FakeSession(AccessSnapshot(2, "token")))
        )
        assertEquals(0, service.createdFolders.size)
    }

    @Test
    fun sortKeysAppendAfterSiblings() {
        assertEquals("a0", SortKeys.after(emptyList()))
        assertEquals("a10", SortKeys.after(listOf("a0", "a1")))
        assertEquals("a00", SortKeys.after(listOf("a0")))
    }
}
