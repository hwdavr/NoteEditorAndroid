package com.example.notesapp.ui.auth.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.notesapp.ui.auth.viewmodel.AuthUiState
import com.example.notesapp.ui.auth.viewmodel.AuthViewModel

// Stateful boundary between the app-scoped session and the screens it gates; the activity decides
// which screen each AppScreen entry shows.
@Composable
fun AuthRoot(
    viewModel: AuthViewModel = hiltViewModel(),
    content: @Composable (state: AuthUiState, onSignIn: () -> Unit, onSignOut: () -> Unit) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    content(state, viewModel::signIn, viewModel::signOut)
}
