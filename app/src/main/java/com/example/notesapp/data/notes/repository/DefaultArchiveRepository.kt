package com.example.notesapp.data.notes.repository

import android.util.Log
import com.example.notesapp.data.notes.local.DeviceIdStore
import com.example.notesapp.data.notes.remote.DeleteItemRequestDto
import com.example.notesapp.data.notes.remote.MutationResultDto
import com.example.notesapp.data.notes.remote.NotesConfigurationException
import com.example.notesapp.data.notes.remote.NotesService
import com.example.notesapp.domain.auth.repository.AccessSnapshot
import com.example.notesapp.domain.auth.repository.ProtectedRequestSession
import com.example.notesapp.domain.auth.repository.RenewalResult
import com.example.notesapp.domain.notes.model.ArchiveResult
import com.example.notesapp.domain.notes.model.NoteTitle
import com.example.notesapp.domain.notes.repository.ArchiveRepository
import com.squareup.moshi.JsonDataException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.HttpException

private const val TAG = "NotesApp/Archive"
private const val HTTP_UNAUTHORIZED = 401
private const val STATUS_MERGED = "merged"

// One archive request per call; a 401 renews the session and replays the request once, as the Home reads do.
@Singleton
class DefaultArchiveRepository @Inject constructor(
    private val service: Provider<NotesService>,
    private val session: ProtectedRequestSession,
    private val deviceIds: DeviceIdStore
) : ArchiveRepository {
    override suspend fun archive(generation: Long, note: NoteTitle): ArchiveResult {
        if (!note.editable) return ArchiveResult.Failed
        val version = note.version ?: return ArchiveResult.Failed
        val first = session.currentAccess()?.takeIf { it.generation == generation }
            ?: return ArchiveResult.SessionEnded
        return when (val outcome = send(first, note.id, version)) {
            is Outcome.Answer -> finish(generation, note.id, outcome.answer)
            Outcome.Failed -> ArchiveResult.Failed
            is Outcome.Rejected -> replay(generation, note.id, version, outcome.sent)
        }
    }

    private suspend fun replay(generation: Long, noteId: String, version: Long, sent: AccessSnapshot): ArchiveResult =
        when (val renewal = session.renew(sent)) {
            is RenewalResult.Renewed -> when (val outcome = send(renewal.snapshot, noteId, version)) {
                is Outcome.Answer -> finish(generation, noteId, outcome.answer)
                Outcome.Failed -> ArchiveResult.Failed
                is Outcome.Rejected -> {
                    Log.w(TAG, "Archive request rejected again for generation $generation")
                    session.reject(outcome.sent)
                    ArchiveResult.SessionEnded
                }
            }
            RenewalResult.SignInRequired, RenewalResult.SessionEnded -> ArchiveResult.SessionEnded
            RenewalResult.Unavailable -> ArchiveResult.Failed
        }

    // An answer from a session that ended or changed while the request ran is discarded.
    private fun finish(generation: Long, noteId: String, answer: MutationResultDto): ArchiveResult {
        if (session.currentAccess()?.generation != generation) return ArchiveResult.SessionEnded
        return if (answer.status == STATUS_MERGED) ArchiveResult.Archived(noteId) else ArchiveResult.Failed
    }

    private suspend fun send(access: AccessSnapshot, noteId: String, version: Long): Outcome = try {
        val deviceId = withContext(Dispatchers.IO) { deviceIds.deviceId() }
        Outcome.Answer(
            service.get().archiveItem(
                "Bearer ${access.accessToken}",
                noteId,
                DeleteItemRequestDto(deviceId = deviceId, lastSyncedVersion = version)
            )
        )
    } catch (error: NotesConfigurationException) {
        Log.e(TAG, "Archive request not sent: ${error.message}")
        Outcome.Failed
    } catch (error: HttpException) {
        if (error.code() == HTTP_UNAUTHORIZED) {
            Outcome.Rejected(access)
        } else {
            Log.w(TAG, "Archive request failed with HTTP ${error.code()}")
            Outcome.Failed
        }
    } catch (error: IOException) {
        Log.w(TAG, "Archive request failed: ${error.javaClass.simpleName}")
        Outcome.Failed
    } catch (error: JsonDataException) {
        Log.w(TAG, "Archive response could not be decoded: ${error.javaClass.simpleName}")
        Outcome.Failed
    }

    private sealed interface Outcome {
        data class Answer(val answer: MutationResultDto) : Outcome

        data object Failed : Outcome

        data class Rejected(val sent: AccessSnapshot) : Outcome
    }
}
