package com.example.notesapp.data.notes.repository

import android.util.Log
import com.example.notesapp.data.notes.local.DeviceIdStore
import com.example.notesapp.data.notes.remote.DeleteItemRequestDto
import com.example.notesapp.data.notes.remote.FavoriteItemRequestDto
import com.example.notesapp.data.notes.remote.MoveItemRequestDto
import com.example.notesapp.data.notes.remote.MutationResultDto
import com.example.notesapp.data.notes.remote.NotesConfigurationException
import com.example.notesapp.data.notes.remote.NotesService
import com.example.notesapp.data.notes.remote.RenameItemRequestDto
import com.example.notesapp.data.notes.remote.UpdateItemContentRequestDto
import com.example.notesapp.domain.auth.repository.AccessSnapshot
import com.example.notesapp.domain.auth.repository.ProtectedRequestSession
import com.example.notesapp.domain.auth.repository.RenewalResult
import com.example.notesapp.domain.notes.model.ItemChange
import com.example.notesapp.domain.notes.model.ItemChangeResult
import com.example.notesapp.domain.notes.repository.ItemActionsRepository
import com.squareup.moshi.JsonDataException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.HttpException

private const val TAG = "NotesApp/ItemActions"
private const val HTTP_UNAUTHORIZED = 401
private const val STATUS_MERGED = "merged"

// One request per change, authorized with the session's token; a 401 renews the session and replays it once. A change
// counts as applied only when the server answers "merged".
@Singleton
class DefaultItemActionsRepository @Inject constructor(
    private val service: Provider<NotesService>,
    private val session: ProtectedRequestSession,
    private val deviceIds: DeviceIdStore
) : ItemActionsRepository {
    override suspend fun change(generation: Long, itemId: String, version: Long, change: ItemChange): ItemChangeResult {
        val first = session.currentAccess()?.takeIf { it.generation == generation }
            ?: return ItemChangeResult.SessionEnded
        return when (val outcome = send(first, itemId, version, change)) {
            is Outcome.Answer -> finish(generation, outcome.answer)
            Outcome.Failed -> ItemChangeResult.Failed
            is Outcome.Rejected -> replay(generation, itemId, version, change, outcome.sent)
        }
    }

    private suspend fun replay(
        generation: Long,
        itemId: String,
        version: Long,
        change: ItemChange,
        rejected: AccessSnapshot
    ): ItemChangeResult = when (val renewal = session.renew(rejected)) {
        is RenewalResult.Renewed -> when (val outcome = send(renewal.snapshot, itemId, version, change)) {
            is Outcome.Answer -> finish(generation, outcome.answer)
            Outcome.Failed -> ItemChangeResult.Failed
            is Outcome.Rejected -> {
                Log.w(TAG, "Item change rejected again for generation $generation")
                session.reject(outcome.sent)
                ItemChangeResult.SessionEnded
            }
        }
        RenewalResult.SignInRequired, RenewalResult.SessionEnded -> ItemChangeResult.SessionEnded
        RenewalResult.Unavailable -> ItemChangeResult.Failed
    }

    // An answer from a session that ended or changed while the request ran is discarded.
    private fun finish(generation: Long, answer: MutationResultDto): ItemChangeResult {
        if (session.currentAccess()?.generation != generation) return ItemChangeResult.SessionEnded
        return if (answer.status == STATUS_MERGED) ItemChangeResult.Applied else ItemChangeResult.Failed
    }

    private suspend fun send(access: AccessSnapshot, itemId: String, version: Long, change: ItemChange): Outcome = try {
        val deviceId = withContext(Dispatchers.IO) { deviceIds.deviceId() }
        val token = "Bearer ${access.accessToken}"
        val api = service.get()
        Outcome.Answer(
            when (change) {
                is ItemChange.Favorite ->
                    api.favoriteItem(token, itemId, FavoriteItemRequestDto(change.isFavorite, deviceId, version))
                is ItemChange.Rename ->
                    api.renameItem(token, itemId, RenameItemRequestDto(change.name, deviceId, version))
                is ItemChange.Description ->
                    api.updateItemContent(token, itemId, UpdateItemContentRequestDto(change.text, deviceId, version))
                is ItemChange.Move ->
                    api.moveItem(token, itemId, MoveItemRequestDto(change.parentId, deviceId, version))
                ItemChange.Archive ->
                    api.archiveItem(token, itemId, DeleteItemRequestDto(deviceId, version))
            }
        )
    } catch (error: NotesConfigurationException) {
        Log.e(TAG, "Item change not sent: ${error.message}")
        Outcome.Failed
    } catch (error: HttpException) {
        if (error.code() == HTTP_UNAUTHORIZED) {
            Outcome.Rejected(access)
        } else {
            Log.w(TAG, "Item change failed with HTTP ${error.code()}")
            Outcome.Failed
        }
    } catch (error: IOException) {
        Log.w(TAG, "Item change failed: ${error.javaClass.simpleName}")
        Outcome.Failed
    } catch (error: JsonDataException) {
        Log.w(TAG, "Item change response could not be decoded: ${error.javaClass.simpleName}")
        Outcome.Failed
    }

    private sealed interface Outcome {
        data class Answer(val answer: MutationResultDto) : Outcome

        data object Failed : Outcome

        data class Rejected(val sent: AccessSnapshot) : Outcome
    }
}
