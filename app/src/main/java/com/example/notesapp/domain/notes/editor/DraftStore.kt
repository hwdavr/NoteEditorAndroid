package com.example.notesapp.domain.notes.editor

import com.example.notesapp.domain.notes.editor.richtext.ChecklistItem
import com.example.notesapp.domain.notes.editor.richtext.FormulaElement
import com.example.notesapp.domain.notes.editor.richtext.LinkSpan
import com.example.notesapp.domain.notes.editor.richtext.MarkSpan
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import kotlinx.coroutines.flow.StateFlow

interface StyledDraftContent {
    val body: String
    val bodyMarks: List<MarkSpan>
    val bodyFormulas: List<FormulaElement>
    val bodyLinks: List<LinkSpan>
    val bodyItems: List<ChecklistItem>
}

val StyledDraftContent.styledBody: StyledText
    get() = StyledText.of(body, bodyMarks, bodyFormulas, bodyLinks, bodyItems)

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

// A request persisted before it is sent. title and body (with its marks) are the draft text it was made from.
data class PendingSave(
    val title: String,
    val body: String,
    val content: String,
    val paragraphs: List<NoteParagraph>,
    // Null for a create.
    val expectedVersion: Long?,
    val parentId: String? = null,
    val sortKey: String? = null,
    val bodyMarks: List<MarkSpan> = emptyList(),
    val bodyFormulas: List<FormulaElement> = emptyList(),
    val bodyLinks: List<LinkSpan> = emptyList(),
    val bodyItems: List<ChecklistItem> = emptyList()
) {
    override fun toString(): String = "PendingSave(expectedVersion=$expectedVersion)"
}

// The draft text that lost a conflict, kept apart from what is saved afterwards.
data class KeptDraft(
    val title: String,
    override val body: String,
    override val bodyMarks: List<MarkSpan> = emptyList(),
    override val bodyFormulas: List<FormulaElement> = emptyList(),
    override val bodyLinks: List<LinkSpan> = emptyList(),
    override val bodyItems: List<ChecklistItem> = emptyList()
) : StyledDraftContent {
    override fun toString(): String = "KeptDraft()"
}

// What the draft is based on and how far it has been synchronized.
data class DraftSync(
    // Null until the note exists remotely.
    val baseVersion: Long? = null,
    val paragraphs: List<NoteParagraph> = emptyList(),
    val pending: PendingSave? = null,
    val conflict: Boolean = false,
    val kept: KeptDraft? = null,
    // True while the draft text has not been acknowledged by the service.
    val dirty: Boolean = true
) {
    override fun toString(): String = "DraftSync(baseVersion=$baseVersion, conflict=$conflict, dirty=$dirty)"
}

// body is always the plain text, so an older build still reads it; bodyMarks are the marks over it.
class EditorDraft(
    val title: String,
    override val body: String,
    val generation: Long,
    val sync: DraftSync = DraftSync(),
    override val bodyMarks: List<MarkSpan> = emptyList(),
    override val bodyFormulas: List<FormulaElement> = emptyList(),
    override val bodyLinks: List<LinkSpan> = emptyList(),
    override val bodyItems: List<ChecklistItem> = emptyList()
) : StyledDraftContent {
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

    /**
     * Moves the record's kept conflict text to the account's local history in one write; history is never removed.
     * Does nothing when the record is absent or keeps no conflict text.
     */
    suspend fun archiveKept(identity: DraftAccountIdentity, recordId: String)

    /** Deletes only if the stored generation matches; returns false when absent or changed. */
    suspend fun delete(identity: DraftAccountIdentity, recordId: String, generation: Long): Boolean
}
