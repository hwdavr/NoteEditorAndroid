package com.example.notesapp.ui.sample.screen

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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.notesapp.R
import com.example.notesapp.ui.auth.viewmodel.AccountUi
import com.example.notesapp.ui.notes.viewmodel.HomeUiState
import com.example.notesapp.ui.sample.viewmodel.SampleTab
import com.example.notesapp.ui.sample.viewmodel.SampleTabsViewModel
import com.example.notesapp.ui.theme.AppColors

@Composable
fun SampleTabsScreen(
    account: AccountUi,
    onSignOut: () -> Unit,
    homeState: HomeUiState = HomeUiState.Idle,
    onRetryHome: () -> Unit = {},
    model: SampleTabsViewModel = viewModel()
) {
    val selected by model.selectedTab.collectAsState()
    val parentPadding = WindowInsets.statusBars.asPaddingValues()
    val bottomPadding = maxOf(18.dp, WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())
    Column(Modifier.fillMaxSize().background(AppColors.Background)) {
        Box(Modifier.weight(1f)) {
            when (selected) {
                SampleTab.HOME -> SampleHomeScreen(
                    parentPadding,
                    homeState,
                    onRetryHome,
                    Modifier.fillMaxSize().testTag("sample_home_content")
                )
                SampleTab.FOLDERS -> SampleFoldersScreen(
                    parentPadding,
                    Modifier.fillMaxSize().testTag("sample_folders_content")
                )
                SampleTab.SETTINGS -> SampleSettingsScreen(
                    parentPadding,
                    account,
                    onSignOut,
                    Modifier.fillMaxSize().testTag("sample_settings_content")
                )
            }
        }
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
                Triple(SampleTab.HOME, R.string.sample_home, R.drawable.ic_house),
                Triple(SampleTab.FOLDERS, R.string.sample_folders, R.drawable.ic_folder_tree),
                Triple(SampleTab.SETTINGS, R.string.sample_settings, R.drawable.ic_settings_gear)
            ).forEach { (tab, title, icon) ->
                val active = selected == tab
                val tag = when (tab) {
                    SampleTab.HOME -> "sample_tab_home"
                    SampleTab.FOLDERS -> "sample_tab_folders"
                    SampleTab.SETTINGS -> "sample_tab_settings"
                }
                Column(
                    Modifier.weight(
                        1f
                    ).height(
                        if (selected == SampleTab.FOLDERS) 50.dp else 54.dp
                    ).background(
                        if (active) AppColors.Accent else AppColors.Background,
                        RoundedCornerShape(30.dp)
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
                        tint = if (active) AppColors.Surface else AppColors.Secondary
                    )
                    SampleText(title, 12, if (active) AppColors.Surface else AppColors.Secondary)
                }
            }
        }
    }
}
