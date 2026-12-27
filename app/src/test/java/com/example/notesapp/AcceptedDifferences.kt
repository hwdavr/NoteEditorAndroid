package com.example.notesapp

/**
 * Where the app differs from an approved frame and the user accepted the app's position (approved by hwdavr,
 * 2026-12-27). Keyed by State ID, then by control and measure; the value in dp replaces the frame's. Every other measure
 * of these states is still compared with the frame.
 */
internal val ACCEPTED_DIFFERENCES: Map<String, Map<String, Float>> = mapOf(
    // Folders: the collection tiles are taller than drawn, so the add buttons sit lower.
    "folders-ready-dark" to folders(rootAdd = 297f, sharedAdd = 564f),
    "folders-loading-dark" to folders(rootAdd = 297f, sharedAdd = 342f),
    "folders-empty-dark" to folders(rootAdd = 297f, sharedAdd = 378f),
    "folders-error-dark" to folders(rootAdd = 381f, sharedAdd = 426f),
    // Link picker: the back button, the search field and the result cards.
    "link-picker-results-dark" to picker() + mapOf(
        "link_picker_note[0] centre y" to 232f,
        "link_picker_note[1] centre y" to 330f,
        "link_picker_note[2] centre y" to 428f
    ),
    "link-picker-loading-dark" to picker(),
    "link-picker-empty-dark" to picker(),
    "link-picker-failed-dark" to picker(),
    // Dialogs.
    "editor-conflict-dark" to mapOf("editor_view_draft[0] top" to 450f, "editor_view_latest[0] top" to 450f),
    "editor-conflict-error-dark" to mapOf(
        "editor_retry_latest[0] centre x" to 269.5f,
        "editor_retry_latest[0] centre y" to 465f,
        "editor_view_draft[0] centre x" to 120.5f,
        "editor_view_draft[0] centre y" to 465f
    ),
    "item-error-dialog-dark" to mapOf(
        "item_action_failed_ok[0] left" to 242f,
        "item_action_failed_ok[0] top" to 448f,
        "item_action_failed_ok[0] width" to 69f
    ),
    // Home: the add button stays at the bottom, where the frame draws it after the notes.
    "home-ready-dark" to mapOf("home_floating_add[0] top" to 675f),
    "home-search-dark" to mapOf("home_floating_add[0] top" to 675f),
    "editor-draft-banner-dark" to mapOf(
        "editor_draft_banner[0] left" to 28f,
        "editor_draft_banner[0] width" to 340f,
        "editor_draft_banner[0] height" to 66f
    ),
    "collection-list-dark" to mapOf(
        "collection_note_card[0] height" to 90f,
        "collection_note_card[1] top" to 211f,
        "collection_note_card[1] height" to 90f
    ),
    "move-dark" to mapOf("move_back_button[0] centre x" to 34f, "move_back_button[0] centre y" to 91f),
    // The Theme row, the Theme choices and the code sheets.
    "settings-theme-row" to mapOf(
        "settings_theme[0] centre y" to 657f,
        "settings_theme_value[0] centre x" to 303f,
        "settings_theme_value[0] centre y" to 657.5f
    ),
    "settings-theme-choices" to mapOf(
        "theme_cancel[0] top" to 750f
    ),
    "settings-theme-row-dark" to mapOf(
        "settings_theme[0] centre y" to 657f,
        "settings_theme_value[0] centre x" to 303f,
        "settings_theme_value[0] centre y" to 657.5f
    ),
    "editor-code-language-dark" to mapOf(
        "code_language_option[0] left" to 0f,
        "code_language_option[0] top" to 210f,
        "code_language_option[0] width" to 390f,
        "code_language_option[1] left" to 0f,
        "code_language_option[1] top" to 266f,
        "code_language_option[1] width" to 390f,
        "code_language_option[2] left" to 0f,
        "code_language_option[2] top" to 322f,
        "code_language_option[2] width" to 390f,
        "code_language_option[3] left" to 0f,
        "code_language_option[3] top" to 378f,
        "code_language_option[3] width" to 390f,
        "code_language_cancel[0] top" to 750f
    ),
    "editor-code-options-dark" to mapOf(
        "code_option_copy[0] top" to 694f,
        "code_option_delete[0] top" to 746f
    ),
    "settings-theme-choices-dark" to mapOf(
        "theme_cancel[0] top" to 750f
    )
)

private fun folders(rootAdd: Float, sharedAdd: Float) = mapOf(
    "folders_collection_all_notes[0] height" to 112f,
    "folders_tree_add_root[0] centre y" to rootAdd,
    "folders_shared_add[0] centre y" to sharedAdd
)

private fun picker() = mapOf(
    "link_picker_back[0] centre x" to 32f,
    "link_picker_back[0] centre y" to 93f,
    "link_picker_search[0] centre y" to 153f
)
