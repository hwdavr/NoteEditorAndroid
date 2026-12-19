package com.example.notesapp.ui.editor.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.notesapp.domain.notes.editor.DraftStoreException
import com.example.notesapp.domain.notes.editor.DraftSync
import com.example.notesapp.domain.notes.editor.EditorContentAccess
import com.example.notesapp.domain.notes.editor.EditorDraft
import com.example.notesapp.domain.notes.editor.EditorNote
import com.example.notesapp.domain.notes.editor.EditorNoteLoadException
import com.example.notesapp.domain.notes.editor.KeptDraft
import com.example.notesapp.domain.notes.model.CollectionItemType
import com.example.notesapp.domain.notes.repository.RemoteNote
import com.example.notesapp.domain.notes.repository.RemoteRead
import com.example.notesapp.domain.notes.usecase.BoundEditorDraftUseCase
import com.example.notesapp.domain.notes.usecase.LoadEditorNoteUseCase
import com.example.notesapp.domain.notes.usecase.NoteSyncUseCase
import com.example.notesapp.domain.notes.usecase.SyncOutcome
import com.example.notesapp.ui.items.viewmodel.ItemTarget
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val TAG = "NotesApp/EditorViewModel"

enum class EditorAccess { EDITABLE, READ_ONLY, UNSUPPORTED }

enum class EditorSource { REMOTE, LOCAL }

data class EditorInitialNote(
    val id: String,
    val title: String? = null,
    val body: String? = null,
    val access: EditorAccess,
    val isNew: Boolean,
    val source: EditorSource = if (isNew) EditorSource.LOCAL else EditorSource.REMOTE
)

enum class DraftStatus { NONE, WRITING, SAVED, ERROR }

data class EditorUiState(
    val title: String = "",
    val body: String = "",
    val access: EditorAccess = EditorAccess.READ_ONLY,
    val loading: Boolean = true,
    val loadError: Boolean = false,
    val sessionEnded: Boolean = false,
    val status: DraftStatus = DraftStatus.NONE,
    val leaveError: Boolean = false,
    val more: Boolean = false,
    val saveError: Boolean = false,
    val conflict: ConflictUi? = null,
    // The saved note the More actions act on; null while any of them would be unsafe.
    val actionTarget: ItemTarget? = null,
    val isFavorite: Boolean = false,
    val actionRunning: Boolean = false,
    // True once the note is known to exist remotely with nothing waiting to be sent.
    val synced: Boolean = false,
    // True while the favorite or archive failure dialog is up; like any dialog it hides the passive status.
    val actionFailureShown: Boolean = false
) {
    // The top-bar status and the draft banner, derived from the fields above.
    val display: EditorStatusDisplay get() = deriveEditorStatus(this)
}

// PROMPT is the dialog, DRAFT the conflicting text, LATEST the saved version, ERROR a failed load of that version.
enum class ConflictView { PROMPT, DRAFT, LATEST, ERROR }

data class ConflictUi(val view: ConflictView, val draftTitle: String, val draftBody: String)

class EditorViewModel(
    private val initial: EditorInitialNote,
    private val drafts: BoundEditorDraftUseCase,
    private val loadNote: LoadEditorNoteUseCase,
    private val syncer: NoteSyncUseCase
) : ViewModel() {
    private val mutableState = MutableStateFlow(EditorUiState())
    val state = mutableState.asStateFlow()
    private val events = Channel<Unit>(Channel.BUFFERED)
    val backEvents = events.receiveAsFlow()
    private val mutex = Mutex()
    private var revision = 0L
    private var savedRevision = 0L
    private var abandoning = false
    private var loadStarted = false
    private var seed = DraftSync()
    private var note: EditorNote? = null
    private var latest: RemoteNote? = null
    private var refreshing = false

    init {
        viewModelScope.launch {
            drafts.identityChanges.collect {
                if (!drafts.isBoundSessionCurrent()) showSessionEnded()
            }
        }
        load()
    }

    fun load() {
        if (mutableState.value.loading && loadStarted) return
        loadStarted = true
        mutableState.value = EditorUiState()
        viewModelScope.launch {
            try {
                val remote = if (initial.source == EditorSource.REMOTE) {
                    loadNote(initial.id, drafts.sessionGeneration)
                } else {
                    null
                }
                if (!drafts.isBoundSessionCurrent()) return@launch
                val draft = drafts.load(initial.id)
                if (!drafts.isBoundSessionCurrent()) return@launch
                show(remote, draft)
            } catch (error: DraftStoreException) {
                showLoadFailure(error)
            } catch (error: EditorNoteLoadException) {
                showLoadFailure(error)
            } finally {
                loadStarted = false
            }
        }
    }

    // Unsent or conflicting draft text wins over the loaded note; an acknowledged record does not.
    private fun show(remote: EditorNote?, draft: EditorDraft?) {
        note = remote
        seed = DraftSync(remote?.version, remote?.paragraphs.orEmpty(), dirty = false)
        val unsent = draft?.takeIf { it.sync.dirty || it.sync.conflict }
        val access = when (remote?.access) {
            EditorContentAccess.EDITABLE -> EditorAccess.EDITABLE
            EditorContentAccess.READ_ONLY -> EditorAccess.READ_ONLY
            EditorContentAccess.UNSUPPORTED -> EditorAccess.UNSUPPORTED
            null -> initial.access
        }
        val remoteBody = remote?.let {
            if (it.paragraphs.isEmpty()) it.rawContent.orEmpty() else it.paragraphs.joinToString("\n") { p -> p.text }
        }
        val kept = draft?.sync?.kept
        val conflict = when {
            draft?.sync?.conflict == true -> ConflictUi(ConflictView.PROMPT, draft.title, draft.body)
            kept != null -> ConflictUi(ConflictView.LATEST, kept.title, kept.body)
            else -> null
        }
        mutableState.value = EditorUiState(
            title = unsent?.title ?: remote?.title ?: initial.title.orEmpty(),
            body = unsent?.body ?: remoteBody ?: initial.body.orEmpty(),
            access = access,
            loading = false,
            status = if (unsent != null) DraftStatus.SAVED else DraftStatus.NONE,
            conflict = conflict,
            isFavorite = remote?.isFavorite == true,
            actionFailureShown = mutableState.value.actionFailureShown
        )
        publishTarget()
        if (unsent != null && !unsent.sync.conflict && access == EditorAccess.EDITABLE) synchronize()
    }

    private fun showLoadFailure(error: Exception) {
        Log.w(TAG, "Unable to load editor: ${error.javaClass.simpleName}")
        if (drafts.isBoundSessionCurrent()) {
            mutableState.value = EditorUiState(loading = false, loadError = true)
        } else {
            showSessionEnded()
        }
    }

    private fun showSessionEnded() {
        note = null
        latest = null
        seed = DraftSync()
        mutableState.value = EditorUiState(loading = false, sessionEnded = true)
    }

    fun titleChanged(value: String) = edit(value, mutableState.value.body)
    fun bodyChanged(value: String) = edit(mutableState.value.title, value)

    private fun edit(title: String, body: String) {
        val current = mutableState.value
        val unchanged = title == current.title && body == current.body
        if (!drafts.isBoundSessionCurrent() || !acceptsEdits(current) || unchanged) return
        revision++
        mutableState.value = current.copy(title = title, body = body, status = DraftStatus.WRITING, actionTarget = null)
        viewModelScope.launch { if (persistPending()) synchronize() }
    }

    private fun acceptsEdits(current: EditorUiState): Boolean {
        val busy = current.loading || current.actionRunning || refreshing
        val recovering = current.conflict?.view.let { it != null && it != ConflictView.LATEST }
        return !busy && !recovering && current.access == EditorAccess.EDITABLE
    }

    private suspend fun persistPending(): Boolean = mutex.withLock {
        while (savedRevision != revision && drafts.isBoundSessionCurrent() && !abandoning) {
            val version = revision
            val snapshot = mutableState.value
            try {
                val server = latest
                val stored = if (server != null) {
                    val kept = syncer.editLatest(drafts, initial.id, snapshot.title, snapshot.body, server)
                    latest = null
                    if (kept != null) showKept(kept)
                    true
                } else {
                    syncer.write(drafts, initial.id, snapshot.title, snapshot.body, seed)
                }
                if (!drafts.isBoundSessionCurrent()) return@withLock false
                savedRevision = version
                if (savedRevision == revision) {
                    mutableState.value = mutableState.value.copy(
                        status = if (stored) DraftStatus.SAVED else DraftStatus.NONE
                    )
                }
            } catch (error: DraftStoreException) {
                Log.w(TAG, "Unable to persist draft: ${error.failure}")
                if (drafts.isBoundSessionCurrent()) {
                    mutableState.value = mutableState.value.copy(status = DraftStatus.ERROR)
                }
                return@withLock false
            }
        }
        drafts.isBoundSessionCurrent() && !abandoning
    }

    private fun synchronize() {
        if (mutableState.value.saveError) return
        val request = syncer.sync(drafts, initial.id)
        viewModelScope.launch {
            val outcome = request.await()
            if (!drafts.isBoundSessionCurrent()) return@launch
            dropArchivedDraft()
            when (outcome) {
                is SyncOutcome.Saved -> saved(outcome.sync)
                SyncOutcome.Held -> Unit
                SyncOutcome.Failed -> mutableState.value = mutableState.value.copy(saveError = true)
                SyncOutcome.Conflict -> showConflict()
                SyncOutcome.SessionEnded -> showSessionEnded()
            }
        }
    }

    private fun showKept(kept: KeptDraft) {
        val conflict = mutableState.value.conflict ?: return
        mutableState.value = mutableState.value.copy(
            conflict = conflict.copy(draftTitle = kept.title, draftBody = kept.body)
        )
    }

    // A conflict draft that moved to history is no longer unresolved or shown.
    private suspend fun dropArchivedDraft() {
        val view = mutableState.value.conflict?.view
        if (latest != null || (view != ConflictView.LATEST && view != ConflictView.DRAFT)) return
        val stored = try {
            drafts.load(initial.id)
        } catch (error: DraftStoreException) {
            Log.w(TAG, "Unable to read the draft: ${error.failure}")
            return
        }
        if (!drafts.isBoundSessionCurrent() || stored?.sync?.kept != null || stored?.sync?.conflict == true) return
        mutableState.value = mutableState.value.copy(conflict = null)
    }

    private fun saved(sync: DraftSync?) {
        // Without a known acknowledgement there is nothing to report as saved.
        if (sync == null) return
        seed = sync
        if (savedRevision != revision) return
        mutableState.value = mutableState.value.copy(
            status = DraftStatus.NONE,
            saveError = false,
            synced = seed.baseVersion != null
        )
        publishTarget()
    }

    fun retrySave() {
        // A failed draft write shows as saving again, so a repeated failure shows (and is announced) again.
        val current = mutableState.value
        mutableState.value = current.copy(
            saveError = false,
            status = if (current.status == DraftStatus.ERROR) DraftStatus.WRITING else current.status
        )
        viewModelScope.launch { if (persistPending()) synchronize() }
    }

    private suspend fun showConflict() {
        val draft = try {
            drafts.load(initial.id)
        } catch (error: DraftStoreException) {
            Log.w(TAG, "Unable to read the conflicting draft: ${error.failure}")
            null
        }
        if (!drafts.isBoundSessionCurrent()) return
        val current = mutableState.value
        // A queued exchange reports the same conflict again; keep the view the user chose.
        if (current.conflict != null && current.conflict.view != ConflictView.LATEST) return
        mutableState.value = current.copy(
            conflict = ConflictUi(ConflictView.PROMPT, draft?.title ?: current.title, draft?.body ?: current.body),
            saveError = false,
            more = false,
            actionTarget = null
        )
    }

    fun viewDraft() = showView(ConflictView.DRAFT)

    // Also retries a failed load. The draft is not changed.
    fun viewLatest() {
        val conflict = mutableState.value.conflict ?: return
        viewModelScope.launch {
            val stored = try {
                drafts.load(initial.id)
            } catch (error: DraftStoreException) {
                Log.w(TAG, "Unable to read the draft: ${error.failure}")
                showView(ConflictView.ERROR)
                return@launch
            }
            // Once the user has edited the latest version, that text is the current one.
            if (stored != null && !stored.sync.conflict && stored.sync.dirty) {
                mutableState.value = mutableState.value.copy(
                    title = stored.title,
                    body = stored.body,
                    conflict = conflict.copy(view = ConflictView.LATEST)
                )
                return@launch
            }
            when (val read = syncer.latest(drafts, initial.id)) {
                is RemoteRead.Found -> showLatest(read.note, stored?.sync?.conflict == true)
                RemoteRead.Failed -> showView(ConflictView.ERROR)
                RemoteRead.SessionEnded -> showSessionEnded()
            }
        }
    }

    private fun showLatest(remote: RemoteNote, unresolved: Boolean) {
        val conflict = mutableState.value.conflict ?: return
        if (!drafts.isBoundSessionCurrent()) return
        val paragraphs = syncer.paragraphs(remote.content)
        latest = remote.takeIf { unresolved && paragraphs != null }
        seed = DraftSync(remote.version, paragraphs.orEmpty(), dirty = false)
        mutableState.value = mutableState.value.copy(
            title = remote.title,
            body = paragraphs?.joinToString("\n") { it.text } ?: remote.content,
            access = if (paragraphs == null) EditorAccess.UNSUPPORTED else EditorAccess.EDITABLE,
            status = DraftStatus.NONE,
            conflict = conflict.copy(view = ConflictView.LATEST)
        )
    }

    private fun showView(view: ConflictView) {
        val conflict = mutableState.value.conflict ?: return
        mutableState.value = mutableState.value.copy(conflict = conflict.copy(view = view))
    }

    // More actions need a saved, editable note with nothing unsent, failed or in conflict.
    private fun publishTarget() {
        val current = mutableState.value
        val version = seed.baseVersion
        val eligible = current.access == EditorAccess.EDITABLE && current.status == DraftStatus.NONE &&
            !current.saveError && current.conflict == null && version != null && !current.loading
        mutableState.value = current.copy(
            actionTarget = if (eligible) {
                ItemTarget(
                    initial.id,
                    CollectionItemType.NOTE,
                    current.title,
                    version,
                    current.isFavorite,
                    note?.parentId
                )
            } else {
                null
            }
        )
    }

    fun actionFailureShown(shown: Boolean) {
        mutableState.value = mutableState.value.copy(actionFailureShown = shown)
    }

    fun actionRunning(running: Boolean) {
        mutableState.value = mutableState.value.copy(actionRunning = running || refreshing)
    }

    // A merged action changed the note's revision; read it again before anything else is sent.
    fun actionApplied() {
        refreshing = true
        mutableState.value = mutableState.value.copy(actionTarget = null, actionRunning = true, more = false)
        viewModelScope.launch {
            try {
                val remote = loadNote(initial.id, drafts.sessionGeneration)
                if (!drafts.isBoundSessionCurrent()) return@launch
                show(remote, drafts.load(initial.id))
            } catch (error: DraftStoreException) {
                showLoadFailure(error)
            } catch (error: EditorNoteLoadException) {
                showLoadFailure(error)
            } finally {
                refreshing = false
                mutableState.value = mutableState.value.copy(actionRunning = false)
            }
        }
    }

    fun back() {
        if (mutableState.value.sessionEnded) {
            viewModelScope.launch { events.send(Unit) }
            return
        }
        viewModelScope.launch {
            if (persistPending()) {
                events.send(Unit)
            } else if (drafts.isBoundSessionCurrent()) mutableState.value = mutableState.value.copy(leaveError = true)
        }
    }

    fun retryLeave() {
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(status = DraftStatus.WRITING)
            if (persistPending()) {
                synchronize()
                events.send(Unit)
            } else if (drafts.isBoundSessionCurrent()) mutableState.value = mutableState.value.copy(leaveError = true)
        }
    }

    fun discardAndLeave() {
        abandoning = true
        mutableState.value = mutableState.value.copy(leaveError = false)
        viewModelScope.launch { mutex.withLock { events.send(Unit) } }
    }

    fun showMore() {
        mutableState.value = mutableState.value.copy(more = true)
    }
    fun dismissMore() {
        mutableState.value = mutableState.value.copy(more = false)
    }
}
