package com.example.notesapp

import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.SystemClock
import android.view.inputmethod.EditorInfo
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.example.notesapp.auth.Auth0Scenarios
import com.example.notesapp.auth.InitialAccount
import com.example.notesapp.auth.InitialAccountRule
import com.example.notesapp.auth.SessionStorage
import com.example.notesapp.auth.case
import com.example.notesapp.ui.theme.AppColors
import com.example.notesapp.ui.theme.DarkPalette
import com.example.notesapp.ui.theme.LightPalette
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlin.math.abs
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private const val WAIT_MILLIS = 15_000L
private const val BODY = "editor_body"
private const val CODE = "code_block_input"
private const val TYPED = " and tea"

// How much of a screen may be light in dark theme: text and icons, never a surface. A light screen is mostly light.
private const val MOST_LIGHT_IN_DARK = 0.08f
private const val LEAST_LIGHT_IN_LIGHT = 0.6f
private const val LIGHT_LUMINANCE = 0.6f
private const val SAMPLE_STEP = 4

// The dark theme of the shipped app, switched by the real device setting.
@HiltAndroidTest
@OptIn(ExperimentalTestApi::class)
class DarkThemeJourneyTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val initialAccount = InitialAccountRule(hiltRule)

    @get:Rule(order = 2)
    val notes = NotesFixtureRule()

    @get:Rule(order = 3)
    val night = NightModeRule()

    @get:Rule(order = 4)
    val compose = createAndroidComposeRule<MainActivity>()

    // app-navigation-and-settings#AC-010 app-navigation-and-settings#AC-012 app-navigation-and-settings#AC-013
    // app-navigation-and-settings#FR-005
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun aDeviceThemeChangeKeepsTheScreenAndTypedText() {
        openGroceries()
        compose.onNodeWithTag(BODY).performClick()
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        awaitQuietKeyboard()
        val end = textOf(BODY).length
        compose.onNodeWithTag(BODY).performTextInputSelection(TextRange(end))
        type(TYPED)
        val typed = textOf(BODY)
        val activity = compose.activity
        assertBars(light = true)

        night.setNight(true)
        compose.waitUntil(WAIT_MILLIS) { AppColors.isDark }
        compose.waitForIdle()

        assertSame("the activity was recreated", activity, compose.activity)
        assertEquals(typed, textOf(BODY))
        compose.onNodeWithTag(BODY).assertIsFocused()
        assertTrue("the keyboard closed", imeVisible())
        assertBars(light = false)
        assertScreenIsDark("editor with the keyboard")
        compose.waitUntil(WAIT_MILLIS) { savedText().endsWith(TYPED) }

        night.setNight(false)
        compose.waitUntil(WAIT_MILLIS) { !AppColors.isDark }
        compose.waitForIdle()
        assertBars(light = true)
        night.setNight(true)
        compose.waitUntil(WAIT_MILLIS) { AppColors.isDark }

        compose.onNodeWithTag("editor_back").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("notes_title_card"), WAIT_MILLIS)
        openGroceries()
        assertEquals("the theme changed the stored note", typed, textOf(BODY))
    }

    // app-navigation-and-settings#AC-008 intent#SC-006
    @Test
    @DeviceInDark
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("folders-tree")
    fun theTabsAndTheirSheetsAreDarkWhenTheDeviceIsDark() {
        compose.waitUntilAtLeastOneExists(hasTestTag("sample_tab_folders"), WAIT_MILLIS)
        assertScreenIsDark("Home")
        click("sample_tab_settings")
        assertScreenIsDark("Settings")
        click("sample_tab_folders")
        click("folders_tree_row_work")
        assertScreenIsDark("Folders")
        click("folders_tree_add_work")
        compose.waitUntilAtLeastOneExists(hasTestTag("folders_add_new_folder"), WAIT_MILLIS)
        assertScreenIsDark("add sheet")
        click("folders_add_new_folder")
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        assertScreenIsDark("add name sheet")
    }

    // app-navigation-and-settings#AC-008 intent#SC-006
    @Test
    @DeviceInDark
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun theEditorAndItsPanelsAreDarkWhenTheDeviceIsDark() {
        openGroceries()
        assertScreenIsDark("editor")
        click("editor_more")
        assertScreenIsDark("more sheet")
        InstrumentationRegistry.getInstrumentation().uiAutomation.performGlobalAction(GLOBAL_BACK)
        compose.waitForIdle()
        click("editor_tool_add")
        compose.waitUntilAtLeastOneExists(hasTestTag("basic_blocks_panel"), WAIT_MILLIS)
        assertScreenIsDark("blocks panel")
    }

    // mermaid-diagrams#AC-003 mermaid-diagrams#AC-004
    @Test
    @DeviceInDark
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.O)
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun aDiagramChartAndItsViewerAreDarkWhenTheDeviceIsDark() {
        openGroceries()
        compose.onNodeWithTag(BODY).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(BODY).performTextInputSelection(TextRange(textOf(BODY).length))
        click("editor_tool_add")
        compose.waitUntilAtLeastOneExists(hasTestTag("basic_blocks_panel"), WAIT_MILLIS)
        compose.onNodeWithTag("basic_blocks_panel").performScrollToNode(hasTestTag("editor_block_mermaid"))
        click("editor_block_mermaid")
        compose.waitUntilAtLeastOneExists(hasTestTag("mermaid_template_flowchart"), WAIT_MILLIS)
        compose.onNodeWithTag("mermaid_template_flowchart").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("mermaid_view_chart").performScrollTo().performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("mermaid_chart_canvas"), WAIT_MILLIS)
        compose.onNodeWithTag("mermaid_fullscreen").performScrollTo()
        assertScreenIsDark("diagram chart")
        click("mermaid_fullscreen")
        compose.waitUntilAtLeastOneExists(hasTestTag("mermaid_viewer_canvas"), WAIT_MILLIS)
        assertScreenIsDark("diagram viewer")
    }

    // code-blocks#AC-057
    @Test
    @DeviceInDark
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home", outcomes = ["saved"])
    fun aCodeCardInDarkColorsItsCodeWithTheDarkColors() {
        openGroceries()
        compose.onNodeWithTag(BODY).performClick()
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        awaitQuietKeyboard()
        click("editor_tool_add")
        compose.waitUntil(WAIT_MILLIS) { !imeVisible() }
        compose.waitUntilAtLeastOneExists(hasTestTag("basic_blocks_panel"), WAIT_MILLIS)
        compose.onNodeWithTag("basic_blocks_panel").performScrollToNode(hasTestTag("editor_block_code"))
        click("editor_block_code")
        compose.waitUntil(WAIT_MILLIS) {
            compose.onAllNodesWithTag(CODE).fetchSemanticsNodes().isNotEmpty() && imeVisible()
        }
        type("val a = \"b\" // c")
        click("code_language")
        compose.waitUntilAtLeastOneExists(hasTestTag("code_language_option"), WAIT_MILLIS)
        compose.onNodeWithText("Kotlin").performClick()
        compose.waitUntil(WAIT_MILLIS) { codeColors().size >= 3 }

        assertEquals(
            setOf(DarkPalette.iconGlobe, DarkPalette.iconPlane, DarkPalette.textSecondary),
            codeColors().toSet()
        )
        assertEquals(DarkPalette.textPrimary, layoutOf(CODE).layoutInput.style.color)
        compose.onNodeWithTag("code_language").assertIsDisplayed()
        compose.onNodeWithTag("code_more").assertIsDisplayed()
        assertScreenIsDark("code card")
    }

    // app-navigation-and-settings#AC-014
    @Test
    @DeviceInDark
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home")
    fun aDarkStartHasADarkWindowBeforeAndBehindTheFirstScreen() {
        // What the system draws before the app's first frame is the theme's window background.
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val configuration = Configuration(context.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES
        }
        val themed = context.createConfigurationContext(configuration)
        themed.setTheme(R.style.Theme_NotesTakingApp)
        val attributes = themed.obtainStyledAttributes(intArrayOf(android.R.attr.windowBackground))
        val launchColor = attributes.getColor(0, Color.White.toArgb())
        attributes.recycle()
        assertEquals(DarkPalette.background.toArgb(), launchColor)

        compose.waitUntilAtLeastOneExists(hasTestTag("notes_title_card"), WAIT_MILLIS)
        val window = compose.activity.window.decorView.background as ColorDrawable
        assertEquals(DarkPalette.background.toArgb(), window.color)
        assertScreenIsDark("first screen")
    }

    // app-navigation-and-settings#AC-009 intent#SC-007
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-home")
    fun theLightThemeStaysLight() {
        compose.waitUntilAtLeastOneExists(hasTestTag("notes_title_card"), WAIT_MILLIS)
        assertNotEquals(DarkPalette.background, AppColors.Background)
        assertEquals(LightPalette.background, AppColors.Background)
        assertBars(light = true)
        assertTrue(lightShare() > LEAST_LIGHT_IN_LIGHT)
        openGroceries()
        assertTrue(lightShare() > LEAST_LIGHT_IN_LIGHT)
    }

    // app-navigation-and-settings#AC-009 intent#SC-009 keyboard-open:folders_add_name_field
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("folders-tree")
    fun theAddNameSheetEndsTwelveAboveTheKeyboard() {
        click("sample_tab_folders")
        click("folders_tree_row_work")
        click("folders_tree_add_work")
        click("folders_add_new_folder")
        assertTwelveAboveKeyboard("folders_add_create")
        assertTwelveAboveKeyboard("folders_add_cancel")
    }

    // app-navigation-and-settings#AC-009 intent#SC-009 keyboard-open:sheet_rename_field
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("sheet-actions")
    fun theRenameSheetEndsTwelveAboveTheKeyboard() {
        openEditSheet("item_action_rename", "sheet_rename_field")
        assertTwelveAboveKeyboard("sheet_save")
    }

    // app-navigation-and-settings#AC-009 intent#SC-009 keyboard-open:sheet_description_field
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("sheet-actions")
    fun theDescriptionSheetEndsTwelveAboveTheKeyboard() {
        openEditSheet("item_action_description", "sheet_description_field")
        assertTwelveAboveKeyboard("sheet_save")
    }

    private fun openEditSheet(action: String, field: String) {
        click("sample_tab_folders")
        click("folders_tree_more_work")
        click(action)
        click(field)
    }

    private fun click(tag: String) {
        compose.waitUntilAtLeastOneExists(hasTestTag(tag), WAIT_MILLIS)
        compose.onNodeWithTag(tag).performClick()
        compose.waitForIdle()
    }

    private fun openGroceries() {
        Auth0Scenarios.load("notes-authenticated-titles.json").case("titlesLoaded")
        compose.waitUntilAtLeastOneExists(hasTestTag("notes_title_card"), WAIT_MILLIS)
        compose.onNodeWithText("Groceries").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(BODY), WAIT_MILLIS)
        compose.waitUntil(WAIT_MILLIS) { textOf(BODY).isNotEmpty() }
    }

    private fun textOf(tag: String): String =
        compose.onAllNodesWithTag(tag).fetchSemanticsNodes().first().config[SemanticsProperties.EditableText].text

    private fun codeColors(): List<Color> =
        compose.onNodeWithTag(CODE).fetchSemanticsNode().config[SemanticsProperties.EditableText]
            .spanStyles.map { it.item.color }.filter { it.isSpecified }

    private fun layoutOf(tag: String): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithTag(tag, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.first()
    }

    private fun type(text: String) {
        var connection: android.view.inputmethod.InputConnection? = null
        compose.runOnUiThread { connection = compose.activity.currentFocus?.onCreateInputConnection(EditorInfo()) }
        val keyboard = checkNotNull(connection) { "The focused view offered no input connection" }
        compose.runOnUiThread {
            keyboard.finishComposingText()
            keyboard.commitText(text, 1)
        }
        compose.waitForIdle()
    }

    private fun awaitQuietKeyboard() {
        compose.waitForIdle()
        InstrumentationRegistry.getInstrumentation().uiAutomation.waitForIdle(500, WAIT_MILLIS)
        compose.waitForIdle()
    }

    // The text of the last save, blocks joined.
    private fun savedText(): String {
        val sent = notes.changes().lastOrNull()?.second ?: return ""
        val blocks = JSONObject(JSONObject(sent).getString("content")).getJSONArray("blocks")
        return (0 until blocks.length()).map(blocks::getJSONObject).joinToString("\n") { block ->
            val runs = block.getJSONArray("children")
            (0 until runs.length()).joinToString("") { runs.getJSONObject(it).getString("text") }
        }
    }

    private fun imeVisible(): Boolean = keyboardTop() != null

    private fun keyboardTop(): Int? {
        var top: Int? = null
        compose.runOnUiThread {
            val root = compose.activity.window.decorView
            val insets = ViewCompat.getRootWindowInsets(root)
            if (insets?.isVisible(WindowInsetsCompat.Type.ime()) == true) {
                top = root.height - insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            }
        }
        return top
    }

    // The sheet follows the keyboard's animation, so wait for it to settle.
    private fun assertTwelveAboveKeyboard(tag: String) {
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        val gap = 12 * compose.activity.resources.displayMetrics.density
        fun measured(): Float? = keyboardTop()?.let { top ->
            top - compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow.bottom
        }
        val deadline = SystemClock.elapsedRealtime() + WAIT_MILLIS
        while (measured()?.let { abs(it - gap) > 2f } != false && SystemClock.elapsedRealtime() < deadline) {
            compose.waitForIdle()
            SystemClock.sleep(100)
        }
        assertEquals("space between $tag and the keyboard, in pixels", gap, measured() ?: -1f, 2f)
        assertTrue("$tag is under the keyboard", (measured() ?: -1f) >= 0f)
    }

    // Whether the system draws dark icons on its bars, which is what a light screen needs.
    private fun assertBars(light: Boolean) = compose.runOnUiThread {
        val window = compose.activity.window
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        assertEquals("status bar icons", light, bars.isAppearanceLightStatusBars)
        assertEquals("navigation bar icons", light, bars.isAppearanceLightNavigationBars)
    }

    private fun assertScreenIsDark(screen: String) {
        val deadline = SystemClock.elapsedRealtime() + WAIT_MILLIS
        var share = lightShare()
        while (share > MOST_LIGHT_IN_DARK && SystemClock.elapsedRealtime() < deadline) {
            SystemClock.sleep(200)
            share = lightShare()
        }
        assertTrue("$screen: ${(share * 100).toInt()}% of the screen is light", share <= MOST_LIGHT_IN_DARK)
    }

    // The share of the display above the system bars' keyboard that is light, from a real screenshot. The keyboard is
    // the platform's own and is left out.
    private fun lightShare(): Float {
        compose.waitForIdle()
        val screen = checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        val bottom = keyboardTop() ?: screen.height
        var light = 0
        var all = 0
        for (y in 0 until bottom step SAMPLE_STEP) {
            for (x in 0 until screen.width step SAMPLE_STEP) {
                val pixel = screen.getPixel(x, y)
                val luminance = android.graphics.Color.luminance(pixel)
                if (luminance > LIGHT_LUMINANCE) light++
                all++
            }
        }
        screen.recycle()
        return light.toFloat() / all
    }
}

private const val GLOBAL_BACK = android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK
