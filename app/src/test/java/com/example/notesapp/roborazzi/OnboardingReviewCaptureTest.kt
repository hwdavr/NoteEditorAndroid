package com.example.notesapp.roborazzi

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
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.example.notesapp.ui.auth.screen.OnboardingScreen
import com.example.notesapp.ui.auth.screen.RestoringScreen
import com.example.notesapp.ui.auth.viewmodel.AccountUi
import com.example.notesapp.ui.auth.viewmodel.OnboardingStatus
import com.example.notesapp.ui.auth.viewmodel.SignOutUiStatus
import com.example.notesapp.ui.notes.viewmodel.HomeNoteUi
import com.example.notesapp.ui.notes.viewmodel.HomeUiState
import com.example.notesapp.ui.sample.screen.SampleTabsScreen
import com.example.notesapp.ui.sample.viewmodel.SampleTab
import com.example.notesapp.ui.sample.viewmodel.SampleTabsViewModel
import com.example.notesapp.ui.theme.AppColors
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Shared review-capture fixtures and frame. Review captures are review aids, never goldens. */
internal object OnboardingReview {
    /** The 390 x 844 reference viewport reserves 62 dp of status-bar space on onboarding, Home and Settings. */
    const val STATUS_BAR_DP = 62

    /** Output folder read by compose-ui-comparison.py (evidence/android/ui/<state-id>.png). */
    private const val EVIDENCE = "../../.scratch/2026-11-30-onboarding-authentication/evidence/android/ui"

    val signedInAccount = AccountUi("Alex Morgan", "alex.morgan@example.com", SignOutUiStatus.IDLE)
    val singleEmailAccount = AccountUi(null, "alex.morgan@example.com", SignOutUiStatus.IDLE)
    val noProfileAccount = AccountUi(null, null, SignOutUiStatus.IDLE)
    val signingOutAccount = AccountUi("Alex Morgan", "alex.morgan@example.com", SignOutUiStatus.PENDING)
    val signOutFailedAccount = AccountUi("Alex Morgan", "alex.morgan@example.com", SignOutUiStatus.FAILED)

    val loadedTitles = HomeUiState.Loaded(
        listOf(
            HomeNoteUi("review-0", "Weekend ideas"),
            HomeNoteUi("review-1", "Project outline"),
            HomeNoteUi("review-2", null)
        )
    )

    fun captureFile(state: String): String = File(System.getProperty("user.dir"), "$EVIDENCE/$state.png")
        .absoluteFile.normalize().path
}

/**
 * Review frame at the 390 x 844 viewport: the production screen sits below a 62 dp status-bar inset, the way the
 * app's edge-to-edge layout receives it. The status-bar chrome is simulated review chrome, never app UI.
 */
@Composable
internal fun ReviewFrame(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        Scaffold(
            contentWindowInsets = WindowInsets(top = OnboardingReview.STATUS_BAR_DP.dp),
            containerColor = AppColors.Background
        ) { inset ->
            Box(Modifier.fillMaxSize().padding(inset)) { content() }
        }
        Row(
            Modifier.fillMaxWidth().height(OnboardingReview.STATUS_BAR_DP.dp)
                .padding(start = 16.dp, end = 16.dp, top = 20.dp)
        ) {
            Text("9:41", Modifier.weight(1f))
            Icon(Icons.Filled.SignalCellularAlt, contentDescription = null, modifier = Modifier.size(16.dp))
            Icon(Icons.Filled.Wifi, contentDescription = null, modifier = Modifier.size(16.dp))
            Icon(Icons.Filled.BatteryFull, contentDescription = null, modifier = Modifier.size(16.dp))
        }
    }
}

internal fun ComposeContentTestRule.captureState(state: String, content: @Composable () -> Unit) {
    setContent { ReviewFrame(content) }
    onRoot().captureRoboImage(OnboardingReview.captureFile(state))
}

internal fun homeTabs(model: SampleTabsViewModel, account: AccountUi, home: HomeUiState): @Composable () -> Unit = {
    SampleTabsScreen(account = account, onSignOut = {}, homeState = home, onRetryHome = {}, model = model)
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OnboardingReviewCaptureTest {
    @get:Rule val compose = createComposeRule()

    private fun tabsAt(tab: SampleTab, account: AccountUi, home: HomeUiState = HomeUiState.Loading) =
        homeTabs(SampleTabsViewModel().apply { selectTab(tab) }, account, home)

    @Test fun testLaunchRestoringSession() = compose.captureState("restoring-session") { RestoringScreen() }

    @Test fun testOnboardingReady() = compose.captureState("ready") { OnboardingScreen(OnboardingStatus.READY, {}) }

    @Test fun testOnboardingAuthenticationPending() = compose.captureState("authentication-pending") {
        OnboardingScreen(OnboardingStatus.PENDING, {})
    }

    @Test fun testOnboardingAuthenticationError() = compose.captureState("authentication-error") {
        OnboardingScreen(OnboardingStatus.ERROR, {})
    }

    @Test fun testOnboardingSessionExpired() = compose.captureState("session-expired") {
        OnboardingScreen(OnboardingStatus.SESSION_EXPIRED, {})
    }

    // UI-06: the idle Home body (header and tab bar over an empty body); capture name is the UI_contract State ID.
    @Test fun testHomeSignedIn() = compose.captureState("signed-in") {
        tabsAt(SampleTab.HOME, OnboardingReview.signedInAccount, HomeUiState.Idle)()
    }

    @Test fun testHomeLoadingTitles() = compose.captureState("loading-titles") {
        tabsAt(SampleTab.HOME, OnboardingReview.signedInAccount, HomeUiState.Loading)()
    }

    @Test fun testHomeLoadedTitles() = compose.captureState("loaded-titles") {
        tabsAt(SampleTab.HOME, OnboardingReview.signedInAccount, OnboardingReview.loadedTitles)()
    }

    @Test fun testHomeEmptyTitles() = compose.captureState("empty-titles") {
        tabsAt(SampleTab.HOME, OnboardingReview.signedInAccount, HomeUiState.Empty)()
    }

    @Test fun testHomeTitleLoadError() = compose.captureState("title-load-error") {
        tabsAt(SampleTab.HOME, OnboardingReview.signedInAccount, HomeUiState.Error)()
    }

    @Test fun testFoldersSignedInPreview() = compose.captureState("signed-in-preview") {
        tabsAt(SampleTab.FOLDERS, OnboardingReview.signedInAccount)()
    }

    @Test fun testSettingsSignedIn() = compose.captureState("signed-in-account") {
        tabsAt(SampleTab.SETTINGS, OnboardingReview.signedInAccount)()
    }

    @Test fun testSettingsSignedInSingleIdentity() = compose.captureState("signed-in-single-identity") {
        tabsAt(SampleTab.SETTINGS, OnboardingReview.singleEmailAccount)()
    }

    @Test fun testSettingsSignedInProfileUnavailable() = compose.captureState("signed-in-profile-unavailable") {
        tabsAt(SampleTab.SETTINGS, OnboardingReview.noProfileAccount)()
    }

    @Test fun testSettingsSigningOut() = compose.captureState("signing-out") {
        tabsAt(SampleTab.SETTINGS, OnboardingReview.signingOutAccount)()
    }

    @Test fun testSettingsSignOutError() = compose.captureState("sign-out-error") {
        tabsAt(SampleTab.SETTINGS, OnboardingReview.signOutFailedAccount)()
    }
}
