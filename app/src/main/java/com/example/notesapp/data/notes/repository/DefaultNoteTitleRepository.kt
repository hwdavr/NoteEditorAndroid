package com.example.notesapp.data.notes.repository

import android.util.Log
import com.example.notesapp.data.notes.mapper.HomePreviewContentMapper
import com.example.notesapp.data.notes.remote.FULL_ACCESS_ROLE
import com.example.notesapp.data.notes.remote.NoteItemDto
import com.example.notesapp.data.notes.remote.NotesConfigurationException
import com.example.notesapp.data.notes.remote.NotesService
import com.example.notesapp.domain.auth.repository.AccessSnapshot
import com.example.notesapp.domain.auth.repository.ProtectedRequestSession
import com.example.notesapp.domain.auth.repository.RenewalResult
import com.example.notesapp.domain.notes.model.FolderPreview
import com.example.notesapp.domain.notes.model.HomePreview
import com.example.notesapp.domain.notes.model.HomePreviewResult
import com.example.notesapp.domain.notes.model.NoteTitle
import com.example.notesapp.domain.notes.model.NoteTitleResult
import com.example.notesapp.domain.notes.repository.HomePreviewRepository
import com.example.notesapp.domain.notes.repository.NoteTitleRepository
import com.squareup.moshi.JsonDataException
import java.io.IOException
import java.time.Instant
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
) : NoteTitleRepository, HomePreviewRepository {
    override suspend fun loadTitles(generation: Long): NoteTitleResult {
        val first = session.currentAccess()?.takeIf { it.generation == generation }
            ?: return NoteTitleResult.SessionEnded
        return when (val outcome = request(first)) {
            is Outcome.Titles -> finish(generation, outcome.items)
            Outcome.Failed -> NoteTitleResult.Failed
            is Outcome.Rejected -> replay(generation, outcome.sent)
        }
    }

    override suspend fun loadPreview(generation: Long): HomePreviewResult {
        val first = session.currentAccess()?.takeIf { it.generation == generation }
            ?: return HomePreviewResult.SessionEnded
        return when (val initial = request(first)) {
            is Outcome.Rejected -> replayPreview(generation, initial.sent)
            else -> finishPreview(generation, initial)
        }
    }

    private suspend fun replayPreview(generation: Long, rejected: AccessSnapshot): HomePreviewResult {
        return when (val renewal = session.renew(rejected)) {
            is RenewalResult.Renewed -> when (val replay = request(renewal.snapshot)) {
                is Outcome.Rejected -> {
                    session.reject(replay.sent)
                    HomePreviewResult.SessionEnded
                }
                else -> finishPreview(generation, replay)
            }
            RenewalResult.SignInRequired, RenewalResult.SessionEnded -> HomePreviewResult.SessionEnded
            RenewalResult.Unavailable -> HomePreviewResult.Failed
        }
    }

    private fun finishPreview(generation: Long, outcome: Outcome): HomePreviewResult {
        if (session.currentAccess()?.generation != generation) return HomePreviewResult.SessionEnded
        return when (outcome) {
            is Outcome.Titles -> HomePreviewResult.Loaded(mapPreview(outcome.items))
            Outcome.Failed -> HomePreviewResult.Failed
            is Outcome.Rejected -> HomePreviewResult.SessionEnded
        }
    }

    private fun mapPreview(items: List<NoteItemDto>): HomePreview {
        val unique = linkedMapOf<String, NoteItemDto>()
        items.forEach { item ->
            val id = item.id?.trim().orEmpty()
            if (id.isNotEmpty() && item.deletedAt == null && item.type in setOf("folder", "note")) {
                unique.putIfAbsent(id, item)
            }
        }
        val folders = unique.mapNotNull { (id, item) ->
            val timestamp = item.updatedAt?.let { value -> runCatching { Instant.parse(value) }.getOrNull() }
            val name = item.name?.trim().orEmpty()
            if (item.type == "folder" && timestamp != null && name.isNotEmpty()) Triple(id, name, timestamp) else null
        }.sortedWith(compareByDescending<Triple<String, String, Instant>> { it.third }.thenBy { it.first })
        val counts = folders.associate { it.first to 0 }.toMutableMap()
        val notes = unique.values.filter { it.type == "note" }.map { note ->
            note to folderAncestors(note.parentId, unique).filter { it in counts }
        }
        notes.forEach { (_, ancestors) -> ancestors.forEach { counts[it] = counts.getValue(it) + 1 } }
        return HomePreview(
            folders.map { (id, name) -> FolderPreview(id, name, counts.getValue(id)) },
            notes.mapNotNull { (note, ancestors) -> toNoteTitle(note, ancestors.toSet()) }
        )
    }

    // A note's folder ancestors, nearest first. Counts and folder filters both use this walk, so they always agree.
    private fun folderAncestors(parentId: String?, folders: Map<String, NoteItemDto>): List<String> {
        val ancestors = mutableListOf<String>()
        val visited = mutableSetOf<String>()
        var parent = parentId
        while (parent != null && visited.add(parent)) {
            ancestors += parent
            parent = folders[parent]?.takeIf { it.type == "folder" }?.parentId
        }
        return ancestors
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

    private fun toNoteTitle(item: NoteItemDto, folderIds: Set<String> = emptySet()): NoteTitle? {
        val id = item.id?.trim().orEmpty()
        if (id.isEmpty()) return null
        return NoteTitle(
            id = id,
            title = item.name?.trim()?.takeIf { it.isNotEmpty() },
            body = HomePreviewContentMapper.toPreviewText(item.content),
            folderIds = folderIds,
            version = item.version,
            editable = item.accessRole == FULL_ACCESS_ROLE,
            isFavorite = item.isFavorite == true,
            parentId = item.parentId?.trim()?.takeIf { it.isNotEmpty() }
        )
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
