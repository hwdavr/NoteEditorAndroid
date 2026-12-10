package com.example.notesapp

import com.example.notesapp.ui.folders.viewmodel.FoldersUiState
import com.example.notesapp.ui.items.viewmodel.ItemActionsUiState
import com.example.notesapp.ui.notes.viewmodel.HomeUiState
import com.example.notesapp.ui.tabs.viewmodel.AppTab

// The values of the approved design frames (UI_contract.md sheet-actions states UI-1 to UI-15).
data class SheetReviewState(
    val tab: AppTab,
    val items: ItemActionsUiState,
    val folders: FoldersUiState = TREE_REVIEW_STATES.getValue("folders-tree-ready"),
    val home: HomeUiState = HomeUiState.Idle
)
