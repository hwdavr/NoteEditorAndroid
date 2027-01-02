package com.example.notesapp.data.notes.repository

import android.util.Log
import com.example.notesapp.data.notes.remote.FULL_ACCESS_ROLE
import com.example.notesapp.data.notes.remote.NoteItemDto
import com.example.notesapp.data.notes.remote.NotesConfigurationException
import com.example.notesapp.data.notes.remote.NotesService
import com.example.notesapp.domain.auth.repository.AccessSnapshot
import com.example.notesapp.domain.auth.repository.ProtectedRequestSession
import com.example.notesapp.domain.auth.repository.RenewalResult
import com.example.notesapp.domain.notes.editor.DraftAccountIdentity
import com.example.notesapp.domain.notes.editor.EditorContentAccess
import com.example.notesapp.domain.notes.editor.EditorNote
import com.example.notesapp.domain.notes.editor.EditorNoteLoadException
import com.example.notesapp.domain.notes.editor.EditorNoteLoadFailure
import com.example.notesapp.domain.notes.editor.NoteContentCodec
import com.example.notesapp.domain.notes.editor.VerifiedDraftAccount
import com.example.notesapp.domain.notes.repository.EditorNoteRepository
import com.squareup.moshi.JsonDataException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import retrofit2.HttpException

private const val TAG = "NotesApp/EditorNote"
private const val HTTP_UNAUTHORIZED = 401
private const val MAX_NOTE_ID_LENGTH = 1024

/** Loads the original item and never treats a flattened preview as editable source. */
@Singleton
class DefaultEditorNoteRepository @Inject constructor(
    private val service: Provider<NotesService>,
    private val session: ProtectedRequestSession,
    private val account: VerifiedDraftAccount,
    private val codec: NoteContentCodec
) : EditorNoteRepository {
    override suspend fun load(noteId: String, sessionGeneration: Long): EditorNote {
        if (noteId.isBlank() || noteId.length > MAX_NOTE_ID_LENGTH) {
            throw EditorNoteLoadException(EditorNoteLoadFailure.NOT_FOUND)
        }
        val identity = account.currentIdentity()
            ?: throw EditorNoteLoadException(EditorNoteLoadFailure.SESSION_UNAVAILABLE)
        if (identity.generation != sessionGeneration) {
            throw EditorNoteLoadException(EditorNoteLoadFailure.SESSION_CHANGED)
        }
        val first = session.currentAccess()?.takeIf { it.generation == sessionGeneration }
            ?: throw EditorNoteLoadException(EditorNoteLoadFailure.SESSION_CHANGED)
        return when (val initial = request(first)) {
            is Outcome.Items -> finish(noteId, identity, sessionGeneration, initial.items)
            Outcome.Failed -> throw EditorNoteLoadException(EditorNoteLoadFailure.UNAVAILABLE)
            is Outcome.Rejected -> replay(noteId, identity, sessionGeneration, initial.sent)
        }
    }

    private suspend fun replay(
        noteId: String,
        identity: DraftAccountIdentity,
        generation: Long,
        rejected: AccessSnapshot
    ): EditorNote = when (val renewal = session.renew(rejected)) {
        is RenewalResult.Renewed -> {
            if (renewal.snapshot.generation != generation) {
                throw EditorNoteLoadException(EditorNoteLoadFailure.SESSION_CHANGED)
            }
            when (val outcome = request(renewal.snapshot)) {
                is Outcome.Items -> finish(noteId, identity, generation, outcome.items)
                Outcome.Failed -> throw EditorNoteLoadException(EditorNoteLoadFailure.UNAVAILABLE)
                is Outcome.Rejected -> {
                    session.reject(outcome.sent)
                    throw EditorNoteLoadException(EditorNoteLoadFailure.SESSION_CHANGED)
                }
            }
        }
        RenewalResult.SignInRequired, RenewalResult.SessionEnded ->
            throw EditorNoteLoadException(EditorNoteLoadFailure.SESSION_CHANGED)
        RenewalResult.Unavailable -> throw EditorNoteLoadException(EditorNoteLoadFailure.UNAVAILABLE)
    }

    private fun finish(
        noteId: String,
        identity: DraftAccountIdentity,
        generation: Long,
        items: List<NoteItemDto>
    ): EditorNote {
        if (session.currentAccess()?.generation != generation || account.currentIdentity() != identity) {
            throw EditorNoteLoadException(EditorNoteLoadFailure.SESSION_CHANGED)
        }
        val matches = items.filter { it.id == noteId && it.deletedAt == null && it.type == "note" }
        if (matches.size != 1) throw EditorNoteLoadException(EditorNoteLoadFailure.NOT_FOUND)
        val item = matches.single()
        val paragraphs = codec.read(item.content)
        val access = when {
            item.accessRole != FULL_ACCESS_ROLE -> EditorContentAccess.READ_ONLY
            paragraphs == null || item.version == null -> EditorContentAccess.UNSUPPORTED
            else -> EditorContentAccess.EDITABLE
        }
        return EditorNote(
            id = noteId,
            title = item.name,
            rawContent = item.content,
            access = access,
            version = item.version,
            isFavorite = item.isFavorite == true,
            parentId = item.parentId,
            paragraphs = paragraphs ?: codec.readProtected(item.content).orEmpty()
        )
    }

    private suspend fun request(access: AccessSnapshot): Outcome = try {
        Outcome.Items(service.get().listNotes("Bearer ${access.accessToken}", "note"))
    } catch (error: Exception) {
        when (error) {
            is HttpException -> if (error.code() == HTTP_UNAUTHORIZED) {
                Outcome.Rejected(access)
            } else {
                Log.w(TAG, "Editor note request failed with HTTP ${error.code()}")
                Outcome.Failed
            }
            is NotesConfigurationException, is IOException, is JsonDataException -> {
                Log.w(TAG, "Editor note request unavailable: ${error.javaClass.simpleName}")
                Outcome.Failed
            }
            else -> throw error
        }
    }

    private sealed interface Outcome {
        data class Items(val items: List<NoteItemDto>) : Outcome
        data class Rejected(val sent: AccessSnapshot) : Outcome
        data object Failed : Outcome
    }
}
