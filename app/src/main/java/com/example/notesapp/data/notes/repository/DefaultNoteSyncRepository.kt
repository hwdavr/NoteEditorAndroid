package com.example.notesapp.data.notes.repository

import android.util.Log
import com.example.notesapp.data.notes.local.DeviceIdStore
import com.example.notesapp.data.notes.remote.CreateNoteRequestDto
import com.example.notesapp.data.notes.remote.NoteItemDto
import com.example.notesapp.data.notes.remote.NotesService
import com.example.notesapp.data.notes.remote.SaveNoteRequestDto
import com.example.notesapp.domain.auth.repository.ProtectedRequestSession
import com.example.notesapp.domain.notes.editor.PendingSave
import com.example.notesapp.domain.notes.model.SortKeys
import com.example.notesapp.domain.notes.repository.NoteSyncRepository
import com.example.notesapp.domain.notes.repository.RemoteNote
import com.example.notesapp.domain.notes.repository.RemoteRead
import com.example.notesapp.domain.notes.repository.RemoteWrite
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.HttpException

private const val TAG = "NotesApp/NoteSync"
private const val STATUS_MERGED = "merged"
private const val HTTP_BAD_REQUEST = 400
private const val HTTP_UNAUTHORIZED = 401
private const val HTTP_FORBIDDEN = 403
private const val HTTP_NOT_FOUND = 404
private const val HTTP_CONFLICT = 409
private val REFUSALS = setOf(HTTP_BAD_REQUEST, HTTP_FORBIDDEN, HTTP_NOT_FOUND)

@Singleton
class DefaultNoteSyncRepository @Inject constructor(
    private val service: Provider<NotesService>,
    private val session: ProtectedRequestSession,
    private val deviceIds: DeviceIdStore
) : NoteSyncRepository {
    private val requests = AuthorizedNotesRequest(session, TAG)

    override suspend fun create(generation: Long, noteId: String, request: PendingSave): RemoteWrite =
        write(generation, "Note create") { token ->
            val body = CreateNoteRequestDto(
                request.parentId,
                request.title.trim(),
                request.content,
                checkNotNull(request.sortKey),
                deviceId(),
                noteId
            )
            service.get().createNote(token, body)
        }

    override suspend fun save(generation: Long, noteId: String, request: PendingSave): RemoteWrite =
        write(generation, "Note save") { token ->
            val body = SaveNoteRequestDto(
                request.title.trim(),
                request.content,
                deviceId(),
                checkNotNull(request.expectedVersion)
            )
            val result = service.get().saveNote(token, noteId, body)
            result.item.takeIf { result.status == STATUS_MERGED }
        }

    override suspend fun read(generation: Long, noteId: String): RemoteRead = when (
        val call = requests.authorized(generation, "Note read") { service.get().listNotes(it, "note") }
    ) {
        is AuthorizedNotesRequest.Call.Answer ->
            call.value.singleOrNull { it.id == noteId && it.deletedAt == null }?.let(::remote)
                ?.let { RemoteRead.Found(it) } ?: RemoteRead.Failed
        AuthorizedNotesRequest.Call.Failed -> RemoteRead.Failed
        AuthorizedNotesRequest.Call.SessionEnded -> RemoteRead.SessionEnded
    }

    override suspend fun nextRootSortKey(generation: Long): String? {
        val call = requests.authorized(generation, "Sort key read") { service.get().listNotes(it) }
        return (call as? AuthorizedNotesRequest.Call.Answer)?.let { answer ->
            SortKeys.after(answer.value.filter { it.parentId == null }.map { it.sortKey.orEmpty() })
        }
    }

    private suspend fun write(generation: Long, what: String, send: suspend (String) -> NoteItemDto?): RemoteWrite {
        val call = requests.authorized(generation, what) { token ->
            try {
                send(token)?.let(::remote)?.let { RemoteWrite.Saved(it) } ?: RemoteWrite.Unknown
            } catch (error: HttpException) {
                // A rejected session must reach the shared renew-and-replay handling.
                if (error.code() == HTTP_UNAUTHORIZED) throw error
                Log.w(TAG, "$what answered HTTP ${error.code()}")
                when (error.code()) {
                    HTTP_CONFLICT -> RemoteWrite.Conflict
                    in REFUSALS -> RemoteWrite.Rejected
                    else -> RemoteWrite.Unknown
                }
            }
        }
        return when (call) {
            is AuthorizedNotesRequest.Call.Answer -> call.value
            AuthorizedNotesRequest.Call.Failed -> RemoteWrite.Unknown
            AuthorizedNotesRequest.Call.SessionEnded -> RemoteWrite.SessionEnded
        }
    }

    private suspend fun deviceId(): String = withContext(Dispatchers.IO) { deviceIds.deviceId() }

    private fun remote(item: NoteItemDto): RemoteNote? =
        item.version?.let { RemoteNote(item.name.orEmpty(), item.content.orEmpty(), it) }
}
