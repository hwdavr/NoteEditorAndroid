package com.example.notesapp.ui.editor.viewmodel

import com.example.notesapp.FakeDraftAccount
import com.example.notesapp.InMemoryDraftStore
import com.example.notesapp.ScriptedSyncRepository
import com.example.notesapp.bound
import com.example.notesapp.data.highlight.parseTokens
import com.example.notesapp.data.notes.formula.NativeFormulaValidator
import com.example.notesapp.data.notes.mapper.NoteContentJsonCodec
import com.example.notesapp.domain.notes.ItemChangeBus
import com.example.notesapp.domain.notes.editor.BlockEngines
import com.example.notesapp.domain.notes.editor.EditorContentAccess
import com.example.notesapp.domain.notes.editor.EditorNote
import com.example.notesapp.domain.notes.editor.bookmark.FakePageDetailsLookup
import com.example.notesapp.domain.notes.editor.diagram.FakeDiagramFiles
import com.example.notesapp.domain.notes.editor.diagram.FakeDiagramRenderer
import com.example.notesapp.domain.notes.editor.highlight.CodeHighlight
import com.example.notesapp.domain.notes.editor.highlight.CodeLanguage
import com.example.notesapp.domain.notes.editor.highlight.CodeToken
import com.example.notesapp.domain.notes.editor.highlight.CodeTokenKind
import com.example.notesapp.domain.notes.editor.highlight.FakeCodeHighlighter
import com.example.notesapp.domain.notes.editor.richtext.TextSelection
import com.example.notesapp.domain.notes.repository.EditorNoteRepository
import com.example.notesapp.domain.notes.repository.RemoteWrite
import com.example.notesapp.domain.notes.usecase.LoadEditorNoteUseCase
import com.example.notesapp.domain.notes.usecase.NoteSyncUseCase
import com.example.notesapp.moveTo
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private const val ID = "note"
private val KEYWORD = CodeToken(0, 3, CodeTokenKind.KEYWORD)

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class EditorViewModelHighlightTest {
    private val store = InMemoryDraftStore()
    private val remote = ScriptedSyncRepository()
    private val repository = mockk<EditorNoteRepository>()
    private val codec = NoteContentJsonCodec()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        remote.onSave = { RemoteWrite.Unknown }
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun stored(language: String?): String {
        val entry = language?.let { ""","language":"$it"""" }.orEmpty()
        return """{"version":1,"blocks":[{"id":"c1","type":"code",""" +
            """"children":[{"text":"val a","marks":[]}],"checked":false$entry}]}"""
    }

    private fun open(
        highlighter: FakeCodeHighlighter = FakeCodeHighlighter(),
        language: String? = "plaintext",
        access: EditorContentAccess = EditorContentAccess.EDITABLE
    ): EditorViewModel {
        val content = stored(language)
        coEvery { repository.load(ID, 1) } returns EditorNote(
            ID, "Plan", content, access, version = 1, paragraphs = checkNotNull(codec.read(content))
        )
        return EditorViewModel(
            EditorInitialNote(ID, access = EditorAccess.EDITABLE, isNew = false),
            store.bound(FakeDraftAccount()),
            LoadEditorNoteUseCase(repository),
            NoteSyncUseCase(remote, codec, ItemChangeBus()),
            NativeFormulaValidator,
            BlockEngines(highlighter, FakeDiagramRenderer(), FakeDiagramFiles(), FakePageDetailsLookup())
        )
    }

    private val EditorViewModel.language: String? get() = state.value.body.codes.single().language

    private val EditorViewModel.tokens: List<CodeToken> get() = state.value.highlights.getValue("c1").tokens

    // code-blocks#AC-023 code-blocks#AC-024 code-blocks#AC-002
    @Test
    fun choosingALanguageIsOneHistoryStepThatIsKeptAndColored() {
        val highlighter = FakeCodeHighlighter { _, language ->
            if (language == CodeLanguage.KOTLIN) listOf(KEYWORD) else emptyList()
        }
        val model = open(highlighter)
        model.codeActions.languages("c1")
        assertEquals("c1", model.state.value.languageSheet)

        model.codeActions.chooseLanguage("c1", CodeLanguage.KOTLIN)

        assertNull(model.state.value.languageSheet)
        assertEquals("kotlin", model.language)
        assertEquals(listOf(KEYWORD), model.tokens)
        assertEquals("kotlin", store.records.getValue(ID).style.codes.single().language)
        model.replayHistory(false)
        assertEquals("plaintext", model.language)
        assertTrue(model.tokens.isEmpty())
        model.replayHistory(true)
        assertEquals("kotlin", model.language)
    }

    // code-blocks#AC-041
    @Test
    fun choosingTheSameLanguageOrNoneChangesNothing() {
        val model = open(language = "kotlin")
        model.codeActions.languages("c1")
        model.codeActions.languages(null)
        model.codeActions.chooseLanguage("c1", CodeLanguage.KOTLIN)

        assertNull(model.state.value.languageSheet)
        assertEquals(false, model.state.value.canUndo)
        assertTrue(store.records.isEmpty())
    }

    // code-blocks#AC-041
    @Test
    fun aReadOnlyNoteKeepsItsLanguage() {
        val model = open(language = "kotlin", access = EditorContentAccess.READ_ONLY)

        model.codeActions.chooseLanguage("c1", CodeLanguage.SWIFT)

        assertEquals("kotlin", model.language)
    }

    // code-blocks#AC-045 code-blocks#AC-042
    @Test
    fun aNewBlockIsPlainText() {
        val highlighter = FakeCodeHighlighter()
        val model = open(highlighter, language = "kotlin")
        model.moveTo(TextSelection.cursor(5))

        model.codeActions.insert(false)

        val added = model.state.value.body.codes.last()
        assertEquals("plaintext", added.language)
        assertTrue("" to CodeLanguage.PLAINTEXT in highlighter.requests)
        assertTrue(model.state.value.highlights.getValue(added.id).tokens.isEmpty())
    }

    // code-blocks#FR-003 code-blocks#AC-003
    @Test
    fun anUnknownLanguageShowsAsPlainTextAndIsKeptThroughAnEdit() {
        val highlighter = FakeCodeHighlighter()
        val model = open(highlighter, language = "cobol")

        assertEquals("val a" to CodeLanguage.PLAINTEXT, highlighter.requests.last())
        model.codeActions.partChanged("c1", "val ab", TextSelection.cursor(6), false)

        assertEquals("cobol", model.language)
        assertEquals("cobol", store.records.getValue(ID).style.codes.single().language)
        model.codeActions.chooseLanguage("c1", CodeLanguage.PLAINTEXT)
        assertEquals("plaintext", model.language)
    }

    // code-blocks#AC-046
    @Test
    fun aBlockWithoutALanguageIsPlainTextAndStaysWithoutOneUntilChosen() {
        val model = open(language = null)

        model.codeActions.partChanged("c1", "val ab", TextSelection.cursor(6), false)

        assertNull(model.language)
        assertNull(store.records.getValue(ID).style.codes.single().language)
        assertEquals(CodeLanguage.PLAINTEXT, model.state.value.highlights.getValue("c1").language)
    }

    // code-blocks#AC-044
    @Test
    fun codeThatCannotBeColoredStaysPlainAndEditable() {
        val highlighter = FakeCodeHighlighter { _, _ -> null }
        val model = open(highlighter, language = "kotlin")

        assertTrue(model.tokens.isEmpty())
        model.codeActions.partChanged("c1", "val ab", TextSelection.cursor(6), false)

        assertEquals("val ab", model.state.value.body.text)
        assertTrue(model.tokens.isEmpty())
        assertEquals(2, highlighter.requests.size)
    }

    // code-blocks#AC-043
    @Test
    fun typingDoesNotWaitAndTheLatestCodeIsColoredAfterARunningPass() {
        val first = CompletableDeferred<List<CodeToken>>()
        val highlighter = FakeCodeHighlighter { code, _ -> if (code == "val a") first.await() else listOf(KEYWORD) }
        val model = open(highlighter, language = "kotlin")

        model.codeActions.partChanged("c1", "val ab", TextSelection.cursor(6), false)
        model.codeActions.partChanged("c1", "val abc", TextSelection.cursor(7), false)

        assertEquals("val abc", model.state.value.body.text)
        assertEquals(1, highlighter.requests.size)
        first.complete(listOf(KEYWORD))
        assertEquals(listOf("val a", "val abc"), highlighter.requests.map { it.first })
        assertEquals("val abc", model.state.value.highlights.getValue("c1").code)
    }

    // code-blocks#AC-043
    @Test
    fun rangesFollowAnEditUntilNewOnesArrive() {
        val made = CodeHighlight(
            "val a // b",
            CodeLanguage.KOTLIN,
            listOf(KEYWORD, CodeToken(6, 10, CodeTokenKind.COMMENT))
        )

        assertEquals(listOf(KEYWORD, CodeToken(8, 12, CodeTokenKind.COMMENT)), made.tokensFor("val abc // b"))
        assertEquals(listOf(CodeToken(4, 8, CodeTokenKind.COMMENT)), made.tokensFor("x a // b"))
        assertTrue(made.tokensFor("").isEmpty())
    }

    // code-blocks#AC-044
    @Test
    fun aResultThatDoesNotFitTheCodeIsRefused() {
        assertEquals(listOf(KEYWORD), parseTokens("""[[0,3,"keyword"]]""", 5))
        assertNull(parseTokens("null", 5))
        assertNull(parseTokens("not ranges", 5))
        assertNull(parseTokens("""[[0,9,"keyword"]]""", 5))
        assertNull(parseTokens("""[[3,3,"keyword"]]""", 5))
        assertNull(parseTokens("""[[0,3,"other"]]""", 5))
    }
}
