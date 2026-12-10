package com.example.notesapp

import com.example.notesapp.domain.notes.model.CollectionItemType
import com.example.notesapp.domain.notes.model.FolderPreview
import com.example.notesapp.ui.items.viewmodel.BusyAction
import com.example.notesapp.ui.items.viewmodel.DestinationUi
import com.example.notesapp.ui.items.viewmodel.EditField
import com.example.notesapp.ui.items.viewmodel.ItemActionsUiState
import com.example.notesapp.ui.items.viewmodel.ItemSheetUi
import com.example.notesapp.ui.items.viewmodel.ItemTarget
import com.example.notesapp.ui.items.viewmodel.MoveUi
import com.example.notesapp.ui.notes.viewmodel.HomeNoteUi
import com.example.notesapp.ui.notes.viewmodel.HomeUiState
import com.example.notesapp.ui.tabs.viewmodel.AppTab

private val PERSONAL = ItemTarget(
    "personal",
    CollectionItemType.FOLDER,
    "Personal",
    1,
    false,
    null,
    "Family and personal notes."
)
private val ITINERARY =
    ItemTarget("hong-kong", CollectionItemType.NOTE, "Hong Kong Itinerary", 1, false, "personal")
private val NESTED = ItemTarget("nested", CollectionItemType.NOTE, "Nested", 1, false, "plans")

private val HOME = HomeUiState.Loaded(
    notes = listOf(HomeNoteUi("nested", "Nested", "Nested body", editable = true, version = 1)),
    folders = listOf(
        FolderPreview("ideas", "Ideas", 3),
        FolderPreview("work", "Work", 1),
        FolderPreview("travel", "Travel", 0),
        FolderPreview("plans", "Plans", 0)
    ),
    selectedFolderId = "plans",
    allNotesCount = 4
)

private fun folders(sheet: ItemSheetUi) = SheetReviewState(AppTab.FOLDERS, ItemActionsUiState(sheet = sheet))

private fun home(sheet: ItemSheetUi) = SheetReviewState(AppTab.HOME, ItemActionsUiState(sheet = sheet), home = HOME)

private fun picker(move: MoveUi) = SheetReviewState(AppTab.FOLDERS, ItemActionsUiState(move = move))

private fun destination(id: String?, name: String?, depth: Int, current: Boolean = false) =
    DestinationUi(id, name, depth, root = id == null, current = current)

private val DESTINATIONS = listOf(
    destination(null, null, 0),
    destination("personal", "Personal", 0, current = true),
    destination("travel", "Travel Plans", 1),
    destination("health", "Health & Fitness", 1),
    destination("work", "Work", 0),
    destination("ideas", "Ideas", 0)
)

private val PICKER = MoveUi(
    ITINERARY,
    destinations = DESTINATIONS,
    loading = false,
    hasSelection = true,
    selectedParentId = "work"
)

val SHEET_REVIEW_STATES: Map<String, SheetReviewState> = mapOf(
    "folders-folder-actions-enabled" to folders(ItemSheetUi.Actions(PERSONAL)),
    "folders-note-actions-enabled" to folders(ItemSheetUi.Actions(ITINERARY)),
    "folders-actions-pending" to folders(ItemSheetUi.Actions(PERSONAL, BusyAction.ARCHIVE)),
    "folders-rename-sheet" to folders(ItemSheetUi.Edit(PERSONAL, EditField.RENAME, "Personal")),
    "folders-rename-failed" to
        folders(ItemSheetUi.Edit(PERSONAL, EditField.RENAME, "Personal Trips", failed = true)),
    "folders-description-sheet" to
        folders(ItemSheetUi.Edit(PERSONAL, EditField.DESCRIPTION, "Family and personal notes.")),
    "folders-description-failed" to folders(
        ItemSheetUi.Edit(PERSONAL, EditField.DESCRIPTION, "Family notes and trip ideas.", failed = true)
    ),
    "folders-move-picker" to picker(PICKER),
    "folders-move-picker-loading" to picker(MoveUi(ITINERARY)),
    "folders-move-picker-failed" to picker(PICKER.copy(failed = true)),
    "folders-move-picker-empty" to picker(
        MoveUi(
            ITINERARY.copy(parentId = null),
            destinations = listOf(destination(null, null, 0, current = true)),
            loading = false
        )
    ),
    "folders-action-error-dialog" to SheetReviewState(AppTab.FOLDERS, ItemActionsUiState(errorDialog = true)),
    "home-note-options-enabled" to home(ItemSheetUi.Actions(NESTED)),
    "home-rename-sheet" to home(ItemSheetUi.Edit(NESTED, EditField.RENAME, "Nested")),
    "home-note-options-pending" to home(ItemSheetUi.Actions(NESTED, BusyAction.ARCHIVE))
)
