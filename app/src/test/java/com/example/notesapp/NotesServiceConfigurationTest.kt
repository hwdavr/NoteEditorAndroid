package com.example.notesapp

import com.example.notesapp.data.notes.remote.NotesApiConfig
import com.example.notesapp.data.notes.remote.NotesConfigurationException
import com.example.notesapp.data.notes.remote.NotesService
import com.example.notesapp.data.notes.remote.createNotesService
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NotesServiceConfigurationTest {
    @Test
    fun missingAndPlaceholderHostsFailBeforeCreatingAService() {
        listOf("", "   ", "YOUR_NOTES_API_HOST").forEach { host ->
            assertThrows(NotesConfigurationException::class.java) {
                createNotesService(NotesApiConfig(host))
            }
        }
    }

    @Test
    fun urlsAndPathsAreRejectedWhenTheServiceRequiresABareHost() {
        listOf("https://notes.example.test", "notes.example.test/v1", "notes.example.test/").forEach { host ->
            assertThrows(NotesConfigurationException::class.java) {
                createNotesService(NotesApiConfig(host))
            }
        }
    }

    @Test
    fun validHostCreatesTheProductionServiceClient() {
        val service: NotesService = createNotesService(NotesApiConfig(" notes.example.test "))

        assertNotNull(service)
    }
}
