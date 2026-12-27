package com.example.notesapp

import androidx.compose.ui.test.junit4.createComposeRule
import com.example.notesapp.ui.theme.AppColors
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Structural checks of the theme rows, the code additions and every dark screen. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReviewStateStructureTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    @After
    fun restoreLight() {
        AppColors.isDark = false
    }

    // state:editor-conflict-draft-code
    @Test
    fun editorConflictDraftCode() = check("editor-conflict-draft-code", "code_more")

    // state:editor-blocks-panel-code
    @Test
    fun editorBlocksPanelCode() = check(
        "editor-blocks-panel-code",
        "editor_tool_add",
        "editor_block_code",
        "editor_block_quote"
    )

    // state:editor-code-ready-dark
    @Test
    fun editorCodeReadyDark() = check("editor-code-ready-dark")

    // state:settings-theme-row
    @Test
    fun settingsThemeRow() = check("settings-theme-row", "settings_theme", "settings_theme_value")

    // state:settings-theme-choices
    @Test
    fun settingsThemeChoices() = check("settings-theme-choices", "theme_sheet", "theme_option", "theme_cancel")

    // state:restoring-dark
    @Test
    fun restoringDark() = check("restoring-dark")

    // state:onboarding-ready-dark
    @Test
    fun onboardingReadyDark() = check("onboarding-ready-dark")

    // state:onboarding-pending-dark
    @Test
    fun onboardingPendingDark() = check("onboarding-pending-dark")

    // state:onboarding-error-dark
    @Test
    fun onboardingErrorDark() = check("onboarding-error-dark")

    // state:home-ready-dark
    @Test
    fun homeReadyDark() = check("home-ready-dark", "home_search_field")

    // state:home-search-dark
    @Test
    fun homeSearchDark() = check("home-search-dark", "home_search_field")

    // state:home-loading-dark
    @Test
    fun homeLoadingDark() = check("home-loading-dark")

    // state:home-empty-dark
    @Test
    fun homeEmptyDark() = check("home-empty-dark")

    // state:home-error-dark
    @Test
    fun homeErrorDark() = check("home-error-dark")

    // state:folders-ready-dark
    @Test
    fun foldersReadyDark() = check("folders-ready-dark")

    // state:folders-loading-dark
    @Test
    fun foldersLoadingDark() = check("folders-loading-dark")

    // state:folders-empty-dark
    @Test
    fun foldersEmptyDark() = check("folders-empty-dark")

    // state:folders-error-dark
    @Test
    fun foldersErrorDark() = check("folders-error-dark")

    // state:folders-search-dark
    @Test
    fun foldersSearchDark() = check("folders-search-dark")

    // state:collection-list-dark
    @Test
    fun collectionListDark() = check("collection-list-dark")

    // state:settings-theme-row-dark
    @Test
    fun settingsThemeRowDark() = check("settings-theme-row-dark")

    // state:settings-theme-choices-dark
    @Test
    fun settingsThemeChoicesDark() = check("settings-theme-choices-dark", "theme_sheet", "theme_cancel")

    // state:item-options-dark
    @Test
    fun itemOptionsDark() = check("item-options-dark")

    // state:add-sheet-dark
    @Test
    fun addSheetDark() = check("add-sheet-dark")

    // state:add-name-dark
    @Test
    fun addNameDark() = check("add-name-dark", "folders_add_name_field")

    // state:rename-dialog-dark
    @Test
    fun renameDialogDark() = check("rename-dialog-dark", "sheet_rename_field")

    // state:description-dialog-dark
    @Test
    fun descriptionDialogDark() = check("description-dialog-dark", "sheet_description_field")

    // state:item-error-dialog-dark
    @Test
    fun itemErrorDialogDark() = check("item-error-dialog-dark")

    // state:move-dark
    @Test
    fun moveDark() = check("move-dark")

    // state:editor-loading-dark
    @Test
    fun editorLoadingDark() = check("editor-loading-dark")

    // state:editor-load-error-dark
    @Test
    fun editorLoadErrorDark() = check("editor-load-error-dark")

    // state:editor-blocks-dark
    @Test
    fun editorBlocksDark() = check("editor-blocks-dark")

    // state:editor-readonly-dark
    @Test
    fun editorReadonlyDark() = check("editor-readonly-dark")

    // state:editor-unsupported-dark
    @Test
    fun editorUnsupportedDark() = check("editor-unsupported-dark")

    // state:editor-draft-banner-dark
    @Test
    fun editorDraftBannerDark() = check("editor-draft-banner-dark")

    // state:editor-save-error-dark
    @Test
    fun editorSaveErrorDark() = check("editor-save-error-dark")

    // state:editor-conflict-dark
    @Test
    fun editorConflictDark() = check("editor-conflict-dark")

    // state:editor-conflict-draft-dark
    @Test
    fun editorConflictDraftDark() = check("editor-conflict-draft-dark")

    // state:editor-conflict-latest-dark
    @Test
    fun editorConflictLatestDark() = check("editor-conflict-latest-dark")

    // state:editor-conflict-error-dark
    @Test
    fun editorConflictErrorDark() = check("editor-conflict-error-dark")

    // state:editor-format-row-dark
    @Test
    fun editorFormatRowDark() = check("editor-format-row-dark")

    // state:editor-more-sheet-dark
    @Test
    fun editorMoreSheetDark() = check("editor-more-sheet-dark")

    // state:formula-sheet-dark
    @Test
    fun formulaSheetDark() = check("formula-sheet-dark")

    // state:editor-link-bar-dark
    @Test
    fun editorLinkBarDark() = check("editor-link-bar-dark")

    // state:editor-checklist-dark
    @Test
    fun editorChecklistDark() = check("editor-checklist-dark")

    // state:editor-formula-dark
    @Test
    fun editorFormulaDark() = check("editor-formula-dark")

    // state:editor-blocks-more-dark
    @Test
    fun editorBlocksMoreDark() = check("editor-blocks-more-dark")

    // state:editor-code-language-dark
    @Test
    fun editorCodeLanguageDark() = check(
        "editor-code-language-dark",
        "code_language_sheet",
        "code_language_cancel"
    )

    // state:editor-code-options-dark
    @Test
    fun editorCodeOptionsDark() = check("editor-code-options-dark", "code_options_sheet")

    // state:editor-blocks-panel-code-dark
    @Test
    fun editorBlocksPanelCodeDark() = check("editor-blocks-panel-code-dark")

    // state:editor-conflict-draft-code-dark
    @Test
    fun editorConflictDraftCodeDark() = check("editor-conflict-draft-code-dark")

    // state:link-picker-results-dark
    @Test
    fun linkPickerResultsDark() = check("link-picker-results-dark", "link_picker_search")

    // state:link-picker-loading-dark
    @Test
    fun linkPickerLoadingDark() = check("link-picker-loading-dark")

    // state:link-picker-empty-dark
    @Test
    fun linkPickerEmptyDark() = check("link-picker-empty-dark")

    // state:link-picker-failed-dark
    @Test
    fun linkPickerFailedDark() = check("link-picker-failed-dark")

    // state:folders-add-name-note
    @Test
    fun foldersAddNameNote() = check(
        "folders-add-name-note",
        "folders_add_name_field",
        "folders_add_cancel",
        "folders_add_create"
    )

    // state:editor-ready
    @Test
    fun editorReady() = check("editor-ready", "editor_title", "editor_body")

    private fun check(state: String, vararg controls: String) {
        AppColors.isDark = state.endsWith("-dark")
        compose.assertMatchesDesign(state, *controls)
    }
}
