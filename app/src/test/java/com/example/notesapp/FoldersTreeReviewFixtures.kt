package com.example.notesapp

import com.example.notesapp.domain.notes.model.CollectionItemType
import com.example.notesapp.domain.notes.model.TreeItem
import com.example.notesapp.ui.folders.viewmodel.CollectionsUiState
import com.example.notesapp.ui.folders.viewmodel.FoldersSheetUi
import com.example.notesapp.ui.folders.viewmodel.FoldersUiState
import com.example.notesapp.ui.folders.viewmodel.visibleRows

// The values of the approved design frames (UI_contract.md folders-tree-sheets states UI-1 to UI-10).
private fun folder(id: String, name: String, parent: String?, key: String) =
    TreeItem(id, CollectionItemType.FOLDER, name, parent, key)

val REVIEW_TREE = listOf(
    folder("personal", "Personal", null, "a0"),
    folder("travel", "Travel Plans", "personal", "a0"),
    TreeItem("hong-kong", CollectionItemType.NOTE, "Hong Kong Itinerary", "personal", "a1"),
    folder("health", "Health & Fitness", "personal", "a2"),
    folder("work", "Work", null, "a1"),
    folder("ideas", "Ideas", null, "a2")
)

private val TILES_LOADED =
    COLLECTION_REVIEW_STATES.getValue("folders-collections-ready").collections as CollectionsUiState.Loaded

private fun ready(sheet: FoldersSheetUi? = null) = FoldersUiState(
    collections = TILES_LOADED.copy(tree = REVIEW_TREE),
    treeRows = visibleRows(REVIEW_TREE, setOf("personal")),
    sheet = sheet
)

private val NAME_FOLDER = FoldersSheetUi.Name(CollectionItemType.FOLDER, "personal", "Personal", "Projects")

val TREE_REVIEW_STATES: Map<String, FoldersUiState> = mapOf(
    "folders-tree-ready" to ready(),
    "folders-tree-loading" to FoldersUiState(CollectionsUiState.Loading),
    "folders-tree-failed" to FoldersUiState(CollectionsUiState.Error),
    "folders-tree-empty" to FoldersUiState(TILES_LOADED.copy(tree = emptyList())),
    "folders-add-sheet" to ready(FoldersSheetUi.Add("personal", "Personal")),
    "folders-add-name-folder" to ready(NAME_FOLDER),
    "folders-add-name-note" to ready(
        FoldersSheetUi.Name(CollectionItemType.NOTE, "personal", "Personal", "Packing list")
    ),
    "folders-add-name-failed" to ready(NAME_FOLDER.copy(failed = true)),
    "folders-folder-actions" to ready(FoldersSheetUi.Actions("personal", CollectionItemType.FOLDER, "Personal")),
    "folders-note-actions" to ready(
        FoldersSheetUi.Actions("hong-kong", CollectionItemType.NOTE, "Hong Kong Itinerary")
    )
)
