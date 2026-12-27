package com.example.notesapp.roborazzi

import androidx.compose.ui.test.junit4.createComposeRule
import com.example.notesapp.showReview
import com.example.notesapp.ui.theme.AppColors
import com.example.notesapp.withRobolectricComposeHost
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.io.File
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val EVIDENCE = "../../.scratch/2026-12-26-note-editor-code-blocks/evidence/ui"

/** Review captures of the dark screens, from the light states' fixtures with the dark theme on. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalRoborazziApi::class)
class DarkReviewCaptureTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    @After
    fun restoreLight() {
        AppColors.isDark = false
    }

    // state:editor-code-ready-dark
    @Test
    fun editorCodeReadyDark() = capture("editor-code-ready-dark")

    // state:restoring-dark
    @Test
    fun restoringDark() = capture("restoring-dark")

    // state:onboarding-ready-dark
    @Test
    fun onboardingReadyDark() = capture("onboarding-ready-dark")

    // state:onboarding-pending-dark
    @Test
    fun onboardingPendingDark() = capture("onboarding-pending-dark")

    // state:onboarding-error-dark
    @Test
    fun onboardingErrorDark() = capture("onboarding-error-dark")

    // state:home-ready-dark
    @Test
    fun homeReadyDark() = capture("home-ready-dark")

    // state:home-search-dark
    @Test
    fun homeSearchDark() = capture("home-search-dark")

    // state:home-loading-dark
    @Test
    fun homeLoadingDark() = capture("home-loading-dark")

    // state:home-empty-dark
    @Test
    fun homeEmptyDark() = capture("home-empty-dark")

    // state:home-error-dark
    @Test
    fun homeErrorDark() = capture("home-error-dark")

    // state:folders-ready-dark
    @Test
    fun foldersReadyDark() = capture("folders-ready-dark")

    // state:folders-loading-dark
    @Test
    fun foldersLoadingDark() = capture("folders-loading-dark")

    // state:folders-empty-dark
    @Test
    fun foldersEmptyDark() = capture("folders-empty-dark")

    // state:folders-error-dark
    @Test
    fun foldersErrorDark() = capture("folders-error-dark")

    // state:folders-search-dark
    @Test
    fun foldersSearchDark() = capture("folders-search-dark")

    // state:collection-list-dark
    @Test
    fun collectionListDark() = capture("collection-list-dark")

    // state:item-options-dark
    @Test
    fun itemOptionsDark() = capture("item-options-dark")

    // state:add-sheet-dark
    @Test
    fun addSheetDark() = capture("add-sheet-dark")

    // state:add-name-dark
    @Test
    fun addNameDark() = capture("add-name-dark")

    // state:rename-dialog-dark
    @Test
    fun renameDialogDark() = capture("rename-dialog-dark")

    // state:description-dialog-dark
    @Test
    fun descriptionDialogDark() = capture("description-dialog-dark")

    // state:item-error-dialog-dark
    @Test
    fun itemErrorDialogDark() = capture("item-error-dialog-dark")

    // state:move-dark
    @Test
    fun moveDark() = capture("move-dark")

    // state:editor-loading-dark
    @Test
    fun editorLoadingDark() = capture("editor-loading-dark")

    // state:editor-load-error-dark
    @Test
    fun editorLoadErrorDark() = capture("editor-load-error-dark")

    // state:editor-blocks-dark
    @Test
    fun editorBlocksDark() = capture("editor-blocks-dark")

    // state:editor-readonly-dark
    @Test
    fun editorReadonlyDark() = capture("editor-readonly-dark")

    // state:editor-unsupported-dark
    @Test
    fun editorUnsupportedDark() = capture("editor-unsupported-dark")

    // state:editor-draft-banner-dark
    @Test
    fun editorDraftBannerDark() = capture("editor-draft-banner-dark")

    // state:editor-save-error-dark
    @Test
    fun editorSaveErrorDark() = capture("editor-save-error-dark")

    // state:editor-conflict-dark
    @Test
    fun editorConflictDark() = capture("editor-conflict-dark")

    // state:editor-conflict-draft-dark
    @Test
    fun editorConflictDraftDark() = capture("editor-conflict-draft-dark")

    // state:editor-conflict-latest-dark
    @Test
    fun editorConflictLatestDark() = capture("editor-conflict-latest-dark")

    // state:editor-conflict-error-dark
    @Test
    fun editorConflictErrorDark() = capture("editor-conflict-error-dark")

    // state:editor-format-row-dark
    @Test
    fun editorFormatRowDark() = capture("editor-format-row-dark")

    // state:editor-more-sheet-dark
    @Test
    fun editorMoreSheetDark() = capture("editor-more-sheet-dark")

    // state:formula-sheet-dark
    @Test
    fun formulaSheetDark() = capture("formula-sheet-dark")

    // state:editor-link-bar-dark
    @Test
    fun editorLinkBarDark() = capture("editor-link-bar-dark")

    // state:editor-checklist-dark
    @Test
    fun editorChecklistDark() = capture("editor-checklist-dark")

    // state:editor-formula-dark
    @Test
    fun editorFormulaDark() = capture("editor-formula-dark")

    // state:editor-blocks-more-dark
    @Test
    fun editorBlocksMoreDark() = capture("editor-blocks-more-dark")

    // state:editor-code-language-dark
    @Test
    fun editorCodeLanguageDark() = capture("editor-code-language-dark")

    // state:editor-code-options-dark
    @Test
    fun editorCodeOptionsDark() = capture("editor-code-options-dark")

    // state:editor-blocks-panel-code-dark
    @Test
    fun editorBlocksPanelCodeDark() = capture("editor-blocks-panel-code-dark")

    // state:editor-conflict-draft-code-dark
    @Test
    fun editorConflictDraftCodeDark() = capture("editor-conflict-draft-code-dark")

    // state:link-picker-results-dark
    @Test
    fun linkPickerResultsDark() = capture("link-picker-results-dark")

    // state:link-picker-loading-dark
    @Test
    fun linkPickerLoadingDark() = capture("link-picker-loading-dark")

    // state:link-picker-empty-dark
    @Test
    fun linkPickerEmptyDark() = capture("link-picker-empty-dark")

    // state:link-picker-failed-dark
    @Test
    fun linkPickerFailedDark() = capture("link-picker-failed-dark")

    // state:folders-add-name-note
    @Test
    fun foldersAddNameNote() = capture("folders-add-name-note")

    private fun capture(state: String) {
        AppColors.isDark = state.endsWith("-dark")
        compose.showReview(state.removeSuffix("-dark"))
        val directory = File(EVIDENCE).canonicalFile.apply { mkdirs() }
        captureScreenRoboImage(File(directory, "$state.png").absolutePath)
    }
}
