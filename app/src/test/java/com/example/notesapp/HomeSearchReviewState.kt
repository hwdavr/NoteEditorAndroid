package com.example.notesapp

import com.example.notesapp.ui.notes.viewmodel.HomeUiState

// A Home review state: the Home UI state and the query typed next to it (the Folders state carries its query in searchQuery).
data class HomeSearchReviewState(val state: HomeUiState, val query: String)
