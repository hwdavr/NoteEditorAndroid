package com.example.notesapp.ui.tabs.screen

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.example.notesapp.R
import com.example.notesapp.domain.theme.ThemeChoice
import com.example.notesapp.ui.items.screen.ChoiceSheet
import com.example.notesapp.ui.items.screen.ChoiceTags
import com.example.notesapp.ui.items.screen.Choices

/** Light, Dark and System, the current one marked. */
@Composable
internal fun ThemeSheet(chosen: ThemeChoice, onChoose: (ThemeChoice) -> Unit, onDismiss: () -> Unit) {
    val choices = Choices(ThemeChoice.entries, chosen) { stringResource(it.label) }
    val tags = ChoiceTags("theme_sheet", "theme_heading", "theme_option", "theme_cancel")
    ChoiceSheet(tags, stringResource(R.string.settings_theme_title), choices, onChoose, onDismiss)
}

@get:StringRes
internal val ThemeChoice.label: Int
    get() = when (this) {
        ThemeChoice.LIGHT -> R.string.settings_theme_light
        ThemeChoice.DARK -> R.string.settings_theme_dark
        ThemeChoice.SYSTEM -> R.string.settings_theme_system
    }
