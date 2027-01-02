package com.example.notesapp.ui.editor.screen

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import com.example.notesapp.domain.notes.model.ItemChange
import com.example.notesapp.ui.editor.viewmodel.EditorViewModel
import com.example.notesapp.ui.items.screen.ItemActions
import com.example.notesapp.ui.items.screen.ItemActionsHost
import com.example.notesapp.ui.items.viewmodel.BusyAction
import com.example.notesapp.ui.items.viewmodel.ItemActionsViewModel
import com.example.notesapp.ui.items.viewmodel.ItemSheetUi

@Composable
fun EditorScreen(viewModel: EditorViewModel, items: ItemActionsViewModel, links: EditorLinkRoutes, onBack: () -> Unit) {
    val state = viewModel.state.collectAsState().value
    val itemState by items.uiState.collectAsState()
    var pendingChange by remember { mutableStateOf<BusyAction?>(null) }
    var failedChange by remember { mutableStateOf<BusyAction?>(null) }
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current
    LaunchedEffect(viewModel) { viewModel.backEvents.collect { onBack() } }
    LaunchedEffect(viewModel, context) {
        viewModel.bookmarkActions.opened.collect {
            if (!context.openInBrowser(it)) viewModel.bookmarkActions.openFailed()
        }
    }
    LaunchedEffect(viewModel) { viewModel.linkActions.opened.collect { links.open(it) } }
    LaunchedEffect(viewModel, items) {
        items.applied.collect { change ->
            pendingChange = null
            if (change == ItemChange.Archive) onBack() else viewModel.actionApplied()
        }
    }
    // While an action is open or in flight, text cannot change and nothing is autosaved.
    LaunchedEffect(itemState) {
        viewModel.actionRunning(itemState.sheet != null || itemState.move != null)
        if (itemState.errorDialog && pendingChange != null) {
            failedChange = pendingChange
            pendingChange = null
            viewModel.setMore(false)
            items.dismissError()
        }
    }
    LaunchedEffect(viewModel, failedChange) { viewModel.actionFailureShown(failedChange != null) }
    val busy = (itemState.sheet as? ItemSheetUi.Actions)?.busy
    BackHandler {
        when {
            state.formulaSheet != null -> viewModel.formulaActions.cancel()
            state.more -> if (busy == null) viewModel.setMore(false)
            state.saveError -> onBack()
            !state.leaveError -> viewModel.back()
        }
    }
    fun start(action: () -> Unit) {
        val target = viewModel.state.value.actionTarget ?: return
        items.open(target)
        action()
    }
    EditorScreenContent(
        state,
        EditorCallbacks(
            viewModel::titleChanged,
            { text, selection -> viewModel.bodyEdited(text, selection) },
            viewModel::back,
            {
                focusManager.clearFocus()
                viewModel.setMore(true)
            },
            { viewModel.setMore(false) },
            { choice ->
                when (choice) {
                    EditorManage.FAVORITE -> {
                        pendingChange = BusyAction.FAVORITE
                        start(items::toggleFavorite)
                    }
                    EditorManage.MOVE -> {
                        viewModel.setMore(false)
                        start(items::openMove)
                    }
                    EditorManage.RENAME -> {
                        viewModel.setMore(false)
                        start(items::startRename)
                    }
                    EditorManage.ARCHIVE -> {
                        pendingChange = BusyAction.ARCHIVE
                        start(items::archive)
                    }
                }
            },
            viewModel::load,
            viewModel::retryLeave,
            viewModel::discardAndLeave,
            { choice ->
                when (choice) {
                    EditorRecovery.RETRY_SAVE -> viewModel.retrySave()
                    EditorRecovery.LEAVE -> onBack()
                    EditorRecovery.VIEW_DRAFT -> viewModel.viewDraft()
                    EditorRecovery.VIEW_LATEST -> viewModel.viewLatest()
                }
            },
            viewModel::toggleMark,
            viewModel::clearFormatting,
            viewModel::setFormatRowOpen,
            viewModel::replayHistory,
            { text, selection -> viewModel.bodyEdited(text, selection, pasted = true) },
            viewModel.formulaActions::open,
            viewModel.formulaActions::sourceChanged,
            viewModel.formulaActions::cancel,
            viewModel.formulaActions::confirm,
            viewModel.formulaActions::render,
            links.pick,
            viewModel.linkActions::open,
            viewModel.linkActions::remove,
            viewModel.linkActions::dismissNotice,
            viewModel.checklistActions::toggle,
            viewModel.checklistActions::tick,
            viewModel.checklistActions::backspaceAtStart,
            viewModel.checklistActions::showPanel,
            viewModel.checklistActions::setType,
            viewModel.checklistActions::toggleOpen,
            code = codeCallbacks(viewModel),
            bookmark = bookmarkCallbacks(viewModel)
        ),
        busy
    )
    failedChange?.let { EditorActionFailedDialog(it) { failedChange = null } }
    // The favorite and archive progress belongs to the editor's own sheet; rename and move use the shared screens.
    if (itemState.sheet is ItemSheetUi.Edit || itemState.move != null) {
        ItemActionsHost(
            itemState,
            ItemActions(
                onDismiss = items::dismiss,
                onValueChange = items::changeValue,
                onSave = items::save,
                onSelectDestination = items::select,
                onConfirmMove = items::confirmMove,
                onCloseMove = items::closeMove,
                onRetryDestinations = items::retryDestinations
            )
        )
    }
}

private fun bookmarkCallbacks(viewModel: EditorViewModel): BookmarkCallbacks {
    val bookmarks = viewModel.bookmarkActions
    return BookmarkCallbacks(
        add = bookmarks::add,
        draft = bookmarks::draftChanged,
        cancel = bookmarks::cancel,
        save = bookmarks::save,
        open = bookmarks::open,
        actions = bookmarks::showActions,
        edit = bookmarks::edit,
        delete = bookmarks::requestDelete,
        confirmDelete = bookmarks::confirmDelete,
        dismissPrompt = bookmarks::dismissPrompt
    )
}

private fun codeCallbacks(viewModel: EditorViewModel): CodeCallbacks {
    val code = viewModel.codeActions
    return CodeCallbacks(
        changed = code::partChanged,
        selected = code::partSelected,
        insert = code::insert,
        diagram = DiagramCallbacks(
            code::chooseTemplate,
            code::confirmTemplate,
            code::cancelTemplate,
            viewModel.diagramActions::show,
            viewModel.diagramActions::openViewer,
            viewModel.diagramActions::closeViewer,
            viewModel.diagramActions::share,
            viewModel.diagramActions::shared,
            viewModel.diagramActions::dismissShareError
        ),
        remove = code::remove,
        bodyLine = code::startBodyLine,
        backspaceAtStart = code::backspaceAtStart,
        deleteForwardAtEnd = code::deleteForwardAtEnd,
        showOptions = code::showOptions,
        dismissOptions = code::dismissOptions,
        copied = code::copied,
        focusMoved = code::focusMoved,
        tick = { part, offset -> code.offsetIn(part, offset)?.let(viewModel.checklistActions::tick) },
        toggleOpen = { part, offset -> code.offsetIn(part, offset)?.let(viewModel.checklistActions::toggleOpen) },
        formulaOpen = { part, offset -> viewModel.formulaActions.open(offset?.let { code.offsetIn(part, it) }) },
        languages = code::languages,
        chooseLanguage = code::chooseLanguage
    )
}
