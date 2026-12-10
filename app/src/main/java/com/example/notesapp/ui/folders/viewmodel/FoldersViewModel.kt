package com.example.notesapp.ui.folders.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.notesapp.domain.auth.model.SessionState
import com.example.notesapp.domain.auth.repository.SessionRepository
import com.example.notesapp.domain.notes.ItemChangeBus
import com.example.notesapp.domain.notes.model.CollectionItem
import com.example.notesapp.domain.notes.model.CollectionItemType
import com.example.notesapp.domain.notes.model.CollectionKind
import com.example.notesapp.domain.notes.model.Collections
import com.example.notesapp.domain.notes.model.CollectionsResult
import com.example.notesapp.domain.notes.model.CreateItemResult
import com.example.notesapp.domain.notes.model.SortKeys
import com.example.notesapp.domain.notes.model.TreeItem
import com.example.notesapp.domain.notes.repository.CollectionsRepository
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

// A null name renders the localized untitled label. Only a note carries a body preview.
sealed interface CollectionRowUi {
    val id: String
    val name: String?

    data class Note(override val id: String, override val name: String?, val preview: String?) : CollectionRowUi

    data class Folder(override val id: String, override val name: String?) : CollectionRowUi
}

sealed interface CollectionsUiState {
    data object Loading : CollectionsUiState

    data class Loaded(
        val rows: Map<CollectionKind, List<CollectionRowUi>>,
        val tree: List<TreeItem> = emptyList()
    ) : CollectionsUiState {
        fun items(kind: CollectionKind): List<CollectionRowUi> = rows[kind].orEmpty()
    }

    data object Error : CollectionsUiState
}

// One visible row of the My Notes tree, in display order. A null name renders the localized untitled label.
data class TreeRowUi(
    val id: String,
    val name: String?,
    val type: CollectionItemType,
    val depth: Int,
    val expanded: Boolean
)

// The bottom sheet over the Folders tab. parentId is null for the top level (My Notes).
sealed interface FoldersSheetUi {
    data class Add(val parentId: String?, val parentName: String?) : FoldersSheetUi

    data class Name(
        val type: CollectionItemType,
        val parentId: String?,
        val parentName: String?,
        val name: String = "",
        val creating: Boolean = false,
        val failed: Boolean = false
    ) : FoldersSheetUi {
        val canCreate: Boolean get() = name.isNotBlank() && !creating
    }
}

// open is the collection whose list is shown; null shows the tiles. treeRows is empty until the items are loaded.
data class FoldersUiState(
    val collections: CollectionsUiState = CollectionsUiState.Loading,
    val open: CollectionKind? = null,
    val treeRows: List<TreeRowUi> = emptyList(),
    val sheet: FoldersSheetUi? = null
)

// Depth-first rows of the folders that are expanded; siblings keep the order of the list.
internal fun visibleRows(tree: List<TreeItem>, expanded: Set<String>): List<TreeRowUi> {
    val children = tree.groupBy { it.parentId }
    val rows = mutableListOf<TreeRowUi>()
    fun walk(parentId: String?, depth: Int) {
        for (item in children[parentId].orEmpty()) {
            val open = item.type == CollectionItemType.FOLDER && item.id in expanded
            rows.add(TreeRowUi(item.id, item.name, item.type, depth, open))
            if (open) walk(item.id, depth + 1)
        }
    }
    walk(null, 0)
    return rows
}

// Loads the collections each time the Folders tab is shown, and discards them when the tab is left or the session
// changes.
@HiltViewModel
class FoldersViewModel @Inject constructor(
    sessions: SessionRepository,
    private val repository: CollectionsRepository,
    private val bus: ItemChangeBus
) : ViewModel() {
    private val mutableState = MutableStateFlow(FoldersUiState())
    val uiState: StateFlow<FoldersUiState> = mutableState.asStateFlow()

    private var generation: Long? = null
    private var visible = false
    private var loadJob: Job? = null
    private var expanded: Set<String> = emptySet()

    init {
        viewModelScope.launch {
            sessions.state
                .map { (it as? SessionState.SignedIn)?.generation }
                .distinctUntilChanged()
                .collect(::onSessionChanged)
        }
        // A merged change reloads the tree and counts; a move also opens the destination folder.
        viewModelScope.launch {
            bus.changes.collect { change ->
                if (!visible || generation == null) return@collect
                change.expandFolderId?.let { expanded = expanded + it }
                load(keepExpanded = true)
            }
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

    // Folders expand and collapse; notes and unknown ids do nothing.
    fun toggle(id: String) {
        val item = tree().firstOrNull { it.id == id && it.type == CollectionItemType.FOLDER } ?: return
        expanded = if (item.id in expanded) expanded - item.id else expanded + item.id
        publishTree()
    }

    // The add buttons work only on a loaded tree. parentId null is the My Notes heading.
    fun openAdd(parentId: String?) {
        val items = loadedTree() ?: return
        val parent = parentId?.let { id -> items.firstOrNull { it.id == id && it.type == CollectionItemType.FOLDER } }
        if (parentId != null && parent == null) return
        mutableState.value = mutableState.value.copy(sheet = FoldersSheetUi.Add(parentId, parent?.name))
    }

    fun chooseKind(type: CollectionItemType) {
        val add = mutableState.value.sheet as? FoldersSheetUi.Add ?: return
        mutableState.value = mutableState.value.copy(
            sheet = FoldersSheetUi.Name(type, add.parentId, add.parentName)
        )
    }

    fun changeName(name: String) {
        val sheet = mutableState.value.sheet as? FoldersSheetUi.Name ?: return
        if (sheet.creating) return
        mutableState.value = mutableState.value.copy(sheet = sheet.copy(name = name, failed = false))
    }

    // The same call serves Create and Retry. A blank name or a request already in flight does nothing.
    fun create() {
        val sheet = mutableState.value.sheet as? FoldersSheetUi.Name ?: return
        val forGeneration = generation ?: return
        val name = sheet.name.trim()
        if (name.isEmpty() || sheet.creating) return
        mutableState.value = mutableState.value.copy(sheet = sheet.copy(creating = true, failed = false))
        val sortKey = SortKeys.after(tree().filter { it.parentId == sheet.parentId }.map { it.sortKey })
        viewModelScope.launch {
            val result = repository.createItem(forGeneration, sheet.type, sheet.parentId, name, sortKey)
            if (generation != forGeneration || !visible) return@launch
            when (result) {
                CreateItemResult.Created -> {
                    sheet.parentId?.let { expanded = expanded + it }
                    load(keepExpanded = true)
                }
                CreateItemResult.Failed -> {
                    val current = mutableState.value.sheet
                    if (current is FoldersSheetUi.Name && current.creating) {
                        mutableState.value = mutableState.value.copy(
                            sheet = current.copy(creating = false, failed = true)
                        )
                    }
                }
                CreateItemResult.SessionEnded -> Unit
            }
        }
    }

    // The item behind a row's more button, for the shared item actions sheet. Null until the tree is loaded.
    fun targetFor(id: String): ItemTarget? = loadedTree()?.firstOrNull { it.id == id }?.let {
        ItemTarget(it.id, it.type, it.name, it.version, it.isFavorite, it.parentId, it.description)
    }

    fun dismissSheet() {
        mutableState.value = mutableState.value.copy(sheet = null)
    }

    private fun onSessionChanged(current: Long?) {
        generation = current
        reset()
        if (visible) load()
    }

    private fun reset() {
        loadJob?.cancel()
        expanded = emptySet()
        mutableState.value = FoldersUiState()
    }

    private fun load(keepExpanded: Boolean = false) {
        val keep = if (keepExpanded) expanded else emptySet()
        reset()
        expanded = keep
        val forGeneration = generation ?: return
        loadJob = viewModelScope.launch {
            val result = repository.loadCollections(forGeneration)
            if (generation != forGeneration) return@launch
            when (result) {
                is CollectionsResult.Loaded -> {
                    mutableState.value = FoldersUiState(loaded(result.collections))
                    publishTree()
                }
                CollectionsResult.Failed -> mutableState.value = FoldersUiState(CollectionsUiState.Error)
                CollectionsResult.SessionEnded -> Unit
            }
        }
    }

    private fun tree(): List<TreeItem> = (mutableState.value.collections as? CollectionsUiState.Loaded)?.tree.orEmpty()

    private fun loadedTree(): List<TreeItem>? = (mutableState.value.collections as? CollectionsUiState.Loaded)?.tree

    private fun publishTree() {
        mutableState.value = mutableState.value.copy(treeRows = visibleRows(tree(), expanded))
    }

    private fun loaded(collections: Collections) = CollectionsUiState.Loaded(
        CollectionKind.entries.associateWith { kind -> collections.items(kind).map(::row) },
        collections.tree
    )

    private fun row(item: CollectionItem): CollectionRowUi = when (item.type) {
        CollectionItemType.NOTE -> CollectionRowUi.Note(item.id, item.name, item.preview)
        CollectionItemType.FOLDER -> CollectionRowUi.Folder(item.id, item.name)
    }
}
