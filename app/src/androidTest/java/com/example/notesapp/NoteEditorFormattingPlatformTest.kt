package com.example.notesapp

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.text.SpannableString
import android.text.style.StyleSpan
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.waitUntilDoesNotExist
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.example.notesapp.auth.Auth0Scenarios
import com.example.notesapp.auth.InitialAccount
import com.example.notesapp.auth.InitialAccountRule
import com.example.notesapp.auth.SessionStorage
import com.example.notesapp.auth.case
import com.example.notesapp.data.notes.formula.NativeFormulaValidator
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private const val TALL_PREVIEW_SWIPES = 6
private const val WAIT_MILLIS = 10_000L
private const val HOME_ADD = "home_floating_add"
private const val HOME_NOTE = "notes_title_card"
private const val BODY = "editor_body"
private const val BACK = "editor_back"
private const val FORMAT = "editor_tool_format"
private const val BOLD = "editor_format_bold"
private const val BOLD_WEIGHT = 700
private const val RAIL_GAP_DP = 6f
private const val ROW_GAP_DP = 8f
private const val ROUNDING_PX = 3f
private const val SHEET_KEYBOARD_GAP_DP = 16f
private const val OVERLAPPING_RENDERS = 12
private const val TALL_FORMULA = "\\begin{matrix}a\\\\b\\\\c\\\\d\\\\e\\end{matrix}"

// TC-US-2-PLATFORM: the shipped MainActivity on the real emulator (API 34) with its real soft keyboard, input
// connection, selection handling, clipboard and encrypted draft store. The IME's own path is driven through the
// body field's InputConnection (setComposingText, commitText), which is the call sequence a keyboard makes.
@HiltAndroidTest
@OptIn(ExperimentalTestApi::class)
class NoteEditorFormattingPlatformTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val initialAccount = InitialAccountRule(hiltRule)

    @get:Rule(order = 2)
    val notes = NotesFixtureRule()

    @get:Rule(order = 3)
    val compose = createAndroidComposeRule<MainActivity>()

    // state:UI-21 state:UI-22 state:UI-23 note-editor#AC-030 note-editor#AC-058 note-editor#AC-060
    // note-editor#AC-061 intent#SC-010
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun theFormatRowStaysAboveTheOpenKeyboardAndKeepsFocusAndSelectionThroughEveryControl() {
        // Shared scenario: notes-authenticated-titles.json (fixture base)
        openNewEditor()
        compose.onNodeWithTag(BODY).performTextInput("Roadmap item")
        compose.onNodeWithTag(BODY).performClick()
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        compose.onNodeWithTag(BODY).performTextInputSelection(TextRange(0, 7))
        compose.waitUntil(WAIT_MILLIS) { gapAbove("editor_tool_add") in 0f..(RAIL_GAP_DP * density() + ROUNDING_PX) }

        compose.onNodeWithTag(FORMAT).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(BOLD), WAIT_MILLIS)
        assertTrue(imeVisible())
        compose.waitUntil(WAIT_MILLIS) { gapAbove(BOLD) in 0f..(ROW_GAP_DP * density() + ROUNDING_PX) }
        assertEquals(TextRange(0, 7), selection())
        compose.onNodeWithTag(BODY).assertIsFocused()

        compose.onNodeWithTag(BOLD).performClick()
        compose.waitForIdle()
        assertTrue(drawnSpans().any { it.start == 0 && it.end == 7 && it.item.fontWeight?.weight == BOLD_WEIGHT })
        assertEquals("active", stateOf(BOLD))
        assertTrue(imeVisible())
        assertEquals(TextRange(0, 7), selection())
        compose.onNodeWithTag(BODY).assertIsFocused()

        compose.onNodeWithTag("editor_format_collapse").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_tool_add"), WAIT_MILLIS)
        assertTrue(imeVisible())
        assertEquals(TextRange(0, 7), selection())
        compose.onNodeWithTag(BODY).assertIsFocused()
        compose.onNodeWithTag("editor_tool_add").assertIsDisplayed()
    }

    // keyboard-open:formula_source
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun formulaSourceAndActionsStayAboveTheRealKeyboard() {
        openNewEditor()
        compose.onNodeWithTag(FORMAT).performClick()
        compose.onNodeWithTag("editor_format_formula").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("formula_source"), WAIT_MILLIS)

        compose.onNodeWithTag("formula_source").performClick()
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        val root = compose.activity.window.decorView
        compose.waitUntil(WAIT_MILLIS) {
            val insets = ViewCompat.getRootWindowInsets(root)
            if (insets?.isVisible(WindowInsetsCompat.Type.ime()) != true) {
                false
            } else {
                val keyboardTop = root.height - insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
                listOf("formula_source", "formula_cancel", "formula_confirm").all { tag ->
                    compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow.bottom <= keyboardTop + ROUNDING_PX
                }
            }
        }
        val imeInsets = ViewCompat.getRootWindowInsets(root)
        assertTrue(imeInsets?.isVisible(WindowInsetsCompat.Type.ime()) == true)
        val keyboardTop = root.height - imeInsets!!.getInsets(WindowInsetsCompat.Type.ime()).bottom

        for (tag in listOf("formula_source", "formula_cancel", "formula_confirm")) {
            compose.onNodeWithTag(tag).assertIsDisplayed()
            val bottom = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow.bottom
            assertTrue(
                "$tag overlaps the real keyboard: controlBottom=$bottom, keyboardTop=$keyboardTop",
                bottom <= keyboardTop + ROUNDING_PX
            )
        }
        val gap = keyboardTop - compose.onNodeWithTag("formula_confirm").fetchSemanticsNode().boundsInWindow.bottom
        assertTrue(
            "Too much space between the sheet buttons and the keyboard: ${gap / density()}dp",
            gap <= SHEET_KEYBOARD_GAP_DP * density() + ROUNDING_PX
        )
    }

    // keyboard-dismiss:formula_source
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun dismissingFormulaKeyboardKeepsTheEditableSheetAndSource() {
        openNewEditor()
        compose.onNodeWithTag(FORMAT).performClick()
        compose.onNodeWithTag("editor_format_formula").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("formula_source"), WAIT_MILLIS)
        compose.onNodeWithTag("formula_source").performClick().performTextInput("x^2")
        compose.waitUntil(WAIT_MILLIS) {
            compose.onNodeWithTag("formula_confirm").fetchSemanticsNode().config
                .getOrNull(SemanticsProperties.Disabled) == null
        }
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }

        Espresso.closeSoftKeyboard()

        compose.waitUntil(WAIT_MILLIS) { !imeVisible() }
        val root = compose.activity.window.decorView
        val dismissedInsets = ViewCompat.getRootWindowInsets(root)
        assertTrue(dismissedInsets?.isVisible(WindowInsetsCompat.Type.ime()) == false)
        assertEquals(0, dismissedInsets?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0)
        val sourceBounds = compose.onNodeWithTag("formula_source").fetchSemanticsNode().boundsInWindow
        assertTrue("The source field lost its layout after keyboard dismissal", sourceBounds.height > 0f)
        assertTrue(compose.onAllNodes(hasTestTag("formula_sheet")).fetchSemanticsNodes().isNotEmpty())
        assertEquals(
            "x^2",
            compose.onNodeWithTag("formula_source").fetchSemanticsNode().config
                .getOrNull(SemanticsProperties.EditableText)?.text
        )
        compose.onNodeWithTag("formula_source").assertIsDisplayed()
        compose.onNodeWithTag("formula_cancel").assertIsDisplayed()
        compose.onNodeWithTag("formula_confirm").assertIsDisplayed()
    }

    // note-editor#AC-115
    /** With no keyboard the sheet's actions sit just above the real navigation bar, never under it. */
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun formulaActionsSitJustAboveTheNavigationBarWithoutAKeyboard() {
        openNewEditor()
        compose.onNodeWithTag(FORMAT).performClick()
        compose.onNodeWithTag("editor_format_formula").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("formula_confirm"), WAIT_MILLIS)
        compose.waitForIdle()

        val root = compose.activity.window.decorView
        val rootOrigin = IntArray(2).also(root::getLocationOnScreen)
        val navigationBar = ViewCompat.getRootWindowInsets(root)!!
            .getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
        val confirm = compose.onNodeWithTag("formula_confirm").fetchSemanticsNode()
        // The sheet is its own window, so its bounds are moved into screen coordinates.
        val sheetOrigin = IntArray(2).also { (confirm.root as ViewRootForTest).view.getLocationOnScreen(it) }
        val gap = rootOrigin[1] + root.height - navigationBar - (sheetOrigin[1] + confirm.boundsInRoot.bottom)

        assertTrue("The navigation bar covers Insert: ${gap / density()}dp", gap >= -ROUNDING_PX)
        assertTrue(
            "Too much space between the sheet buttons and the navigation bar: ${gap / density()}dp",
            gap <= SHEET_KEYBOARD_GAP_DP * density() + ROUNDING_PX
        )
    }

    // note-editor#AC-114 note-editor#AC-115
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun formulaSheetKeepsInvalidInputAndCancelPreservesTheNote() {
        openNewEditor()
        compose.onNodeWithTag(BODY).performTextInput("Roadmap item")
        compose.onNodeWithTag(BODY).performTextInputSelection(TextRange(0, 7))
        compose.onNodeWithTag(FORMAT).performClick()
        compose.onNodeWithTag("editor_format_formula").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("formula_source"), WAIT_MILLIS)
        compose.onNodeWithTag("formula_confirm").assertIsNotEnabled()
        compose.onNodeWithTag("formula_source").performClick().performTextInput("\\frac{")
        compose.waitUntilAtLeastOneExists(hasTestTag("formula_error"), WAIT_MILLIS)
        compose.onNodeWithTag("formula_error").assertIsDisplayed()
        compose.onNodeWithTag("formula_confirm").assertIsNotEnabled()
        compose.onNodeWithTag("formula_source").performTextClearance()
        compose.onNodeWithTag("formula_source").performTextInput("x^2")
        compose.waitUntil(WAIT_MILLIS) {
            compose.onNodeWithTag("formula_confirm").fetchSemanticsNode().config
                .getOrNull(SemanticsProperties.Disabled) == null
        }
        compose.onNodeWithTag("formula_source").assertIsDisplayed()
        compose.onNodeWithTag("formula_cancel").assertIsDisplayed()
        compose.onNodeWithTag("formula_confirm").assertIsDisplayed()
        compose.onNodeWithTag("formula_cancel").performClick()
        compose.waitUntil(WAIT_MILLIS) { !compose.onAllNodes(hasTestTag("formula_sheet")).fetchSemanticsNodes().any() }
        assertEquals("Roadmap item", bodyText())
        assertEquals(TextRange(0, 7), selection())
    }

    // note-editor#AC-005 note-editor#AC-115 note-editor#AC-116
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun insertedFormulaCanBeUndoneFromTheProductionEditor() {
        openNewEditor()
        compose.onNodeWithTag(BODY).performTextInput("Roadmap item")
        compose.onNodeWithTag(BODY).performTextInputSelection(TextRange(0, 7))
        compose.onNodeWithTag(FORMAT).performClick()
        compose.onNodeWithTag("editor_format_formula").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("formula_source"), WAIT_MILLIS)
        compose.onNodeWithTag("formula_source").performClick().performTextInput("x^2")
        compose.waitUntil(WAIT_MILLIS) {
            compose.onNodeWithTag("formula_confirm").fetchSemanticsNode().config
                .getOrNull(SemanticsProperties.Disabled) == null
        }
        compose.onNodeWithTag("formula_confirm").performClick()
        compose.waitUntil(WAIT_MILLIS) { !compose.onAllNodes(hasTestTag("formula_sheet")).fetchSemanticsNodes().any() }
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_formula_rendered"), WAIT_MILLIS)
        compose.onNodeWithTag("editor_format_collapse").performClick()
        compose.onNodeWithTag("editor_tool_undo").performClick()
        assertEquals("Roadmap item", bodyText())
    }

    // note-editor#AC-005 note-editor#AC-117 intent#SC-001
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun nativeRendererProducesBoundedNonEmptyFormulaImages() = runBlocking {
        val square = NativeFormulaValidator.render("x^2", 28f) ?: error("x^2 failed to render")
        val fraction = NativeFormulaValidator.render("\\frac{a}{b}", 28f) ?: error("fraction failed to render")
        assertTrue(square.widthPx > 0 && square.heightPx > 0)
        assertTrue("Fraction bounds: ${fraction.widthPx}x${fraction.heightPx}", fraction.heightPx > square.heightPx)
        val tile = square.tiles.first()
        val bitmap = BitmapFactory.decodeByteArray(tile.png, 0, tile.png.size)
        assertEquals(tile.widthPx, bitmap.width)
        assertEquals(square.heightPx, bitmap.height)
        assertTrue(
            "The native formula bitmap must contain ink",
            (0 until bitmap.height).any { y ->
                (0 until bitmap.width).any { x -> bitmap.getPixel(x, y) ushr 24 != 0 }
            }
        )
    }

    // note-editor#AC-117: the image is upright, checked on letters whose widest stroke is at one known end.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun nativeRendererDrawsFormulasUpright() = runBlocking {
        assertTrue("The base of L must be in the lower part", widestInkRow("L") > 0.6f)
        assertTrue("The bar of T must be in the upper part", widestInkRow("T") < 0.4f)
    }

    // note-editor#AC-117: the largest system text size on the densest screens asks for about 112 px.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun formulasRenderAtTheLargestTextSizeOnDenseScreens() = runBlocking {
        NativeFormulaValidator.initialize(InstrumentationRegistry.getInstrumentation().targetContext)

        assertNotNull(NativeFormulaValidator.render("x^2", 112f))
    }

    // note-editor#AC-117: the native renderer is not thread safe; overlapping requests must not crash the app.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun overlappingRendersOfLongFormulasAllComplete() = runBlocking {
        val images = (0 until OVERLAPPING_RENDERS).map { index ->
            async(Dispatchers.Default) { NativeFormulaValidator.render("x^{$index}+" + "a+".repeat(700), 48f) }
        }.awaitAll()

        assertEquals(OVERLAPPING_RENDERS, images.filterNotNull().size)
    }

    // The height, from 0 at the top to 1 at the bottom, of the image row with the most ink.
    private suspend fun widestInkRow(source: String): Float {
        val image = NativeFormulaValidator.render(source, 96f) ?: error("$source failed to render")
        val tile = image.tiles.first()
        val bitmap = BitmapFactory.decodeByteArray(tile.png, 0, tile.png.size)
        val widest = (0 until bitmap.height).maxBy { y ->
            (0 until bitmap.width).count { x -> bitmap.getPixel(x, y) ushr 24 > 127 }
        }
        return widest.toFloat() / bitmap.height
    }

    // note-editor#AC-117 note-editor#AC-005: a tall formula keeps the text beside and below it clear.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun aMatrixKeepsTheTextBesideAndBelowItClear() {
        openNewEditor()
        compose.onNodeWithTag(FORMAT).performClick()
        compose.onNodeWithTag("editor_format_formula").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("formula_source"), WAIT_MILLIS)
        compose.onNodeWithTag("formula_source").performClick().performTextInput(TALL_FORMULA)
        compose.waitUntil(WAIT_MILLIS) {
            compose.onNodeWithTag("formula_confirm").fetchSemanticsNode().config
                .getOrNull(SemanticsProperties.Disabled) == null
        }
        compose.onNodeWithTag("formula_confirm").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_formula_rendered"), WAIT_MILLIS)
        compose.onNodeWithTag(BODY).performTextInput("Z\nY")
        compose.waitForIdle()

        val layouts = mutableListOf<TextLayoutResult>()
        val field = compose.onNodeWithTag(BODY)
        field.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        val origin = field.fetchSemanticsNode().boundsInRoot
        val shown = layout.layoutInput.text.text
        val formula = compose.onNodeWithTag("editor_formula_rendered").fetchSemanticsNode().boundsInRoot
        val textStart = origin.left + layout.getBoundingBox(shown.indexOf('Z')).left
        val nextLine = origin.top + layout.getLineTop(layout.getLineForOffset(shown.indexOf('Y')))
        // The formula's box also holds the 6 dp scroll indicator below the image.
        val imageBottom = formula.bottom - with(compose.density) { 6.dp.toPx() }

        assertEquals("the text after the formula", formula.right, textStart, ROUNDING_PX)
        assertTrue("the formula ends at $imageBottom, the next line at $nextLine", imageBottom <= nextLine + 1f)
        val line = layout.getLineForOffset(shown.indexOf('Z'))
        val lineHeight = layout.getLineBottom(line) - layout.getLineTop(line)
        assertEquals("no blank space around the formula", imageBottom - formula.top, lineHeight, ROUNDING_PX * 2)

        // Deleting just after the formula removes the whole of it, and undo brings it back.
        compose.onNodeWithTag(BODY).performTextInputSelection(TextRange(1))
        compose.onNodeWithTag(BODY).performKeyInput { pressKey(Key.Backspace) }
        compose.waitUntilDoesNotExist(hasTestTag("editor_formula_rendered"), WAIT_MILLIS)
        compose.onNodeWithTag("editor_format_collapse").performClick()
        compose.onNodeWithTag("editor_tool_undo").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_formula_rendered"), WAIT_MILLIS)
    }

    // note-editor#AC-118 note-editor#AC-005 intent#SC-001
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun wideFormulaScrollsWithinTheNoteAndStillOpensItsCompleteSource() = runBlocking {
        val source = buildString {
            repeat(60) { append("x+") }
            append("x")
        }
        val wideImage = NativeFormulaValidator.render(source, 40f) ?: error("Wide formula failed native rendering")
        assertTrue("Expected multiple bounded scroll tiles", wideImage.tiles.size > 1)
        openNewEditor()
        compose.onNodeWithTag(FORMAT).performClick()
        compose.onNodeWithTag("editor_format_formula").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("formula_source"), WAIT_MILLIS)
        compose.onNodeWithTag("formula_source").performClick().performTextInput(source)
        compose.waitUntil(WAIT_MILLIS) {
            compose.onNodeWithTag("formula_confirm").fetchSemanticsNode().config
                .getOrNull(SemanticsProperties.Disabled) == null
        }
        compose.onNodeWithTag("formula_confirm").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_formula_rendered"), WAIT_MILLIS)
        val formula = compose.onNodeWithTag("editor_formula_rendered")
        val field = compose.onNodeWithTag(BODY)
        compose.onNodeWithTag("editor_formula_scroll_indicator", useUnmergedTree = true).assertExists()
        assertTrue(formula.fetchSemanticsNode().boundsInRoot.width <= field.fetchSemanticsNode().boundsInRoot.width)
        val scroller = compose.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange) and
                hasAnyAncestor(hasTestTag("editor_formula_rendered")),
            useUnmergedTree = true
        )
        fun scroll() = scroller.fetchSemanticsNode().config[SemanticsProperties.HorizontalScrollAxisRange]
        assertEquals(0f, scroll().value())
        formula.performTouchInput { swipeLeft() }
        compose.waitForIdle()
        assertTrue("The swipe did not move the formula", scroll().value() > 0f)
        val end = scroll().maxValue()
        scroller.performSemanticsAction(SemanticsActions.ScrollBy) { it(end, 0f) }
        compose.waitForIdle()
        assertEquals("The end of the formula is not reachable", scroll().maxValue(), scroll().value(), 1f)
        formula.performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("formula_source"), WAIT_MILLIS)
        val actualSource = compose.onNodeWithTag("formula_source").fetchSemanticsNode().config
            .getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()
        assertEquals(source, actualSource)
    }

    // note-editor#AC-049 note-editor#AC-002 intent#SC-010
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun composingTextFromTheInputMethodLosesNothingAndTakesTheMarksChosenForTyping() {
        // Shared scenario: notes-authenticated-titles.json (fixture base)
        openNewEditor()
        compose.onNodeWithTag(BODY).performClick()
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        compose.onNodeWithTag(FORMAT).performClick()
        compose.onNodeWithTag(BOLD).performClick()
        compose.waitForIdle()

        val connection = inputConnection()
        onUi {
            connection.setComposingText("n", 1)
            connection.setComposingText("ni", 1)
            connection.setComposingText("你", 1)
            connection.finishComposingText()
        }
        compose.waitForIdle()
        onUi { connection.commitText(" plain", 1) }
        compose.waitForIdle()

        assertEquals("你 plain", bodyText())
        assertTrue(drawnSpans().any { it.start == 0 && it.end >= 1 && it.item.fontWeight?.weight == BOLD_WEIGHT })
        assertTrue(imeVisible())
    }

    // note-editor#AC-005 repro:fix-editor-unfinished-word
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun aFormulaInsertedWhileAWordIsUnfinishedComesAfterTheWord() {
        // Shared scenario: notes-authenticated-titles.json (fixture base)
        openNewEditor()
        compose.onNodeWithTag(BODY).performClick()
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        compose.onNodeWithTag(FORMAT).performClick()
        val connection = inputConnection()
        onUi { connection.setComposingText("word", 1) }
        compose.waitForIdle()

        compose.onNodeWithTag("editor_format_formula").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("formula_source"), WAIT_MILLIS)
        compose.onNodeWithTag("formula_source").performClick().performTextInput("x^2")
        compose.waitUntil(WAIT_MILLIS) {
            compose.onNodeWithTag("formula_confirm").fetchSemanticsNode().config
                .getOrNull(SemanticsProperties.Disabled) == null
        }
        compose.onNodeWithTag("formula_confirm").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_formula_rendered"), WAIT_MILLIS)

        // The formula is drawn as room after the text, so the word has to open the body.
        assertTrue(bodyText(), bodyText().startsWith("word") && bodyText().length > "word".length)
    }

    // note-editor#AC-122
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun aMatrixIsDrawnInTheNoteAfterItIsInserted() {
        // Shared scenario: notes-authenticated-titles.json (fixture base)
        openNewEditor()
        compose.onNodeWithTag(FORMAT).performClick()
        compose.onNodeWithTag("editor_format_formula").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("formula_source"), WAIT_MILLIS)
        compose.onNodeWithTag("formula_source").performClick()
            .performTextInput("\\begin{bmatrix}\\frac{a}{b}\\\\\\int_{0}^{1}x\\end{bmatrix}")
        compose.waitUntil(WAIT_MILLIS) {
            compose.onNodeWithTag("formula_confirm").fetchSemanticsNode().config
                .getOrNull(SemanticsProperties.Disabled) == null
        }
        compose.onNodeWithTag("formula_confirm").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_formula_rendered"), WAIT_MILLIS)

        // Two stacked rows stand well above a line of text.
        val height = compose.onNodeWithTag("editor_formula_rendered").fetchSemanticsNode().boundsInRoot.height
        assertTrue("height $height", height > 40 * compose.density.density)
    }

    // note-editor#AC-120
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun aTallMatrixPreviewScrollsInsideTheSheetAboveTheKeyboard() {
        // Shared scenario: notes-authenticated-titles.json (fixture base)
        openNewEditor()
        compose.onNodeWithTag(FORMAT).performClick()
        compose.onNodeWithTag("editor_format_formula").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("formula_source"), WAIT_MILLIS)
        val rows = List(14) { "\\frac{a}{b}" }.joinToString("\\\\")
        compose.onNodeWithTag("formula_source").performClick()
            .performTextInput("\\begin{pmatrix}$rows\\end{pmatrix}")
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        compose.waitUntilAtLeastOneExists(hasTestTag("formula_preview_image"), WAIT_MILLIS)
        val preview = compose.onNodeWithTag("formula_preview_image")
        val confirm = compose.onNodeWithTag("formula_confirm")
        fun previewEnd() = preview.fetchSemanticsNode().run { positionInRoot.y + size.height }
        fun buttonsTop() = confirm.fetchSemanticsNode().positionInRoot.y
        assertTrue("The matrix is not taller than the sheet", previewEnd() > buttonsTop())

        repeat(TALL_PREVIEW_SWIPES) {
            if (previewEnd() > buttonsTop()) {
                compose.onNodeWithText("Preview").performTouchInput {
                    swipe(center, center - Offset(0f, 200.dp.toPx()))
                }
                compose.waitForIdle()
            }
        }
        assertTrue("The preview end is not reachable", previewEnd() <= buttonsTop())
        compose.onNodeWithTag("formula_cancel").assertIsDisplayed()
        confirm.assertIsDisplayed()
        var room = 0
        onUi {
            val window = compose.activity.window.decorView
            val insets = checkNotNull(ViewCompat.getRootWindowInsets(window))
            room = window.height - insets.getInsets(WindowInsetsCompat.Type.ime()).bottom -
                insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
        }
        // The sheet ends on the keyboard, so this height is what keeps its top below the status bar.
        val height = compose.onNodeWithTag("formula_sheet").fetchSemanticsNode().size.height
        assertTrue("sheet height $height, room $room", height <= room + 1)
    }

    // note-editor#AC-009 note-editor#AC-052 repro:fix-editor-unfinished-word
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun undoWhileAWordIsUnfinishedRemovesItAndRedoBringsItBack() {
        // Shared scenario: notes-authenticated-titles.json (fixture base)
        openNewEditor()
        compose.onNodeWithTag(BODY).performClick()
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        val connection = inputConnection()
        onUi { connection.commitText("first ", 1) }
        compose.waitForIdle()
        // Moving the cursor away and back keeps the next word an undo step of its own.
        onUi { connection.setSelection(0, 0) }
        compose.waitForIdle()
        onUi { connection.setSelection(6, 6) }
        compose.waitForIdle()
        onUi { connection.setComposingText("word", 1) }
        compose.waitForIdle()

        compose.onNodeWithTag("editor_tool_undo").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals("first ", bodyText())

        compose.onNodeWithTag("editor_tool_redo").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals("first word", bodyText())
    }

    // note-editor#AC-049 intent#SC-010
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun styledTextOnTheClipboardIsPastedAsPlainText() {
        // Shared scenario: notes-authenticated-titles.json (fixture base)
        openNewEditor()
        compose.onNodeWithTag(BODY).performClick()
        compose.waitUntil(WAIT_MILLIS) { imeVisible() }
        val styled = SpannableString("pasted bold").apply { setSpan(StyleSpan(Typeface.BOLD), 0, 6, 0) }
        onUi { clipboard().setPrimaryClip(ClipData.newPlainText("styled", styled)) }

        compose.onNodeWithTag(BODY).performSemanticsAction(SemanticsActions.PasteText)
        compose.waitForIdle()

        assertEquals("pasted bold", bodyText())
        // The keyboard may underline the word it composes (an unspecified-colour decoration of the composing range); a
        // mark would be bold, italic or monospace here.
        val marks = drawnSpans().filter {
            it.item.fontWeight != null || it.item.fontStyle != null || it.item.fontFamily != null
        }
        assertTrue("Pasted styling must be dropped: $marks", marks.isEmpty())
    }

    // note-editor#AC-060 intent#SC-010
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun aLongPressSelectsAWordWithItsHandlesAndTheFormatRowKeepsThatSelection() {
        // Shared scenario: notes-authenticated-titles.json (fixture base)
        openNewEditor()
        compose.onNodeWithTag(BODY).performTextInput("Roadmap item")
        compose.onNodeWithTag(BODY).performTouchInput { longClick(Offset(40f, 20f)) }
        compose.waitUntil(WAIT_MILLIS) { !selection().collapsed }
        val picked = selection()
        compose.onNodeWithTag(FORMAT).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(BOLD), WAIT_MILLIS)

        compose.onNodeWithTag(BOLD).performClick()
        compose.waitForIdle()

        assertEquals(picked, selection())
        assertTrue(drawnSpans().any { it.start == picked.min && it.end == picked.max })
        assertTrue(imeVisible())
    }

    // note-editor#AC-111 note-editor#AC-074 intent#SC-008
    // Leaving the editor and reopening formula content through the real encrypted draft store.
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("titlesLoaded")
    fun aFormattedUnsavedDraftSurvivesLeavingAndReopeningThroughTheRealKeystore() {
        // Shared scenario: notes-authenticated-titles.json (fixture base)
        openNewEditor()
        compose.onNodeWithTag(BODY).performTextInput("Draft formatted text")
        compose.onNodeWithTag(BODY).performTextInputSelection(TextRange(0, 5))
        compose.onNodeWithTag(FORMAT).performClick()
        compose.onNodeWithTag(BOLD).performClick()
        compose.onNodeWithTag(BODY).performTextInputSelection(TextRange("Draft formatted text".length))
        compose.onNodeWithTag("editor_format_formula").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("formula_source"), WAIT_MILLIS)
        compose.onNodeWithTag("formula_source").performClick().performTextInput("x^2")
        compose.waitUntil(WAIT_MILLIS) {
            compose.onNodeWithTag("formula_confirm").fetchSemanticsNode().config
                .getOrNull(SemanticsProperties.Disabled) == null
        }
        compose.onNodeWithTag("formula_confirm").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_formula_rendered"), WAIT_MILLIS)
        compose.waitUntilAtLeastOneExists(hasText("Pending sync"), WAIT_MILLIS)
        compose.onNodeWithTag(BACK).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)

        compose.onNodeWithText("Draft formatted text", substring = true).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(BODY), WAIT_MILLIS)

        assertTrue(bodyText().startsWith("Draft formatted text"))
        assertTrue(drawnSpans().any { it.start == 0 && it.end == 5 && it.item.fontWeight?.weight == BOLD_WEIGHT })
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_formula_rendered"), WAIT_MILLIS)
        compose.onNodeWithTag("editor_formula_rendered").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("formula_source"), WAIT_MILLIS)
        val restoredSource = compose.onNodeWithTag("formula_source").fetchSemanticsNode().config
            .getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()
        assertEquals("x^2", restoredSource)
        compose.onNodeWithTag("formula_cancel").performClick()
        assertTrue(notes.createBodies().isEmpty())
    }

    // note-editor#AC-067 note-editor#AC-110 intent#SC-005 (formatted formula content saved and reopened)
    @Test
    @InitialAccount(grant = "authorizationCodeGrant", storage = SessionStorage.DEVICE)
    @NotesScenario("note-editor-document", outcomes = ["saved"])
    fun aFormattedNoteIsSavedWithItsMarksAndReopensWithTheSameTextAndMarks() {
        // Shared scenario: notes-authenticated-titles.json, note-editor-sync-save.json (fixture base)
        Auth0Scenarios.load("notes-authenticated-titles.json").case("titlesLoaded")
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.onNodeWithText("Groceries").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(BODY), WAIT_MILLIS)
        compose.waitUntil(WAIT_MILLIS) { bodyText().startsWith("First") }
        compose.onNodeWithTag(BODY).performClick()
        compose.onNodeWithTag(BODY).performTextInputSelection(TextRange(0, 5))
        compose.onNodeWithTag(FORMAT).performClick()
        compose.onNodeWithTag(BOLD).performClick()
        compose.onNodeWithTag(BODY).performTextInputSelection(TextRange(bodyText().length))
        compose.onNodeWithTag("editor_format_formula").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("formula_source"), WAIT_MILLIS)
        compose.onNodeWithTag("formula_source").performClick().performTextInput("x^2")
        compose.waitUntil(WAIT_MILLIS) {
            compose.onNodeWithTag("formula_confirm").fetchSemanticsNode().config
                .getOrNull(SemanticsProperties.Disabled) == null
        }
        compose.onNodeWithTag("formula_confirm").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_formula_rendered"), WAIT_MILLIS)
        compose.waitUntil(WAIT_MILLIS) {
            notes.changes().any { (_, body) ->
                JSONObject(body).getString("content").contains("\"source\":\"x^2\"")
            }
        }
        val savedContent = JSONObject(notes.changes().last().second).getString("content")
        assertTrue(savedContent, savedContent.contains("\"bold\""))
        assertTrue(savedContent, savedContent.contains("\"source\":\"x^2\""))

        compose.onNodeWithTag(BACK).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.onNodeWithText("Groceries").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(BODY), WAIT_MILLIS)
        compose.waitUntil(WAIT_MILLIS) { bodyText().startsWith("First") }

        assertTrue(bodyText(), bodyText().startsWith("First\nSecond"))
        compose.waitUntilAtLeastOneExists(hasTestTag("editor_formula_rendered"), WAIT_MILLIS)
        compose.onNodeWithTag("editor_formula_rendered").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("formula_source"), WAIT_MILLIS)
        val restoredSource = compose.onNodeWithTag("formula_source").fetchSemanticsNode().config
            .getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()
        assertEquals("x^2", restoredSource)
        compose.onNodeWithTag("formula_cancel").performClick()
        assertTrue(drawnSpans().any { it.start == 0 && it.end == 5 && it.item.fontWeight?.weight == BOLD_WEIGHT })
    }

    private fun openNewEditor() {
        Auth0Scenarios.load("notes-authenticated-titles.json").case("titlesLoaded")
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_NOTE), WAIT_MILLIS)
        compose.waitUntilAtLeastOneExists(hasTestTag(HOME_ADD), WAIT_MILLIS)
        compose.onNodeWithTag(HOME_ADD).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag(BODY), WAIT_MILLIS)
    }

    private fun onUi(block: () -> Unit) = compose.runOnUiThread(block)

    private fun inputConnection(): InputConnection {
        var connection: InputConnection? = null
        onUi { connection = compose.activity.currentFocus?.onCreateInputConnection(EditorInfo()) }
        return checkNotNull(connection) { "The focused view offered no input connection" }
    }

    private fun clipboard(): ClipboardManager = InstrumentationRegistry.getInstrumentation().targetContext
        .getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    private fun density(): Float =
        InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density

    private fun selection(): TextRange =
        compose.onNodeWithTag(BODY).fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]

    private fun bodyText(): String =
        compose.onNodeWithTag(BODY).fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    private fun stateOf(tag: String): String? =
        compose.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)

    private fun drawnSpans(): List<AnnotatedString.Range<SpanStyle>> {
        val layouts = mutableListOf<TextLayoutResult>()
        val node = compose.onNodeWithTag(BODY).fetchSemanticsNode()
        assertTrue(node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts))
        return layouts.single().layoutInput.text.spanStyles
    }

    private fun gapAbove(tag: String): Float =
        keyboardTop() - compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow.bottom

    private fun imeVisible(): Boolean {
        var visible = false
        onUi {
            visible = ViewCompat.getRootWindowInsets(compose.activity.window.decorView)
                ?.isVisible(WindowInsetsCompat.Type.ime()) == true
        }
        return visible
    }

    private fun keyboardTop(): Float {
        var top = Float.MAX_VALUE
        onUi {
            val root = compose.activity.window.decorView
            val insets = ViewCompat.getRootWindowInsets(root)
            if (insets?.isVisible(WindowInsetsCompat.Type.ime()) == true) {
                top = root.height - insets.getInsets(WindowInsetsCompat.Type.ime()).bottom.toFloat()
            }
        }
        return top
    }
}
