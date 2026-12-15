package com.example.notesapp

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.example.notesapp.domain.notes.model.FolderPreview
import com.example.notesapp.ui.auth.viewmodel.AccountUi
import com.example.notesapp.ui.auth.viewmodel.SignOutUiStatus
import com.example.notesapp.ui.notes.viewmodel.HomeNoteUi
import com.example.notesapp.ui.notes.viewmodel.HomeUiState
import com.example.notesapp.ui.tabs.screen.MainTabsScreen
import com.example.notesapp.ui.tabs.viewmodel.AppTab
import com.example.notesapp.ui.tabs.viewmodel.TabSelectionViewModel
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
class AppTabsStructureTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    private fun check(tab: AppTab, content: String, navigation: String, expected: Rect, expectedContent: Rect) {
        val model = TabSelectionViewModel().apply { selectTab(tab) }
        compose.setContent {
            Scaffold(
                contentWindowInsets = WindowInsets(top = 62.dp)
            ) { inset ->
                Box(Modifier.fillMaxSize().padding(inset)) {
                    MainTabsScreen(
                        account = SIGNED_IN_ACCOUNT,
                        onSignOut = {},
                        foldersState = TREE_REVIEW_STATES.getValue("folders-tree-ready"),
                        model = model
                    )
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

    private fun checkHomeState(
        state: HomeUiState,
        requiredTag: String,
        visibleText: String? = null,
        bodies: Int? = null
    ) {
        val model = TabSelectionViewModel().apply { selectTab(AppTab.HOME) }
        compose.setContent {
            Scaffold(contentWindowInsets = WindowInsets(top = 62.dp)) { inset ->
                Box(Modifier.fillMaxSize().padding(inset)) {
                    MainTabsScreen(
                        account = SIGNED_IN_ACCOUNT,
                        onSignOut = {},
                        homeState = state,
                        model = model
                    )
                }
            }
        }
        val content = compose.onNodeWithTag(requiredTag).assertIsDisplayed().fetchSemanticsNode().boundsInWindow
        assertTrue("Required Home state content has empty bounds: $content", content.width > 0f && content.height > 0f)
        assertTrue(
            "Home state content is outside the 390×844 viewport: $content",
            content.left >= 0f && content.right <= 390f && content.top >= 0f && content.bottom <= 844f
        )
        if (visibleText != null) compose.onNodeWithText(visibleText).assertIsDisplayed()
        if (bodies != null) {
            compose.onAllNodesWithTag("notes_body_excerpt", useUnmergedTree = true).assertCountEquals(bodies)
        }
        if (requiredTag == "notes_title_list") assertNoteCardBounds()
        compose.onNodeWithTag("sample_tab_home").assertIsDisplayed()
    }

    private fun assertNoteCardBounds() {
        val actual = compose.onAllNodesWithTag("notes_title_card").fetchSemanticsNodes()
            .map { it.boundsInWindow }
            .sortedWith(compareBy<Rect> { it.top }.thenBy { it.left })
        val expected = listOf(
            Rect(16f, 329f, 190f, 516f),
            Rect(200f, 329f, 374f, 458f),
            Rect(200f, 468f, 374f, 633f),
            Rect(16f, 526f, 190f, 657f)
        )
        assertTrue("Expected four rendered note cards; found ${actual.size}", actual.size == expected.size)
        actual.zip(expected).forEachIndexed { index, (bounds, design) ->
            assertTrue(
                "Card $index left ${bounds.left} differs from ${design.left}",
                kotlin.math.abs(bounds.left - design.left) <= 4f
            )
            assertTrue(
                "Card $index top ${bounds.top} differs from ${design.top}",
                kotlin.math.abs(bounds.top - design.top) <= 4f
            )
            assertTrue(
                "Card $index width ${bounds.width} differs from ${design.width}",
                kotlin.math.abs(bounds.width - design.width) <= design.width * 0.05f
            )
            assertTrue(
                "Card $index height ${bounds.height} differs from ${design.height}",
                kotlin.math.abs(bounds.height - design.height) <= design.height * 0.05f
            )
        }
    }

    private fun fixtureLoaded(): HomeUiState.Loaded {
        val scenario = sharedScenario("home-preview-items.json")
        val response = scenario.getJSONArray("apiMocks").getJSONObject(0).getJSONArray("response")
        val folders = scenario.getJSONObject("expected").getJSONObject("domain").getJSONArray("folders")
        val expectedFolders = (0 until folders.length()).map { index ->
            val folder = folders.getJSONObject(index)
            FolderPreview(folder.getString("id"), folder.getString("name"), folder.getInt("noteCount"))
        }
        val notes = (0 until response.length()).map { response.getJSONObject(it) }
            .filter { it.getString("type") == "note" && it.isNull("deletedAt") }
            .distinctBy { it.getString("id") }
            .map { HomeNoteUi(it.getString("id"), it.getString("name"), it.getString("content")) }
        return HomeUiState.Loaded(notes, expectedFolders)
    }

    private fun assertApprovedHomeVisuals() {
        val failures = listOfNotNull(
            displayFailure(compose.onNodeWithText("Notes"), "required Home section label 'Notes' is missing"),
            displayFailure(
                compose.onNodeWithText("Search your notes..."),
                "required Home search field is missing"
            ),
            displayFailure(compose.onNodeWithTag("home_floating_add"), "required static Home floating plus is missing")
        )
        assertTrue(failures.joinToString("; "), failures.isEmpty())
    }

    private fun displayFailure(node: SemanticsNodeInteraction, requirement: String): String? = try {
        node.assertIsDisplayed()
        null
    } catch (failure: AssertionError) {
        "$requirement (${failure.message})"
    }

    private fun populatedForContract(emptyBody: Boolean = false): HomeUiState.Loaded = HomeUiState.Loaded(
        notes = listOf(
            HomeNoteUi(
                "project-synthesis",
                if (emptyBody) "Empty body" else "Project synthesis",
                if (emptyBody) "" else "Review the project plan and identify the next steps."
            ),
            HomeNoteUi("reading-list", "Reading list", "Form follows function, but thoughtful details make it useful."),
            HomeNoteUi("shopping-list", "Shopping list", "Milk, bread and fresh fruit."),
            HomeNoteUi("untitled-note", "Untitled note", "Kyoto architecture and museums to visit.")
        ),
        folders = listOf(
            FolderPreview("ideas", "Ideas", 3),
            FolderPreview("work", "Work", 1),
            FolderPreview("travel", "Travel", 0),
            FolderPreview("personal", "Personal", 0)
        )
    )

    @Test fun loading() = checkHomeState(HomeUiState.Loading, "notes_load_progress", bodies = 0)

    // state:folder-border-populated
    // intent#SC-004
    @Test
    fun populated() {
        checkHomeState(
            populatedForContract(),
            "notes_title_list",
            "Review the project plan and identify the next steps.",
            bodies = 4
        )
        assertApprovedHomeVisuals()
    }

    @Test fun emptyFolders() = checkHomeState(
        fixtureLoaded().copy(folders = emptyList()),
        "home_empty_folders",
        "No folders yet.",
        bodies = 2
    )

    @Test fun emptyNotes() = checkHomeState(
        HomeUiState.Loaded(
            emptyList(),
            listOf(
                FolderPreview("ideas", "Ideas", 0),
                FolderPreview("work", "Work", 0),
                FolderPreview("travel", "Travel", 0),
                FolderPreview("personal", "Personal", 0)
            )
        ),
        "notes_loaded_content",
        "No notes yet",
        bodies = 0
    )

    @Test fun loadError() = checkHomeState(HomeUiState.Error, "notes_load_error", "Retry", bodies = 0)

    @Test fun emptyBody() {
        checkHomeState(populatedForContract(emptyBody = true), "notes_title_list", "Empty body", bodies = 3)
        assertApprovedHomeVisuals()
    }

    @Test
    fun folderPreviewTitlesStayOnOneLine() {
        val names = listOf("Business", "Report", "Health", "My Family")
        val folders = names.mapIndexed { index, name -> FolderPreview("folder-$index", name, index) }

        checkHomeState(HomeUiState.Loaded(emptyList(), folders), "notes_folder_preview")

        val titleHeights = names.map { name ->
            // The approved All Notes card now leads the strip, so later folder cards start off-screen until scrolled.
            compose.onNodeWithText(name).performScrollTo().fetchSemanticsNode().boundsInWindow.height
        }
        assertTrue(
            "Folder titles should fit one line so their fixed-layout cards stay the same height: $titleHeights",
            titleHeights.maxOrNull()!! - titleHeights.minOrNull()!! <= 1f
        )
    }

    @Test
    fun folderPreviewCardsShowCompactCountsAccessibly() {
        checkHomeState(
            HomeUiState.Loaded(emptyList(), listOf(FolderPreview("folder-large", "Business", 1_234))),
            "notes_folder_preview"
        )

        compose.onNodeWithText("1.2K notes", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("1,234 notes", useUnmergedTree = true).assertExists()
        val cardHeight = compose.onNodeWithTag("home_folder_card").fetchSemanticsNode().boundsInWindow.height
        assertTrue(
            "Folder cards should match the approved 103 dp height: $cardHeight",
            kotlin.math.abs(cardHeight - 103f) <= 1f
        )
    }

    @Test fun home() = check(
        AppTab.HOME,
        "sample_home_content",
        "sample_tab_home",
        Rect(21f, 767f, 131.7f, 821f),
        Rect(0f, 62f, 390f, 750f)
    )

    @Test fun folders() = check(
        AppTab.FOLDERS,
        "sample_folders_item",
        "sample_tab_folders",
        Rect(138.9f, 769.2f, 251f, 819.1f),
        Rect(15f, 296.25f, 365f, 333.25f)
    )

    @Test fun settings() = check(
        AppTab.SETTINGS,
        "sample_settings_row",
        "sample_tab_settings",
        Rect(258.3f, 767f, 369f, 821f),
        Rect(16f, 260f, 374f, 380f)
    )
}
