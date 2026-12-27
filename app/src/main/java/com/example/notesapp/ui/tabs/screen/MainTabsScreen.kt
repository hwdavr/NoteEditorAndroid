package com.example.notesapp.ui.tabs.screen

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.notesapp.R
import com.example.notesapp.domain.notes.model.CollectionItemType
import com.example.notesapp.domain.notes.model.CollectionKind
import com.example.notesapp.ui.auth.viewmodel.AccountUi
import com.example.notesapp.ui.folders.viewmodel.FoldersUiState
import com.example.notesapp.ui.items.screen.ItemActions
import com.example.notesapp.ui.items.screen.ItemActionsHost
import com.example.notesapp.ui.items.viewmodel.ItemActionsUiState
import com.example.notesapp.ui.notes.viewmodel.HomeUiState
import com.example.notesapp.ui.tabs.viewmodel.AppTab
import com.example.notesapp.ui.tabs.viewmodel.TabSelectionViewModel
import com.example.notesapp.ui.theme.AppColors

@Composable
fun MainTabsScreen(
    account: AccountUi,
    onSignOut: () -> Unit,
    homeState: HomeUiState = HomeUiState.Idle,
    onRetryHome: () -> Unit = {},
    onSelectHomeFolder: (String?) -> Unit = {},
    onOpenHomeNoteOptions: (String) -> Unit = {},
    onOpenNote: (String) -> Unit = {},
    onNewNote: () -> Unit = {},
    foldersState: FoldersUiState = FoldersUiState(),
    foldersActions: FoldersActions = FoldersActions(),
    itemState: ItemActionsUiState = ItemActionsUiState(),
    itemActions: ItemActions = ItemActions(),
    model: TabSelectionViewModel = viewModel(),
    homeSearchQuery: String = "",
    onHomeSearchQueryChange: (String) -> Unit = {},
    theme: ThemeControls = ThemeControls()
) {
    val selected by model.selectedTab.collectAsState()
    val parentPadding = WindowInsets.statusBars.asPaddingValues()
    val bottomPadding = maxOf(18.dp, WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())
    Box(Modifier.fillMaxSize()) {
        // The content ends above the keyboard, and the tab bar gives way to it.
        Column(Modifier.fillMaxSize().background(AppColors.Background).imePadding()) {
            Box(Modifier.weight(1f)) {
                when (selected) {
                    AppTab.HOME -> HomeScreen(
                        parentPadding,
                        homeState,
                        onRetryHome,
                        actions = HomeActions(onSelectHomeFolder, onOpenHomeNoteOptions, onOpenNote, onNewNote),
                        modifier = Modifier.fillMaxSize().testTag("sample_home_content"),
                        searchQuery = homeSearchQuery,
                        onSearchQueryChange = onHomeSearchQueryChange
                    )
                    AppTab.FOLDERS -> {
                        FoldersVisibility(foldersActions)
                        FoldersScreen(
                            parentPadding,
                            Modifier.fillMaxSize().testTag("sample_folders_content"),
                            state = foldersState,
                            actions = foldersActions
                        )
                    }
                    AppTab.SETTINGS -> SettingsScreen(
                        parentPadding,
                        account,
                        onSignOut,
                        Modifier.fillMaxSize().testTag("sample_settings_content"),
                        theme
                    )
                }
            }
            if (!isKeyboardShown()) {
                Row(
                    Modifier.fillMaxWidth().padding(
                        start = 16.dp,
                        top = 12.dp,
                        end = 16.dp,
                        bottom = bottomPadding
                    ).background(AppColors.Surface, RoundedCornerShape(40.dp)).padding(5.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(
                        Triple(AppTab.HOME, R.string.sample_home, R.drawable.ic_house),
                        Triple(AppTab.FOLDERS, R.string.sample_folders, R.drawable.ic_folder_tree),
                        Triple(AppTab.SETTINGS, R.string.sample_settings, R.drawable.ic_settings_gear)
                    ).forEach { (tab, title, icon) ->
                        val active = selected == tab
                        val tag = when (tab) {
                            AppTab.HOME -> "sample_tab_home"
                            AppTab.FOLDERS -> "sample_tab_folders"
                            AppTab.SETTINGS -> "sample_tab_settings"
                        }
                        Column(
                            Modifier.weight(
                                1f
                            ).height(
                                if (selected == AppTab.FOLDERS) 50.dp else 54.dp
                            ).background(
                                color = when {
                                    !active -> AppColors.Background
                                    tab == AppTab.HOME -> AppColors.Primary
                                    else -> AppColors.Accent
                                },
                                shape = RoundedCornerShape(30.dp)
                            ).selectable(selected = active, role = Role.Tab, onClick = {
                                model.selectTab(tab)
                            }).testTag(
                                tag
                            ),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                painterResource(icon),
                                contentDescription = stringResource(title),
                                tint = if (active) AppColors.OnPrimary else AppColors.Secondary
                            )
                            AppText(title, 12, if (active) AppColors.OnPrimary else AppColors.Secondary)
                        }
                    }
                }
            }
        }
        ItemActionsHost(itemState, itemActions)
    }
}

class FoldersActions(
    val onShown: () -> Unit = {},
    val onHidden: () -> Unit = {},
    val onOpenCollection: (CollectionKind) -> Unit = {},
    val onCloseCollection: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onToggle: (String) -> Unit = {},
    val onAdd: (String?) -> Unit = {},
    val onOptions: (String) -> Unit = {},
    val onChooseKind: (CollectionItemType) -> Unit = {},
    val onNameChange: (String) -> Unit = {},
    val onCreate: () -> Unit = {},
    val onDismissSheet: () -> Unit = {},
    val onSearchQueryChange: (String) -> Unit = {},
    val onOpenNote: (String) -> Unit = {}
)

// Reports the Folders tab entering and leaving. A configuration change recreates the screen but is not leaving it.
@Composable
private fun FoldersVisibility(actions: FoldersActions) {
    val activity = LocalContext.current as? Activity
    DisposableEffect(Unit) {
        actions.onShown()
        onDispose { if (activity?.isChangingConfigurations != true) actions.onHidden() }
    }
}
