package com.example.notesapp.domain.notes.usecase

import com.example.notesapp.domain.notes.editor.DraftAccountIdentity
import com.example.notesapp.domain.notes.editor.DraftEntry
import com.example.notesapp.domain.notes.editor.DraftFailure
import com.example.notesapp.domain.notes.editor.DraftStore
import com.example.notesapp.domain.notes.editor.DraftStoreException
import com.example.notesapp.domain.notes.editor.EditorDraft
import com.example.notesapp.domain.notes.editor.VerifiedDraftAccount
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow

class EditorDraftUseCase @Inject constructor(
    private val store: DraftStore,
    private val account: VerifiedDraftAccount
) {
    /** Captures the verified session once; all subsequent operations remain bound to it. */
    fun bindToCurrentSession(): BoundEditorDraftUseCase? = account.currentIdentity()?.let { identity ->
        BoundEditorDraftUseCase(store, account, identity)
    }
}

class BoundEditorDraftUseCase internal constructor(
    private val store: DraftStore,
    private val account: VerifiedDraftAccount,
    private val identity: DraftAccountIdentity
) {
    /** Observe this signal to clear editor content when its captured session ends or changes. */
    val identityChanges: StateFlow<DraftAccountIdentity?> = account.identityChanges

    val sessionGeneration: Long get() = identity.generation

    fun isBoundSessionCurrent(): Boolean = account.currentIdentity() == identity

    suspend fun list(): List<DraftEntry> {
        requireCurrentSession()
        return store.list(identity)
    }

    suspend fun load(recordId: String): EditorDraft? {
        requireCurrentSession()
        return store.load(identity, recordId)
    }

    suspend fun persist(recordId: String, draft: EditorDraft) {
        requireCurrentSession()
        store.persist(identity, recordId, draft)
    }

    suspend fun archiveKept(recordId: String) {
        requireCurrentSession()
        store.archiveKept(identity, recordId)
    }

    suspend fun delete(recordId: String, generation: Long): Boolean {
        requireCurrentSession()
        return store.delete(identity, recordId, generation)
    }

    suspend fun discard(recordId: String, generation: Long): Boolean = delete(recordId, generation)

    private fun requireCurrentSession() {
        if (!isBoundSessionCurrent()) throw DraftStoreException(DraftFailure.SESSION_CHANGED)
    }
}
