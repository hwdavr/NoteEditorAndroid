package com.example.notesapp

import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.notesapp.data.notes.formula.NativeFormulaValidator
import com.example.notesapp.domain.notes.editor.BlockEngines
import com.example.notesapp.domain.notes.usecase.EditorDraftUseCase
import com.example.notesapp.domain.notes.usecase.LoadEditorNoteUseCase
import com.example.notesapp.domain.notes.usecase.LoadLinkCandidatesUseCase
import com.example.notesapp.domain.notes.usecase.NoteSyncUseCase
import com.example.notesapp.ui.auth.screen.AuthRoot
import com.example.notesapp.ui.auth.screen.OnboardingScreen
import com.example.notesapp.ui.auth.screen.RestoringScreen
import com.example.notesapp.ui.auth.viewmodel.AccountUi
import com.example.notesapp.ui.editor.screen.EditorLinkRoutes
import com.example.notesapp.ui.editor.screen.EditorScreen
import com.example.notesapp.ui.editor.screen.LinkPickerCallbacks
import com.example.notesapp.ui.editor.screen.LinkPickerScreenContent
import com.example.notesapp.ui.editor.viewmodel.EditorAccess
import com.example.notesapp.ui.editor.viewmodel.EditorInitialNote
import com.example.notesapp.ui.editor.viewmodel.EditorSource
import com.example.notesapp.ui.editor.viewmodel.EditorViewModel
import com.example.notesapp.ui.editor.viewmodel.LinkPickerViewModel
import com.example.notesapp.ui.folders.viewmodel.FoldersViewModel
import com.example.notesapp.ui.items.screen.ItemActions
import com.example.notesapp.ui.items.viewmodel.ItemActionsViewModel
import com.example.notesapp.ui.navigation.AppScreen
import com.example.notesapp.ui.notes.viewmodel.HomeUiState
import com.example.notesapp.ui.notes.viewmodel.HomeViewModel
import com.example.notesapp.ui.tabs.screen.FoldersActions
import com.example.notesapp.ui.tabs.screen.MainTabsScreen
import com.example.notesapp.ui.tabs.screen.ThemeControls
import com.example.notesapp.ui.tabs.viewmodel.TabSelectionViewModel
import com.example.notesapp.ui.theme.AppColors
import com.example.notesapp.ui.theme.AppTheme
import com.example.notesapp.ui.theme.viewmodel.ThemeViewModel
import dagger.hilt.android.AndroidEntryPoint
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var editorDrafts: EditorDraftUseCase

    @Inject lateinit var loadEditorNote: LoadEditorNoteUseCase

    @Inject lateinit var syncNote: NoteSyncUseCase

    @Inject lateinit var loadLinkCandidates: LoadLinkCandidatesUseCase

    @Inject lateinit var blockEngines: BlockEngines

    private val themes: ThemeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NativeFormulaValidator.initialize(applicationContext)
        applyTheme(resources.configuration)
        val editorUseCases = EditorUseCases(loadEditorNote, syncNote, loadLinkCandidates, blockEngines)
        setContent {
            val theme by themes.state.collectAsStateWithLifecycle()
            // A new choice takes effect at once, on the screen that is showing (settings-tab#AC-016).
            LaunchedEffect(theme.choice) { applyTheme(resources.configuration) }
            val controls = ThemeControls(theme, themes::openChoices, themes::dismissChoices, themes::choose)
            AppTheme { AppHost(editorDrafts, editorUseCases, controls) }
        }
    }

    // A device theme change arrives here instead of recreating the activity, so the screen and its input stay.
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyTheme(newConfig)
    }

    private fun applyTheme(configuration: Configuration) {
        val deviceDark =
            configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val dark = themes.state.value.choice.isDark(deviceDark)
        AppColors.isDark = dark
        // Edge-to-edge: the screens paint their background behind the transparent system bars, whose icons must
        // contrast with it.
        val bars = if (dark) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        // Platform menus and the window behind the screens follow as well.
        val overlay =
            if (dark) R.style.ThemeOverlay_NotesTakingApp_Dark else R.style.ThemeOverlay_NotesTakingApp_Light
        theme.applyStyle(overlay, true)
        window.setBackgroundDrawable(ColorDrawable(AppColors.Background.toArgb()))
    }
}

@Composable
private fun SignedInHome(
    account: AccountUi,
    sessionKey: Long,
    onSignOut: () -> Unit,
    editorDrafts: EditorDraftUseCase,
    editorUseCases: EditorUseCases,
    theme: ThemeControls
) {
    // Activity-scoped, so the titles survive tab changes; the model drops them when the session changes.
    val home: HomeViewModel = hiltViewModel()
    val homeState by home.uiState.collectAsStateWithLifecycle()
    // Collected immediately, so the text field receives each edit in order and keeps its cursor.
    val homeSearchQuery by home.searchQuery.collectAsStateWithLifecycle(context = Dispatchers.Main.immediate)
    val items: ItemActionsViewModel = hiltViewModel()
    val itemState by items.uiState.collectAsStateWithLifecycle()
    val itemActions = remember(items) {
        ItemActions(
            onDismiss = items::dismiss,
            onFavorite = items::toggleFavorite,
            onMove = items::openMove,
            onDescription = items::startDescription,
            onRename = items::startRename,
            onArchive = items::archive,
            onValueChange = items::changeValue,
            onSave = items::save,
            onSelectDestination = items::select,
            onConfirmMove = items::confirmMove,
            onCloseMove = items::closeMove,
            onRetryDestinations = items::retryDestinations,
            onDismissError = items::dismissError
        )
    }
    val folders: FoldersViewModel = hiltViewModel()
    // Collected immediately for the same reason as the Home query: it carries the Folders search field's text.
    val foldersState by folders.uiState.collectAsStateWithLifecycle(context = Dispatchers.Main.immediate)
    val navController = rememberNavController()
    val foldersActions = remember(folders, navController) {
        FoldersActions(
            onShown = folders::onShown,
            onHidden = folders::onHidden,
            onOpenCollection = folders::open,
            onCloseCollection = folders::close,
            onRetry = folders::retry,
            onToggle = folders::toggle,
            onAdd = folders::openAdd,
            onOptions = { id -> folders.targetFor(id)?.let(items::open) },
            onOpenNote = { id -> navController.navigate(NoteEditorRoutes.editor(id, false, false)) },
            onChooseKind = folders::chooseKind,
            onNameChange = folders::changeName,
            onCreate = folders::create,
            onDismissSheet = folders::dismissSheet,
            onSearchQueryChange = folders::updateSearchQuery
        )
    }
    // A note created from Folders opens in the editor.
    LaunchedEffect(folders, navController) {
        folders.createdNotes.collect { id -> navController.navigate(NoteEditorRoutes.editor(id, false, false)) }
    }
    NavHost(
        navController = navController,
        startDestination = NoteEditorRoutes.TABS,
        modifier = Modifier.fillMaxSize()
    ) {
        composable(NoteEditorRoutes.TABS) {
            MainTabsScreen(
                account = account,
                onSignOut = onSignOut,
                theme = theme,
                homeState = homeState,
                onRetryHome = home::retry,
                onSelectHomeFolder = home::selectFolder,
                onOpenHomeNoteOptions = { id -> home.targetFor(id)?.let(items::open) },
                onOpenNote = { id ->
                    val local = (homeState as? HomeUiState.Loaded)
                        ?.notes?.firstOrNull { it.id == id }?.isLocalDraft == true
                    navController.navigate(NoteEditorRoutes.editor(id, isNew = false, isLocalDraft = local))
                },
                onNewNote = {
                    navController.navigate(
                        NoteEditorRoutes.editor(UUID.randomUUID().toString(), isNew = true, isLocalDraft = false)
                    )
                },
                foldersState = foldersState,
                foldersActions = foldersActions,
                itemState = itemState,
                itemActions = itemActions,
                model = viewModel<TabSelectionViewModel>(key = "sample_tabs_$sessionKey"),
                homeSearchQuery = homeSearchQuery,
                onHomeSearchQueryChange = home::updateSearchQuery
            )
        }
        composable(
            route = NoteEditorRoutes.EDITOR,
            arguments = listOf(
                navArgument(NoteEditorRoutes.NOTE_ID) { type = NavType.StringType },
                navArgument(NoteEditorRoutes.NEW_NOTE) {
                    type = NavType.BoolType
                    defaultValue = false
                },
                navArgument(NoteEditorRoutes.LOCAL_DRAFT) {
                    type = NavType.BoolType
                    defaultValue = false
                }
            )
        ) { entry ->
            val noteId = entry.arguments?.getString(NoteEditorRoutes.NOTE_ID).orEmpty()
            val isNew = entry.arguments?.getBoolean(NoteEditorRoutes.NEW_NOTE) == true
            val isLocalDraft = entry.arguments?.getBoolean(NoteEditorRoutes.LOCAL_DRAFT) == true
            val bound = remember(entry, editorDrafts) { editorDrafts.bindToCurrentSession() }
            // A note saved while this entry was open is read from the service if the process is recreated.
            val wasSynced = remember(entry) { entry.savedStateHandle.get<Boolean>(NoteEditorRoutes.SYNCED) == true }
            val fromDevice = (isNew || isLocalDraft) && !wasSynced
            if (bound == null) {
                LaunchedEffect(entry) { navController.popBackStack() }
                RestoringScreen()
            } else {
                val initial = EditorInitialNote(
                    id = noteId,
                    access = if (fromDevice) EditorAccess.EDITABLE else EditorAccess.READ_ONLY,
                    isNew = isNew,
                    source = if (fromDevice) EditorSource.LOCAL else EditorSource.REMOTE
                )
                val factory = remember(initial, bound, editorUseCases) {
                    SingleViewModelFactory {
                        EditorViewModel(
                            initial,
                            bound,
                            editorUseCases.load,
                            editorUseCases.sync,
                            NativeFormulaValidator,
                            editorUseCases.engines,
                            entry.savedStateHandle
                        )
                    }
                }
                val editor: EditorViewModel = viewModel(
                    viewModelStoreOwner = entry,
                    key = "editor_$noteId",
                    factory = factory
                )
                val editorState by editor.state.collectAsStateWithLifecycle()
                LaunchedEffect(editorState.synced) {
                    if (editorState.synced) entry.savedStateHandle[NoteEditorRoutes.SYNCED] = true
                }
                // The picker hands its choice back through this entry.
                val picked by entry.savedStateHandle.getStateFlow<String?>(NoteEditorRoutes.PICKED_ID, null)
                    .collectAsStateWithLifecycle()
                LaunchedEffect(picked, editorState.loading) {
                    val targetId = picked
                    if (targetId != null && !editorState.loading) {
                        val title = entry.savedStateHandle.get<String>(NoteEditorRoutes.PICKED_TITLE).orEmpty()
                        editor.linkActions.insert(targetId, title)
                        entry.savedStateHandle[NoteEditorRoutes.PICKED_ID] = null
                    }
                }
                EditorScreen(
                    editor,
                    hiltViewModel(),
                    EditorLinkRoutes(
                        pick = { navController.navigate(NoteEditorRoutes.linkPicker(noteId, editorState.title)) },
                        open = { navController.navigate(NoteEditorRoutes.editor(it, false, false)) }
                    )
                ) {
                    navController.popBackStack()
                    home.refreshDrafts()
                }
            }
        }
        linkPickerDestination(navController, editorDrafts, editorUseCases)
    }
}

private fun NavGraphBuilder.linkPickerDestination(
    navController: NavController,
    editorDrafts: EditorDraftUseCase,
    editorUseCases: EditorUseCases
) {
    composable(
        route = NoteEditorRoutes.LINK_PICKER,
        arguments = listOf(
            navArgument(NoteEditorRoutes.NOTE_ID) { type = NavType.StringType },
            navArgument(NoteEditorRoutes.TITLE) {
                type = NavType.StringType
                defaultValue = ""
            }
        )
    ) { entry ->
        val noteId = entry.arguments?.getString(NoteEditorRoutes.NOTE_ID).orEmpty()
        val generation = remember(entry) { editorDrafts.bindToCurrentSession()?.sessionGeneration }
        if (generation == null) {
            LaunchedEffect(entry) { navController.popBackStack() }
            RestoringScreen()
        } else {
            val picker: LinkPickerViewModel = viewModel(
                viewModelStoreOwner = entry,
                key = "link_picker_$noteId",
                factory = remember(noteId, generation) {
                    SingleViewModelFactory {
                        LinkPickerViewModel(noteId, generation, editorUseCases.linkCandidates)
                    }
                }
            )
            val state by picker.state.collectAsStateWithLifecycle(context = Dispatchers.Main.immediate)
            val untitled = stringResource(R.string.home_untitled_note)
            LinkPickerScreenContent(
                state,
                entry.arguments?.getString(NoteEditorRoutes.TITLE).orEmpty(),
                LinkPickerCallbacks(
                    back = { navController.popBackStack() },
                    search = picker::search,
                    retry = picker::load,
                    pick = { note ->
                        navController.previousBackStackEntry?.savedStateHandle?.let {
                            it[NoteEditorRoutes.PICKED_TITLE] = note.title ?: untitled
                            it[NoteEditorRoutes.PICKED_ID] = note.id
                        }
                        navController.popBackStack()
                    }
                )
            )
        }
    }
}

// Signed-in screens exist only while a session does, so back from Home can never reveal onboarding.
@Composable
private fun AppHost(editorDrafts: EditorDraftUseCase, editorUseCases: EditorUseCases, theme: ThemeControls) {
    AuthRoot { state, onSignIn, onSignOut ->
        when (state.screen) {
            AppScreen.RESTORING -> RestoringScreen()
            AppScreen.ONBOARDING -> OnboardingScreen(state.onboarding, onSignIn)
            AppScreen.SIGNED_IN -> SignedInHome(
                state.account,
                state.sessionKey,
                onSignOut,
                editorDrafts,
                editorUseCases,
                theme
            )
        }
    }
}

private class EditorUseCases(
    val load: LoadEditorNoteUseCase,
    val sync: NoteSyncUseCase,
    val linkCandidates: LoadLinkCandidatesUseCase,
    val engines: BlockEngines
)

private object NoteEditorRoutes {
    const val TABS = "note_tabs"
    const val EDITOR = "note_editor/{noteId}?newNote={newNote}&localDraft={localDraft}"
    const val NOTE_ID = "noteId"
    const val NEW_NOTE = "newNote"
    const val LOCAL_DRAFT = "localDraft"
    const val SYNCED = "synced"
    const val LINK_PICKER = "link_picker/{noteId}?title={title}"
    const val TITLE = "title"
    const val PICKED_ID = "linkTargetId"
    const val PICKED_TITLE = "linkTargetTitle"

    fun linkPicker(noteId: String, title: String): String =
        "link_picker/${Uri.encode(noteId)}?title=${Uri.encode(title)}"

    fun editor(noteId: String, isNew: Boolean, isLocalDraft: Boolean): String =
        "note_editor/${Uri.encode(noteId)}?newNote=$isNew&localDraft=$isLocalDraft"
}

// Builds the one view model a destination owns.
private class SingleViewModelFactory(private val build: () -> ViewModel) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T = requireNotNull(modelClass.cast(build()))
}
