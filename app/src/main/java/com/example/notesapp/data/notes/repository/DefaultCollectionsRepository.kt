package com.example.notesapp.data.notes.repository

import com.example.notesapp.data.notes.local.DeviceIdStore
import com.example.notesapp.data.notes.mapper.CollectionsMapper
import com.example.notesapp.data.notes.remote.CreateFolderRequestDto
import com.example.notesapp.data.notes.remote.CreateNoteRequestDto
import com.example.notesapp.data.notes.remote.NotesService
import com.example.notesapp.domain.auth.repository.ProtectedRequestSession
import com.example.notesapp.domain.notes.model.CollectionItemType
import com.example.notesapp.domain.notes.model.CollectionsResult
import com.example.notesapp.domain.notes.model.CreateItemResult
import com.example.notesapp.domain.notes.repository.CollectionsRepository
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// One request per call, authorized with the session's token; a 401 renews the session and replays it once.
@Singleton
class DefaultCollectionsRepository @Inject constructor(
    private val service: Provider<NotesService>,
    private val session: ProtectedRequestSession,
    private val deviceIds: DeviceIdStore
) : CollectionsRepository {
    private val requests = AuthorizedNotesRequest(session, "NotesApp/Collections")

    override suspend fun loadCollections(generation: Long): CollectionsResult = when (
        val call = requests.authorized(generation, "Collections load") {
            service.get().listAllItems(it)
        }
    ) {
        is AuthorizedNotesRequest.Call.Answer ->
            CollectionsResult.Loaded(CollectionsMapper.toCollections(call.value))
        AuthorizedNotesRequest.Call.Failed -> CollectionsResult.Failed
        AuthorizedNotesRequest.Call.SessionEnded -> CollectionsResult.SessionEnded
    }

    override suspend fun createItem(
        generation: Long,
        type: CollectionItemType,
        parentId: String?,
        name: String,
        sortKey: String,
        clientId: String
    ): CreateItemResult {
        val call = requests.authorized(generation, "Create item") { token ->
            val deviceId = withContext(Dispatchers.IO) { deviceIds.deviceId() }
            when (type) {
                CollectionItemType.FOLDER ->
                    service.get().createFolder(token, CreateFolderRequestDto(parentId, name, sortKey, deviceId))
                CollectionItemType.NOTE ->
                    service.get()
                        .createNote(token, CreateNoteRequestDto(parentId, name, "", sortKey, deviceId, clientId))
            }
        }
        return when (call) {
            is AuthorizedNotesRequest.Call.Answer ->
                call.value.id?.let { CreateItemResult.Created(it) } ?: CreateItemResult.Failed
            AuthorizedNotesRequest.Call.Failed -> CreateItemResult.Failed
            AuthorizedNotesRequest.Call.SessionEnded -> CreateItemResult.SessionEnded
        }
    }
}
