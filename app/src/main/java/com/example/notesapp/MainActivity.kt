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
import com.example.notesapp.ui.navigation.AppScreen
import com.example.notesapp.ui.notes.viewmodel.HomeViewModel
import com.example.notesapp.ui.tabs.screen.FoldersActions
import com.example.notesapp.ui.tabs.screen.MainTabsScreen
import com.example.notesapp.ui.tabs.viewmodel.TabSelectionViewModel
import dagger.hilt.android.AndroidEntryPoint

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
    val homeNoteAction by home.noteAction.collectAsStateWithLifecycle()
    val folders: FoldersViewModel = hiltViewModel()
    val foldersState by folders.uiState.collectAsStateWithLifecycle()
    val foldersActions = remember(folders) {
        FoldersActions(
            onShown = folders::onShown,
            onHidden = folders::onHidden,
            onOpenCollection = folders::open,
            onCloseCollection = folders::close,
            onRetry = folders::retry,
            onToggle = folders::toggle,
            onAdd = folders::openAdd,
            onOptions = folders::openActions,
            onChooseKind = folders::chooseKind,
            onNameChange = folders::changeName,
            onCreate = folders::create,
            onDismissSheet = folders::dismissSheet
        )
    }
    MainTabsScreen(
        account = account,
        onSignOut = onSignOut,
        homeState = homeState,
        onRetryHome = home::retry,
        onSelectHomeFolder = home::selectFolder,
        homeNoteAction = homeNoteAction,
        onOpenHomeNoteOptions = home::openNoteOptions,
        onDismissHomeNoteOptions = home::dismissNoteOptions,
        onArchiveHomeNote = home::archiveNote,
        onDismissHomeArchiveFailed = home::dismissArchiveFailed,
        foldersState = foldersState,
        foldersActions = foldersActions,
        model = viewModel<TabSelectionViewModel>(key = "sample_tabs_$sessionKey")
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
