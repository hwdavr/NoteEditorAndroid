package com.example.notesapp.data.notes.repository

import android.util.Log
import com.example.notesapp.data.notes.remote.NoteItemDto
import com.example.notesapp.data.notes.remote.NotesConfigurationException
import com.example.notesapp.data.notes.remote.NotesService
import com.example.notesapp.domain.auth.repository.AccessSnapshot
import com.example.notesapp.domain.auth.repository.ProtectedRequestSession
import com.example.notesapp.domain.auth.repository.RenewalResult
import com.example.notesapp.domain.notes.model.NoteTitle
import com.example.notesapp.domain.notes.model.NoteTitleResult
import com.example.notesapp.domain.notes.repository.NoteTitleRepository
import com.squareup.moshi.JsonDataException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import retrofit2.HttpException

private const val TAG = "NotesApp/NoteTitles"
private const val HTTP_UNAUTHORIZED = 401

// Each load sends at most two requests: the original and one replay after a successful renewal of the same session.
@Singleton
class DefaultNoteTitleRepository @Inject constructor(
    private val service: Provider<NotesService>,
    private val session: ProtectedRequestSession
) : NoteTitleRepository {
    override suspend fun loadTitles(generation: Long): NoteTitleResult {
        val first = session.currentAccess()?.takeIf { it.generation == generation }
            ?: return NoteTitleResult.SessionEnded
        return when (val outcome = request(first)) {
            is Outcome.Titles -> finish(generation, outcome.items)
            Outcome.Failed -> NoteTitleResult.Failed
            is Outcome.Rejected -> replay(generation, outcome.sent)
        }
    }

    private suspend fun replay(generation: Long, rejected: AccessSnapshot): NoteTitleResult =
        when (val renewal = session.renew(rejected)) {
            is RenewalResult.Renewed -> when (val outcome = request(renewal.snapshot)) {
                is Outcome.Titles -> finish(generation, outcome.items)
                Outcome.Failed -> NoteTitleResult.Failed
                is Outcome.Rejected -> {
                    Log.w(TAG, "Retried request rejected again for generation $generation")
                    session.reject(outcome.sent)
                    NoteTitleResult.SessionEnded
                }
            }
            RenewalResult.SignInRequired, RenewalResult.SessionEnded -> NoteTitleResult.SessionEnded
            RenewalResult.Unavailable -> NoteTitleResult.Failed
        }

    // Results from a session that ended or changed while the request ran are discarded.
    private fun finish(generation: Long, items: List<NoteItemDto>): NoteTitleResult {
        if (session.currentAccess()?.generation != generation) return NoteTitleResult.SessionEnded
        return NoteTitleResult.Loaded(items.mapNotNull(::toNoteTitle))
    }

    private fun toNoteTitle(item: NoteItemDto): NoteTitle? {
        val id = item.id?.trim().orEmpty()
        if (id.isEmpty()) return null
        return NoteTitle(id, item.name?.trim()?.takeIf { it.isNotEmpty() })
    }

    private suspend fun request(access: AccessSnapshot): Outcome = try {
        Outcome.Titles(service.get().listNotes("Bearer ${access.accessToken}"))
    } catch (error: NotesConfigurationException) {
        Log.e(TAG, "Notes request not sent: ${error.message}")
        Outcome.Failed
    } catch (error: HttpException) {
        if (error.code() == HTTP_UNAUTHORIZED) {
            Outcome.Rejected(access)
        } else {
            Log.w(TAG, "Notes request failed with HTTP ${error.code()}")
            Outcome.Failed
        }
    } catch (error: IOException) {
        Log.w(TAG, "Notes request failed: ${error.javaClass.simpleName}")
        Outcome.Failed
    } catch (error: JsonDataException) {
        Log.w(TAG, "Notes response could not be decoded: ${error.javaClass.simpleName}")
        Outcome.Failed
    }

    private sealed interface Outcome {
        data class Titles(val items: List<NoteItemDto>) : Outcome

        data object Failed : Outcome

        data class Rejected(val sent: AccessSnapshot) : Outcome
    }
}
