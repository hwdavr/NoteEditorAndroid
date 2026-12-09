package com.example.notesapp.ui.folders.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.notesapp.domain.auth.model.SessionState
import com.example.notesapp.domain.auth.repository.SessionRepository
import com.example.notesapp.domain.notes.model.CollectionItem
import com.example.notesapp.domain.notes.model.CollectionItemType
import com.example.notesapp.domain.notes.model.CollectionKind
import com.example.notesapp.domain.notes.model.Collections
import com.example.notesapp.domain.notes.model.CollectionsResult
import com.example.notesapp.domain.notes.repository.CollectionsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

// A null name renders the localized untitled label. Only a note carries a body preview.
sealed interface CollectionRowUi {
    val id: String
    val name: String?

    data class Note(override val id: String, override val name: String?, val preview: String?) : CollectionRowUi

    data class Folder(override val id: String, override val name: String?) : CollectionRowUi
}

sealed interface CollectionsUiState {
    data object Loading : CollectionsUiState

    data class Loaded(val rows: Map<CollectionKind, List<CollectionRowUi>>) : CollectionsUiState {
        fun items(kind: CollectionKind): List<CollectionRowUi> = rows[kind].orEmpty()
    }

    data object Error : CollectionsUiState
}

// open is the collection whose list is shown; null shows the tiles.
data class FoldersUiState(
    val collections: CollectionsUiState = CollectionsUiState.Loading,
    val open: CollectionKind? = null
)

// Loads the collections each time the Folders tab is shown, and discards them when the tab is left or the session
// changes.
@HiltViewModel
class FoldersViewModel @Inject constructor(
    sessions: SessionRepository,
    private val repository: CollectionsRepository
) : ViewModel() {
    private val mutableState = MutableStateFlow(FoldersUiState())
    val uiState: StateFlow<FoldersUiState> = mutableState.asStateFlow()

    private var generation: Long? = null
    private var visible = false
    private var loadJob: Job? = null

    init {
        viewModelScope.launch {
            sessions.state
                .map { (it as? SessionState.SignedIn)?.generation }
                .distinctUntilChanged()
                .collect(::onSessionChanged)
        }
    }

    // Repeated calls while the tab stays visible (for example after a configuration change) do nothing.
    fun onShown() {
        if (visible) return
        visible = true
        load()
    }

    fun onHidden() {
        visible = false
        reset()
    }

    fun retry() {
        if (mutableState.value.collections == CollectionsUiState.Error) load()
    }

    // A collection opens only once its items are loaded.
    fun open(kind: CollectionKind) {
        if (mutableState.value.collections !is CollectionsUiState.Loaded) return
        mutableState.value = mutableState.value.copy(open = kind)
    }

    fun close() {
        mutableState.value = mutableState.value.copy(open = null)
    }

    private fun onSessionChanged(current: Long?) {
        generation = current
        reset()
        if (visible) load()
    }

    private fun reset() {
        loadJob?.cancel()
        mutableState.value = FoldersUiState()
    }

    private fun load() {
        reset()
        val forGeneration = generation ?: return
        loadJob = viewModelScope.launch {
            val result = repository.loadCollections(forGeneration)
            if (generation != forGeneration) return@launch
            when (result) {
                is CollectionsResult.Loaded ->
                    mutableState.value = FoldersUiState(loaded(result.collections))
                CollectionsResult.Failed -> mutableState.value = FoldersUiState(CollectionsUiState.Error)
                CollectionsResult.SessionEnded -> Unit
            }
        }
    }

    private fun loaded(collections: Collections) = CollectionsUiState.Loaded(
        CollectionKind.entries.associateWith { kind -> collections.items(kind).map(::row) }
    )

    private fun row(item: CollectionItem): CollectionRowUi = when (item.type) {
        CollectionItemType.NOTE -> CollectionRowUi.Note(item.id, item.name, item.preview)
        CollectionItemType.FOLDER -> CollectionRowUi.Folder(item.id, item.name)
    }
}
