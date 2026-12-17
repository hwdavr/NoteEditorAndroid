package com.example.notesapp

import com.example.notesapp.data.notes.mapper.NoteContentJsonCodec
import com.example.notesapp.data.notes.remote.NoteItemDto
import com.example.notesapp.data.notes.remote.NotesService
import com.example.notesapp.data.notes.repository.DefaultEditorNoteRepository
import com.example.notesapp.domain.auth.repository.AccessSnapshot
import com.example.notesapp.domain.auth.repository.ProtectedRequestSession
import com.example.notesapp.domain.auth.repository.RenewalResult
import com.example.notesapp.domain.notes.editor.DraftAccountIdentity
import com.example.notesapp.domain.notes.editor.EditorContentAccess
import com.example.notesapp.domain.notes.editor.EditorNoteLoadException
import com.example.notesapp.domain.notes.editor.EditorNoteLoadFailure
import com.example.notesapp.domain.notes.editor.VerifiedDraftAccount
import com.squareup.moshi.JsonDataException
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import javax.inject.Provider
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.HttpException
import retrofit2.Response

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DefaultEditorNoteRepositoryTest {
    private val identity = DraftAccountIdentity("account", 7)
    private val original = AccessSnapshot(identity.generation, "original-token")
    private val renewed = AccessSnapshot(identity.generation, "renewed-token")
    private val account = mockk<VerifiedDraftAccount>()
    private val session = FakeSession(original)
    private val service = mockk<NotesService>()
    private val repository = DefaultEditorNoteRepository(Provider { service }, session, account, NoteContentJsonCodec())

    init {
        every { account.currentIdentity() } returns identity
        session.accessAfterRequest = { original }
    }

    @Test
    fun loadReturnsOriginalContentAndConservativeAccess() = runBlocking {
        coEvery { service.listNotes("Bearer original-token", "note") } returns
            listOf(NoteItemDto("note", "Title", type = "note", content = "{raw", accessRole = "full_access"))

        val result = repository.load("note", identity.generation)

        assertEquals("Title", result.title)
        assertEquals("{raw", result.rawContent)
        assertEquals(EditorContentAccess.UNSUPPORTED, result.access)
    }

    @Test
    fun unknownPermissionIsReadOnly() = runBlocking {
        coEvery { service.listNotes(any(), any()) } returns
            listOf(NoteItemDto("note", "Shared", type = "note", accessRole = "comment"))

        assertEquals(EditorContentAccess.READ_ONLY, repository.load("note", identity.generation).access)
    }

    @Test
    fun invalidIdAndMissingOrChangedSessionFailBeforeRequest() = runBlocking {
        val blankId = assertThrows(EditorNoteLoadException::class.java) { runBlocking { repository.load(" ", 7) } }
        assertEquals(EditorNoteLoadFailure.NOT_FOUND, blankId.failure)

        every { account.currentIdentity() } returns null
        val noIdentity = assertThrows(EditorNoteLoadException::class.java) {
            runBlocking { repository.load("note", 7) }
        }
        assertEquals(EditorNoteLoadFailure.SESSION_UNAVAILABLE, noIdentity.failure)

        every { account.currentIdentity() } returns identity
        val wrongGeneration = assertThrows(EditorNoteLoadException::class.java) {
            runBlocking { repository.load("note", 8) }
        }
        assertEquals(EditorNoteLoadFailure.SESSION_CHANGED, wrongGeneration.failure)
    }

    @Test
    fun notesMissingDeletedOrAmbiguousFailAsNotFound() = runBlocking {
        coEvery { service.listNotes(any(), any()) } returns listOf(
            NoteItemDto("note", "Folder", type = "folder"),
            NoteItemDto("note", "Archived", type = "note", deletedAt = "now")
        )
        val missing = assertThrows(EditorNoteLoadException::class.java) { runBlocking { repository.load("note", 7) } }
        assertEquals(EditorNoteLoadFailure.NOT_FOUND, missing.failure)

        coEvery { service.listNotes(any(), any()) } returns listOf(
            NoteItemDto("note", "First", type = "note"),
            NoteItemDto("note", "Second", type = "note")
        )
        val ambiguous = assertThrows(EditorNoteLoadException::class.java) {
            runBlocking { repository.load("note", 7) }
        }
        assertEquals(EditorNoteLoadFailure.NOT_FOUND, ambiguous.failure)
    }

    @Test
    fun unauthorizedRequestRenewsOnceAndRetriesWithNewCredential() = runBlocking {
        session.renewal = RenewalResult.Renewed(renewed)
        coEvery { service.listNotes("Bearer original-token", "note") } throws httpError(401)
        coEvery { service.listNotes("Bearer renewed-token", "note") } returns
            listOf(NoteItemDto("note", "Recovered", type = "note"))

        val result = repository.load("note", identity.generation)

        assertEquals("Recovered", result.title)
        assertEquals(1, session.renewals)
        assertEquals(emptyList<AccessSnapshot>(), session.rejections)
    }

    @Test
    fun secondUnauthorizedResponseRejectsRenewedCredential() = runBlocking {
        session.renewal = RenewalResult.Renewed(renewed)
        coEvery { service.listNotes(any(), any()) } throws httpError(401)

        val error = assertThrows(EditorNoteLoadException::class.java) {
            runBlocking { repository.load("note", identity.generation) }
        }

        assertEquals(EditorNoteLoadFailure.SESSION_CHANGED, error.failure)
        assertEquals(listOf(renewed), session.rejections)
    }

    @Test
    fun renewalThatEndsOrTemporarilyLosesSessionMapsToExpectedFailure() = runBlocking {
        session.renewal = RenewalResult.SignInRequired
        coEvery { service.listNotes(any(), any()) } throws httpError(401)
        val ended = assertThrows(EditorNoteLoadException::class.java) {
            runBlocking { repository.load("note", identity.generation) }
        }
        assertEquals(EditorNoteLoadFailure.SESSION_CHANGED, ended.failure)

        session.renewal = RenewalResult.Unavailable
        val unavailable = assertThrows(EditorNoteLoadException::class.java) {
            runBlocking { repository.load("note", identity.generation) }
        }
        assertEquals(EditorNoteLoadFailure.UNAVAILABLE, unavailable.failure)
    }

    @Test
    fun serverTransportAndMalformedResponsesFailWithoutRenewal() = runBlocking {
        val failures = listOf(httpError(500), IOException("offline"), JsonDataException("bad response"))
        failures.forEach { failure ->
            coEvery { service.listNotes(any(), any()) } throws failure

            val error = assertThrows(EditorNoteLoadException::class.java) {
                runBlocking { repository.load("note", identity.generation) }
            }

            assertEquals(EditorNoteLoadFailure.UNAVAILABLE, error.failure)
        }
        assertEquals(0, session.renewals)
    }

    @Test
    fun sessionChangeDuringRequestDiscardsReturnedNote() = runBlocking {
        val otherIdentity = DraftAccountIdentity("other", 8)
        coEvery { service.listNotes(any(), any()) } coAnswers {
            every { account.currentIdentity() } returns otherIdentity
            listOf(NoteItemDto("note", "Late", type = "note"))
        }

        val error = assertThrows(EditorNoteLoadException::class.java) {
            runBlocking { repository.load("note", identity.generation) }
        }

        assertEquals(EditorNoteLoadFailure.SESSION_CHANGED, error.failure)
        coVerify(exactly = 1) { service.listNotes(any(), "note") }
    }

    private class FakeSession(var access: AccessSnapshot?) : ProtectedRequestSession {
        var renewal: RenewalResult = RenewalResult.SignInRequired
        var renewals = 0
        var accessAfterRequest: (() -> AccessSnapshot?)? = null
        val rejections = mutableListOf<AccessSnapshot>()

        override fun currentAccess(): AccessSnapshot? = accessAfterRequest?.invoke() ?: access

        override suspend fun renew(rejected: AccessSnapshot): RenewalResult {
            renewals++
            access = (renewal as? RenewalResult.Renewed)?.snapshot ?: access
            return renewal
        }

        override suspend fun reject(rejected: AccessSnapshot) {
            rejections.add(rejected)
        }
    }

    private fun httpError(code: Int): HttpException =
        HttpException(Response.error<Any>(code, "".toResponseBody("text/plain".toMediaType())))
}
