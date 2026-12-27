package com.example.notesapp

/**
 * How one identified control is compared with its design node. [BOX] compares left, top, width and height. [CENTRE]
 * compares centres only, for a control whose touch target is larger than the glyph or row the frame draws. [ROW] compares
 * the vertical centre only, where the control spans a different width than the design node that marks its row.
 */
internal enum class Compare { BOX, CENTRE, ROW }

/** The control with test tag [tag] (the [index]th one) is the design node whose path ends with [node]. */
internal data class Control(
    val tag: String,
    val node: String,
    val compare: Compare = Compare.BOX,
    val index: Int = 0,
    val nodeIndex: Int = 0
)

private fun centre(tag: String, node: String, index: Int = 0, nodeIndex: Int = 0) =
    Control(tag, node, Compare.CENTRE, index, nodeIndex)

private val EDITOR_TOP = listOf(Control("editor_back", "topBar/editor_back"), Control("editor_more", "editor_more"))

/** The older editor frames draw the back glyph, not its 48 dp target. */
private val EDITOR_GLYPH_TOP =
    listOf(centre("editor_back", "topBar/chevron-left"), Control("editor_more", "topBar/rightTools"))

private val TABS = listOf(
    Control("sample_tab_home", "pill/Home"),
    Control("sample_tab_folders", "pill/Folders"),
    Control("sample_tab_settings", "pill/Settings")
)
private val HOME_TABS = listOf(
    Control("sample_tab_home", "pill/tab2Home"),
    Control("sample_tab_folders", "pill/tab2Folders"),
    Control("sample_tab_settings", "pill/tab2Set")
)
private val FOLDERS = TABS + listOf(
    centre("folders_search_field", "searchRow/search"),
    Control("folders_collection_all_notes", "collectionTiles/collection tile All Notes (CollectionTile)"),
    Control("folders_tree_add_root", "section_title My Notes (SectionTitle)/add folder button", Compare.CENTRE),
    centre("folders_shared_add", "Add shared item")
)
private val SEARCH_ROW = listOf(centre("folders_search_field", "searchRow/searchField"))
private val SHEET_FIELD_BUTTONS =
    listOf(Control("sheet_cancel", "Cancel button"), Control("sheet_save", "Primary button"))
private val PICKER = listOf(
    centre("link_picker_back", "link_picker_back"),
    centre("link_picker_search", "link_picker_search")
)
private val SETTINGS = listOf(
    Control("sample_settings_row", "account card (SettingsCard)"),
    Control("settings_sign_out", "Sign out action"),
    Control("settings_theme", "general card (SettingsCard)/chevron Theme", Compare.ROW),
    centre("settings_theme_value", "theme_value"),
    Control("sample_tab_home", "pill/tab Home"),
    Control("sample_tab_folders", "pill/tab Folders"),
    Control("sample_tab_settings", "pill/tab Settings")
)
private val CODE = EDITOR_TOP
private val LANGUAGE_ROWS = listOf("Plain Text", "Kotlin", "Swift", "Java")

/** The identified controls of each screen, by State ID without its `-dark` suffix. */
internal val SCREEN_CONTROLS: Map<String, List<Control>> = mapOf(
    "restoring" to listOf(),
    "onboarding-ready" to listOf(
        Control("onboarding_create_account", "Onboarding Bottom Section/cta"),
        Control("onboarding_log_in", "loginRow", Compare.ROW)
    ),
    "onboarding-pending" to listOf(),
    "onboarding-error" to listOf(Control("onboarding_create_account", "Onboarding Bottom Section/cta")),
    "home-ready" to HOME_TABS + listOf(
        Control("home_search_field", "searchRow/search"),
        Control("home_floating_add", "fabRow/fab")
    ),
    "home-search" to HOME_TABS + listOf(
        Control("home_search_field", "searchRow/searchField"),
        Control("home_floating_add", "fabRow/fab")
    ),
    "home-loading" to HOME_TABS + listOf(Control("home_search_field", "searchRow/search")),
    "home-empty" to HOME_TABS + listOf(Control("home_search_field", "searchRow/search")),
    "home-error" to HOME_TABS + listOf(Control("home_search_field", "searchRow/search")),
    "folders-ready" to FOLDERS,
    "folders-loading" to FOLDERS,
    "folders-empty" to FOLDERS,
    "folders-error" to FOLDERS,
    "folders-search" to TABS + SEARCH_ROW,
    "collection-list" to TABS + listOf(
        centre("collection_back", "content/back"),
        Control("collection_note_card", "content/note Hong Kong Itinerary"),
        Control("collection_note_card", "content/note Packing List", index = 1)
    ),
    "settings-theme-row" to SETTINGS,
    "settings-theme-choices" to listOf(Control("theme_cancel", "theme_cancel")),
    "item-options" to listOf(
        Control("item_action_favorite", "Actions/Add to favorites"),
        Control("item_action_move", "Actions/Move to"),
        Control("item_action_rename", "Actions/Rename"),
        Control("item_action_archive", "Actions/Archive")
    ),
    "add-sheet" to listOf(
        Control("folders_add_new_folder", "Actions/New folder"),
        Control("folders_add_new_note", "Actions/New note")
    ),
    "add-name" to listOf(
        Control("folders_add_name_field", "Name field"),
        Control("folders_add_cancel", "Cancel button"),
        Control("folders_add_create", "Primary button")
    ),
    "folders-add-name-note" to listOf(
        Control("folders_add_name_field", "Name field"),
        Control("folders_add_cancel", "Cancel button"),
        Control("folders_add_create", "Primary button")
    ),
    "rename-dialog" to SHEET_FIELD_BUTTONS + Control("sheet_rename_field", "Name field"),
    "description-dialog" to SHEET_FIELD_BUTTONS + Control("sheet_description_field", "Name field"),
    "item-error-dialog" to listOf(Control("item_action_failed_ok", "folders_action_failed_ok_button")),
    "move" to listOf(
        centre("move_back_button", "move_back_button"),
        Control("move_confirm_button", "move_confirm_button"),
        centre("move_destination_root", "content/move_row My Notes")
    ),
    "editor-loading" to EDITOR_TOP,
    "editor-load-error" to EDITOR_GLYPH_TOP,
    "editor-conflict-draft" to EDITOR_GLYPH_TOP,
    "editor-conflict-latest" to EDITOR_GLYPH_TOP,
    "editor-conflict-draft-code" to EDITOR_GLYPH_TOP,
    "editor-ready" to EDITOR_GLYPH_TOP,
    "editor-readonly" to EDITOR_TOP,
    "editor-unsupported" to EDITOR_TOP,
    "editor-format-row" to EDITOR_TOP,
    "editor-checklist" to EDITOR_TOP,
    "editor-formula" to EDITOR_TOP,
    "editor-blocks" to EDITOR_TOP,
    "editor-blocks-more" to EDITOR_TOP,
    "editor-draft-banner" to EDITOR_TOP + Control("editor_draft_banner", "editor_draft_banner"),
    "editor-save-error" to listOf(Control("editor_retry", "editor_retry")),
    "editor-conflict" to listOf(
        Control("editor_view_draft", "actions/View draft"),
        Control("editor_view_latest", "actions/View latest")
    ),
    // The frame names no node for these buttons: both are checked at their accepted places.
    "editor-conflict-error" to listOf(centre("editor_retry_latest", ""), centre("editor_view_draft", "")),
    "editor-more-sheet" to listOf(
        Control("editor_more_favorite", "Actions/Add to favorites"),
        Control("editor_more_move", "Actions/Move to"),
        Control("editor_more_rename", "Actions/Rename"),
        Control("editor_more_archive", "Actions/Archive")
    ),
    "formula-sheet" to listOf(
        Control("formula_source", "formula_source"),
        Control("formula_cancel", "formula_cancel"),
        Control("formula_confirm", "formula_confirm")
    ),
    "editor-link-bar" to EDITOR_TOP + listOf(
        Control("editor_link_open", "editor_link_open"),
        Control("editor_link_remove", "editor_link_remove")
    ),
    "editor-code-ready" to CODE,
    "editor-code-language" to LANGUAGE_ROWS.map {
        Control("code_language_option", "code_language_list/language-$it", index = LANGUAGE_ROWS.indexOf(it))
    } + Control("code_language_cancel", "code_language_cancel"),
    "editor-code-options" to listOf(
        Control("code_option_copy", "code_option_copy"),
        Control("code_option_delete", "code_option_delete")
    ),
    "editor-blocks-panel-code" to EDITOR_TOP,
    "link-picker-results" to PICKER + listOf(
        centre("link_picker_note", "content/link_picker_note Hong Kong Itinerary", 0),
        centre("link_picker_note", "content/link_picker_note Quarterly roadmap", 1),
        centre("link_picker_note", "content/link_picker_note Release plan", 2)
    ),
    "link-picker-loading" to PICKER + centre("link_picker_loading", "link_picker_loading"),
    "link-picker-empty" to PICKER,
    "link-picker-failed" to PICKER + Control("link_picker_retry", "link_picker_retry")
)
