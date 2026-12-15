package com.example.notesapp.data.notes.repository

import com.example.notesapp.data.notes.local.DeviceIdStore
import com.example.notesapp.data.notes.remote.DeleteItemRequestDto
import com.example.notesapp.data.notes.remote.FavoriteItemRequestDto
import com.example.notesapp.data.notes.remote.MoveItemRequestDto
import com.example.notesapp.data.notes.remote.MutationResultDto
import com.example.notesapp.data.notes.remote.NotesService
import com.example.notesapp.data.notes.remote.RenameItemRequestDto
import com.example.notesapp.data.notes.remote.UpdateItemContentRequestDto
import com.example.notesapp.domain.auth.repository.ProtectedRequestSession
import com.example.notesapp.domain.notes.model.ItemChange
import com.example.notesapp.domain.notes.model.ItemChangeResult
import com.example.notesapp.domain.notes.repository.ItemActionsRepository
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val STATUS_MERGED = "merged"

// One request per change, authorized with the session's token; a 401 renews the session and replays it once. A change
// counts as applied only when the server answers "merged".
@Singleton
class DefaultItemActionsRepository @Inject constructor(
    private val service: Provider<NotesService>,
    private val session: ProtectedRequestSession,
    private val deviceIds: DeviceIdStore
) : ItemActionsRepository {
    private val requests = AuthorizedNotesRequest(session, "NotesApp/ItemActions")

    override suspend fun change(generation: Long, itemId: String, version: Long, change: ItemChange): ItemChangeResult =
        when (
            val result = requests.authorized(generation, "Item change") { token ->
                send(token, itemId, version, change)
            }
        ) {
            is AuthorizedNotesRequest.Call.Answer ->
                if (result.value.status == STATUS_MERGED) ItemChangeResult.Applied else ItemChangeResult.Failed
            AuthorizedNotesRequest.Call.Failed -> ItemChangeResult.Failed
            AuthorizedNotesRequest.Call.SessionEnded -> ItemChangeResult.SessionEnded
        }

    private suspend fun send(token: String, itemId: String, version: Long, change: ItemChange): MutationResultDto {
        val deviceId = withContext(Dispatchers.IO) { deviceIds.deviceId() }
        val api = service.get()
        suspend fun <T> execute(body: T, operation: suspend (String, String, T) -> MutationResultDto) =
            operation(token, itemId, body)
        return when (change) {
            is ItemChange.Favorite -> {
                val favorite = FavoriteItemRequestDto(change.isFavorite, deviceId, version)
                execute(favorite, api::favoriteItem)
            }
            is ItemChange.Rename -> execute(RenameItemRequestDto(change.name, deviceId, version), api::renameItem)
            is ItemChange.Description ->
                execute(UpdateItemContentRequestDto(change.text, deviceId, version), api::updateItemContent)
            is ItemChange.Move -> execute(MoveItemRequestDto(change.parentId, deviceId, version), api::moveItem)
            ItemChange.Archive -> execute(DeleteItemRequestDto(deviceId, version), api::archiveItem)
        }
    }
}
