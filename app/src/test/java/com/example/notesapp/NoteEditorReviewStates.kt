package com.example.notesapp

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.domain.notes.model.CollectionItemType
import com.example.notesapp.ui.editor.screen.EditorActionFailedDialog
import com.example.notesapp.ui.editor.screen.EditorCallbacks
import com.example.notesapp.ui.editor.screen.EditorScreenContent
import com.example.notesapp.ui.editor.viewmodel.ConflictUi
import com.example.notesapp.ui.editor.viewmodel.ConflictView
import com.example.notesapp.ui.editor.viewmodel.DraftStatus
import com.example.notesapp.ui.editor.viewmodel.EditorAccess
import com.example.notesapp.ui.editor.viewmodel.EditorUiState
import com.example.notesapp.ui.items.screen.ItemActions
import com.example.notesapp.ui.items.screen.ItemActionsHost
import com.example.notesapp.ui.items.viewmodel.BusyAction
import com.example.notesapp.ui.items.viewmodel.DestinationUi
import com.example.notesapp.ui.items.viewmodel.EditField
import com.example.notesapp.ui.items.viewmodel.ItemActionsUiState
import com.example.notesapp.ui.items.viewmodel.ItemSheetUi
import com.example.notesapp.ui.items.viewmodel.ItemTarget
import com.example.notesapp.ui.items.viewmodel.MoveUi

// Review fixtures for the note editor UI states (UI_contract.md UI-01 to UI-30). Shared by the review capture
// (roborazzi package) and the structural check so both render the same production composables.

internal val NOTE_EDITOR_REVIEW_SCREEN: Color = Color(0xFFF4F7FF)
internal const val NOTE_EDITOR_REVIEW_STATUS_BAR_DP = 62
internal const val NOTE_EDITOR_REVIEW_SCRIM_ALPHA = 0.4f

internal class NoteEditorReviewState(
    val id: String,
    val scrim: Boolean,
    val requiredTags: List<String>
)

private const val LATEST_TITLE = "Meeting notes"
private const val LATEST_BODY =
    "Discuss roadmap for the next release. Confirm priorities and share the updated timeline."
private const val DRAFT_BODY =
    "Discuss launch timeline for the next release. Confirm priorities and share the updated plan."
private const val SHORT_BODY = "Discuss roadmap for the next release."

private val MEETING = ItemTarget("note_001", CollectionItemType.NOTE, LATEST_TITLE, 3L, false, null)
private val NESTED = ItemTarget("note_002", CollectionItemType.NOTE, "Nested", 3L, false, null)
private val PERSONAL = ItemTarget("folder_001", CollectionItemType.FOLDER, "Personal", 3L, false, null)
private val HONG_KONG = ItemTarget("note_003", CollectionItemType.NOTE, "Hong Kong Itinerary", 3L, false, null)

private val NO_OP = EditorCallbacks(
    title = {},
    body = { _, _ -> },
    back = {},
    more = {},
    dismissMore = {},
    retryLoad = {},
    retryLeave = {},
    discard = {}
)

private val MOVE_DESTINATIONS = listOf(
    DestinationUi(parentId = null, name = null, depth = 0, root = true, current = false),
    DestinationUi(parentId = "personal", name = "Personal", depth = 0, root = false, current = true),
    DestinationUi(parentId = "travel", name = "Travel Plans", depth = 1, root = false, current = false),
    DestinationUi(parentId = "health", name = "Health & Fitness", depth = 1, root = false, current = false),
    DestinationUi(parentId = "work", name = "Work", depth = 0, root = false, current = false),
    DestinationUi(parentId = "ideas", name = "Ideas", depth = 0, root = false, current = false)
)

private val CHROME_TOP_TAGS = listOf("editor_back", "editor_more")
private val MORE_ROW_TAGS = listOf(
    "editor_more_favorite",
    "editor_more_share",
    "editor_more_comment",
    "editor_more_comments",
    "editor_more_move",
    "editor_more_rename",
    "editor_more_export",
    "editor_more_archive"
)
private val BODY_TAGS = listOf("editor_title", "editor_body")

private fun page(
    title: String = LATEST_TITLE,
    body: String = LATEST_BODY,
    access: EditorAccess = EditorAccess.EDITABLE,
    status: DraftStatus = DraftStatus.NONE,
    loading: Boolean = false,
    loadError: Boolean = false,
    leaveError: Boolean = false,
    saveError: Boolean = false,
    more: Boolean = false,
    conflict: ConflictUi? = null,
    target: ItemTarget? = MEETING,
    isFavorite: Boolean = false
): EditorUiState = EditorUiState(
    title = title,
    body = StyledText.plain(body),
    access = access,
    loading = loading,
    loadError = loadError,
    status = status,
    leaveError = leaveError,
    saveError = saveError,
    more = more,
    conflict = conflict,
    actionTarget = target,
    isFavorite = isFavorite
)

private fun state(id: String, requiredTags: List<String>, scrim: Boolean = false) =
    NoteEditorReviewState(id, scrim, requiredTags)

internal val NOTE_EDITOR_REVIEW_STATES: Map<String, NoteEditorReviewState> = listOf(
    state("editor-loading", CHROME_TOP_TAGS),
    state("editor-ready", CHROME_TOP_TAGS + BODY_TAGS + "editor_tool_undo"),
    state("editor-new", CHROME_TOP_TAGS + BODY_TAGS),
    state("editor-load-error", CHROME_TOP_TAGS + "editor_retry"),
    state("editor-save-error", CHROME_TOP_TAGS + BODY_TAGS + "editor_save_error_dialog", scrim = true),
    state("editor-readonly", CHROME_TOP_TAGS + BODY_TAGS + "editor_sync_status"),
    state("editor-unsupported", CHROME_TOP_TAGS + BODY_TAGS + "editor_sync_status"),
    state(
        "editor-conflict",
        CHROME_TOP_TAGS + listOf("editor_conflict_dialog", "editor_view_latest", "editor_view_draft"),
        scrim = true
    ),
    state(
        "editor-conflict-draft",
        CHROME_TOP_TAGS + listOf("editor_conflict_draft", "editor_copy_draft", "editor_view_latest")
    ),
    state("editor-conflict-latest", CHROME_TOP_TAGS + BODY_TAGS + "editor_view_draft"),
    state(
        "editor-conflict-error",
        CHROME_TOP_TAGS + listOf("editor_conflict_error_dialog", "editor_retry_latest", "editor_view_draft"),
        scrim = true
    ),
    state("editor-more-sheet", CHROME_TOP_TAGS + MORE_ROW_TAGS + "editor_more_sheet"),
    state("editor-more-favorite", CHROME_TOP_TAGS + MORE_ROW_TAGS + "editor_more_sheet"),
    state("editor-more-guarded", CHROME_TOP_TAGS + MORE_ROW_TAGS + "editor_more_sheet"),
    state("editor-more-favorite-pending", CHROME_TOP_TAGS + MORE_ROW_TAGS + "editor_more_sheet"),
    state("editor-more-archive-pending", CHROME_TOP_TAGS + MORE_ROW_TAGS + "editor_more_sheet"),
    state(
        "editor-more-favorite-error",
        CHROME_TOP_TAGS + listOf("editor_action_failed_dialog", "editor_action_failed_ok"),
        scrim = true
    ),
    state(
        "editor-more-archive-error",
        CHROME_TOP_TAGS + listOf("editor_action_failed_dialog", "editor_action_failed_ok"),
        scrim = true
    ),
    state(
        "editor-rename",
        CHROME_TOP_TAGS + listOf("item_edit_sheet", "sheet_rename_field", "sheet_cancel", "sheet_save")
    ),
    state(
        "editor-rename-changed",
        CHROME_TOP_TAGS + listOf("item_edit_sheet", "sheet_rename_field", "sheet_cancel", "sheet_save")
    ),
    state(
        "editor-rename-pending",
        CHROME_TOP_TAGS + listOf("item_edit_sheet", "sheet_rename_field", "sheet_cancel")
    ),
    state(
        "editor-rename-error",
        CHROME_TOP_TAGS + listOf("item_edit_sheet", "sheet_rename_field", "sheet_cancel", "sheet_edit_error")
    ),
    state(
        "editor-move-ready",
        CHROME_TOP_TAGS + listOf("move_screen", "move_back_button", "move_destination_root", "move_confirm_button")
    ),
    state(
        "editor-move-loading",
        CHROME_TOP_TAGS + listOf("move_screen", "move_back_button", "move_loading", "move_confirm_button")
    ),
    state(
        "editor-move-empty",
        CHROME_TOP_TAGS + listOf("move_screen", "move_back_button", "move_destination_root", "move_confirm_button")
    ),
    state("editor-move-pending", CHROME_TOP_TAGS + listOf("move_screen", "move_back_button", "move_confirm_button")),
    state(
        "editor-move-error",
        CHROME_TOP_TAGS + listOf("move_screen", "move_back_button", "move_error", "move_confirm_button")
    ),
    state(
        "editor-draft-write-error",
        CHROME_TOP_TAGS + listOf("editor_draft_failure_dialog", "editor_draft_retry", "editor_draft_discard"),
        scrim = true
    ),
    state("editor-pending-sync", CHROME_TOP_TAGS + BODY_TAGS + listOf("editor_sync_status", "editor_tool_undo")),
    state("editor-new-pending-sync", CHROME_TOP_TAGS + BODY_TAGS + listOf("editor_sync_status", "editor_tool_undo"))
).associateBy { it.id }

// Dispatches each state to its production screen call. A named test frame helper keeps the review capture
// reaching the production *ScreenContent (the structural contract checks the call chain).
@Composable
private fun NoteEditorReviewContent(id: String) {
    when (id) {
        "editor-loading" -> {
            EditorScreenContent(page(loading = true, target = null), NO_OP)
        }
        "editor-ready" -> {
            EditorScreenContent(page(), NO_OP)
        }
        "editor-new" -> {
            EditorScreenContent(page(title = "", body = "", target = null), NO_OP)
        }
        "editor-load-error" -> {
            EditorScreenContent(page(loadError = true, target = null), NO_OP)
        }
        "editor-save-error" -> {
            EditorScreenContent(page(saveError = true), NO_OP)
        }
        "editor-readonly" -> {
            EditorScreenContent(page(access = EditorAccess.READ_ONLY, target = null), NO_OP)
        }
        "editor-unsupported" -> {
            EditorScreenContent(page(access = EditorAccess.UNSUPPORTED, target = null), NO_OP)
        }
        "editor-conflict" -> {
            EditorScreenContent(
                page(conflict = ConflictUi(ConflictView.PROMPT, LATEST_TITLE, StyledText.plain(DRAFT_BODY))),
                NO_OP
            )
        }
        "editor-conflict-draft" -> {
            EditorScreenContent(
                page(conflict = ConflictUi(ConflictView.DRAFT, LATEST_TITLE, StyledText.plain(DRAFT_BODY))),
                NO_OP
            )
        }
        "editor-conflict-latest" -> {
            EditorScreenContent(
                page(conflict = ConflictUi(ConflictView.LATEST, LATEST_TITLE, StyledText.plain(DRAFT_BODY))),
                NO_OP
            )
        }
        "editor-conflict-error" -> {
            EditorScreenContent(
                page(
                    body = DRAFT_BODY,
                    conflict = ConflictUi(ConflictView.ERROR, LATEST_TITLE, StyledText.plain(DRAFT_BODY)),
                    target = null
                ),
                NO_OP
            )
        }
        "editor-more-sheet" -> {
            EditorScreenContent(page(more = true), NO_OP)
        }
        "editor-more-favorite" -> {
            EditorScreenContent(page(more = true, isFavorite = true), NO_OP)
        }
        "editor-more-guarded" -> {
            EditorScreenContent(page(more = true, target = null), NO_OP)
        }
        "editor-more-favorite-pending" -> {
            EditorScreenContent(page(more = true), NO_OP, BusyAction.FAVORITE)
        }
        else -> NoteEditorReviewLaterContent(id)
    }
}

@Composable
private fun NoteEditorReviewLaterContent(id: String) {
    when (id) {
        "editor-more-archive-pending" -> {
            EditorScreenContent(page(more = true), NO_OP, BusyAction.ARCHIVE)
        }
        "editor-more-favorite-error" -> {
            EditorScreenContent(page(), NO_OP)
            EditorActionFailedDialog(BusyAction.FAVORITE) {}
        }
        "editor-more-archive-error" -> {
            EditorScreenContent(page(), NO_OP)
            EditorActionFailedDialog(BusyAction.ARCHIVE) {}
        }
        "editor-rename" -> {
            EditorScreenContent(page(title = "Nested", body = "Nested body", target = NESTED), NO_OP)
            ItemActionsHost(
                ItemActionsUiState(sheet = ItemSheetUi.Edit(NESTED, EditField.RENAME, "Nested")),
                ItemActions()
            )
        }
        "editor-rename-changed" -> {
            EditorScreenContent(page(title = LATEST_TITLE, body = LATEST_BODY, target = MEETING), NO_OP)
            ItemActionsHost(
                ItemActionsUiState(sheet = ItemSheetUi.Edit(MEETING, EditField.RENAME, "Project notes")),
                ItemActions()
            )
        }
        "editor-rename-pending" -> {
            EditorScreenContent(page(title = LATEST_TITLE, body = LATEST_BODY, target = MEETING), NO_OP)
            ItemActionsHost(
                ItemActionsUiState(
                    sheet = ItemSheetUi.Edit(MEETING, EditField.RENAME, "Project notes", saving = true)
                ),
                ItemActions()
            )
        }
        "editor-rename-error" -> {
            EditorScreenContent(page(title = "Personal", body = "Personal body", target = PERSONAL), NO_OP)
            ItemActionsHost(
                ItemActionsUiState(
                    sheet = ItemSheetUi.Edit(PERSONAL, EditField.RENAME, "Personal Trips", failed = true)
                ),
                ItemActions()
            )
        }
        "editor-move-ready" -> {
            EditorScreenContent(page(title = HONG_KONG.name ?: "", body = "", target = HONG_KONG), NO_OP)
            ItemActionsHost(
                ItemActionsUiState(
                    move = MoveUi(
                        target = HONG_KONG,
                        destinations = MOVE_DESTINATIONS,
                        loading = false,
                        hasSelection = true,
                        selectedParentId = "work"
                    )
                ),
                ItemActions()
            )
        }
        "editor-move-loading" -> {
            EditorScreenContent(page(title = HONG_KONG.name ?: "", body = "", target = HONG_KONG), NO_OP)
            ItemActionsHost(ItemActionsUiState(move = MoveUi(target = HONG_KONG, loading = true)), ItemActions())
        }
        "editor-move-empty" -> {
            EditorScreenContent(page(title = HONG_KONG.name ?: "", body = "", target = HONG_KONG), NO_OP)
            ItemActionsHost(
                ItemActionsUiState(
                    move = MoveUi(
                        target = HONG_KONG,
                        destinations = listOf(
                            DestinationUi(parentId = null, name = null, depth = 0, root = true, current = true)
                        ),
                        loading = false
                    )
                ),
                ItemActions()
            )
        }
        "editor-move-pending" -> {
            EditorScreenContent(page(title = LATEST_TITLE, body = "", target = MEETING), NO_OP)
            ItemActionsHost(
                ItemActionsUiState(
                    move = MoveUi(
                        target = MEETING,
                        destinations = MOVE_DESTINATIONS,
                        loading = false,
                        hasSelection = true,
                        selectedParentId = "work",
                        moving = true
                    )
                ),
                ItemActions()
            )
        }
        "editor-move-error" -> {
            EditorScreenContent(page(title = HONG_KONG.name ?: "", body = "", target = HONG_KONG), NO_OP)
            ItemActionsHost(
                ItemActionsUiState(
                    move = MoveUi(
                        target = HONG_KONG,
                        destinations = MOVE_DESTINATIONS,
                        loading = false,
                        hasSelection = true,
                        selectedParentId = "work",
                        failed = true
                    )
                ),
                ItemActions()
            )
        }
        "editor-draft-write-error" -> {
            EditorScreenContent(page(leaveError = true), NO_OP)
        }
        "editor-pending-sync" -> {
            EditorScreenContent(page(status = DraftStatus.SAVED, target = null), NO_OP)
        }
        "editor-new-pending-sync" -> {
            EditorScreenContent(page(title = "", body = SHORT_BODY, status = DraftStatus.SAVED, target = null), NO_OP)
        }
        else -> error("unknown note editor review state: $id")
    }
}

// Review-only chrome around the production screen. Robolectric supplies no window insets, so the 62 dp status bar
// inset that production gets from statusBarsPadding() is reproduced as top padding; the band and clock are not app UI.
@Composable
internal fun NoteEditorReviewFrame(state: NoteEditorReviewState) {
    Box(Modifier.fillMaxSize().background(NOTE_EDITOR_REVIEW_SCREEN)) {
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets(top = NOTE_EDITOR_REVIEW_STATUS_BAR_DP.dp))) {
            NoteEditorReviewContent(state.id)
        }
        Row(
            Modifier.fillMaxWidth().height(NOTE_EDITOR_REVIEW_STATUS_BAR_DP.dp).background(NOTE_EDITOR_REVIEW_SCREEN)
                .padding(start = 16.dp, end = 16.dp, top = 18.dp)
        ) {
            Text("9:41", Modifier.weight(1f))
            Icon(Icons.Filled.SignalCellularAlt, contentDescription = null, modifier = Modifier.size(16.dp))
            Icon(Icons.Filled.Wifi, contentDescription = null, modifier = Modifier.size(16.dp))
            Icon(Icons.Filled.BatteryFull, contentDescription = null, modifier = Modifier.size(16.dp))
        }
        if (state.scrim) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = NOTE_EDITOR_REVIEW_SCRIM_ALPHA)))
        }
    }
}
