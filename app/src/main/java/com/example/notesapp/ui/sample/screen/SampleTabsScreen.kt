package com.example.notesapp.ui.sample.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.notesapp.R
import com.example.notesapp.ui.sample.viewmodel.SampleTab
import com.example.notesapp.ui.sample.viewmodel.SampleTabsViewModel
import com.example.notesapp.ui.theme.SampleColors

@Composable
fun SampleTabsScreen(model: SampleTabsViewModel = viewModel()) {
    val selected by model.selectedTab.collectAsState()
    Column(Modifier.fillMaxSize().background(SampleColors.Background).statusBarsPadding().navigationBarsPadding()) {
        Box(Modifier.weight(1f)) {
            when (selected) {
                SampleTab.HOME -> SampleHomeScreen(Modifier.fillMaxSize().testTag("sample_home_content"))
                SampleTab.FOLDERS -> SampleFoldersScreen(Modifier.fillMaxSize().testTag("sample_folders_content"))
                SampleTab.SETTINGS -> SampleSettingsScreen(Modifier.fillMaxSize().testTag("sample_settings_content"))
            }
            if (selected == SampleTab.HOME) {
                Box(
                    Modifier.align(
                        Alignment.BottomEnd
                    ).padding(16.dp).size(56.dp).background(SampleColors.Primary, RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    SampleIcon(Icons.Outlined.Add, SampleColors.Surface)
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(
                start = 16.dp,
                end = 16.dp,
                bottom = 16.dp
            ).background(SampleColors.Surface, RoundedCornerShape(40.dp)).padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(
                Triple(SampleTab.HOME, R.string.sample_home, Icons.Outlined.Home),
                Triple(SampleTab.FOLDERS, R.string.sample_folders, Icons.Outlined.Folder),
                Triple(SampleTab.SETTINGS, R.string.sample_settings, Icons.Outlined.Settings)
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
                        if (active) SampleColors.Primary else SampleColors.Background,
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
                        icon,
                        contentDescription = stringResource(title),
                        tint = if (active) SampleColors.Surface else SampleColors.Secondary
                    )
                    SampleText(title, 12, if (active) SampleColors.Surface else SampleColors.Secondary)
                }
            }
        }
    }
}
