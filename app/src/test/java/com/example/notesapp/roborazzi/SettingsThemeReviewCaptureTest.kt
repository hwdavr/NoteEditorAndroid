package com.example.notesapp.roborazzi

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.example.notesapp.ui.auth.viewmodel.AccountUi
import com.example.notesapp.ui.auth.viewmodel.SignOutUiStatus
import com.example.notesapp.ui.tabs.screen.MainTabsScreen
import com.example.notesapp.ui.tabs.screen.ThemeControls
import com.example.notesapp.ui.tabs.viewmodel.AppTab
import com.example.notesapp.ui.tabs.viewmodel.TabSelectionViewModel
import com.example.notesapp.ui.theme.AppColors
import com.example.notesapp.ui.theme.AppTheme
import com.example.notesapp.ui.theme.viewmodel.ThemeUiState
import com.example.notesapp.withRobolectricComposeHost
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.io.File
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val EVIDENCE = "../../.scratch/2026-12-26-note-editor-code-blocks/evidence/ui"

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsThemeReviewCaptureTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    @After fun restoreLight() {
        AppColors.isDark = false
    }

    // state:settings-theme-row
    @Test fun row() = capture("settings-theme-row", dark = false, choosing = false)

    // state:settings-theme-choices
    @Test fun choices() = capture("settings-theme-choices", dark = false, choosing = true)

    // state:settings-theme-row-dark
    @Test fun rowDark() = capture("settings-theme-row-dark", dark = true, choosing = false)

    // state:settings-theme-choices-dark
    @Test fun choicesDark() = capture("settings-theme-choices-dark", dark = true, choosing = true)

    private fun capture(name: String, dark: Boolean, choosing: Boolean) {
        AppColors.isDark = dark
        val model = TabSelectionViewModel().apply { selectTab(AppTab.SETTINGS) }
        val directory = File(EVIDENCE).canonicalFile.apply { mkdirs() }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            AppTheme {
                Box(Modifier.fillMaxSize()) {
                    Scaffold(contentWindowInsets = WindowInsets(top = 62.dp)) { inset ->
                        Box(Modifier.fillMaxSize().padding(inset)) {
                            MainTabsScreen(
                                account = AccountUi("Alex Morgan", "alex.morgan@example.com", SignOutUiStatus.IDLE),
                                onSignOut = {},
                                model = model,
                                theme = ThemeControls(ThemeUiState(choosing = choosing))
                            )
                        }
                    }
                    StatusBar()
                }
            }
        }
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        captureScreenRoboImage(File(directory, "$name.png").absolutePath)
    }

    // Review-only system chrome: the 62 dp status bar band is not app UI.
    @Composable
    private fun StatusBar() {
        Row(
            Modifier.fillMaxWidth().height(62.dp).background(AppColors.Background)
                .padding(start = 16.dp, end = 16.dp, top = 20.dp)
        ) {
            Text("9:41", Modifier.weight(1f), color = AppColors.Text)
            listOf(Icons.Filled.SignalCellularAlt, Icons.Filled.Wifi, Icons.Filled.BatteryFull).forEach {
                Icon(it, contentDescription = null, Modifier.size(16.dp), tint = AppColors.Text)
            }
        }
    }
}
