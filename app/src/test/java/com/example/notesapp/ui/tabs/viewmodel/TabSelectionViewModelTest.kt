package com.example.notesapp.ui.tabs.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Test

class TabSelectionViewModelTest {
    @Test
    fun startsOnHome() {
        val model = TabSelectionViewModel()
        assertEquals(AppTab.HOME, model.selectedTab.value)
    }

    @Test
    fun selectsEachDestination() {
        val model = TabSelectionViewModel()
        for (tab in AppTab.entries) {
            model.selectTab(tab)
            assertEquals(tab, model.selectedTab.value)
        }
    }

    @Test
    fun reselectingHomeRetainsSelection() {
        val model = TabSelectionViewModel()
        model.selectTab(AppTab.HOME)
        assertEquals(AppTab.HOME, model.selectedTab.value)
    }
}
