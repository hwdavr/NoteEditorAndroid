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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.domain.notes.editor.richtext.TextSelection
import com.example.notesapp.domain.notes.model.CollectionItemType
import com.example.notesapp.domain.notes.model.FolderPreview
import com.example.notesapp.roborazzi.ALL_NOTES
import com.example.notesapp.roborazzi.LINKED
import com.example.notesapp.roborazzi.LinkReviewFrame
import com.example.notesapp.roborazzi.OnboardingReview
import com.example.notesapp.roborazzi.ReviewFrame
import com.example.notesapp.roborazzi.homeTabs
import com.example.notesapp.ui.auth.screen.OnboardingScreen
import com.example.notesapp.ui.auth.screen.RestoringScreen
import com.example.notesapp.ui.auth.viewmodel.AccountUi
import com.example.notesapp.ui.auth.viewmodel.OnboardingStatus
import com.example.notesapp.ui.auth.viewmodel.SignOutUiStatus
import com.example.notesapp.ui.editor.screen.EditorScreenContent
import com.example.notesapp.ui.editor.screen.LinkPickerCallbacks
import com.example.notesapp.ui.editor.screen.LinkPickerScreenContent
import com.example.notesapp.ui.editor.viewmodel.ConflictUi
import com.example.notesapp.ui.editor.viewmodel.ConflictView
import com.example.notesapp.ui.editor.viewmodel.DraftStatus
import com.example.notesapp.ui.editor.viewmodel.EditorAccess
import com.example.notesapp.ui.editor.viewmodel.EditorUiState
import com.example.notesapp.ui.editor.viewmodel.LinkCandidates
import com.example.notesapp.ui.editor.viewmodel.LinkPickerUiState
import com.example.notesapp.ui.items.viewmodel.ItemTarget
import com.example.notesapp.ui.notes.viewmodel.HomeNoteUi
import com.example.notesapp.ui.notes.viewmodel.HomeUiState
import com.example.notesapp.ui.tabs.screen.MainTabsScreen
import com.example.notesapp.ui.tabs.screen.ThemeControls
import com.example.notesapp.ui.tabs.viewmodel.AppTab
import com.example.notesapp.ui.tabs.viewmodel.TabSelectionViewModel
import com.example.notesapp.ui.theme.AppColors
import com.example.notesapp.ui.theme.AppTheme
import com.example.notesapp.ui.theme.viewmodel.ThemeUiState

private val ACCOUNT = AccountUi("Alex Morgan", "alex.morgan@example.com", SignOutUiStatus.IDLE)
private const val OLD = "Discuss roadmap for the next release.\nConfirm priorities and share the updated timeline."
private const val NEW = "Discuss launch timeline for the next release.\nConfirm priorities and share the updated plan."

private val BASE = EditorUiState(
    loading = false,
    access = EditorAccess.EDITABLE,
    title = "Meeting notes",
    body = StyledText.of(OLD, emptyList()),
    selection = TextSelection.cursor(OLD.length),
    status = DraftStatus.NONE
)
private val KEPT = ConflictUi(ConflictView.PROMPT, "Meeting notes", StyledText.of(NEW, emptyList()))

private val EDITOR_STATES: Map<String, () -> EditorUiState> = mapOf(
    "editor-loading" to { EditorUiState(loading = true) },
    "editor-load-error" to { EditorUiState(loading = false, loadError = true) },
    "editor-ready" to {
        codeNote(OLD to null).copy(title = "Meeting notes", status = DraftStatus.NONE, canUndo = false)
    },
    "editor-readonly" to { BASE.copy(access = EditorAccess.READ_ONLY) },
    "editor-unsupported" to { BASE.copy(access = EditorAccess.UNSUPPORTED) },
    "editor-save-error" to { BASE.copy(saveError = true) },
    "editor-conflict" to { BASE.copy(conflict = KEPT) },
    "editor-conflict-draft" to { BASE.copy(conflict = KEPT.copy(view = ConflictView.DRAFT)) },
    "editor-conflict-latest" to { BASE.copy(conflict = KEPT.copy(view = ConflictView.LATEST)) },
    "editor-conflict-error" to { BASE.copy(conflict = KEPT.copy(view = ConflictView.ERROR)) },
    "editor-more-sheet" to {
        BASE.copy(
            more = true,
            synced = true,
            status = DraftStatus.SAVED,
            actionTarget = ItemTarget("n1", CollectionItemType.NOTE, "Meeting notes", 1, false, null),
            body = StyledText.of("Discuss roadmap", emptyList()),
            selection = TextSelection.cursor(0)
        )
    },
    "editor-blocks" to { blocksReady() },
    "editor-blocks-more" to { blocksMore() },
    "editor-checklist" to { checklistReady() },
    "editor-code-ready" to { codeReady() },
    "editor-code-language" to { codeReady().copy(languageSheet = "c1") },
    "editor-code-options" to { codeReady().copy(codeSheet = "c1") },
    "editor-blocks-panel-code" to { blocksReady().copy(blocksPanelOpen = true) },
    "editor-conflict-draft-code" to {
        val draft = codeNote(LEAD to null, KOTLIN_CODE to "kotlin")
        draft.copy(conflict = ConflictUi(ConflictView.DRAFT, "Meeting notes", draft.body), status = DraftStatus.NONE)
    }
)

/** Screens drawn by the basic editor's review frame, by the ID of that frame's fixture. */
private val FRAMED_EDITOR_STATES = mapOf(
    "editor-format-row" to "editor-format-row-cursor",
    "formula-sheet" to "formula-edit-existing",
    "editor-draft-banner" to "editor-draft-banner",
    "editor-formula" to "formula-rendered"
)

private val DIMMED_STATES = setOf(
    "editor-save-error",
    "editor-conflict",
    "editor-conflict-error",
    "editor-more-sheet",
    "editor-code-language",
    "editor-code-options"
)

private val PICKER_STATES: Map<String, LinkCandidates> = mapOf(
    "link-picker-results" to LinkCandidates.Ready(ALL_NOTES, none = false),
    "link-picker-loading" to LinkCandidates.Loading,
    "link-picker-empty" to LinkCandidates.Ready(emptyList(), none = true),
    "link-picker-failed" to LinkCandidates.Failed
)

private val ONBOARDING = mapOf(
    "onboarding-ready" to OnboardingStatus.READY,
    "onboarding-pending" to OnboardingStatus.PENDING,
    "onboarding-error" to OnboardingStatus.ERROR
)

private val SIGNED_IN_HOME: Map<String, HomeUiState> = mapOf(
    "home-loading" to HomeUiState.Loading,
    "home-empty" to HomeUiState.Loaded(emptyList(), emptyList()),
    "home-error" to HomeUiState.Error
)

private val HOME_READY = HomeUiState.Loaded(
    notes = listOf(HomeNoteUi("note-1", "Direct", "Direct body"), HomeNoteUi("note-2", "Nested", "Nested body")),
    folders = listOf(
        FolderPreview("empty", "Empty", 0),
        FolderPreview("root", "Projects", 2),
        FolderPreview("nested", "Plans", 1)
    ),
    selectedFolderId = null,
    allNotesCount = 2
)

private val SHEETS = mapOf(
    "item-options" to "folders-note-actions-enabled",
    "rename-dialog" to "folders-rename-sheet",
    "description-dialog" to "folders-description-sheet",
    "item-error-dialog" to "folders-action-error-dialog",
    "move" to "folders-move-picker"
)

private val TREES = mapOf(
    "folders-ready" to "folders-tree-ready",
    "folders-loading" to "folders-tree-loading",
    "folders-empty" to "folders-tree-empty",
    "folders-error" to "folders-tree-failed",
    "add-sheet" to "folders-add-sheet",
    "add-name" to "folders-add-name-note",
    "folders-add-name-note" to "folders-add-name-note"
)

/**
 * Shows one UI_contract.md state with the fixture and review chrome its approved capture uses, in the theme that
 * [AppColors.isDark] holds. [name] is the State ID without its `-dark` suffix.
 */
@OptIn(ExperimentalTestApi::class)
internal fun ComposeContentTestRule.showReview(name: String, editorStatusBar: Int = 57) {
    mainClock.autoAdvance = false
    when {
        name in EDITOR_STATES -> showEditor(name, editorStatusBar)
        name in FRAMED_EDITOR_STATES -> showFramedEditor(FRAMED_EDITOR_STATES.getValue(name))
        name == "editor-link-bar" -> showLinkBar(editorStatusBar)
        name in PICKER_STATES -> {
            val state = LinkPickerUiState("", PICKER_STATES.getValue(name))
            val callbacks = LinkPickerCallbacks(back = {}, search = {}, retry = {}, pick = {})
            setContent {
                AppTheme {
                    LinkReviewFrame(false, false) { LinkPickerScreenContent(state, "Meeting notes", callbacks) }
                }
            }
            settle(300)
        }
        name == "restoring" -> {
            setContent { AppTheme { ReviewFrame { RestoringScreen() } } }
            settle(300)
        }
        name in ONBOARDING -> {
            setContent { AppTheme { ReviewFrame { OnboardingScreen(ONBOARDING.getValue(name), {}) } } }
            settle(600)
        }
        name in SIGNED_IN_HOME -> {
            val model = TabSelectionViewModel().apply { selectTab(AppTab.HOME) }
            val tabs = homeTabs(model, OnboardingReview.signedInAccount, SIGNED_IN_HOME.getValue(name))
            setContent { AppTheme { ReviewFrame(tabs) } }
            settle(600)
        }
        else -> showTabs(name)
    }
}

private fun ComposeContentTestRule.settle(millis: Long) {
    mainClock.advanceTimeBy(millis)
    waitForIdle()
}

@OptIn(ExperimentalTestApi::class)
private fun ComposeContentTestRule.showLinkBar(statusBar: Int) {
    val state = LINKED.copy(selection = TextSelection.cursor(14))
    setContent {
        AppTheme { LinkReviewFrame(true, false, statusBar) { EditorScreenContent(state, NO_OP) } }
    }
    settle(100)
    onNodeWithTag("editor_body").performClick()
    mainClock.advanceTimeBy(100)
    onNodeWithTag("editor_body").performTextInputSelection(TextRange(14))
    settle(200)
}

@OptIn(ExperimentalTestApi::class)
private fun ComposeContentTestRule.showEditor(name: String, statusBar: Int) {
    val state = EDITOR_STATES.getValue(name)()
    val dimmed = name in DIMMED_STATES
    setContent { AppTheme { LinkReviewFrame(false, dimmed, statusBar) { EditorScreenContent(state, NO_OP) } } }
    settle(100)
    settle(200)
    if (name == "editor-loading") return
    mainClock.autoAdvance = true
    if (name == "editor-blocks-panel-code") {
        onNodeWithTag("basic_blocks_panel").performScrollToNode(hasTestTag("editor_block_pie_chart"))
    }
    mainClock.advanceTimeBy(500)
}

@OptIn(ExperimentalTestApi::class)
private fun ComposeContentTestRule.showFramedEditor(id: String) {
    val state = NOTE_EDITOR_REVIEW_STATES.getValue(id)
    setContent { AppTheme { NoteEditorReviewFrame(state) } }
    settle(100)
    if (state.ui.body.formulas.isNotEmpty()) {
        waitUntil(5_000) {
            onAllNodesWithTag("editor_formula_rendered", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
    }
    state.focusTag?.let { tag ->
        runCatching { onNodeWithTag(tag).performClick() }
        settle(100)
        val node = onNodeWithTag(tag)
        when (tag) {
            "editor_body" -> node.performTextInputSelection(TextRange(state.ui.selection.start, state.ui.selection.end))
            "editor_title" -> node.performTextInputSelection(TextRange(state.ui.title.length))
            "formula_source" -> node.performTextInputSelection(TextRange(state.ui.formulaSheet?.source?.length ?: 0))
        }
        settle(100)
    }
    settle(100)
}

private fun ComposeContentTestRule.showTabs(name: String) {
    val sheet = SHEETS[name]?.let { SHEET_REVIEW_STATES.getValue(it) }
    val tab = when {
        sheet != null -> sheet.tab
        name.startsWith("home-") -> AppTab.HOME
        name.startsWith("settings-") -> AppTab.SETTINGS
        else -> AppTab.FOLDERS
    }
    val model = TabSelectionViewModel().apply { selectTab(tab) }
    val top = if (tab == AppTab.SETTINGS || name.startsWith("home-")) 62 else 57
    val tabs: @Composable () -> Unit = when {
        sheet != null -> {
            {
                MainTabsScreen(
                    account = ACCOUNT,
                    onSignOut = {},
                    homeState = sheet.home,
                    foldersState = sheet.folders,
                    itemState = sheet.items,
                    model = model
                )
            }
        }
        name == "home-ready" -> {
            { MainTabsScreen(account = ACCOUNT, onSignOut = {}, homeState = HOME_READY, model = model) }
        }
        name == "home-search" -> {
            {
                val search = HOME_SEARCH_REVIEW_STATES.getValue("home-search-results")
                MainTabsScreen(
                    account = ACCOUNT,
                    onSignOut = {},
                    homeState = search.state,
                    homeSearchQuery = search.query,
                    model = model
                )
            }
        }
        tab == AppTab.SETTINGS -> {
            {
                val theme = ThemeControls(ThemeUiState(choosing = name == "settings-theme-choices"))
                MainTabsScreen(account = ACCOUNT, onSignOut = {}, model = model, theme = theme)
            }
        }
        else -> {
            {
                val folders = when (name) {
                    "collection-list" -> COLLECTION_REVIEW_STATES.getValue("collection-all-notes")
                    "folders-search" -> FOLDERS_SEARCH_REVIEW_STATES.getValue("folders-search-results")
                    else -> TREE_REVIEW_STATES.getValue(TREES.getValue(name))
                }
                MainTabsScreen(account = ACCOUNT, onSignOut = {}, foldersState = folders, model = model)
            }
        }
    }
    setContent {
        AppTheme {
            Box(Modifier.fillMaxSize()) {
                Scaffold(contentWindowInsets = WindowInsets(top = top.dp)) { inset ->
                    Box(Modifier.fillMaxSize().padding(inset)) { tabs() }
                }
                ReviewStatusBar(top)
                if (name == "item-error-dialog") Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)))
            }
        }
    }
    settle(1_000)
}

/** Review-only system chrome: the status bar band is not app UI. */
@Composable
private fun ReviewStatusBar(height: Int) {
    Row(
        Modifier.fillMaxWidth().height(height.dp).background(AppColors.Background)
            .padding(start = 16.dp, end = 16.dp, top = (height - 39).dp)
    ) {
        Text("9:41", Modifier.weight(1f), color = AppColors.Text)
        listOf(Icons.Filled.SignalCellularAlt, Icons.Filled.Wifi, Icons.Filled.BatteryFull).forEach {
            Icon(it, contentDescription = null, Modifier.size(16.dp), tint = AppColors.Text)
        }
    }
}
