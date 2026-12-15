package com.example.notesapp.ui.editor.screen

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalFocusManager
import com.example.notesapp.ui.editor.viewmodel.EditorViewModel

@Composable
fun EditorScreen(viewModel: EditorViewModel, onBack: () -> Unit) {
    val state = viewModel.state.collectAsState().value
    val focusManager = LocalFocusManager.current
    LaunchedEffect(viewModel) { viewModel.backEvents.collect { onBack() } }
    BackHandler { if (state.more) viewModel.dismissMore() else if (!state.leaveError) viewModel.back() }
    EditorContent(
        state,
        EditorCallbacks(
            viewModel::titleChanged,
            viewModel::bodyChanged,
            viewModel::back,
            {
                focusManager.clearFocus()
                viewModel.showMore()
            },
            viewModel::dismissMore,
            viewModel::load,
            viewModel::retryLeave,
            viewModel::discardAndLeave
        )
    )
}
