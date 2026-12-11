package com.example.notesapp.ui.notes.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.notesapp.domain.auth.model.SessionState
import com.example.notesapp.domain.auth.repository.SessionRepository
import com.example.notesapp.domain.notes.ItemChangeBus
import com.example.notesapp.domain.notes.model.CollectionItemType
import com.example.notesapp.domain.notes.model.FolderPreview
import com.example.notesapp.domain.notes.model.HomePreview
import com.example.notesapp.domain.notes.model.HomePreviewResult
import com.example.notesapp.domain.notes.model.NoteTitle
import com.example.notesapp.domain.notes.repository.HomePreviewRepository
import com.example.notesapp.domain.notes.search.SearchQuery
import com.example.notesapp.ui.items.viewmodel.ItemTarget
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

// A null title renders the localized "Untitled note" label. editable is false for read-only notes (actions disabled).
data class HomeNoteUi(
    val id: String,
    val title: String?,
    val body: String? = null,
    val editable: Boolean = false,
    val version: Long? = null,
    val isFavorite: Boolean = false,
    val parentId: String? = null
)

sealed interface HomeUiState {
    // Signed-in Home body before any note request is shown: the header and tab bar over an empty body.
    data object Idle : HomeUiState

    data object Loading : HomeUiState

    // notes are the visible notes for selectedFolderId (null = All Notes); allNotesCount is the All Notes card count.
    data class Loaded(
        val notes: List<HomeNoteUi>,
        val folders: List<FolderPreview> = emptyList(),
        val selectedFolderId: String? = null,
        val allNotesCount: Int = notes.size,
        // True while a query narrows the notes, so an empty list is a search with no match.
        val isSearching: Boolean = false
    ) : HomeUiState {
        // null while All Notes is selected.
        val selectedFolderName: String?
            get() = folders.firstOrNull { it.id == selectedFolderId }?.name
    }

    data object Empty : HomeUiState

    data object Error : HomeUiState
}

// Holds the signed-in session's titles, selected folder and search query for as long as that session lasts, so leaving
// and returning to the Home tab keeps them. A session change discards them and cancels the pending load.
@HiltViewModel
class HomeViewModel @Inject constructor(
    sessions: SessionRepository,
    private val previews: HomePreviewRepository,
    private val bus: ItemChangeBus
) : ViewModel() {
    private val mutableState = MutableStateFlow<HomeUiState>(HomeUiState.Loading)
    val uiState: StateFlow<HomeUiState> = mutableState.asStateFlow()

    // Held in memory only: the query is never saved, logged or sent.
    private val mutableSearchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = mutableSearchQuery.asStateFlow()

    private var generation: Long? = null
    private var loadJob: Job? = null
    private var preview: HomePreview? = null
        set(value) {
            field = value
            foldedNotes.clear()
        }
    private var selectedFolderId: String? = null
    private var query = SearchQuery("")

    // Folded title and body per note, built on first search and kept until the next load.
    private val foldedNotes = mutableMapOf<String, List<String>>()

    init {
        viewModelScope.launch {
            sessions.state
                .map { (it as? SessionState.SignedIn)?.generation }
                .distinctUntilChanged()
                .collect(::onSessionChanged)
        }
        // A merged change reloads Home in place, keeping the selected folder when it still exists.
        viewModelScope.launch { bus.changes.collect { generation?.let(::refresh) } }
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

    // Narrows the selected filter as the user types; the query is kept while loading or failed.
    fun updateSearchQuery(text: String) {
        mutableSearchQuery.value = text
        query = SearchQuery(text)
        preview?.let { mutableState.value = loaded(it) }
    }

    // The note behind a card's more button, for the shared item actions sheet.
    fun targetFor(noteId: String): ItemTarget? {
        val note = preview?.notes?.firstOrNull { it.id == noteId } ?: return null
        return ItemTarget(
            id = note.id,
            type = CollectionItemType.NOTE,
            name = note.title,
            version = note.version,
            isFavorite = note.isFavorite,
            parentId = note.parentId,
            editable = note.editable
        )
    }

    private fun onSessionChanged(current: Long?) {
        loadJob?.cancel()
        generation = current
        mutableState.value = HomeUiState.Loading
        preview = null
        selectedFolderId = null
        mutableSearchQuery.value = ""
        query = SearchQuery("")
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

    // Reloads after a change without the loading state; a failed reload keeps what is shown.
    private fun refresh(forGeneration: Long) {
        if (preview == null) return
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val result = previews.loadPreview(forGeneration)
            if (generation != forGeneration) return@launch
            if (result is HomePreviewResult.Loaded) {
                preview = result.preview
                if (selectedFolderId != null && result.preview.folders.none { it.id == selectedFolderId }) {
                    selectedFolderId = null
                }
                mutableState.value = loaded(result.preview)
            }
        }
    }

    private fun loaded(current: HomePreview): HomeUiState.Loaded {
        val selected = selectedFolderId
        return HomeUiState.Loaded(
            notes = current.notes
                .filter { selected == null || selected in it.folderIds }
                .filter(::matchesQuery)
                .map { HomeNoteUi(it.id, it.title, it.body, it.editable, it.version, it.isFavorite, it.parentId) },
            folders = current.folders,
            selectedFolderId = selected,
            allNotesCount = current.notes.size,
            isSearching = !query.isBlank
        )
    }

    private fun matchesQuery(note: NoteTitle): Boolean = query.isBlank ||
        query.matches(
            foldedNotes.getOrPut(note.id) {
                listOf(SearchQuery.fold(note.title.orEmpty()), SearchQuery.fold(note.body.orEmpty()))
            }
        )
}
