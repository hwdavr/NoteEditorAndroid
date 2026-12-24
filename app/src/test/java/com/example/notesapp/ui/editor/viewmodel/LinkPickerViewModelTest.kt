package com.example.notesapp.ui.editor.viewmodel

import com.example.notesapp.domain.notes.model.HomePreview
import com.example.notesapp.domain.notes.model.HomePreviewResult
import com.example.notesapp.domain.notes.model.NoteTitle
import com.example.notesapp.domain.notes.repository.HomePreviewRepository
import com.example.notesapp.domain.notes.usecase.LoadLinkCandidatesUseCase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class LinkPickerViewModelTest {
    private val results = ArrayDeque<CompletableDeferred<HomePreviewResult>>()
    private val repository = object : HomePreviewRepository {
        override suspend fun loadPreview(generation: Long) =
            CompletableDeferred<HomePreviewResult>().also(results::addLast).await()
    }

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun model() = LinkPickerViewModel("current", 1, LoadLinkCandidatesUseCase(repository))

    private fun loaded(vararg notes: NoteTitle) = HomePreviewResult.Loaded(HomePreview(emptyList(), notes.toList()))

    private val current = NoteTitle("current", "Meeting notes")
    private val plan = NoteTitle("a", "Release plan", "Freeze on Friday")
    private val trip = NoteTitle("b", "Itinerary", "Plan the café visit")
    private val untitled = NoteTitle("c", null, "Call the clinic")

    private fun LinkPickerViewModel.matches() = (state.value.candidates as LinkCandidates.Ready).matches.map { it.id }

    // note-editor#AC-006
    @Test
    fun theCurrentNoteIsNotACandidate() {
        val model = model()
        results.last().complete(loaded(current, plan, trip, untitled))

        assertEquals(listOf("a", "b", "c"), model.matches())
    }

    // note-editor#AC-125
    @Test
    fun theQueryMatchesTitleAndTextIgnoringCaseAndAccents() {
        val model = model()
        results.last().complete(loaded(plan, trip, untitled))

        model.search("PLAN")
        assertEquals(listOf("a", "b"), model.matches())
        model.search("cafe")
        assertEquals(listOf("b"), model.matches())
        model.search("zebra")
        assertEquals(LinkCandidates.Ready(emptyList(), none = false), model.state.value.candidates)
        model.search("")
        assertEquals(listOf("a", "b", "c"), model.matches())
    }

    // note-editor#AC-126
    @Test
    fun loadingThenNothingToLinkTo() {
        val model = model()
        assertEquals(LinkCandidates.Loading, model.state.value.candidates)

        results.last().complete(loaded(current))

        assertEquals(LinkCandidates.Ready(emptyList(), none = true), model.state.value.candidates)
    }

    // note-editor#AC-126
    @Test
    fun aFailedLoadCanBeRetriedAndKeepsTheQuery() {
        val model = model()
        results.last().complete(HomePreviewResult.Failed)
        assertEquals(LinkCandidates.Failed, model.state.value.candidates)

        model.search("release")
        model.load()
        assertEquals(LinkCandidates.Loading, model.state.value.candidates)
        results.last().complete(loaded(plan, trip))

        assertEquals(listOf("a"), model.matches())
        assertEquals("release", model.state.value.query)
    }

    // note-editor#AC-126
    @Test
    fun anEndedSessionOffersNoCandidates() {
        val model = model()
        results.last().complete(HomePreviewResult.SessionEnded)

        assertEquals(LinkCandidates.SessionEnded, model.state.value.candidates)
    }
}
