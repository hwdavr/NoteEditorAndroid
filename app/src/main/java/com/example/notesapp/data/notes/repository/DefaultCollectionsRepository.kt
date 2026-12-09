package com.example.notesapp.data.notes.repository

import android.util.Log
import com.example.notesapp.data.notes.mapper.CollectionsMapper
import com.example.notesapp.data.notes.remote.NoteItemDto
import com.example.notesapp.data.notes.remote.NotesConfigurationException
import com.example.notesapp.data.notes.remote.NotesService
import com.example.notesapp.domain.auth.repository.AccessSnapshot
import com.example.notesapp.domain.auth.repository.ProtectedRequestSession
import com.example.notesapp.domain.auth.repository.RenewalResult
import com.example.notesapp.domain.notes.model.CollectionsResult
import com.example.notesapp.domain.notes.repository.CollectionsRepository
import com.squareup.moshi.JsonDataException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import retrofit2.HttpException

private const val TAG = "NotesApp/Collections"
private const val HTTP_UNAUTHORIZED = 401

// One list request per load, including deleted items; a 401 renews the session and replays it once.
@Singleton
class DefaultCollectionsRepository @Inject constructor(
    private val service: Provider<NotesService>,
    private val session: ProtectedRequestSession
) : CollectionsRepository {
    override suspend fun loadCollections(generation: Long): CollectionsResult {
        val first = session.currentAccess()?.takeIf { it.generation == generation }
            ?: return CollectionsResult.SessionEnded
        return when (val outcome = request(first)) {
            is Outcome.Items -> finish(generation, outcome.items)
            Outcome.Failed -> CollectionsResult.Failed
            is Outcome.Rejected -> replay(generation, outcome.sent)
        }
    }

    private suspend fun replay(generation: Long, rejected: AccessSnapshot): CollectionsResult =
        when (val renewal = session.renew(rejected)) {
            is RenewalResult.Renewed -> when (val outcome = request(renewal.snapshot)) {
                is Outcome.Items -> finish(generation, outcome.items)
                Outcome.Failed -> CollectionsResult.Failed
                is Outcome.Rejected -> {
                    Log.w(TAG, "Retried request rejected again for generation $generation")
                    session.reject(outcome.sent)
                    CollectionsResult.SessionEnded
                }
            }
            RenewalResult.SignInRequired, RenewalResult.SessionEnded -> CollectionsResult.SessionEnded
            RenewalResult.Unavailable -> CollectionsResult.Failed
        }

    // Results from a session that ended or changed while the request ran are discarded.
    private fun finish(generation: Long, items: List<NoteItemDto>): CollectionsResult {
        if (session.currentAccess()?.generation != generation) return CollectionsResult.SessionEnded
        return CollectionsResult.Loaded(CollectionsMapper.toCollections(items))
    }

    private suspend fun request(access: AccessSnapshot): Outcome = try {
        Outcome.Items(service.get().listAllItems("Bearer ${access.accessToken}"))
    } catch (error: NotesConfigurationException) {
        Log.e(TAG, "Collections request not sent: ${error.message}")
        Outcome.Failed
    } catch (error: HttpException) {
        if (error.code() == HTTP_UNAUTHORIZED) {
            Outcome.Rejected(access)
        } else {
            Log.w(TAG, "Collections request failed with HTTP ${error.code()}")
            Outcome.Failed
        }
    } catch (error: IOException) {
        Log.w(TAG, "Collections request failed: ${error.javaClass.simpleName}")
        Outcome.Failed
    } catch (error: JsonDataException) {
        Log.w(TAG, "Collections response could not be decoded: ${error.javaClass.simpleName}")
        Outcome.Failed
    }

    private sealed interface Outcome {
        data class Items(val items: List<NoteItemDto>) : Outcome

        data object Failed : Outcome

        data class Rejected(val sent: AccessSnapshot) : Outcome
    }
}
