package com.example.notesapp

import android.view.accessibility.AccessibilityWindowInfo
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.example.notesapp.auth.InitialAccountRule
import dagger.hilt.android.testing.HiltAndroidRule
import org.junit.Rule

private const val WAIT_MILLIS = 10_000L
private const val SETTLE_MILLIS = 1_000L

/** Opens the search and item-sheet states in the shipping activity, for their captures and their layout checks. */
@OptIn(ExperimentalTestApi::class)
open class SheetKeyboardScreens {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val initialAccount = InitialAccountRule(hiltRule)

    @get:Rule(order = 2)
    val notes = NotesFixtureRule()

    @get:Rule(order = 3)
    val compose = createAndroidComposeRule<MainActivity>()

    protected fun openHomeSearch() {
        click("home_search_field")
        compose.onNodeWithTag("home_search_field").performTextInput("plan")
        settle(keyboard = true)
    }

    protected fun openFoldersSearch() {
        click("sample_tab_folders")
        click("folders_search_field")
        compose.onNodeWithTag("folders_search_field").performTextInput("plan")
        settle(keyboard = true)
    }

    protected fun openAddName() {
        click("sample_tab_folders")
        click("folders_tree_add_work")
        click("folders_add_new_note")
        compose.onNodeWithTag("folders_add_name_field").performTextInput("Packing list")
        settle(keyboard = true)
    }

    /** The rename or description sheet of the Work folder, with the keyboard it opens with or closed again. */
    protected fun openSheet(action: String, field: String, keyboard: Boolean) {
        click("sample_tab_folders")
        click("folders_tree_more_work")
        click(action)
        compose.waitUntilAtLeastOneExists(hasTestTag(field), WAIT_MILLIS)
        compose.waitUntil(WAIT_MILLIS) { keyboardShown() }
        if (!keyboard) {
            Espresso.closeSoftKeyboard()
            compose.waitUntil(WAIT_MILLIS) { !keyboardShown() }
        }
        settle(keyboard)
    }

    /** Where the tagged element is on the screen, in dp, whichever window holds it. */
    protected fun onScreen(tag: String): Rect {
        val node = compose.onNodeWithTag(tag).fetchSemanticsNode()
        val window = IntArray(2)
        (node.root as ViewRootForTest).view.getLocationOnScreen(window)
        val density = compose.activity.resources.displayMetrics.density
        val bounds = node.boundsInWindow.translate(window[0].toFloat(), window[1].toFloat())
        return Rect(bounds.left / density, bounds.top / density, bounds.right / density, bounds.bottom / density)
    }

    /** The top of the keyboard, in dp, as the window that holds [tag] is told by its insets. */
    protected fun keyboardTop(tag: String): Float {
        val view = (compose.onNodeWithTag(tag).fetchSemanticsNode().root as ViewRootForTest).view
        var inset = 0
        compose.runOnUiThread {
            inset = ViewCompat.getRootWindowInsets(view)?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
        }
        check(inset > 0) { "No keyboard inset reached the window of $tag" }
        val screen = compose.activity.windowManager.maximumWindowMetrics.bounds.height()
        return (screen - inset) / compose.activity.resources.displayMetrics.density
    }

    protected fun screenWidth(): Float = compose.activity.resources.configuration.screenWidthDp.toFloat()

    private fun click(tag: String) {
        compose.waitUntilAtLeastOneExists(hasTestTag(tag), WAIT_MILLIS)
        compose.onNodeWithTag(tag).performClick()
    }

    private fun settle(keyboard: Boolean) {
        if (keyboard) compose.waitUntil(WAIT_MILLIS) { keyboardShown() }
        compose.waitForIdle()
        // The keyboard and the sheet animate outside Compose's clock.
        Thread.sleep(SETTLE_MILLIS)
    }

    // A sheet has its own window, so the keyboard is read from whichever window holds the focus.
    protected fun keyboardShown(): Boolean = InstrumentationRegistry.getInstrumentation().uiAutomation.windows
        .any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD } || activityKeyboardShown()

    private fun activityKeyboardShown(): Boolean {
        var shown = false
        compose.runOnUiThread {
            shown = ViewCompat.getRootWindowInsets(compose.activity.window.decorView)
                ?.isVisible(WindowInsetsCompat.Type.ime()) == true
        }
        return shown
    }
}
