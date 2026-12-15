package com.example.notesapp.ui.editor.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.notesapp.domain.notes.editor.DraftFailure
import com.example.notesapp.domain.notes.editor.DraftStoreException
import com.example.notesapp.domain.notes.editor.EditorContentAccess
import com.example.notesapp.domain.notes.editor.EditorDraft
import com.example.notesapp.domain.notes.editor.EditorNoteLoadException
import com.example.notesapp.domain.notes.usecase.BoundEditorDraftUseCase
import com.example.notesapp.domain.notes.usecase.LoadEditorNoteUseCase
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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
    val more: Boolean = false
)

class EditorViewModel(
    private val initial: EditorInitialNote,
    private val drafts: BoundEditorDraftUseCase,
    private val loadNote: LoadEditorNoteUseCase
) : ViewModel() {
    private val mutableState = MutableStateFlow(EditorUiState())
    val state = mutableState.asStateFlow()
    private val events = Channel<Unit>(Channel.BUFFERED)
    val backEvents = events.receiveAsFlow()
    private val mutex = Mutex()
    private var revision = 0L
    private var savedRevision = 0L
    private var generation = 0L
    private var storedGeneration: Long? = null
    private var abandoning = false
    private var loadStarted = false

    init {
        viewModelScope.launch {
            drafts.identityChanges.collect {
                if (!drafts.isBoundSessionCurrent()) {
                    mutableState.value = EditorUiState(loading = false, sessionEnded = true)
                }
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
                generation = draft?.generation ?: 0L
                storedGeneration = draft?.generation
                val access = when (remote?.access) {
                    EditorContentAccess.READ_ONLY -> EditorAccess.READ_ONLY
                    EditorContentAccess.UNSUPPORTED -> EditorAccess.UNSUPPORTED
                    null -> initial.access
                }
                mutableState.value = EditorUiState(
                    title = draft?.title ?: if (remote != null) remote.title.orEmpty() else initial.title.orEmpty(),
                    body = draft?.body ?: if (remote != null) remote.rawContent.orEmpty() else initial.body.orEmpty(),
                    access = access,
                    loading = false,
                    status = if (draft != null) DraftStatus.SAVED else DraftStatus.NONE
                )
            } catch (error: DraftStoreException) {
                showLoadFailure(error)
            } catch (error: EditorNoteLoadException) {
                showLoadFailure(error)
            } finally {
                loadStarted = false
            }
        }
    }

    private fun showLoadFailure(error: Exception) {
        Log.w("EditorViewModel", "Unable to load editor", error)
        mutableState.value = if (drafts.isBoundSessionCurrent()) {
            EditorUiState(loading = false, loadError = true)
        } else {
            EditorUiState(loading = false, sessionEnded = true)
        }
    }

    fun titleChanged(value: String) = edit(value, mutableState.value.body)
    fun bodyChanged(value: String) = edit(mutableState.value.title, value)

    private fun edit(title: String, body: String) {
        val current = mutableState.value
        if (!drafts.isBoundSessionCurrent() || current.loading || current.access != EditorAccess.EDITABLE) return
        revision++
        mutableState.value = current.copy(title = title, body = body, status = DraftStatus.WRITING)
        viewModelScope.launch { persistPending() }
    }

    private suspend fun persistPending(): Boolean = mutex.withLock {
        while (savedRevision != revision && drafts.isBoundSessionCurrent() && !abandoning) {
            val version = revision
            val snapshot = mutableState.value
            try {
                if (snapshot.title.isBlank() && snapshot.body.isBlank()) {
                    storedGeneration?.let {
                        if (!drafts.discard(initial.id, it)) {
                            throw DraftStoreException(
                                DraftFailure.INVALID_INPUT
                            )
                        }
                    }
                    storedGeneration = null
                } else {
                    val next = generation + 1
                    drafts.persist(initial.id, EditorDraft(snapshot.title, snapshot.body, next))
                    generation = next
                    storedGeneration = next
                }
                if (!drafts.isBoundSessionCurrent()) return@withLock false
                savedRevision = version
                if (savedRevision == revision) {
                    mutableState.value = mutableState.value.copy(
                        status = if (storedGeneration == null) DraftStatus.NONE else DraftStatus.SAVED
                    )
                }
            } catch (error: DraftStoreException) {
                Log.w("EditorViewModel", "Unable to persist draft", error)
                if (drafts.isBoundSessionCurrent()) {
                    mutableState.value = mutableState.value.copy(status = DraftStatus.ERROR)
                }
                return@withLock false
            }
        }
        drafts.isBoundSessionCurrent() && !abandoning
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
