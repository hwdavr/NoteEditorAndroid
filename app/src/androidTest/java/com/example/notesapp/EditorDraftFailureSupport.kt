package com.example.notesapp

import com.example.notesapp.domain.notes.editor.DraftAccountIdentity
import com.example.notesapp.domain.notes.editor.DraftFailure
import com.example.notesapp.domain.notes.editor.DraftStore
import com.example.notesapp.domain.notes.editor.DraftStoreException
import com.example.notesapp.domain.notes.editor.EditorDraft
import java.util.concurrent.atomic.AtomicInteger

object EditorDraftFailureRegistry {
    private val failures = AtomicInteger(0)

    fun failNextWrites(count: Int) {
        failures.set(count)
    }

    internal fun consumeFailure(): Boolean {
        while (true) {
            val remaining = failures.get()
            if (remaining == 0) return false
            if (failures.compareAndSet(remaining, remaining - 1)) return true
        }
    }
}

internal fun failingDraftStore(delegate: DraftStore): DraftStore = FailingEditorDraftStore(delegate)

private class FailingEditorDraftStore(private val delegate: DraftStore) : DraftStore by delegate {
    override suspend fun persist(identity: DraftAccountIdentity, recordId: String, draft: EditorDraft) {
        if (EditorDraftFailureRegistry.consumeFailure()) {
            throw DraftStoreException(DraftFailure.STORAGE)
        }
        delegate.persist(identity, recordId, draft)
    }
}
