package com.example.notesapp.ui.sample.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Test

class SampleTabsViewModelTest {
    @Test
    fun startsOnHome() {
        val model = SampleTabsViewModel()
        assertEquals(SampleTab.HOME, model.selectedTab.value)
    }

    @Test
    fun selectsEachDestination() {
        val model = SampleTabsViewModel()
        for (tab in SampleTab.entries) {
            model.selectTab(tab)
            assertEquals(tab, model.selectedTab.value)
        }
    }

    @Test
    fun reselectingHomeRetainsSelection() {
        val model = SampleTabsViewModel()
        model.selectTab(SampleTab.HOME)
        assertEquals(SampleTab.HOME, model.selectedTab.value)
    }
}
