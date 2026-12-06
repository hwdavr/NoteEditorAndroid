package com.example.notesapp.ui.notes.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.notesapp.domain.auth.model.SessionState
import com.example.notesapp.domain.auth.repository.SessionRepository
import com.example.notesapp.domain.notes.model.FolderPreview
import com.example.notesapp.domain.notes.model.HomePreview
import com.example.notesapp.domain.notes.model.HomePreviewResult
import com.example.notesapp.domain.notes.repository.HomePreviewRepository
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
data class HomeNoteUi(val id: String, val title: String?, val body: String? = null)

sealed interface HomeUiState {
    // Signed-in Home body before any note request is shown: the header and tab bar over an empty body.
    data object Idle : HomeUiState

    data object Loading : HomeUiState

    // notes are the visible notes for selectedFolderId (null = All Notes); allNotesCount is the All Notes card count.
    data class Loaded(
        val notes: List<HomeNoteUi>,
        val folders: List<FolderPreview> = emptyList(),
        val selectedFolderId: String? = null,
        val allNotesCount: Int = notes.size
    ) : HomeUiState {
        // null while All Notes is selected.
        val selectedFolderName: String?
            get() = folders.firstOrNull { it.id == selectedFolderId }?.name
    }

    data object Empty : HomeUiState

    data object Error : HomeUiState
}

// Holds the signed-in session's titles and the selected folder for as long as that session lasts, so leaving and
// returning to the Home tab keeps them. A session change discards them and cancels the pending load.
@HiltViewModel
class HomeViewModel @Inject constructor(
    sessions: SessionRepository,
    private val previews: HomePreviewRepository
) : ViewModel() {
    private val mutableState = MutableStateFlow<HomeUiState>(HomeUiState.Loading)
    val uiState: StateFlow<HomeUiState> = mutableState.asStateFlow()

    private var generation: Long? = null
    private var loadJob: Job? = null
    private var preview: HomePreview? = null
    private var selectedFolderId: String? = null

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

    // null selects All Notes. Selecting a folder keeps it selected; a folder that is not on Home is ignored.
    fun selectFolder(folderId: String?) {
        val current = preview ?: return
        if (folderId != null && current.folders.none { it.id == folderId }) return
        selectedFolderId = folderId
        mutableState.value = loaded(current)
    }

    private fun onSessionChanged(current: Long?) {
        loadJob?.cancel()
        generation = current
        mutableState.value = HomeUiState.Loading
        preview = null
        selectedFolderId = null
        current?.let(::load)
    }

    private fun load(forGeneration: Long) {
        loadJob?.cancel()
        mutableState.value = HomeUiState.Loading
        preview = null
        selectedFolderId = null
        loadJob = viewModelScope.launch {
            val result = previews.loadPreview(forGeneration)
            if (generation != forGeneration) return@launch
            when (result) {
                is HomePreviewResult.Loaded -> {
                    preview = result.preview
                    mutableState.value = loaded(result.preview)
                }
                HomePreviewResult.Failed -> mutableState.value = HomeUiState.Error
                HomePreviewResult.SessionEnded -> Unit
            }
        }
    }

    private fun loaded(current: HomePreview): HomeUiState.Loaded {
        val selected = selectedFolderId
        return HomeUiState.Loaded(
            notes = current.notes
                .filter { selected == null || selected in it.folderIds }
                .map { HomeNoteUi(it.id, it.title, it.body) },
            folders = current.folders,
            selectedFolderId = selected,
            allNotesCount = current.notes.size
        )
    }
}
