package com.example.notesapp.ui.tabs.viewmodel

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AppTab {
    HOME,
    FOLDERS,
    SETTINGS
}

class TabSelectionViewModel : ViewModel() {
    private val mutableSelectedTab = MutableStateFlow(AppTab.HOME)
    val selectedTab: StateFlow<AppTab> = mutableSelectedTab.asStateFlow()

    fun selectTab(tab: AppTab) {
        mutableSelectedTab.value = tab
    }
}
