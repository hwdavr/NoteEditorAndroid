package com.example.notesapp.ui.editor.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.notesapp.domain.notes.model.NoteTitle
import com.example.notesapp.domain.notes.model.NoteTitleResult
import com.example.notesapp.domain.notes.search.SearchQuery
import com.example.notesapp.domain.notes.usecase.LoadLinkCandidatesUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val TAG = "NotesApp/LinkPicker"

sealed interface LinkCandidates {
    data object Loading : LinkCandidates

    data object Failed : LinkCandidates

    data object SessionEnded : LinkCandidates

    // [matches] are the candidates the query keeps; [none] is true when there is no note to link to at all.
    data class Ready(val matches: List<NoteTitle>, val none: Boolean) : LinkCandidates
}

data class LinkPickerUiState(
    val query: String = "",
    val candidates: LinkCandidates = LinkCandidates.Loading
)

class LinkPickerViewModel(
    private val currentNoteId: String,
    private val sessionGeneration: Long,
    private val loadCandidates: LoadLinkCandidatesUseCase
) : ViewModel() {
    private val mutableState = MutableStateFlow(LinkPickerUiState())
    val state = mutableState.asStateFlow()
    private var loaded: List<NoteTitle>? = null

    init {
        load()
    }

    fun load() {
        loaded = null
        mutableState.value = mutableState.value.copy(candidates = LinkCandidates.Loading)
        viewModelScope.launch {
            when (val result = loadCandidates(currentNoteId, sessionGeneration)) {
                is NoteTitleResult.Loaded -> {
                    loaded = result.titles
                    publish(mutableState.value.query)
                }
                NoteTitleResult.Failed -> {
                    Log.w(TAG, "Unable to load the notes to link to")
                    mutableState.value = mutableState.value.copy(candidates = LinkCandidates.Failed)
                }
                NoteTitleResult.SessionEnded ->
                    mutableState.value = mutableState.value.copy(candidates = LinkCandidates.SessionEnded)
            }
        }
    }

    // The query is held in memory only: it is never saved, logged or sent.
    fun search(query: String) {
        if (loaded == null) {
            mutableState.value = mutableState.value.copy(query = query)
        } else {
            publish(query)
        }
    }

    // Title and text are matched by the Home search rules.
    private fun publish(text: String) {
        val notes = loaded ?: return
        val query = SearchQuery(text)
        val matches = if (query.isBlank) {
            notes
        } else {
            notes.filter { note ->
                query.matches(listOfNotNull(note.title, note.body).map(SearchQuery::fold))
            }
        }
        mutableState.value = LinkPickerUiState(text, LinkCandidates.Ready(matches, notes.isEmpty()))
    }
}
