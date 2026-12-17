package com.example.notesapp

import com.example.notesapp.domain.auth.model.AccountProfile
import com.example.notesapp.domain.auth.model.SessionState
import com.example.notesapp.domain.auth.model.SignInResult
import com.example.notesapp.domain.auth.model.SignOutResult
import com.example.notesapp.domain.auth.repository.SessionRepository
import com.example.notesapp.domain.notes.ItemChangeBus
import com.example.notesapp.domain.notes.ItemsChanged
import com.example.notesapp.domain.notes.model.CollectionItemType
import com.example.notesapp.domain.notes.model.Collections
import com.example.notesapp.domain.notes.model.CollectionsResult
import com.example.notesapp.domain.notes.model.CreateItemResult
import com.example.notesapp.domain.notes.model.ItemChange
import com.example.notesapp.domain.notes.model.ItemChangeResult
import com.example.notesapp.domain.notes.model.TreeItem
import com.example.notesapp.domain.notes.repository.CollectionsRepository
import com.example.notesapp.domain.notes.repository.ItemActionsRepository
import com.example.notesapp.ui.items.viewmodel.BusyAction
import com.example.notesapp.ui.items.viewmodel.EditField
import com.example.notesapp.ui.items.viewmodel.ItemActionsUiState
import com.example.notesapp.ui.items.viewmodel.ItemActionsViewModel
import com.example.notesapp.ui.items.viewmodel.ItemSheetUi
import com.example.notesapp.ui.items.viewmodel.ItemTarget
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ItemActionsViewModelTest {
    private class FakeSessions : SessionRepository {
        val flow = MutableStateFlow<SessionState>(SessionState.SignedIn(1, AccountProfile(null, null)))
        override val state: StateFlow<SessionState> = flow

        override suspend fun restore() = Unit

        override suspend fun signIn(): SignInResult = SignInResult.BUSY

        override suspend fun signOut(): SignOutResult = SignOutResult.NOT_SIGNED_IN

        override suspend fun expire(generation: Long) = Unit
    }

    private class FakeItems : ItemActionsRepository {
        val calls = mutableListOf<Triple<String, Long, ItemChange>>()
        var next: suspend () -> ItemChangeResult = { ItemChangeResult.Applied }

        override suspend fun change(
            generation: Long,
            itemId: String,
            version: Long,
            change: ItemChange
        ): ItemChangeResult {
            calls.add(Triple(itemId, version, change))
            return next()
        }
    }

    private class FakeCollections : CollectionsRepository {
        var next: suspend () -> CollectionsResult = { CollectionsResult.Loaded(Collections(tree = tree)) }

        override suspend fun loadCollections(generation: Long): CollectionsResult = next()

        override suspend fun createItem(
            generation: Long,
            type: CollectionItemType,
            parentId: String?,
            name: String,
            sortKey: String,
            clientId: String
        ): CreateItemResult = CreateItemResult.Created("new-id")
    }

    private val sessions = FakeSessions()
    private val items = FakeItems()
    private val collections = FakeCollections()
    private val bus = ItemChangeBus()

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun tearDown() = Dispatchers.resetMain()

    private fun model() = ItemActionsViewModel(sessions, items, collections, bus)

    private val folder = ItemTarget("work", CollectionItemType.FOLDER, "Work", 4, false, null, "About work")
    private val note = ItemTarget("plan", CollectionItemType.NOTE, "Plan", 7, true, "trips")

    @Test
    fun openShowsTheActionsSheet() {
        val model = model()
        model.open(note)
        assertEquals(ItemSheetUi.Actions(note), model.uiState.value.sheet)
        model.dismiss()
        assertNull(model.uiState.value.sheet)
        assertTrue(items.calls.isEmpty())
    }

    @Test
    fun favoriteSendsTheOppositeAndAnnounces() = runTest {
        val announced = mutableListOf<ItemsChanged>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { bus.changes.collect { announced.add(it) } }
        val model = model()
        model.open(note)
        model.toggleFavorite()

        assertEquals(listOf(Triple("plan", 7L, ItemChange.Favorite(false))), items.calls)
        assertNull(model.uiState.value.sheet)
        assertEquals(listOf(ItemsChanged()), announced)
    }

    @Test
    fun busyRowBlocksDismissAndSecondAction() {
        val gate = CompletableDeferred<ItemChangeResult>()
        items.next = { gate.await() }
        val model = model()
        model.open(folder)
        model.archive()
        model.dismiss()
        model.toggleFavorite()
        model.openMove()

        assertEquals(ItemSheetUi.Actions(folder, BusyAction.ARCHIVE), model.uiState.value.sheet)
        assertEquals(1, items.calls.size)
        gate.complete(ItemChangeResult.Applied)
        assertNull(model.uiState.value.sheet)
    }

    @Test
    fun favoriteOrArchiveFailureShowsTheDialog() {
        items.next = { ItemChangeResult.Failed }
        val model = model()
        model.open(folder)
        model.archive()

        assertNull(model.uiState.value.sheet)
        assertTrue(model.uiState.value.errorDialog)
        model.dismissError()
        assertFalse(model.uiState.value.errorDialog)
    }

    @Test
    fun readOnlyOrUnversionedTargetsDoNothing() {
        val model = model()
        model.open(note.copy(editable = false))
        model.archive()
        model.toggleFavorite()
        model.startRename()
        model.open(note.copy(version = null))
        assertTrue(items.calls.isEmpty())
    }

    @Test
    fun renameNeedsAChangedNonBlankName() {
        val model = model()
        model.open(note)
        model.startRename()
        assertEquals("Plan", (model.uiState.value.sheet as ItemSheetUi.Edit).value)
        assertFalse((model.uiState.value.sheet as ItemSheetUi.Edit).canSave)
        model.changeValue("   ")
        model.save()
        model.changeValue(" Plan ")
        model.save()
        assertTrue(items.calls.isEmpty())

        model.changeValue("  Itinerary  ")
        model.save()
        assertEquals(listOf(Triple("plan", 7L, ItemChange.Rename("Itinerary"))), items.calls)
        assertNull(model.uiState.value.sheet)
    }

    @Test
    fun renameFailureKeepsTheFieldForRetry() {
        items.next = { ItemChangeResult.Failed }
        val model = model()
        model.open(note)
        model.startRename()
        model.changeValue("Itinerary")
        model.save()

        val edit = model.uiState.value.sheet as ItemSheetUi.Edit
        assertTrue(edit.failed)
        assertFalse(edit.saving)
        assertEquals("Itinerary", edit.value)

        items.next = { ItemChangeResult.Applied }
        model.save()
        assertEquals(2, items.calls.size)
        assertNull(model.uiState.value.sheet)
    }

    @Test
    fun descriptionIsFolderOnlyAndMayBeCleared() {
        val model = model()
        model.open(note)
        model.startDescription()
        assertTrue(model.uiState.value.sheet is ItemSheetUi.Actions)
        model.dismiss()

        model.open(folder)
        model.startDescription()
        val edit = model.uiState.value.sheet as ItemSheetUi.Edit
        assertEquals(EditField.DESCRIPTION, edit.editField)
        assertEquals("About work", edit.value)
        model.changeValue("")
        model.save()
        assertEquals(listOf(Triple("work", 4L, ItemChange.Description(""))), items.calls)
    }

    @Test
    fun saveIsIgnoredWhileSaving() {
        val gate = CompletableDeferred<ItemChangeResult>()
        items.next = { gate.await() }
        val model = model()
        model.open(note)
        model.startRename()
        model.changeValue("Itinerary")
        model.save()
        model.save()
        model.dismiss()
        model.changeValue("Other")

        assertEquals(1, items.calls.size)
        assertEquals("Itinerary", (model.uiState.value.sheet as ItemSheetUi.Edit).value)
        gate.complete(ItemChangeResult.Applied)
    }

    @Test
    fun moveListsDestinationsWithoutTheItemSubtree() {
        val model = model()
        model.open(folder)
        model.openMove()

        val move = model.uiState.value.move!!
        assertFalse(move.loading)
        assertEquals(
            listOf(null to true, "ideas" to false, "trips" to false),
            move.destinations.map { it.parentId to it.current }
        )
        assertTrue(move.destinations.none { it.parentId == "work" || it.parentId == "plans" })
    }

    @Test
    fun moveSelectsOnlyOtherDestinationsAndSendsOneRequest() = runTest {
        val announced = mutableListOf<ItemsChanged>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { bus.changes.collect { announced.add(it) } }
        val model = model()
        model.open(note)
        model.openMove()
        model.select("trips")
        assertFalse(model.uiState.value.move!!.hasSelection)
        model.select("ideas")
        assertTrue(model.uiState.value.move!!.canMove)
        model.confirmMove()

        assertEquals(listOf(Triple("plan", 7L, ItemChange.Move("ideas"))), items.calls)
        assertNull(model.uiState.value.move)
        assertEquals(listOf(ItemsChanged(expandFolderId = "ideas")), announced)
    }

    @Test
    fun moveToTheTopLevelSendsNullParent() {
        val model = model()
        model.open(note)
        model.openMove()
        model.select(null)
        model.confirmMove()
        assertEquals(ItemChange.Move(null), items.calls.single().third)
    }

    @Test
    fun moveFailureAllowsRetryAndBackLeavesPickerOnly() {
        items.next = { ItemChangeResult.Failed }
        val model = model()
        model.open(note)
        model.openMove()
        model.select("ideas")
        model.confirmMove()
        assertTrue(model.uiState.value.move!!.failed)
        assertFalse(model.uiState.value.move!!.moving)

        items.next = { ItemChangeResult.Applied }
        model.confirmMove()
        assertEquals(2, items.calls.size)
        assertNull(model.uiState.value.move)
    }

    @Test
    fun destinationsLoadFailureRetries() {
        collections.next = { CollectionsResult.Failed }
        val model = model()
        model.open(note)
        model.openMove()
        assertTrue(model.uiState.value.move!!.loadFailed)

        collections.next = { CollectionsResult.Loaded(Collections(tree = tree)) }
        model.retryDestinations()
        assertFalse(model.uiState.value.move!!.loadFailed)
        assertEquals(5, model.uiState.value.move!!.destinations.size)
    }

    @Test
    fun movePickerShowsLoadingUntilTheTreeArrives() {
        val gate = CompletableDeferred<CollectionsResult>()
        collections.next = { gate.await() }
        val model = model()
        model.open(note)
        model.openMove()
        assertTrue(model.uiState.value.move!!.loading)
        assertFalse(model.uiState.value.move!!.canMove)
        gate.complete(CollectionsResult.Loaded(Collections(tree = tree)))
        assertFalse(model.uiState.value.move!!.loading)
    }

    @Test
    fun backClosesThePickerButNotWhileMoving() {
        val gate = CompletableDeferred<ItemChangeResult>()
        items.next = { gate.await() }
        val model = model()
        model.open(note)
        model.openMove()
        model.select("ideas")
        model.confirmMove()
        model.closeMove()
        assertNotNull(model.uiState.value.move)
        gate.complete(ItemChangeResult.Failed)
        model.closeMove()
        assertNull(model.uiState.value.move)
    }

    @Test
    fun sessionChangeClosesEverything() {
        val gate = CompletableDeferred<ItemChangeResult>()
        items.next = { gate.await() }
        val model = model()
        model.open(note)
        model.toggleFavorite()
        sessions.flow.value = SessionState.SignedOut()

        assertEquals(ItemActionsUiState(), model.uiState.value)
        gate.complete(ItemChangeResult.Applied)
        assertEquals(ItemActionsUiState(), model.uiState.value)
    }

    @Test
    fun sessionEndedResultLeavesTheStateToTheSessionReset() {
        items.next = { ItemChangeResult.SessionEnded }
        val model = model()
        model.open(note)
        model.toggleFavorite()
        assertFalse(model.uiState.value.errorDialog)
    }

    private companion object {
        val tree = listOf(
            TreeItem("work", CollectionItemType.FOLDER, "Work", null, "a", 4),
            TreeItem("plans", CollectionItemType.FOLDER, "Plans", "work", "a", 1),
            TreeItem("ideas", CollectionItemType.FOLDER, "Ideas", null, "b", 2),
            TreeItem("trips", CollectionItemType.FOLDER, "Trips", null, "c", 3),
            TreeItem("plan", CollectionItemType.NOTE, "Plan", "trips", "a", 7)
        )
    }
}
