package com.example.notesapp.domain.notes.usecase

import com.example.notesapp.domain.notes.ItemChangeBus
import com.example.notesapp.domain.notes.ItemsChanged
import com.example.notesapp.domain.notes.editor.BodyStyle
import com.example.notesapp.domain.notes.editor.DraftFailure
import com.example.notesapp.domain.notes.editor.DraftStoreException
import com.example.notesapp.domain.notes.editor.DraftSync
import com.example.notesapp.domain.notes.editor.EditorDraft
import com.example.notesapp.domain.notes.editor.KeptDraft
import com.example.notesapp.domain.notes.editor.NoteContentCodec
import com.example.notesapp.domain.notes.editor.PendingSave
import com.example.notesapp.domain.notes.editor.bodyStyle
import com.example.notesapp.domain.notes.editor.reconcileParagraphs
import com.example.notesapp.domain.notes.editor.richtext.LinkSpan
import com.example.notesapp.domain.notes.editor.richtext.MarkSpan
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.domain.notes.editor.styledBody
import com.example.notesapp.domain.notes.repository.NoteSyncRepository
import com.example.notesapp.domain.notes.repository.RemoteNote
import com.example.notesapp.domain.notes.repository.RemoteRead
import com.example.notesapp.domain.notes.repository.RemoteWrite
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val KEPT_SEPARATOR = "\n\n"

sealed interface SyncOutcome {
    // Nothing is waiting to be sent. sync is what the next edit is based on, when it is known.
    data class Saved(val sync: DraftSync?) : SyncOutcome

    // The draft cannot be sent yet: the service requires a title.
    data object Held : SyncOutcome

    data object Failed : SyncOutcome

    data object Conflict : SyncOutcome

    data object SessionEnded : SyncOutcome
}

// The only writer of draft records. One request per note is in flight at a time, and it keeps running after the editor
// is left.
@Singleton
class NoteSyncUseCase @Inject constructor(
    private val remote: NoteSyncRepository,
    private val codec: NoteContentCodec,
    private val bus: ItemChangeBus
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val storeLocks = ConcurrentHashMap<String, Mutex>()
    private val sendLocks = ConcurrentHashMap<String, Mutex>()
    private val acknowledged = ConcurrentHashMap<String, DraftSync>()

    // Persists the edited text. seed describes the loaded note and applies only while no record says otherwise.
    suspend fun write(
        drafts: BoundEditorDraftUseCase,
        noteId: String,
        title: String,
        body: StyledText,
        seed: DraftSync
    ) = locked(drafts, noteId) {
        val current = drafts.load(noteId)
        val known = acknowledged[key(drafts, noteId)]?.takeIf { (it.baseVersion ?: 0) >= (seed.baseVersion ?: 0) }
        val sync = current?.sync ?: known ?: seed
        val blankNewNote = sync.baseVersion == null && sync.pending == null && title.isBlank() && body.text.isBlank() &&
            body.blocks.isEmpty()
        if (blankNewNote) {
            if (current != null && !drafts.discard(noteId, current.generation)) {
                throw DraftStoreException(DraftFailure.INVALID_INPUT)
            }
            false
        } else {
            drafts.persist(noteId, next(current, title, body, sync.copy(dirty = true)))
            true
        }
    }

    fun sync(drafts: BoundEditorDraftUseCase, noteId: String): Deferred<SyncOutcome> = scope.async {
        sendLocks.getOrPut(key(drafts, noteId)) { Mutex() }.withLock {
            try {
                var outcome: SyncOutcome? = null
                while (outcome == null) outcome = step(drafts, noteId)
                outcome
            } catch (error: DraftStoreException) {
                if (error.failure == DraftFailure.SESSION_CHANGED) SyncOutcome.SessionEnded else SyncOutcome.Failed
            }
        }
    }

    suspend fun latest(drafts: BoundEditorDraftUseCase, noteId: String): RemoteRead =
        remote.read(drafts.sessionGeneration, noteId)

    fun paragraphs(content: String) = codec.read(content)

    fun protectedParagraphs(content: String) = codec.readProtected(content)

    // The user's own edit of the latest saved version. The conflicting draft stays beside it, after any one already
    // kept, and is returned.
    suspend fun editLatest(
        drafts: BoundEditorDraftUseCase,
        noteId: String,
        title: String,
        body: StyledText,
        latest: RemoteNote
    ) = locked(drafts, noteId) {
        val current = drafts.load(noteId)
        val earlier = current?.sync?.kept
        val kept = if (current == null || (earlier != null && !current.sync.conflict)) {
            earlier
        } else {
            keptTogether(earlier, current)
        }
        val sync = DraftSync(latest.version, codec.read(latest.content).orEmpty(), kept = kept)
        drafts.persist(noteId, next(current, title, body, sync))
        kept
    }

    // One exchange with the service; null means newer text is waiting and another exchange follows.
    private suspend fun step(drafts: BoundEditorDraftUseCase, noteId: String): SyncOutcome? {
        val stored = locked(drafts, noteId) { drafts.load(noteId) }
            ?: return SyncOutcome.Saved(acknowledged[key(drafts, noteId)])
        val resumed = stored.sync.pending
        return when {
            stored.sync.conflict -> SyncOutcome.Conflict
            resumed != null -> resume(drafts, noteId, resumed)
            !stored.sync.dirty -> SyncOutcome.Saved(stored.sync)
            !sendable(stored.title) -> SyncOutcome.Held
            else -> prepare(drafts, noteId)
        }
    }

    // The one rule for what may be sent: the service refuses a blank name. What a blank title should become is open.
    private fun sendable(title: String) = title.isNotBlank()

    // Persists the request before it is sent, so an unknown outcome can be reconciled after any interruption.
    private suspend fun prepare(drafts: BoundEditorDraftUseCase, noteId: String): SyncOutcome? {
        val creating = locked(drafts, noteId) { drafts.load(noteId)?.sync?.baseVersion == null }
        val sortKey = if (creating) {
            remote.nextRootSortKey(drafts.sessionGeneration) ?: return SyncOutcome.Failed
        } else {
            null
        }
        val request = locked(drafts, noteId) {
            val current = drafts.load(noteId) ?: return@locked null
            val paragraphs = reconcileParagraphs(current.sync.paragraphs, current.styledBody) {
                UUID.randomUUID().toString()
            }
            val content = try {
                codec.write(paragraphs)
            } catch (_: IllegalArgumentException) {
                throw DraftStoreException(DraftFailure.INVALID_INPUT)
            }
            val pending = PendingSave(
                title = current.title,
                body = current.body,
                content = content,
                paragraphs = paragraphs,
                expectedVersion = current.sync.baseVersion,
                sortKey = sortKey,
                style = current.style
            )
            drafts.persist(noteId, resync(current, current.sync.copy(pending = pending)))
            pending
        }
        return request?.let { send(drafts, noteId, it) }
    }

    // A create is replayed as it was. A save is first compared with the stored note.
    private suspend fun resume(drafts: BoundEditorDraftUseCase, noteId: String, request: PendingSave): SyncOutcome? {
        if (request.expectedVersion == null) return send(drafts, noteId, request)
        return when (val read = remote.read(drafts.sessionGeneration, noteId)) {
            is RemoteRead.Found -> when {
                read.note.title == request.title.trim() && read.note.content == request.content ->
                    acknowledge(drafts, noteId, request, read.note)
                read.note.version == request.expectedVersion -> send(drafts, noteId, request)
                else -> conflicted(drafts, noteId)
            }
            RemoteRead.Failed -> SyncOutcome.Failed
            RemoteRead.SessionEnded -> SyncOutcome.SessionEnded
        }
    }

    private suspend fun send(drafts: BoundEditorDraftUseCase, noteId: String, request: PendingSave): SyncOutcome? {
        val generation = drafts.sessionGeneration
        val result = if (request.expectedVersion == null) {
            remote.create(generation, noteId, request)
        } else {
            remote.save(generation, noteId, request)
        }
        return when (result) {
            is RemoteWrite.Saved -> acknowledge(drafts, noteId, request, result.note)
            RemoteWrite.Conflict -> conflicted(drafts, noteId)
            RemoteWrite.Rejected -> {
                update(drafts, noteId) { it.copy(pending = null) }
                SyncOutcome.Failed
            }
            RemoteWrite.Unknown -> SyncOutcome.Failed
            RemoteWrite.SessionEnded -> SyncOutcome.SessionEnded
        }
    }

    // Removes the draft only when it is exactly what was saved; newer text stays and is sent next. A kept conflict
    // draft moves to history first; if that fails the request stays pending, so its replay moves it later.
    private suspend fun acknowledge(
        drafts: BoundEditorDraftUseCase,
        noteId: String,
        request: PendingSave,
        note: RemoteNote
    ): SyncOutcome? {
        val outcome = locked(drafts, noteId) {
            if (drafts.load(noteId)?.sync?.kept != null) drafts.archiveKept(noteId)
            val current = drafts.load(noteId)
            val saved = DraftSync(note.version, request.paragraphs, dirty = false)
            acknowledged[key(drafts, noteId)] = saved
            val newer = current != null && (
                current.title != request.title || current.body != request.body ||
                    current.style != request.style
                )
            when {
                current == null -> Unit
                !newer -> drafts.delete(noteId, current.generation)
                else -> drafts.persist(noteId, resync(current, saved.copy(dirty = newer)))
            }
            if (newer) null else SyncOutcome.Saved(saved)
        }
        bus.announce(ItemsChanged())
        return outcome
    }

    private suspend fun conflicted(drafts: BoundEditorDraftUseCase, noteId: String): SyncOutcome {
        update(drafts, noteId) { it.copy(conflict = true, pending = null) }
        return SyncOutcome.Conflict
    }

    private suspend fun update(drafts: BoundEditorDraftUseCase, noteId: String, change: (DraftSync) -> DraftSync) =
        locked(drafts, noteId) {
            drafts.load(noteId)?.let { drafts.persist(noteId, resync(it, change(it.sync))) }
        }

    private fun next(current: EditorDraft?, title: String, body: StyledText, sync: DraftSync) = EditorDraft(
        title,
        body.text,
        (current?.generation ?: 0) + 1,
        sync,
        body.bodyStyle
    )

    // The same text and formatting under newer synchronization state.
    private fun resync(current: EditorDraft, sync: DraftSync) = EditorDraft(
        current.title,
        current.body,
        current.generation + 1,
        sync,
        current.style
    )

    // The earlier kept text and the conflicting draft, one after the other, each with its own formatting.
    private fun keptTogether(earlier: KeptDraft?, current: EditorDraft): KeptDraft {
        if (earlier == null) {
            return KeptDraft(
                current.title,
                current.body,
                current.style
            )
        }
        val shift = earlier.body.length + KEPT_SEPARATOR.length
        val marks = earlier.style.marks +
            current.style.marks.map { MarkSpan(it.start + shift, it.end + shift, it.marks) }
        val formulas = earlier.style.formulas + current.style.formulas.map { it.copy(offset = it.offset + shift) }
        val links = earlier.style.links +
            current.style.links.map { LinkSpan(it.start + shift, it.end + shift, it.targetId) }
        val blocks = earlier.style.blocks + current.style.blocks.map { it.copy(start = it.start + shift) }
        // The same block can be in both texts; the later copy gets an identity of its own.
        val taken = earlier.style.codes.map { it.id }.toSet()
        val codes = earlier.style.codes + current.style.codes.map {
            it.shifted(shift).copy(id = if (it.id in taken) UUID.randomUUID().toString() else it.id)
        }
        val body = earlier.body + KEPT_SEPARATOR + current.body
        return KeptDraft(current.title, body, BodyStyle(marks, formulas, links, blocks, codes))
    }

    private suspend fun <T> locked(drafts: BoundEditorDraftUseCase, noteId: String, block: suspend () -> T): T =
        storeLocks.getOrPut(key(drafts, noteId)) { Mutex() }.withLock { block() }

    private fun key(drafts: BoundEditorDraftUseCase, noteId: String) = "${drafts.sessionGeneration}:$noteId"
}
