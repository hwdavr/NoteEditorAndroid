package com.example.notesapp.ui.theme.viewmodel

import androidx.lifecycle.ViewModel
import com.example.notesapp.domain.theme.ThemeChoice
import com.example.notesapp.domain.theme.ThemeRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class ThemeUiState(val choice: ThemeChoice = ThemeChoice.SYSTEM, val choosing: Boolean = false)

@HiltViewModel
class ThemeViewModel @Inject constructor(private val themes: ThemeRepository) : ViewModel() {
    private val mutableState = MutableStateFlow(ThemeUiState(choice = themes.choice()))
    val state: StateFlow<ThemeUiState> = mutableState.asStateFlow()

    fun openChoices() = mutableState.update { it.copy(choosing = true) }

    fun dismissChoices() = mutableState.update { it.copy(choosing = false) }

    fun choose(choice: ThemeChoice) {
        themes.save(choice)
        mutableState.value = ThemeUiState(choice = choice)
    }
}
