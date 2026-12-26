package com.example.notesapp

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import com.example.notesapp.domain.notes.editor.richtext.FormulaElement
import com.example.notesapp.domain.notes.editor.richtext.FormulaImage
import com.example.notesapp.domain.notes.editor.richtext.Mark
import com.example.notesapp.domain.notes.editor.richtext.MarkSet
import com.example.notesapp.domain.notes.editor.richtext.MarkSpan
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.ui.editor.screen.ConflictDraft
import com.example.notesapp.ui.editor.screen.EditorScreenContent
import com.example.notesapp.ui.editor.viewmodel.ConflictUi
import com.example.notesapp.ui.editor.viewmodel.ConflictView
import com.example.notesapp.ui.editor.viewmodel.EditorUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
class EditorFormulaPlacementTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    private fun body(vararg sources: String) = StyledText.of(
        sources.joinToString(separator = "", prefix = "A") { "\uFFFC " },
        emptyList(),
        sources.mapIndexed { index, source -> FormulaElement(1 + index * 2, source, "payload") }
    )

    private fun image(height: Int, baseline: Int) = FormulaImage(emptyList(), 16, height, baseline)

    // note-editor#AC-005 note-editor#AC-117 (UI-06)
    @Test
    fun aShortFormulaBesideATallOneStaysOnTheTextBaseline() {
        val images = mapOf("short" to image(16, 14), "tall" to image(48, 30))
        val state = EditorUiState(body = body("short", "tall"), loading = false)
        compose.setContent {
            EditorScreenContent(state, NO_OP.copy(formulaRender = { source, _ -> images[source] }))
        }
        compose.waitForIdle()

        val layouts = mutableListOf<TextLayoutResult>()
        val field = compose.onNodeWithTag("editor_body")
        field.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val textBaseline = field.fetchSemanticsNode().boundsInRoot.top + layouts.single().firstBaseline
        val formulas = compose.onAllNodesWithTag("editor_formula_rendered", useUnmergedTree = true)
            .fetchSemanticsNodes()

        assertEquals(2, formulas.size)
        formulas.zip(listOf(14, 30)).forEach { (node, baseline) ->
            assertEquals(textBaseline, node.boundsInRoot.top + baseline, 1f)
        }
    }

    // note-editor#AC-005 note-editor#AC-117 (UI-06): a matrix is tall, and its width is no multiple of a space.
    @Test
    fun tallFormulasKeepTheTextBesideAndBelowThemClear() = assertTallFormulasStayClear()

    // Android enlarges large text less than small text, so the line's size cannot be scaled in proportion.
    @Test
    fun tallFormulasStayClearAtLargerText() {
        RuntimeEnvironment.setFontScale(1.3f)
        assertTallFormulasStayClear()
    }

    @Test
    fun tallFormulasStayClearAtTheLargestText() {
        RuntimeEnvironment.setFontScale(2f)
        assertTallFormulasStayClear()
    }

    private fun assertTallFormulasStayClear() {
        val sizes = listOf(43 to 70, 37 to 220)
        val images = mapOf(
            "low" to FormulaImage(emptyList(), sizes[0].first, sizes[0].second, 50),
            "tall" to FormulaImage(emptyList(), sizes[1].first, sizes[1].second, 120)
        )
        val formulas = listOf(FormulaElement(1, "low", "payload"), FormulaElement(4, "tall", "payload"))
        val state = EditorUiState(body = StyledText.of("A\uFFFCZ \uFFFCW\nY", emptyList(), formulas), loading = false)
        compose.setContent {
            EditorScreenContent(state, NO_OP.copy(formulaRender = { source, _ -> images[source] }))
        }
        compose.waitForIdle()

        val layouts = mutableListOf<TextLayoutResult>()
        val field = compose.onNodeWithTag("editor_body")
        field.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        val origin = field.fetchSemanticsNode().boundsInRoot
        val shown = layout.layoutInput.text.text
        val drawn = compose.onAllNodesWithTag("editor_formula_rendered", useUnmergedTree = true).fetchSemanticsNodes()
        val nextLine = origin.top + layout.getLineTop(layout.getLineForOffset(shown.indexOf('Y')))

        assertEquals(2, drawn.size)
        // The line is as tall as the tall formula: no blank space above it.
        assertEquals(sizes[1].second.toFloat(), layout.getLineBottom(0) - layout.getLineTop(0), 2f)
        listOf('Z', 'W').forEachIndexed { index, following ->
            val formula = drawn[index].boundsInRoot
            val (width, height) = sizes[index]
            val textStart = origin.left + layout.getBoundingBox(shown.indexOf(following)).left
            assertEquals("text after formula $index", formula.left + width, textStart, 1f)
            assertTrue("formula $index ends below the next line", formula.top + height <= nextLine + 1f)
        }
    }

    // note-editor#AC-118 (UI-12): the scroll bar under a wide formula has its own room, clear of the next line.
    @Test
    fun theScrollBarOfAWideFormulaStaysInsideItsLine() {
        val layout = showFormula("\uFFFC next words", 0, FormulaImage(emptyList(), 2000, 40, 30))
        val field = compose.onNodeWithTag("editor_body").fetchSemanticsNode().boundsInRoot
        val bar = compose.onNodeWithTag("editor_formula_scroll_indicator", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot

        assertTrue("the bar ends below its line", bar.bottom <= field.top + layout.getLineBottom(0) + 1f)
    }

    // note-editor#AC-005: a low formula alone on a line keeps the text's own line and cursor height.
    @Test
    fun aLowFormulaAloneKeepsTheTextLineHeight() {
        val layout = showFormula("A\n\uFFFC", 2, FormulaImage(emptyList(), 10, 6, 4))

        assertEquals(
            layout.getLineBottom(0) - layout.getLineTop(0),
            layout.getLineBottom(1) - layout.getLineTop(1),
            2f
        )
    }

    private fun showFormula(text: String, offset: Int, image: FormulaImage): TextLayoutResult {
        val formulas = listOf(FormulaElement(offset, "x", "payload"))
        val state = EditorUiState(body = StyledText.of(text, emptyList(), formulas), loading = false)
        compose.setContent {
            EditorScreenContent(state, NO_OP.copy(formulaRender = { _, _ -> image }))
        }
        compose.waitForIdle()
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithTag("editor_body")
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single()
    }

    // The editor spaces its lines as iOS does: 4 dp more than the font's own 16.4 dp.
    @Test
    fun bodyLinesAreFourDpApartAsOnIos() {
        val layout = showFormula("A\nB\n\uFFFC", 4, FormulaImage(emptyList(), 10, 6, 4))

        listOf(0, 1, 2).forEach {
            assertEquals("line $it", 20.4f, layout.getLineBottom(it) - layout.getLineTop(it), 1f)
        }
    }

    // The spaced body font must still draw marks: bold letters have other widths than the same letters in plain text.
    @Test
    fun boldTextStaysBoldInTheSpacedFont() {
        val body = StyledText.of("roadmap roadmap", listOf(MarkSpan(0, 7, MarkSet.of(Mark.BOLD))))
        compose.setContent { EditorScreenContent(EditorUiState(body = body, loading = false), NO_OP) }
        compose.waitForIdle()
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithTag("editor_body")
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        val width = { from: Int -> layout.getBoundingBox(from + 6).right - layout.getBoundingBox(from).left }

        assertNotEquals(width(8), width(0), 0.05f)
    }

    // note-editor#AC-111
    @Test
    fun theRecoveryViewMarksOnlyTheFormulaItCannotDraw() {
        val conflict = ConflictUi(ConflictView.DRAFT, "Plan", body("x^2", "a \\ll b"))
        compose.setContent {
            Column {
                ConflictDraft(conflict, {}, { source, _ -> image(16, 14).takeIf { source == "x^2" } }, Modifier)
            }
        }
        compose.waitForIdle()

        // The draft's title, then its body.
        val shown = compose.onNodeWithTag("editor_conflict_draft", useUnmergedTree = true).fetchSemanticsNode()
            .children.last().config[SemanticsProperties.Text].joinToString("") { it.text }

        assertEquals("Ax^2 \nFormula unavailable\na \\ll b\n ", shown)
    }
}
