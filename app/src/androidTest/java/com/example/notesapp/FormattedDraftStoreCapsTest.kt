package com.example.notesapp

import androidx.test.platform.app.InstrumentationRegistry
import com.example.notesapp.data.notes.local.editor.AndroidDraftStore
import com.example.notesapp.data.notes.local.editor.DraftRecordJson
import com.example.notesapp.data.notes.local.editor.MAX_RECORD_BYTES
import com.example.notesapp.domain.notes.editor.BodyStyle
import com.example.notesapp.domain.notes.editor.DraftAccountIdentity
import com.example.notesapp.domain.notes.editor.DraftFailure
import com.example.notesapp.domain.notes.editor.DraftStoreException
import com.example.notesapp.domain.notes.editor.EditorDraft
import com.example.notesapp.domain.notes.editor.VerifiedDraftAccount
import com.example.notesapp.domain.notes.editor.richtext.Mark
import com.example.notesapp.domain.notes.editor.richtext.MarkSet
import com.example.notesapp.domain.notes.editor.richtext.MarkSpan
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

private const val SPANS = 10_000

// The real encrypted store with the real Keystore: formatting adds bytes to a record, so a record near the 4 MiB cap
// can now fail to persist because of it, and the failure is the ordinary draft-persistence failure.
class FormattedDraftStoreCapsTest {
    private val identity = DraftAccountIdentity("formatted-caps-account", 1L)
    private val account = object : VerifiedDraftAccount {
        override val identityChanges = MutableStateFlow<DraftAccountIdentity?>(identity)

        override fun currentIdentity(): DraftAccountIdentity? = identity
    }
    private val store = AndroidDraftStore(InstrumentationRegistry.getInstrumentation().targetContext, account)
    private val bold = MarkSet.of(Mark.BOLD)
    private val spans = List(SPANS) { MarkSpan(it * 2, it * 2 + 1, bold) }

    @After
    fun cleanUp() = runBlocking {
        store.list(identity).forEach { store.delete(identity, it.recordId, it.draft.generation) }
    }

    // A formatted draft whose plain record JSON is exactly bytes long (plus extra filler characters).
    private fun draft(extra: Int, generation: Long = 1): EditorDraft {
        val marked = DraftRecordJson.bytes(
            DraftRecordJson.encode(EditorDraft("T", "", generation, style = BodyStyle(marks = spans)))
        )
        return EditorDraft(
            "T",
            "a".repeat(MAX_RECORD_BYTES - marked.size + extra),
            generation,
            style = BodyStyle(marks = spans)
        )
    }

    // note-editor#AC-076
    @Test
    fun aFormattedRecordExactlyAtTheRecordCapPersistsAndReadsBackWithItsMarks() = runBlocking {
        val atCap = draft(0)

        store.persist(identity, "note", atCap)

        val restored = checkNotNull(store.load(identity, "note"))
        assertEquals(atCap.body, restored.body)
        assertEquals(spans, restored.style.marks)
    }

    // note-editor#AC-076
    @Test
    fun oneUnitOverTheRecordCapFailsAsInvalidInputAndKeepsTheEarlierRecord() = runBlocking {
        store.persist(identity, "note", draft(0))

        val failure = try {
            store.persist(identity, "note", draft(1, generation = 2))
            null
        } catch (error: DraftStoreException) {
            error.failure
        }

        assertEquals(DraftFailure.INVALID_INPUT, failure)
        assertEquals(1L, store.load(identity, "note")?.generation)
        assertEquals(spans, store.load(identity, "note")?.style?.marks)
    }

    // note-editor#AC-076
    @Test
    fun aContainerPastTheSixteenMebibyteCapFailsLikeAStorageFailureAndEarlierRecordsStillLoad() = runBlocking {
        store.persist(identity, "first", draft(0))
        store.persist(identity, "second", draft(0))

        try {
            store.persist(identity, "third", draft(0))
            fail("a third record of this size does not fit the container")
        } catch (error: DraftStoreException) {
            assertEquals(DraftFailure.INVALID_INPUT, error.failure)
        }

        assertEquals(listOf("first", "second"), store.list(identity).map { it.recordId })
        assertTrue(store.load(identity, "first")?.style?.marks == spans)
    }
}
