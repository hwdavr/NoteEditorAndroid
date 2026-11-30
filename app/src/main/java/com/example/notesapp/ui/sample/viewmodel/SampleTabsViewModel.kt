package com.example.notesapp.ui.sample.viewmodel

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class SampleTab {
    HOME,
    FOLDERS,
    SETTINGS
}

class SampleTabsViewModel : ViewModel() {
    private val mutableSelectedTab = MutableStateFlow(SampleTab.HOME)
    val selectedTab: StateFlow<SampleTab> = mutableSelectedTab.asStateFlow()

    fun selectTab(tab: SampleTab) {
        mutableSelectedTab.value = tab
    }
}
