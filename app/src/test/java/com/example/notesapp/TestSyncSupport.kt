package com.example.notesapp

import com.example.notesapp.domain.notes.editor.BodyStyle
import com.example.notesapp.domain.notes.editor.DraftAccountIdentity
import com.example.notesapp.domain.notes.editor.DraftEntry
import com.example.notesapp.domain.notes.editor.DraftFailure
import com.example.notesapp.domain.notes.editor.DraftStore
import com.example.notesapp.domain.notes.editor.DraftStoreException
import com.example.notesapp.domain.notes.editor.EditorDraft
import com.example.notesapp.domain.notes.editor.KeptDraft
import com.example.notesapp.domain.notes.editor.PendingSave
import com.example.notesapp.domain.notes.editor.VerifiedDraftAccount
import com.example.notesapp.domain.notes.editor.richtext.TextSelection
import com.example.notesapp.domain.notes.repository.NoteSyncRepository
import com.example.notesapp.domain.notes.repository.RemoteNote
import com.example.notesapp.domain.notes.repository.RemoteRead
import com.example.notesapp.domain.notes.repository.RemoteWrite
import com.example.notesapp.domain.notes.usecase.BoundEditorDraftUseCase
import com.example.notesapp.domain.notes.usecase.EditorDraftUseCase
import com.example.notesapp.ui.editor.viewmodel.EditorViewModel
import kotlinx.coroutines.flow.MutableStateFlow

internal class FakeDraftAccount : VerifiedDraftAccount {
    override val identityChanges = MutableStateFlow<DraftAccountIdentity?>(DraftAccountIdentity("account", 1))

    override fun currentIdentity(): DraftAccountIdentity? = identityChanges.value
}

// Follows the DraftStore contract in memory, including the refusal of stale generations.
internal class InMemoryDraftStore : DraftStore {
    val records = linkedMapOf<String, EditorDraft>()
    val history = mutableListOf<KeptDraft>()
    var loadFailure: DraftFailure? = null
    var writeFailure: DraftFailure? = null
    var archiveFailure: DraftFailure? = null

    override suspend fun list(identity: DraftAccountIdentity) = records.map { DraftEntry(it.key, it.value) }

    override suspend fun load(identity: DraftAccountIdentity, recordId: String): EditorDraft? {
        loadFailure?.let { throw DraftStoreException(it) }
        return records[recordId]
    }

    override suspend fun persist(identity: DraftAccountIdentity, recordId: String, draft: EditorDraft) {
        writeFailure?.let { throw DraftStoreException(it) }
        check((records[recordId]?.generation ?: -1) < draft.generation) { "stale draft generation" }
        records[recordId] = draft
    }

    override suspend fun archiveKept(identity: DraftAccountIdentity, recordId: String) {
        archiveFailure?.let { throw DraftStoreException(it) }
        val draft = records[recordId] ?: return
        val kept = draft.sync.kept ?: return
        history.add(kept)
        records[recordId] =
            EditorDraft(
                draft.title, draft.body, draft.generation, draft.sync.copy(kept = null),
                style = BodyStyle(marks = draft.style.marks, formulas = draft.style.formulas)
            )
    }

    override suspend fun delete(identity: DraftAccountIdentity, recordId: String, generation: Long): Boolean {
        writeFailure?.let { throw DraftStoreException(it) }
        if (records[recordId]?.generation != generation) return false
        records.remove(recordId)
        return true
    }
}

internal fun InMemoryDraftStore.bound(account: FakeDraftAccount): BoundEditorDraftUseCase =
    requireNotNull(EditorDraftUseCase(this, account).bindToCurrentSession())

// A scripted Notes service: each call records its request and answers with the current script.
internal class ScriptedSyncRepository : NoteSyncRepository {
    val creates = mutableListOf<PendingSave>()
    val saves = mutableListOf<PendingSave>()
    var reads = 0
    var sortKey: String? = "a0"
    var onCreate: suspend (PendingSave) -> RemoteWrite = { saved(it, 1) }
    var onSave: suspend (PendingSave) -> RemoteWrite = { saved(it, checkNotNull(it.expectedVersion) + 1) }
    var onRead: suspend () -> RemoteRead = { RemoteRead.Failed }

    override suspend fun create(generation: Long, noteId: String, request: PendingSave): RemoteWrite {
        creates.add(request)
        return onCreate(request)
    }

    override suspend fun save(generation: Long, noteId: String, request: PendingSave): RemoteWrite {
        saves.add(request)
        return onSave(request)
    }

    override suspend fun read(generation: Long, noteId: String): RemoteRead {
        reads++
        return onRead()
    }

    override suspend fun nextRootSortKey(generation: Long): String? = sortKey

    fun saved(request: PendingSave, version: Long): RemoteWrite =
        RemoteWrite.Saved(RemoteNote(request.title.trim(), request.content, version))
}

// Types the whole text as the body field would, with the cursor at its end.
internal fun EditorViewModel.typed(text: String) = bodyEdited(text, TextSelection.cursor(text.length))

// Moves the cursor or selection without changing the text.
internal fun EditorViewModel.moveTo(selection: TextSelection) = bodyEdited(state.value.body.text, selection)
