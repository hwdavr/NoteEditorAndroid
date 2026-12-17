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
import com.example.notesapp.domain.notes.search.SearchQuery
import com.example.notesapp.domain.notes.search.TreeSearch
import com.example.notesapp.domain.notes.search.withAncestors
import com.example.notesapp.ui.items.viewmodel.ItemTarget
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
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
        val tree: List<TreeItem> = emptyList(),
        val shared: List<TreeItem> = emptyList()
    ) : CollectionsUiState {
        fun items(kind: CollectionKind): List<CollectionRowUi> = rows[kind].orEmpty()
    }

    data object Error : CollectionsUiState
}

// One visible row of the My Notes tree or of the search results, in display order. A null name renders the localized
// untitled label. expandable shows the chevron and lets the row open and close; canAdd enables a folder's add button.
data class TreeRowUi(
    val id: String,
    val name: String?,
    val type: CollectionItemType,
    val depth: Int,
    val expanded: Boolean,
    val expandable: Boolean = type == CollectionItemType.FOLDER,
    val canAdd: Boolean = true
)

// The match trees of a search: the account's own items and the items shared with it.
data class FoldersSearchUi(val ownedRows: List<TreeRowUi>, val sharedRows: List<TreeRowUi>) {
    val isEmpty: Boolean get() = ownedRows.isEmpty() && sharedRows.isEmpty()
}

// The bottom sheet over the Folders tab. parentId is null for the top level (My Notes).
sealed interface FoldersSheetUi {
    data class Add(val parentId: String?, val parentName: String?) : FoldersSheetUi

    data class Name(
        val type: CollectionItemType,
        val parentId: String?,
        val parentName: String?,
        val name: String = "",
        val creating: Boolean = false,
        val failed: Boolean = false,
        // Kept across Retry of the same name; a changed name is a different note.
        val clientId: String = UUID.randomUUID().toString()
    ) : FoldersSheetUi {
        val canCreate: Boolean get() = name.isNotBlank() && !creating
    }
}

// open is the collection whose list is shown; null shows the tiles. treeRows is empty until the items are loaded.
// search is non-null only when the items are loaded and the query is not blank.
data class FoldersUiState(
    val collections: CollectionsUiState = CollectionsUiState.Loading,
    val open: CollectionKind? = null,
    val treeRows: List<TreeRowUi> = emptyList(),
    val sheet: FoldersSheetUi? = null,
    val searchQuery: String = "",
    val search: FoldersSearchUi? = null
) {
    // A query of spaces only is no search.
    val isSearching: Boolean get() = !SearchQuery(searchQuery).isBlank
}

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

// Loads the collections each time the Folders tab is shown, and discards them and the search query when the tab is left
// or the session changes. The query is held in memory only: it is never saved, logged or sent.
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
    private var query = SearchQuery("")

    // Result folders the user closed; the tree's expanded folders are not touched by a search.
    private var searchCollapsed: Set<String> = emptySet()
    private var ownedSearch = TreeSearch(emptyList())
    private var sharedSearch = TreeSearch(emptyList())
    private var returnExpanded: Set<String> = emptySet()
    private val createdChannel = Channel<String>(Channel.BUFFERED)

    // The ids of notes to open in the editor after they were created here.
    val createdNotes = createdChannel.receiveAsFlow()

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
        expanded = returnExpanded
        returnExpanded = emptySet()
        load(keepExpanded = true)
    }

    fun onHidden() {
        visible = false
        clearSearch()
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

    // Narrows the tree as the user types; the query is kept while loading or failed.
    fun updateSearchQuery(text: String) {
        query = SearchQuery(text)
        searchCollapsed = emptySet()
        mutableState.value = mutableState.value.copy(searchQuery = text)
        publishRows()
    }

    // Folders expand and collapse; notes and unknown ids do nothing. In the results a folder with nothing under it does
    // nothing either.
    fun toggle(id: String) {
        val results = mutableState.value.search
        if (results == null) {
            if (tree().none { it.id == id && it.type == CollectionItemType.FOLDER }) return
            expanded = if (id in expanded) expanded - id else expanded + id
        } else {
            if ((results.ownedRows + results.sharedRows).none { it.id == id && it.expandable }) return
            searchCollapsed = if (id in searchCollapsed) searchCollapsed - id else searchCollapsed + id
        }
        publishRows()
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
        mutableState.value = mutableState.value.copy(
            sheet = sheet.copy(name = name, failed = false, clientId = UUID.randomUUID().toString())
        )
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
            val result = repository.createItem(
                forGeneration,
                sheet.type,
                sheet.parentId,
                name,
                sortKey,
                sheet.clientId
            )
            if (generation != forGeneration || !visible) return@launch
            when (result) {
                is CreateItemResult.Created -> {
                    // The tree shows the new item: the search ends and every folder down to it opens.
                    clearSearch()
                    sheet.parentId?.let { id -> expanded = expanded + withAncestors(parentsById(), id) }
                    load(keepExpanded = true)
                    if (sheet.type == CollectionItemType.NOTE) {
                        // Opening the editor leaves this tab; the folders opened for the new note stay open.
                        returnExpanded = expanded
                        createdChannel.send(result.id)
                    }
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
    fun targetFor(id: String): ItemTarget? {
        val loaded = mutableState.value.collections as? CollectionsUiState.Loaded ?: return null
        return (loaded.tree + loaded.shared).firstOrNull { it.id == id }?.let {
            ItemTarget(it.id, it.type, it.name, it.version, it.isFavorite, it.parentId, it.description, it.editable)
        }
    }

    fun dismissSheet() {
        mutableState.value = mutableState.value.copy(sheet = null)
    }

    private fun onSessionChanged(current: Long?) {
        generation = current
        returnExpanded = emptySet()
        clearSearch()
        reset()
        if (visible) load()
    }

    // Discards what was loaded; the search query stays.
    private fun reset() {
        loadJob?.cancel()
        expanded = emptySet()
        mutableState.value = FoldersUiState(searchQuery = mutableState.value.searchQuery)
    }

    private fun clearSearch() {
        query = SearchQuery("")
        searchCollapsed = emptySet()
        mutableState.value = mutableState.value.copy(searchQuery = "", search = null)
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
                    ownedSearch = TreeSearch(result.collections.tree)
                    sharedSearch = TreeSearch(result.collections.shared)
                    mutableState.value = mutableState.value.copy(collections = loaded(result.collections))
                    publishRows()
                }
                CollectionsResult.Failed ->
                    mutableState.value = mutableState.value.copy(collections = CollectionsUiState.Error)
                CollectionsResult.SessionEnded -> Unit
            }
        }
    }

    private fun tree(): List<TreeItem> = (mutableState.value.collections as? CollectionsUiState.Loaded)?.tree.orEmpty()

    private fun loadedTree(): List<TreeItem>? = (mutableState.value.collections as? CollectionsUiState.Loaded)?.tree

    private fun parentsById(): Map<String, String?> = tree().associate { it.id to it.parentId }

    private fun publishRows() {
        val loaded = mutableState.value.collections is CollectionsUiState.Loaded
        val results = if (loaded && !query.isBlank) {
            FoldersSearchUi(resultRows(ownedSearch, canAdd = true), resultRows(sharedSearch, canAdd = false))
        } else {
            null
        }
        mutableState.value = mutableState.value.copy(treeRows = visibleRows(tree(), expanded), search = results)
    }

    // Shared folders cannot be added to until the Shared section is delivered.
    private fun resultRows(search: TreeSearch, canAdd: Boolean): List<TreeRowUi> =
        search.rows(query, searchCollapsed).map {
            val folder = it.item.type == CollectionItemType.FOLDER
            TreeRowUi(
                id = it.item.id,
                name = it.item.name,
                type = it.item.type,
                depth = it.depth,
                expanded = folder && it.expanded,
                expandable = folder && it.hasChildren,
                canAdd = canAdd
            )
        }

    private fun loaded(collections: Collections) = CollectionsUiState.Loaded(
        CollectionKind.entries.associateWith { kind -> collections.items(kind).map(::row) },
        collections.tree,
        collections.shared
    )

    private fun row(item: CollectionItem): CollectionRowUi = when (item.type) {
        CollectionItemType.NOTE -> CollectionRowUi.Note(item.id, item.name, item.preview)
        CollectionItemType.FOLDER -> CollectionRowUi.Folder(item.id, item.name)
    }
}
