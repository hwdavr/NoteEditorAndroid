package com.example.notesapp

import com.example.notesapp.domain.notes.model.CollectionKind
import com.example.notesapp.ui.folders.viewmodel.CollectionRowUi
import com.example.notesapp.ui.folders.viewmodel.CollectionsUiState
import com.example.notesapp.ui.folders.viewmodel.FoldersUiState

// The values of the approved design frames (UI_contract.md folder-collections states).
private val HONG_KONG = CollectionRowUi.Note(
    "hong-kong",
    "Hong Kong Itinerary",
    "Day 1: arrive at HKG, check in at Central, evening walk along the Victoria Harbour promenade."
)
private val PACKING = CollectionRowUi.Note(
    "packing",
    "Packing List",
    "Passport, chargers, travel adapter, light rain jacket and comfortable walking shoes."
)
private val MEETING = CollectionRowUi.Note(
    "meeting",
    "Meeting Notes",
    "Agreed the release scope. Follow up with design on the empty states before Friday."
)
private val UNTITLED = CollectionRowUi.Note("untitled", null, "Call the clinic about the appointment next week.")
private val DRAFT = CollectionRowUi.Note(
    "draft",
    "Draft ideas",
    "A weekly review template that collects unfinished tasks from every project."
)

private fun loaded(favorites: List<CollectionRowUi>) = CollectionsUiState.Loaded(
    mapOf(
        CollectionKind.ALL_NOTES to listOf(HONG_KONG, PACKING, MEETING, UNTITLED) +
            List(8) { CollectionRowUi.Note("more-$it", "More $it", null) },
        CollectionKind.FAVORITES to favorites,
        CollectionKind.ARCHIVE to listOf(CollectionRowUi.Folder("old", "Old Projects"), DRAFT)
    )
)

private val FAVORITES = listOf(CollectionRowUi.Folder("travel", "Travel Plans"), HONG_KONG, MEETING)

// The All Notes list frame shows four rows, so its fixture holds only those; the tiles fixture counts twelve.
private val ALL_NOTES_LIST = CollectionsUiState.Loaded(
    mapOf(CollectionKind.ALL_NOTES to listOf(HONG_KONG, PACKING, MEETING, UNTITLED))
)

val COLLECTION_REVIEW_STATES: Map<String, FoldersUiState> = mapOf(
    "folders-collections-ready" to FoldersUiState(loaded(FAVORITES)),
    "folders-collections-loading" to FoldersUiState(CollectionsUiState.Loading),
    "folders-collections-failed" to FoldersUiState(CollectionsUiState.Error),
    "collection-all-notes" to FoldersUiState(ALL_NOTES_LIST, CollectionKind.ALL_NOTES),
    "collection-favorites" to FoldersUiState(loaded(FAVORITES), CollectionKind.FAVORITES),
    "collection-archive" to FoldersUiState(loaded(FAVORITES), CollectionKind.ARCHIVE),
    "collection-favorites-empty" to FoldersUiState(loaded(emptyList()), CollectionKind.FAVORITES)
)
