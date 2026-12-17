package com.example.notesapp.ui.items.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.notesapp.domain.auth.model.SessionState
import com.example.notesapp.domain.auth.repository.SessionRepository
import com.example.notesapp.domain.notes.ItemChangeBus
import com.example.notesapp.domain.notes.ItemsChanged
import com.example.notesapp.domain.notes.model.CollectionItemType
import com.example.notesapp.domain.notes.model.CollectionsResult
import com.example.notesapp.domain.notes.model.ItemChange
import com.example.notesapp.domain.notes.model.ItemChangeResult
import com.example.notesapp.domain.notes.model.TreeItem
import com.example.notesapp.domain.notes.repository.CollectionsRepository
import com.example.notesapp.domain.notes.repository.ItemActionsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

// The item an actions sheet or the Move to screen acts on. editable is false for a read-only shared note, whose
// actions are all disabled; a missing version also disables them (the server needs it to merge a change).
data class ItemTarget(
    val id: String,
    val type: CollectionItemType,
    val name: String?,
    val version: Long?,
    val isFavorite: Boolean,
    val parentId: String?,
    val description: String = "",
    val editable: Boolean = true
) {
    val canChange: Boolean get() = editable && version != null
}

enum class EditField { RENAME, DESCRIPTION }

// The action whose request is in flight; its row shows progress and every other row is dimmed.
enum class BusyAction { FAVORITE, ARCHIVE }

sealed interface ItemSheetUi {
    val target: ItemTarget

    data class Actions(override val target: ItemTarget, val busy: BusyAction? = null) : ItemSheetUi

    data class Edit(
        override val target: ItemTarget,
        val editField: EditField,
        val value: String,
        val saving: Boolean = false,
        val failed: Boolean = false
    ) : ItemSheetUi {
        // Rename needs a changed, nonblank name; a description only needs to differ (empty clears it).
        val canSave: Boolean
            get() = !saving && when (editField) {
                EditField.RENAME -> value.isNotBlank() && value.trim() != target.name
                EditField.DESCRIPTION -> value != target.description
            }
    }
}

// One row of the Move to tree. parentId is the id sent to the server; null is My Notes (the top level).
data class DestinationUi(
    val parentId: String?,
    val name: String?,
    val depth: Int,
    val root: Boolean,
    // The item's current location or its own subtree: shown, not selectable.
    val current: Boolean
)

data class MoveUi(
    val target: ItemTarget,
    val destinations: List<DestinationUi> = emptyList(),
    val loading: Boolean = true,
    val loadFailed: Boolean = false,
    val hasSelection: Boolean = false,
    val selectedParentId: String? = null,
    val moving: Boolean = false,
    val failed: Boolean = false
) {
    val canMove: Boolean get() = hasSelection && !moving && !loading
}

data class ItemActionsUiState(
    val sheet: ItemSheetUi? = null,
    val move: MoveUi? = null,
    val errorDialog: Boolean = false
)

// One owner of the item actions sheet, its rename and description fields, the Move to screen and the failure dialog
// for both the Home and Folders tabs. A merged change is announced on the bus; a session change closes everything.
@HiltViewModel
class ItemActionsViewModel @Inject constructor(
    sessions: SessionRepository,
    private val repository: ItemActionsRepository,
    private val collections: CollectionsRepository,
    private val bus: ItemChangeBus
) : ViewModel() {
    // Reports each merged change before the state that closes its sheet or screen.
    private val items = object : ItemActionsRepository {
        override suspend fun change(generation: Long, itemId: String, version: Long, change: ItemChange) =
            repository.change(generation, itemId, version, change).also {
                if (it == ItemChangeResult.Applied) mutableApplied.tryEmit(change)
            }
    }

    private val mutableState = MutableStateFlow(ItemActionsUiState())
    val uiState: StateFlow<ItemActionsUiState> = mutableState.asStateFlow()

    private var generation: Long? = null
    private var job: Job? = null

    // Every merged change this owner made, so an open editor can tell success apart from dismissal.
    private val mutableApplied = MutableSharedFlow<ItemChange>(extraBufferCapacity = 1)
    val applied: SharedFlow<ItemChange> = mutableApplied.asSharedFlow()

    init {
        viewModelScope.launch {
            sessions.state
                .map { (it as? SessionState.SignedIn)?.generation }
                .distinctUntilChanged()
                .collect {
                    generation = it
                    reset()
                }
        }
    }

    // Nothing opens while another sheet, the picker or the dialog is active.
    fun open(target: ItemTarget) {
        if (generation == null || mutableState.value != ItemActionsUiState()) return
        mutableState.value = ItemActionsUiState(sheet = ItemSheetUi.Actions(target))
    }

    // Scrim and back dismiss a sheet, except while its request is in flight.
    fun dismiss() {
        val sheet = mutableState.value.sheet ?: return
        if ((sheet as? ItemSheetUi.Actions)?.busy != null || (sheet as? ItemSheetUi.Edit)?.saving == true) return
        mutableState.value = mutableState.value.copy(sheet = null)
    }

    fun dismissError() {
        mutableState.value = mutableState.value.copy(errorDialog = false)
    }

    fun toggleFavorite() {
        val sheet = actionsSheet() ?: return
        run(sheet, BusyAction.FAVORITE, ItemChange.Favorite(!sheet.target.isFavorite))
    }

    fun archive() {
        val sheet = actionsSheet() ?: return
        run(sheet, BusyAction.ARCHIVE, ItemChange.Archive)
    }

    fun startRename() = startEdit(EditField.RENAME)

    fun startDescription() {
        if (actionsSheet()?.target?.type == CollectionItemType.FOLDER) startEdit(EditField.DESCRIPTION)
    }

    fun changeValue(value: String) {
        val edit = mutableState.value.sheet as? ItemSheetUi.Edit ?: return
        if (edit.saving) return
        mutableState.value = mutableState.value.copy(sheet = edit.copy(value = value, failed = false))
    }

    // The same call serves Save and Retry.
    fun save() {
        val edit = mutableState.value.sheet as? ItemSheetUi.Edit ?: return
        val activeGeneration = generation ?: return
        val version = edit.target.version ?: return
        if (!edit.canSave) return
        val change = when (edit.editField) {
            EditField.RENAME -> ItemChange.Rename(edit.value.trim())
            EditField.DESCRIPTION -> ItemChange.Description(edit.value)
        }
        mutableState.value = mutableState.value.copy(sheet = edit.copy(saving = true, failed = false))
        launchChange(activeGeneration) {
            when (items.change(activeGeneration, edit.target.id, version, change)) {
                ItemChangeResult.Applied -> {
                    mutableState.value = ItemActionsUiState()
                    bus.announce(ItemsChanged())
                }
                ItemChangeResult.Failed ->
                    mutableState.value =
                        mutableState.value.copy(sheet = edit.copy(saving = false, failed = true))
                ItemChangeResult.SessionEnded -> Unit
            }
        }
    }

    // Replaces the actions sheet by the full-screen picker and loads the destinations.
    fun openMove() {
        val sheet = actionsSheet() ?: return
        mutableState.value = ItemActionsUiState(move = MoveUi(sheet.target))
        loadDestinations(sheet.target)
    }

    fun retryDestinations() {
        val move = mutableState.value.move ?: return
        if (!move.loadFailed) return
        mutableState.value = mutableState.value.copy(move = move.copy(loading = true, loadFailed = false))
        loadDestinations(move.target)
    }

    fun select(parentId: String?) {
        val move = mutableState.value.move ?: return
        if (move.moving || move.loading) return
        val destination = move.destinations.firstOrNull { it.parentId == parentId } ?: return
        if (destination.current) return
        mutableState.value = mutableState.value.copy(
            move = move.copy(hasSelection = true, selectedParentId = parentId, failed = false)
        )
    }

    // The same call serves Move and Retry.
    fun confirmMove() {
        val move = mutableState.value.move ?: return
        val activeGeneration = generation ?: return
        val version = move.target.version ?: return
        if (!move.canMove) return
        val parentId = move.selectedParentId
        mutableState.value = mutableState.value.copy(move = move.copy(moving = true, failed = false))
        launchChange(activeGeneration) {
            when (items.change(activeGeneration, move.target.id, version, ItemChange.Move(parentId))) {
                ItemChangeResult.Applied -> {
                    mutableState.value = ItemActionsUiState()
                    bus.announce(ItemsChanged(expandFolderId = parentId))
                }
                ItemChangeResult.Failed ->
                    mutableState.value =
                        mutableState.value.copy(move = move.copy(moving = false, failed = true))
                ItemChangeResult.SessionEnded -> Unit
            }
        }
    }

    // Back leaves the picker unchanged, except while its request is in flight.
    fun closeMove() {
        val move = mutableState.value.move ?: return
        if (move.moving) return
        job?.cancel()
        mutableState.value = ItemActionsUiState()
    }

    private fun actionsSheet(): ItemSheetUi.Actions? {
        val sheet = mutableState.value.sheet as? ItemSheetUi.Actions ?: return null
        return sheet.takeIf { it.busy == null && it.target.canChange }
    }

    private fun startEdit(editField: EditField) {
        val sheet = actionsSheet() ?: return
        val value = if (editField == EditField.RENAME) sheet.target.name.orEmpty() else sheet.target.description
        mutableState.value = mutableState.value.copy(sheet = ItemSheetUi.Edit(sheet.target, editField, value))
    }

    // Favorite and Archive: the sheet stays open with progress; a merge closes it, a failure shows the dialog.
    private fun run(sheet: ItemSheetUi.Actions, busy: BusyAction, change: ItemChange) {
        val activeGeneration = generation ?: return
        val version = sheet.target.version ?: return
        mutableState.value = mutableState.value.copy(sheet = sheet.copy(busy = busy))
        launchChange(activeGeneration) {
            when (items.change(activeGeneration, sheet.target.id, version, change)) {
                ItemChangeResult.Applied -> {
                    mutableState.value = ItemActionsUiState()
                    bus.announce(ItemsChanged())
                }
                ItemChangeResult.Failed -> mutableState.value = ItemActionsUiState(errorDialog = true)
                ItemChangeResult.SessionEnded -> Unit
            }
        }
    }

    private fun launchChange(forGeneration: Long, block: suspend () -> Unit) {
        job?.cancel()
        job = viewModelScope.launch {
            // A result that arrives after a session change is dropped by the reset that cancelled this job.
            if (generation == forGeneration) block()
        }
    }

    private fun loadDestinations(target: ItemTarget) {
        val forGeneration = generation ?: return
        job?.cancel()
        job = viewModelScope.launch {
            val result = collections.loadCollections(forGeneration)
            if (generation != forGeneration) return@launch
            val move = mutableState.value.move ?: return@launch
            when (result) {
                is CollectionsResult.Loaded -> mutableState.value = mutableState.value.copy(
                    move = move.copy(
                        destinations = destinations(result.collections.tree, target),
                        loading = false,
                        loadFailed = false
                    )
                )
                CollectionsResult.Failed ->
                    mutableState.value =
                        mutableState.value.copy(move = move.copy(loading = false, loadFailed = true))
                CollectionsResult.SessionEnded -> Unit
            }
        }
    }

    private fun reset() {
        job?.cancel()
        mutableState.value = ItemActionsUiState()
    }

    // My Notes, then the owned folders depth first. The item's own subtree is dropped; its current parent is marked.
    internal fun destinations(tree: List<TreeItem>, target: ItemTarget): List<DestinationUi> {
        val children = tree.filter { it.type == CollectionItemType.FOLDER }.groupBy { it.parentId }
        val rows = mutableListOf(DestinationUi(null, null, 0, root = true, current = target.parentId == null))
        fun walk(parentId: String?, depth: Int) {
            for (folder in children[parentId].orEmpty()) {
                if (folder.id == target.id) continue
                rows.add(DestinationUi(folder.id, folder.name, depth, false, folder.id == target.parentId))
                walk(folder.id, depth + 1)
            }
        }
        walk(null, 0)
        return rows
    }
}
