package com.example.notesapp.data.notes.repository

import android.util.Log
import com.example.notesapp.data.notes.local.DeviceIdStore
import com.example.notesapp.data.notes.mapper.CollectionsMapper
import com.example.notesapp.data.notes.remote.CreateFolderRequestDto
import com.example.notesapp.data.notes.remote.CreateNoteRequestDto
import com.example.notesapp.data.notes.remote.NotesConfigurationException
import com.example.notesapp.data.notes.remote.NotesService
import com.example.notesapp.domain.auth.repository.AccessSnapshot
import com.example.notesapp.domain.auth.repository.ProtectedRequestSession
import com.example.notesapp.domain.auth.repository.RenewalResult
import com.example.notesapp.domain.notes.model.CollectionItemType
import com.example.notesapp.domain.notes.model.CollectionsResult
import com.example.notesapp.domain.notes.model.CreateItemResult
import com.example.notesapp.domain.notes.repository.CollectionsRepository
import com.squareup.moshi.JsonDataException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.HttpException

private const val TAG = "NotesApp/Collections"
private const val HTTP_UNAUTHORIZED = 401

// One request per call, authorized with the session's token; a 401 renews the session and replays it once.
@Singleton
class DefaultCollectionsRepository @Inject constructor(
    private val service: Provider<NotesService>,
    private val session: ProtectedRequestSession,
    private val deviceIds: DeviceIdStore
) : CollectionsRepository {
    override suspend fun loadCollections(generation: Long): CollectionsResult =
        when (val call = authorized(generation, "Collections load") { service.get().listAllItems(it) }) {
            is Call.Answer -> CollectionsResult.Loaded(CollectionsMapper.toCollections(call.value))
            Call.Failed -> CollectionsResult.Failed
            Call.SessionEnded -> CollectionsResult.SessionEnded
        }

    override suspend fun createItem(
        generation: Long,
        type: CollectionItemType,
        parentId: String?,
        name: String,
        sortKey: String
    ): CreateItemResult {
        val call = authorized(generation, "Create item") { token ->
            val deviceId = withContext(Dispatchers.IO) { deviceIds.deviceId() }
            when (type) {
                CollectionItemType.FOLDER ->
                    service.get().createFolder(token, CreateFolderRequestDto(parentId, name, sortKey, deviceId))
                CollectionItemType.NOTE ->
                    service.get().createNote(token, CreateNoteRequestDto(parentId, name, "", sortKey, deviceId))
            }
        }
        return when (call) {
            is Call.Answer -> CreateItemResult.Created
            Call.Failed -> CreateItemResult.Failed
            Call.SessionEnded -> CreateItemResult.SessionEnded
        }
    }

    // An answer from a session that ended or changed while the request ran is discarded.
    private suspend fun <T> authorized(generation: Long, what: String, request: suspend (String) -> T): Call<T> {
        val first = session.currentAccess()?.takeIf { it.generation == generation } ?: return Call.SessionEnded
        return when (val outcome = send(first, what, request)) {
            is Outcome.Answer -> finish(generation, outcome.value)
            Outcome.Failed -> Call.Failed
            is Outcome.Rejected -> replay(generation, what, outcome.sent, request)
        }
    }

    private suspend fun <T> replay(
        generation: Long,
        what: String,
        rejected: AccessSnapshot,
        request: suspend (String) -> T
    ): Call<T> = when (val renewal = session.renew(rejected)) {
        is RenewalResult.Renewed -> when (val outcome = send(renewal.snapshot, what, request)) {
            is Outcome.Answer -> finish(generation, outcome.value)
            Outcome.Failed -> Call.Failed
            is Outcome.Rejected -> {
                Log.w(TAG, "$what retried request rejected again for generation $generation")
                session.reject(outcome.sent)
                Call.SessionEnded
            }
        }
        RenewalResult.SignInRequired, RenewalResult.SessionEnded -> Call.SessionEnded
        RenewalResult.Unavailable -> Call.Failed
    }

    private fun <T> finish(generation: Long, value: T): Call<T> =
        if (session.currentAccess()?.generation != generation) Call.SessionEnded else Call.Answer(value)

    private suspend fun <T> send(access: AccessSnapshot, what: String, request: suspend (String) -> T): Outcome<T> =
        try {
            Outcome.Answer(request("Bearer ${access.accessToken}"))
        } catch (error: NotesConfigurationException) {
            Log.e(TAG, "$what request not sent: ${error.message}")
            Outcome.Failed
        } catch (error: HttpException) {
            if (error.code() == HTTP_UNAUTHORIZED) {
                Outcome.Rejected(access)
            } else {
                Log.w(TAG, "$what request failed with HTTP ${error.code()}")
                Outcome.Failed
            }
        } catch (error: IOException) {
            Log.w(TAG, "$what request failed: ${error.javaClass.simpleName}")
            Outcome.Failed
        } catch (error: JsonDataException) {
            Log.w(TAG, "$what response could not be decoded: ${error.javaClass.simpleName}")
            Outcome.Failed
        }

    private sealed interface Call<out T> {
        data class Answer<T>(val value: T) : Call<T>

        data object Failed : Call<Nothing>

        data object SessionEnded : Call<Nothing>
    }

    private sealed interface Outcome<out T> {
        data class Answer<T>(val value: T) : Outcome<T>

        data object Failed : Outcome<Nothing>

        data class Rejected(val sent: AccessSnapshot) : Outcome<Nothing>
    }
}
