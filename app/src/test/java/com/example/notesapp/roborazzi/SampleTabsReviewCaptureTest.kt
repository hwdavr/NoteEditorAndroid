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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.example.notesapp.ui.auth.viewmodel.AccountUi
import com.example.notesapp.ui.auth.viewmodel.SignOutUiStatus
import com.example.notesapp.ui.sample.screen.SampleTabsScreen
import com.example.notesapp.ui.sample.viewmodel.SampleTab
import com.example.notesapp.ui.sample.viewmodel.SampleTabsViewModel
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private val SIGNED_IN_ACCOUNT = AccountUi("Alex Morgan", "alex.morgan@example.com", SignOutUiStatus.IDLE)

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SampleTabsReviewCaptureTest {
    @get:Rule val compose = createComposeRule()

    private fun capture(tab: SampleTab, path: String) {
        val model = SampleTabsViewModel().apply { selectTab(tab) }
        compose.setContent {
            Box(Modifier.fillMaxSize()) {
                Scaffold(contentWindowInsets = WindowInsets(top = 62.dp)) { inset ->
                    Box(Modifier.fillMaxSize().padding(inset)) {
                        SampleTabsScreen(account = SIGNED_IN_ACCOUNT, onSignOut = {}, model = model)
                    }
                }
                // Simulated status bar is review-only system chrome.
                // Covers the full 62 dp status-bar inset so no unpainted band shows beneath it.
                Row(
                    Modifier.fillMaxWidth().height(
                        62.dp
                    ).background(Color(0xFFF0F4FF)).padding(start = 16.dp, end = 16.dp, top = 20.dp)
                ) {
                    Text("9:41", Modifier.weight(1f))
                    Icon(Icons.Filled.SignalCellularAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Icon(Icons.Filled.Wifi, contentDescription = null, modifier = Modifier.size(16.dp))
                    Icon(Icons.Filled.BatteryFull, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            }
        }
        compose.onRoot().captureRoboImage(path)
    }

    @Test fun home() = capture(SampleTab.HOME, "/private/tmp/sample-home-review.png")

    @Test fun folders() = capture(SampleTab.FOLDERS, "/private/tmp/sample-folders-review.png")

    @Test fun settings() = capture(SampleTab.SETTINGS, "/private/tmp/sample-settings-review.png")
}
