package com.example.notesapp.domain.notes.editor

import kotlinx.coroutines.flow.StateFlow

/** Supplies the identity of the currently verified session, or null when signed out. */
interface VerifiedDraftAccount {
    fun currentIdentity(): DraftAccountIdentity?

    /** Emits session changes so an editor can discard prior-account state immediately. */
    val identityChanges: StateFlow<DraftAccountIdentity?>
}

/** Opaque, in-memory fence for one verified account session. */
class DraftAccountIdentity internal constructor(
    internal val subject: String,
    val generation: Long
) {
    override fun equals(other: Any?): Boolean =
        other is DraftAccountIdentity && subject == other.subject && generation == other.generation

    override fun hashCode(): Int = 31 * subject.hashCode() + generation.hashCode()

    override fun toString(): String = "DraftAccountIdentity(generation=$generation)"
}

class EditorDraft(val title: String, val body: String, val generation: Long) {
    override fun toString(): String = "EditorDraft(generation=$generation)"
}

class DraftEntry(val recordId: String, val draft: EditorDraft) {
    override fun toString(): String = "DraftEntry(draft=$draft)"
}

enum class DraftFailure { SESSION_UNAVAILABLE, SESSION_CHANGED, INVALID_INPUT, CORRUPT, KEY_UNAVAILABLE, STORAGE }

class DraftStoreException(val failure: DraftFailure) : Exception("Draft storage failure: $failure")

interface DraftStore {
    suspend fun list(identity: DraftAccountIdentity): List<DraftEntry>

    suspend fun load(identity: DraftAccountIdentity, recordId: String): EditorDraft?

    suspend fun persist(identity: DraftAccountIdentity, recordId: String, draft: EditorDraft)

    /** Deletes only if the stored generation matches; returns false when absent or changed. */
    suspend fun delete(identity: DraftAccountIdentity, recordId: String, generation: Long): Boolean
}
