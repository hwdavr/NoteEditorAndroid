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
import com.example.notesapp.COLLECTION_REVIEW_STATES
import com.example.notesapp.ui.auth.viewmodel.AccountUi
import com.example.notesapp.ui.auth.viewmodel.SignOutUiStatus
import com.example.notesapp.ui.tabs.screen.MainTabsScreen
import com.example.notesapp.ui.tabs.viewmodel.AppTab
import com.example.notesapp.ui.tabs.viewmodel.TabSelectionViewModel
import com.example.notesapp.withRobolectricComposeHost
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val EVIDENCE = "../../.scratch/2026-12-09-folder-collections/evidence/android/ui"
private val REVIEW_ACCOUNT = AccountUi("Alex Morgan", "alex.morgan@example.com", SignOutUiStatus.IDLE)

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FolderCollectionsReviewCaptureTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    private fun capture(name: String) {
        val model = TabSelectionViewModel().apply { selectTab(AppTab.FOLDERS) }
        val directory = File(EVIDENCE).canonicalFile.apply { mkdirs() }
        val path = File(directory, "$name.png").absolutePath
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Box(Modifier.fillMaxSize()) {
                Scaffold(contentWindowInsets = WindowInsets(top = 57.dp)) { inset ->
                    Box(Modifier.fillMaxSize().padding(inset)) {
                        MainTabsScreen(
                            account = REVIEW_ACCOUNT,
                            onSignOut = {},
                            foldersState = COLLECTION_REVIEW_STATES.getValue(name),
                            model = model
                        )
                    }
                }
                // Review-only system chrome: the 57 dp status bar band is not app UI.
                Row(
                    Modifier.fillMaxWidth().height(57.dp).background(Color(0xFFF0F4FF))
                        .padding(start = 16.dp, end = 16.dp, top = 18.dp)
                ) {
                    Text("9:41", Modifier.weight(1f))
                    Icon(Icons.Filled.SignalCellularAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Icon(Icons.Filled.Wifi, contentDescription = null, modifier = Modifier.size(16.dp))
                    Icon(Icons.Filled.BatteryFull, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            }
        }
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage(path)
    }

    @Test
    fun ready() = capture("folders-collections-ready")

    @Test
    fun loading() = capture("folders-collections-loading")

    @Test
    fun failed() = capture("folders-collections-failed")

    @Test
    fun allNotes() = capture("collection-all-notes")

    @Test
    fun favorites() = capture("collection-favorites")

    @Test
    fun archive() = capture("collection-archive")

    @Test
    fun favoritesEmpty() = capture("collection-favorites-empty")
}
