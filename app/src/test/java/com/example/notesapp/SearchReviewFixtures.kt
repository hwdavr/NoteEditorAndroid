package com.example.notesapp

import com.example.notesapp.domain.notes.model.CollectionItemType
import com.example.notesapp.domain.notes.model.FolderPreview
import com.example.notesapp.ui.folders.viewmodel.CollectionsUiState
import com.example.notesapp.ui.folders.viewmodel.FoldersSearchUi
import com.example.notesapp.ui.folders.viewmodel.FoldersUiState
import com.example.notesapp.ui.folders.viewmodel.TreeRowUi
import com.example.notesapp.ui.folders.viewmodel.visibleRows
import com.example.notesapp.ui.notes.viewmodel.HomeNoteUi
import com.example.notesapp.ui.notes.viewmodel.HomeUiState

// The values of the approved search frames (UI_contract.md UI-1 to UI-11, home-search-* and folders-search-*).

private val FOLDER = CollectionItemType.FOLDER
private val NOTE = CollectionItemType.NOTE

// Folder previews and note content of the approved Home frames (home-search-idle, home-search-typing/results/no-matches).
private val HOME_FOLDERS_IDLE = listOf(
    FolderPreview("empty", "Empty", 0),
    FolderPreview("projects", "Projects", 2),
    FolderPreview("plans", "Plans", 1)
)

private val HOME_FOLDERS_SEARCH = listOf(
    FolderPreview("work", "Work", 2),
    FolderPreview("travel", "Travel", 1),
    FolderPreview("personal", "Personal", 1)
)

private val HOME_MATCHES = listOf(
    HomeNoteUi("synthesis", "Project synthesis", body = "Review the project plan.", editable = true, version = 1),
    HomeNoteUi("travel-plans", "Travel plans", body = "Hotel and flights.", editable = true, version = 1)
)

// The approved tiles (folders-collections-ready) with the approved tree; the results come from the search rows below.
private val TILES = COLLECTION_REVIEW_STATES.getValue(
    "folders-collections-ready"
).collections as CollectionsUiState.Loaded

private val OWNED_RESULTS = listOf(
    TreeRowUi("personal", "Personal", FOLDER, 0, expanded = true, expandable = true),
    TreeRowUi("travel", "Travel Plans", FOLDER, 1, expanded = true, expandable = true),
    TreeRowUi("day-one", "Day 1 plan", NOTE, 2, expanded = false, expandable = false),
    TreeRowUi("hong-kong", "Hong Kong Itinerary", NOTE, 1, expanded = false, expandable = false),
    TreeRowUi("work", "Work", FOLDER, 0, expanded = true, expandable = true),
    TreeRowUi("projects", "Projects", FOLDER, 1, expanded = true, expandable = true),
    TreeRowUi("roadmap", "Quarterly roadmap", NOTE, 2, expanded = false, expandable = false),
    TreeRowUi("meal", "Meal plans", FOLDER, 0, expanded = false, expandable = false),
    TreeRowUi("untitled", null, NOTE, 0, expanded = false, expandable = false)
)

private val SHARED_RESULTS = listOf(
    TreeRowUi("release-plan", "Release plan", NOTE, 0, expanded = false, expandable = false, canAdd = false)
)

private fun folders(
    search: FoldersSearchUi? = null,
    query: String = "",
    collections: CollectionsUiState = TILES.copy(
        tree = REVIEW_TREE
    )
) = FoldersUiState(
    collections = collections,
    treeRows = visibleRows(REVIEW_TREE, setOf("personal")),
    searchQuery = query,
    search = search
)

// Keyed by the UI_contract.md state ID.
val HOME_SEARCH_REVIEW_STATES: Map<String, HomeSearchReviewState> = mapOf(
    "home-search-idle" to HomeSearchReviewState(
        HomeUiState.Loaded(
            notes = listOf(
                HomeNoteUi("nested", "Nested", body = "Nested body", editable = true, version = 1, parentId = "plans")
            ),
            folders = HOME_FOLDERS_IDLE,
            selectedFolderId = "plans",
            allNotesCount = 2
        ),
        ""
    ),
    "home-search-typing" to HomeSearchReviewState(
        HomeUiState.Loaded(HOME_MATCHES, HOME_FOLDERS_SEARCH, null, 4, isSearching = true),
        "pla"
    ),
    "home-search-results" to HomeSearchReviewState(
        HomeUiState.Loaded(HOME_MATCHES, HOME_FOLDERS_SEARCH, null, 4, isSearching = true),
        "plan"
    ),
    "home-search-no-matches" to HomeSearchReviewState(
        HomeUiState.Loaded(emptyList(), HOME_FOLDERS_SEARCH, null, 4, isSearching = true),
        "zebra"
    ),
    "home-search-loading" to HomeSearchReviewState(HomeUiState.Loading, "plan"),
    "home-search-failed" to HomeSearchReviewState(HomeUiState.Error, "plan")
)

// Keyed by the UI_contract.md state ID.
val FOLDERS_SEARCH_REVIEW_STATES: Map<String, FoldersUiState> = mapOf(
    "folders-search-idle" to folders(),
    "folders-search-results" to folders(FoldersSearchUi(OWNED_RESULTS, SHARED_RESULTS), "plan"),
    "folders-search-no-matches" to folders(FoldersSearchUi(emptyList(), emptyList()), "zebra"),
    "folders-search-loading" to FoldersUiState(collections = CollectionsUiState.Loading, searchQuery = "plan"),
    "folders-search-failed" to FoldersUiState(collections = CollectionsUiState.Error, searchQuery = "plan")
)
