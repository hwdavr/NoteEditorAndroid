package com.example.notesapp

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.example.notesapp.ui.auth.viewmodel.AccountUi
import com.example.notesapp.ui.auth.viewmodel.SignOutUiStatus
import com.example.notesapp.ui.sample.screen.SampleTabsScreen
import com.example.notesapp.ui.sample.viewmodel.SampleTab
import com.example.notesapp.ui.sample.viewmodel.SampleTabsViewModel
import org.junit.Assert.assertTrue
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
class SampleTabsStructureTest {
    @get:Rule val compose = createComposeRule()

    private fun check(tab: SampleTab, content: String, navigation: String, expected: Rect, expectedContent: Rect) {
        val model = SampleTabsViewModel().apply { selectTab(tab) }
        compose.setContent {
            Scaffold(
                contentWindowInsets = WindowInsets(top = 62.dp)
            ) { inset ->
                Box(Modifier.fillMaxSize().padding(inset)) {
                    SampleTabsScreen(account = SIGNED_IN_ACCOUNT, onSignOut = {}, model = model)
                }
            }
        }
        val body = compose.onNodeWithTag(content).assertIsDisplayed().fetchSemanticsNode().boundsInWindow
        assertTrue(
            "Content top ${body.top} differs from design ${expectedContent.top}",
            kotlin.math.abs(body.top - expectedContent.top) <= 4f
        )
        assertTrue(
            "Content left ${body.left} differs from design ${expectedContent.left}",
            kotlin.math.abs(body.left - expectedContent.left) <= 4f
        )
        assertTrue(
            "Content width ${body.width} differs from design ${expectedContent.width}",
            kotlin.math.abs(body.width - expectedContent.width) <= expectedContent.width * 0.05f
        )
        assertTrue(
            "Content height ${body.height} differs from design ${expectedContent.height}",
            kotlin.math.abs(body.height - expectedContent.height) <= expectedContent.height * 0.05f
        )
        val nav = compose.onNodeWithTag(navigation).assertIsDisplayed().fetchSemanticsNode().boundsInWindow
        assertTrue("Content overlaps navigation", body.bottom <= nav.top)
        assertTrue(
            "Navigation top ${nav.top} differs from design ${expected.top}",
            kotlin.math.abs(nav.top - expected.top) <= 4f
        )
        assertTrue(
            "Navigation left ${nav.left} differs from design ${expected.left}",
            kotlin.math.abs(nav.left - expected.left) <= 4f
        )
        assertTrue(
            "Navigation width ${nav.width} differs from design ${expected.width}",
            kotlin.math.abs(nav.width - expected.width) <= expected.width * 0.05f
        )
        assertTrue(
            "Navigation height ${nav.height} differs from design ${expected.height}",
            kotlin.math.abs(nav.height - expected.height) <= expected.height * 0.05f
        )
    }

    @Test fun home() = check(
        SampleTab.HOME,
        "sample_home_title",
        "sample_tab_home",
        Rect(21f, 767f, 131.7f, 821f),
        Rect(16f, 79f, 80f, 108f)
    )

    @Test fun folders() = check(
        SampleTab.FOLDERS,
        "sample_folders_item",
        "sample_tab_folders",
        Rect(138.9f, 769.2f, 251f, 819.1f),
        Rect(15f, 296.25f, 365f, 333.25f)
    )

    @Test fun settings() = check(
        SampleTab.SETTINGS,
        "sample_settings_row",
        "sample_tab_settings",
        Rect(258.3f, 767f, 369f, 821f),
        Rect(16f, 260f, 374f, 380f)
    )
}
