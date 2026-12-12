package com.example.notesapp

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.example.notesapp.roborazzi.OnboardingReview
import com.example.notesapp.roborazzi.ReviewFrame
import com.example.notesapp.ui.auth.screen.OnboardingScreen
import com.example.notesapp.ui.auth.screen.RestoringScreen
import com.example.notesapp.ui.auth.viewmodel.AccountUi
import com.example.notesapp.ui.auth.viewmodel.OnboardingStatus
import com.example.notesapp.ui.notes.viewmodel.HomeUiState
import com.example.notesapp.ui.tabs.screen.MainTabsScreen
import com.example.notesapp.ui.tabs.viewmodel.AppTab
import com.example.notesapp.ui.tabs.viewmodel.TabSelectionViewModel
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// Structural checks against design/approved/*.layout.json (OpenPencil extraction of the approved frames at 390 x 844).
// Positions and controls use the 4 dp tolerance and sizes use 5%; text is compared by its left or centre and top,
// because its measured box is its own text box, not the design's frame. Expected values come from the layouts only.
private const val POSITION_TOLERANCE_DP = 4f
private const val SIZE_TOLERANCE = 0.05f

private data class Frame(val x: Float, val y: Float, val w: Float, val h: Float)

// Tab frames: the Home-state bottom pill (16, 762, 358 x 64) and the Folders comparison frame (pill 14.8, 764.6).
private val HOME_PILL_TABS =
    listOf(Frame(21f, 767f, 112.67f, 54f), Frame(138.67f, 767f, 112.67f, 54f), Frame(256.33f, 767f, 112.67f, 54f))
private val FOLDERS_PILL_TABS =
    listOf(
        Frame(19.4f, 769.2f, 112.1f, 49.9f),
        Frame(138.9f, 769.2f, 112.1f, 49.9f),
        Frame(258.5f, 769.2f, 112.1f, 49.9f)
    )
private const val CENTRE_X_DP = 195f

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OnboardingStructureTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun render(content: @Composable () -> Unit) {
        compose.setContent { ReviewFrame(content) }
    }

    private fun tag(name: String): Rect =
        compose.onNodeWithTag(name).assertIsDisplayed().fetchSemanticsNode().boundsInWindow

    private fun text(resource: Int): Rect =
        compose.onNodeWithText(context.getString(resource)).assertIsDisplayed().fetchSemanticsNode().boundsInWindow

    // Every mismatch of a state is collected and reported together, so one run lists all differences.
    private val mismatches = mutableListOf<String>()

    @After
    fun reportMismatches() {
        assertTrue("Structural mismatches:\n" + mismatches.joinToString("\n"), mismatches.isEmpty())
    }

    private fun position(label: String, actual: Float, design: Float) {
        if (abs(actual - design) > POSITION_TOLERANCE_DP) {
            mismatches += "$label is $actual, design $design (tolerance $POSITION_TOLERANCE_DP dp)"
        }
    }

    private fun size(label: String, actual: Float, design: Float) {
        if (abs(actual - design) > design * SIZE_TOLERANCE) {
            mismatches += "$label is $actual, design $design (tolerance ${design * SIZE_TOLERANCE} dp)"
        }
    }

    private fun frame(label: String, actual: Rect, design: Frame) {
        position("$label left", actual.left, design.x)
        position("$label top", actual.top, design.y)
        size("$label width", actual.width, design.w)
        size("$label height", actual.height, design.h)
    }

    private fun topLeft(label: String, actual: Rect, left: Float? = null, top: Float) {
        left?.let { position("$label left", actual.left, it) }
        position("$label top", actual.top, top)
    }

    private fun centreX(label: String, actual: Rect, design: Float) = position(
        "$label centre x",
        actual.center.x,
        design
    )

    private fun tabs(selected: AppTab, frames: List<Frame>) {
        val tags = listOf("sample_tab_home", "sample_tab_folders", "sample_tab_settings")
        tags.zip(frames).forEach { (name, expected) -> frame(name, tag(name), expected) }
        val selectedTag = when (selected) {
            AppTab.HOME -> "sample_tab_home"
            AppTab.FOLDERS -> "sample_tab_folders"
            AppTab.SETTINGS -> "sample_tab_settings"
        }
        compose.onNodeWithTag(selectedTag).assertIsSelected()
    }

    private fun homeScreen(home: HomeUiState) {
        render {
            MainTabsScreen(
                account = OnboardingReview.signedInAccount,
                onSignOut = {},
                homeState = home,
                onRetryHome = {},
                model = TabSelectionViewModel()
            )
        }
    }

    private fun settingsScreen(account: AccountUi) {
        render {
            MainTabsScreen(
                account = account,
                onSignOut = {},
                model = TabSelectionViewModel().apply { selectTab(AppTab.SETTINGS) }
            )
        }
    }

    private fun onboardingChecks(status: OnboardingStatus) {
        render { OnboardingScreen(status, {}) }
        // Title line (design "Title Line" 95, 90, 200 x 33) and headline (design "Headline inset" 0, 399, 390 x 38).
        topLeft("title", text(com.example.notesapp.R.string.onboarding_write), top = 90f)
        topLeft("title accent", text(com.example.notesapp.R.string.onboarding_your_ideas), top = 90f)
        centreX("headline", text(com.example.notesapp.R.string.onboarding_save_share), CENTRE_X_DP)
        topLeft("headline", text(com.example.notesapp.R.string.onboarding_save_share), top = 399f)
        // Bottom account actions (design "cta" 98, 701, 194 x 58; "loginRow" 100.5, 777, 189 x 19).
        frame("create account", tag("onboarding_create_account"), Frame(98f, 701f, 194f, 58f))
        topLeft(
            "have account prompt",
            text(com.example.notesapp.R.string.onboarding_have_account),
            left = 100.5f,
            top = 777f
        )
    }

    private fun onboardingEnabledActions(expectedEnabled: Boolean) {
        if (expectedEnabled) {
            compose.onNodeWithTag("onboarding_create_account").assertIsEnabled()
            compose.onNodeWithTag("onboarding_log_in").assertIsEnabled()
        } else {
            compose.onNodeWithTag("onboarding_create_account").assertIsNotEnabled()
            compose.onNodeWithTag("onboarding_log_in").assertIsNotEnabled()
        }
    }

    @Test
    fun testLaunchRestoringSession() {
        render { RestoringScreen() }
        // Design "Restore session progress" group: indicator 183, 424, 24 x 24; status text 16, 460, 358 x 17.
        frame("session restore progress", tag("session_restore_progress"), Frame(183f, 424f, 24f, 24f))
        centreX("loading status", text(com.example.notesapp.R.string.launch_restoring_status), CENTRE_X_DP)
        topLeft("loading status", text(com.example.notesapp.R.string.launch_restoring_status), top = 460f)
    }

    @Test
    fun testOnboardingReady() {
        onboardingChecks(OnboardingStatus.READY)
        onboardingEnabledActions(expectedEnabled = true)
    }

    @Test
    fun testOnboardingAuthenticationPending() {
        onboardingChecks(OnboardingStatus.PENDING)
        // Design "Authentication progress" indicator 120, 663, 16 x 16; status text 146, 660.
        frame("authentication progress", tag("onboarding_auth_progress"), Frame(120f, 663f, 16f, 16f))
        topLeft(
            "pending status",
            text(com.example.notesapp.R.string.onboarding_pending_status),
            left = 146f,
            top = 660f
        )
        onboardingEnabledActions(expectedEnabled = false)
    }

    @Test
    fun testOnboardingAuthenticationError() {
        onboardingChecks(OnboardingStatus.ERROR)
        // Design "Authentication status" row 16, 651, 358 x 40; message box 16, 660, 358 x 20 (centred).
        centreX("error message", tag("onboarding_auth_error"), CENTRE_X_DP)
        topLeft("error message", tag("onboarding_auth_error"), top = 660f)
        onboardingEnabledActions(expectedEnabled = true)
    }

    @Test
    fun testOnboardingSessionExpired() {
        onboardingChecks(OnboardingStatus.SESSION_EXPIRED)
        // Design "Authentication status message" 16, 660, 358 x 40 (centred, same position as the error message).
        centreX("expired message", tag("onboarding_session_expired"), CENTRE_X_DP)
        topLeft("expired message", tag("onboarding_session_expired"), top = 660f)
        onboardingEnabledActions(expectedEnabled = true)
    }

    @Test
    fun testHomeSignedIn() {
        homeScreen(HomeUiState.Idle)
        compose.onNodeWithText(
            context.getString(com.example.notesapp.R.string.search_notes_field_placeholder)
        ).assertIsDisplayed()
        compose.onNodeWithTag("home_floating_add").assertIsDisplayed()
        tabs(AppTab.HOME, HOME_PILL_TABS)
        if (compose.onAllNodesWithTag("notes_load_progress").fetchSemanticsNodes().isNotEmpty()) {
            mismatches += "idle Home shows notes_load_progress"
        }
    }

    @Test
    fun testHomeLoadingTitles() {
        homeScreen(HomeUiState.Loading)
        compose.onAllNodesWithTag("notes_load_progress").assertCountEquals(1)
        compose.onNodeWithText(context.getString(com.example.notesapp.R.string.home_loading_notes)).assertIsDisplayed()
        tabs(AppTab.HOME, HOME_PILL_TABS)
    }

    @Test
    fun testHomeLoadedTitles() {
        homeScreen(OnboardingReview.loadedTitles)
        compose.onNodeWithText(context.getString(com.example.notesapp.R.string.sample_recent)).assertIsDisplayed()
        compose.onNodeWithText(
            context.getString(com.example.notesapp.R.string.home_signed_in_title)
        ).assertIsDisplayed()
        compose.onNodeWithTag("notes_folder_preview").assertIsDisplayed()
        compose.onNodeWithTag("notes_title_list").assertIsDisplayed()
        val cards = compose.onAllNodesWithTag("notes_title_card").fetchSemanticsNodes().size
        if (cards != 3) mismatches += "note cards is $cards, expected 3"
        tabs(AppTab.HOME, HOME_PILL_TABS)
    }

    @Test
    fun testHomeEmptyTitles() {
        homeScreen(HomeUiState.Empty)
        compose.onNodeWithText(context.getString(com.example.notesapp.R.string.home_empty_folders)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(com.example.notesapp.R.string.home_empty_notes)).assertIsDisplayed()
        tabs(AppTab.HOME, HOME_PILL_TABS)
    }

    @Test
    fun testHomeTitleLoadError() {
        homeScreen(HomeUiState.Error)
        compose.onNodeWithTag("notes_load_error").assertIsDisplayed()
        compose.onNodeWithTag("notes_retry").assertIsDisplayed()
        compose.onNodeWithText(context.getString(com.example.notesapp.R.string.home_retry_action)).assertIsDisplayed()
        tabs(AppTab.HOME, HOME_PILL_TABS)
    }

    @Test
    fun testFoldersSignedInPreview() {
        render {
            MainTabsScreen(
                account = OnboardingReview.signedInAccount,
                onSignOut = {},
                foldersState = TREE_REVIEW_STATES.getValue("folders-tree-ready"),
                model = TabSelectionViewModel().apply { selectTab(AppTab.FOLDERS) }
            )
        }
        // Design folder comparison: first My Notes row 15, 296.3, 350 x 37.
        frame("first folder row", tag("sample_folders_item"), Frame(15f, 296.3f, 350f, 37f))
        tabs(AppTab.FOLDERS, FOLDERS_PILL_TABS)
    }

    // state:signed-in-account
    // intent#SC-004
    @Test
    fun testSettingsSignedIn() {
        settingsScreen(OnboardingReview.signedInAccount)
        // Design "Account profile name" 80, 271; email 80, 292; Sign out action 24, 324, 342 x 48.
        topLeft("account name", tag("settings_account_name"), left = 80f, top = 271f)
        topLeft("account email", tag("settings_account_email"), left = 80f, top = 292f)
        frame("sign out action", tag("settings_sign_out"), Frame(24f, 324f, 342f, 48f))
        tabs(AppTab.SETTINGS, HOME_PILL_TABS)
    }

    @Test
    fun testSettingsSignedInSingleIdentity() {
        settingsScreen(OnboardingReview.singleEmailAccount)
        // Design "Account profile email only" 80, 280, 213 x 19; sign out action 24, 324, 342 x 48.
        topLeft("single identity", tag("settings_account_email"), left = 80f, top = 280f)
        frame("sign out action", tag("settings_sign_out"), Frame(24f, 324f, 342f, 48f))
        tabs(AppTab.SETTINGS, HOME_PILL_TABS)
    }

    @Test
    fun testSettingsSignedInProfileUnavailable() {
        settingsScreen(OnboardingReview.noProfileAccount)
        // Design "Signed-in status" 80, 280, 72 x 19; sign out action 24, 324, 342 x 48.
        topLeft("generic status", tag("settings_account_status"), left = 80f, top = 280f)
        frame("sign out action", tag("settings_sign_out"), Frame(24f, 324f, 342f, 48f))
        tabs(AppTab.SETTINGS, HOME_PILL_TABS)
    }

    @Test
    fun testSettingsSigningOut() {
        settingsScreen(OnboardingReview.signingOutAccount)
        // Design "Pending sign out status" 24, 324, 342 x 48; identity stays in place; no sign-out action.
        topLeft("account name", tag("settings_account_name"), left = 80f, top = 271f)
        frame("sign-out progress row", tag("settings_sign_out_progress"), Frame(24f, 324f, 342f, 48f))
        if (compose.onAllNodesWithTag("settings_sign_out").fetchSemanticsNodes().isNotEmpty()) {
            mismatches += "pending state still shows settings_sign_out; design replaces it with progress"
        }
        tabs(AppTab.SETTINGS, HOME_PILL_TABS)
    }

    @Test
    fun testSettingsSignOutError() {
        settingsScreen(OnboardingReview.signOutFailedAccount)
        // Design "Sign out error" 80, 378, 278 x 20; sign out action 24, 324, 342 x 48.
        topLeft("sign-out error", tag("settings_sign_out_error"), left = 80f, top = 378f)
        frame("sign out action", tag("settings_sign_out"), Frame(24f, 324f, 342f, 48f))
        tabs(AppTab.SETTINGS, HOME_PILL_TABS)
    }
}
