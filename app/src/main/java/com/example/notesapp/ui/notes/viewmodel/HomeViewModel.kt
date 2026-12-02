package com.example.notesapp.ui.notes.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.notesapp.domain.auth.model.SessionState
import com.example.notesapp.domain.auth.repository.SessionRepository
import com.example.notesapp.domain.notes.model.NoteTitleResult
import com.example.notesapp.domain.notes.repository.NoteTitleRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

// A null title renders the localized "Untitled note" label.
data class HomeNoteUi(val id: String, val title: String?)

sealed interface HomeUiState {
    // Signed-in Home body before any note request is shown: the header and tab bar over an empty body.
    data object Idle : HomeUiState

    data object Loading : HomeUiState

    data class Loaded(val notes: List<HomeNoteUi>) : HomeUiState

    data object Empty : HomeUiState

    data object Error : HomeUiState
}

// Holds the signed-in session's titles for as long as that session lasts, so leaving and returning to the Home tab
// keeps them. A session change discards them and cancels the pending load.
@HiltViewModel
class HomeViewModel @Inject constructor(
    sessions: SessionRepository,
    private val titles: NoteTitleRepository
) : ViewModel() {
    private val mutableState = MutableStateFlow<HomeUiState>(HomeUiState.Loading)
    val uiState: StateFlow<HomeUiState> = mutableState.asStateFlow()

    private var generation: Long? = null
    private var loadJob: Job? = null

    init {
        viewModelScope.launch {
            sessions.state
                .map { (it as? SessionState.SignedIn)?.generation }
                .distinctUntilChanged()
                .collect(::onSessionChanged)
        }
    }

    fun retry() {
        if (mutableState.value != HomeUiState.Error) return
        generation?.let(::load)
    }

    private fun onSessionChanged(current: Long?) {
        loadJob?.cancel()
        generation = current
        mutableState.value = HomeUiState.Loading
        current?.let(::load)
    }

    private fun load(forGeneration: Long) {
        loadJob?.cancel()
        mutableState.value = HomeUiState.Loading
        loadJob = viewModelScope.launch {
            val result = titles.loadTitles(forGeneration)
            if (generation != forGeneration) return@launch
            when (result) {
                is NoteTitleResult.Loaded -> mutableState.value = loaded(result)
                NoteTitleResult.Failed -> mutableState.value = HomeUiState.Error
                NoteTitleResult.SessionEnded -> Unit
            }
        }
    }

    private fun loaded(result: NoteTitleResult.Loaded): HomeUiState = if (result.titles.isEmpty()) {
        HomeUiState.Empty
    } else {
        HomeUiState.Loaded(result.titles.map { HomeNoteUi(it.id, it.title) })
    }
}
