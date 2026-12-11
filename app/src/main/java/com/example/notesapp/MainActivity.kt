package com.example.notesapp

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.notesapp.ui.auth.screen.AuthRoot
import com.example.notesapp.ui.auth.screen.OnboardingScreen
import com.example.notesapp.ui.auth.screen.RestoringScreen
import com.example.notesapp.ui.auth.viewmodel.AccountUi
import com.example.notesapp.ui.folders.viewmodel.FoldersViewModel
import com.example.notesapp.ui.items.screen.ItemActions
import com.example.notesapp.ui.items.viewmodel.ItemActionsViewModel
import com.example.notesapp.ui.navigation.AppScreen
import com.example.notesapp.ui.notes.viewmodel.HomeViewModel
import com.example.notesapp.ui.tabs.screen.FoldersActions
import com.example.notesapp.ui.tabs.screen.MainTabsScreen
import com.example.notesapp.ui.tabs.viewmodel.TabSelectionViewModel
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Edge-to-edge: the screens paint their background behind the transparent status bar,
        // and dark status-bar icons suit the light palette.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        setContent { MaterialTheme { AppHost() } }
    }
}

@Composable
private fun SignedInHome(account: AccountUi, sessionKey: Long, onSignOut: () -> Unit) {
    // Activity-scoped, so the titles survive tab changes; the model drops them when the session changes.
    val home: HomeViewModel = hiltViewModel()
    val homeState by home.uiState.collectAsStateWithLifecycle()
    // Collected immediately, so the text field receives each edit in order and keeps its cursor.
    val homeSearchQuery by home.searchQuery.collectAsStateWithLifecycle(context = Dispatchers.Main.immediate)
    val items: ItemActionsViewModel = hiltViewModel()
    val itemState by items.uiState.collectAsStateWithLifecycle()
    val itemActions = remember(items) {
        ItemActions(
            onDismiss = items::dismiss,
            onFavorite = items::toggleFavorite,
            onMove = items::openMove,
            onDescription = items::startDescription,
            onRename = items::startRename,
            onArchive = items::archive,
            onValueChange = items::changeValue,
            onSave = items::save,
            onSelectDestination = items::select,
            onConfirmMove = items::confirmMove,
            onCloseMove = items::closeMove,
            onRetryDestinations = items::retryDestinations,
            onDismissError = items::dismissError
        )
    }
    val folders: FoldersViewModel = hiltViewModel()
    // Collected immediately for the same reason as the Home query: it carries the Folders search field's text.
    val foldersState by folders.uiState.collectAsStateWithLifecycle(context = Dispatchers.Main.immediate)
    val foldersActions = remember(folders) {
        FoldersActions(
            onShown = folders::onShown,
            onHidden = folders::onHidden,
            onOpenCollection = folders::open,
            onCloseCollection = folders::close,
            onRetry = folders::retry,
            onToggle = folders::toggle,
            onAdd = folders::openAdd,
            onOptions = { id -> folders.targetFor(id)?.let(items::open) },
            onChooseKind = folders::chooseKind,
            onNameChange = folders::changeName,
            onCreate = folders::create,
            onDismissSheet = folders::dismissSheet,
            onSearchQueryChange = folders::updateSearchQuery
        )
    }
    MainTabsScreen(
        account = account,
        onSignOut = onSignOut,
        homeState = homeState,
        onRetryHome = home::retry,
        onSelectHomeFolder = home::selectFolder,
        onOpenHomeNoteOptions = { id -> home.targetFor(id)?.let(items::open) },
        foldersState = foldersState,
        foldersActions = foldersActions,
        itemState = itemState,
        itemActions = itemActions,
        model = viewModel<TabSelectionViewModel>(key = "sample_tabs_$sessionKey"),
        homeSearchQuery = homeSearchQuery,
        onHomeSearchQueryChange = home::updateSearchQuery
    )
}

// Signed-in screens exist only while a session does, so back from Home can never reveal onboarding.
@Composable
private fun AppHost() {
    AuthRoot { state, onSignIn, onSignOut ->
        when (state.screen) {
            AppScreen.RESTORING -> RestoringScreen()
            AppScreen.ONBOARDING -> OnboardingScreen(state.onboarding, onSignIn)
            AppScreen.SIGNED_IN -> SignedInHome(state.account, state.sessionKey, onSignOut)
        }
    }
}
