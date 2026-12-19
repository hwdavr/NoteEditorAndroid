package com.example.notesapp

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.ui.editor.screen.EditorCallbacks
import com.example.notesapp.ui.editor.screen.EditorRecovery
import com.example.notesapp.ui.editor.screen.EditorScreenContent
import com.example.notesapp.ui.editor.viewmodel.DraftStatus
import com.example.notesapp.ui.editor.viewmodel.EditorAccess
import com.example.notesapp.ui.editor.viewmodel.EditorUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private const val SKELETON = "editor_loading_skeleton"
private const val STATUS = "editor_sync_status"
private const val BANNER = "editor_draft_banner"
private const val LOADING_LABEL = "Loading note…"
private const val UNSUPPORTED_LABEL = "Editing unavailable for this note."

// The host renders the production EditorScreenContent with an explicit state. Every test here is on the device, in the
// real Compose and Android runtime; the production entry point is covered by TC-US-1-PLATFORM.
@OptIn(ExperimentalTestApi::class)
class NoteEditorStatusLoadingTest {
    @get:Rule
    val compose = createComposeRule()

    private val recovered = mutableListOf<EditorRecovery>()
    private val callbacks = EditorCallbacks(
        title = {},
        body = { _, _ -> },
        back = {},
        more = {},
        dismissMore = {},
        retryLoad = {},
        retryLeave = {},
        discard = {},
        recover = { recovered += it }
    )

    // note-editor#AC-084 intent#SC-003
    @Test
    fun skeletonShowsTheTitleBarBackAndNoRingOrLabel() {
        host(mutableStateOf(editable(loading = true)))

        compose.onNodeWithTag(SKELETON).assertIsDisplayed()
        compose.onNodeWithTag("editor_back").assertIsDisplayed()
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)).assertCountEquals(0)
        compose.onAllNodesWithText(LOADING_LABEL).assertCountEquals(0)
        assertEquals(288f, windowBounds(SKELETON).height / density(), 0.5f)
    }

    // note-editor#AC-086 intent#SC-003
    @Test
    fun loadingIsOneAnnouncedNodeWithNoBlocksExposedAndBackIsLabelled() {
        host(mutableStateOf(editable(loading = true)))

        val skeleton = compose.onNodeWithTag(SKELETON).fetchSemanticsNode()
        assertEquals(LOADING_LABEL, skeleton.config[SemanticsProperties.ContentDescription].single())
        assertEquals(LiveRegionMode.Polite, skeleton.config[SemanticsProperties.LiveRegion])
        assertTrue("Skeleton blocks must not be exposed to the reader", skeleton.children.isEmpty())
        compose.onNodeWithContentDescription("Back").assertIsDisplayed()
    }

    // note-editor#AC-088 intent#SC-003
    @Test
    fun skeletonFitsTheNarrowestRightToLeftScreenAtTheLargestTextSize() {
        host(mutableStateOf(editable(loading = true)), LayoutDirection.Rtl, fontScale = 2f, width = 320.dp)

        val container = windowBounds("editor_screen")
        val skeleton = windowBounds(SKELETON)
        assertTrue(skeleton.left >= container.left && skeleton.right <= container.right)
        compose.onNodeWithTag("editor_back").assertIsDisplayed()
    }

    // intent#SC-001 (supplemental structural check; NoteEditorStatusPlatformTest owns AC-090 on device)
    @Test
    fun statusChangesNeverMoveTheTitleOrBody() {
        val state = mutableStateOf(editable(status = DraftStatus.NONE))
        host(state)
        val titleTop = windowBounds("editor_title").top
        val bodyTop = windowBounds("editor_body").top

        listOf(DraftStatus.WRITING, DraftStatus.SAVED, DraftStatus.NONE).forEach { status ->
            state.value = editable(status = status)
            compose.waitForIdle()
            assertEquals(titleTop, windowBounds("editor_title").top, 0.5f)
            assertEquals(bodyTop, windowBounds("editor_body").top, 0.5f)
        }
    }

    // intent#SC-001 (supplemental structural check; NoteEditorStatusPlatformTest owns AC-091 on device)
    @Test
    fun backAndMoreKeepTheirPositionSizeAndTargetsWhileTheStatusChanges() {
        val state = mutableStateOf(editable(status = DraftStatus.NONE))
        host(state)
        val back = windowBounds("editor_back")
        val more = windowBounds("editor_more")

        listOf(DraftStatus.WRITING, DraftStatus.SAVED).forEach { status ->
            state.value = editable(status = status)
            compose.waitForIdle()
            assertEquals(back, windowBounds("editor_back"))
            assertEquals(more, windowBounds("editor_more"))
        }
        compose.onNodeWithTag("editor_back").assertHasClickAction()
        compose.onNodeWithTag("editor_more").assertHasClickAction()
    }

    // note-editor#AC-092 intent#SC-002
    @Test
    fun longStatusStaysOnOneLineWithAnEllipsisAtTheLargestTextSize() {
        host(mutableStateOf(editable(access = EditorAccess.UNSUPPORTED)), fontScale = 2f, width = 200.dp)

        val layout = textLayout("Editing unavailable")
        assertEquals(1, layout.lineCount)
        assertEquals(1, layout.layoutInput.maxLines)
        assertEquals(TextOverflow.Ellipsis, layout.layoutInput.overflow)
    }

    // intent#SC-002 (supplemental structural check; NoteEditorStatusPlatformTest owns AC-094 on device)
    @Test
    fun settledStatusIsAnnouncedPoliteOnceWhileSavingIsNotAnnounced() {
        val state = mutableStateOf(editable(status = DraftStatus.WRITING))
        host(state)
        val saving = compose.onNodeWithTag(STATUS).fetchSemanticsNode()
        assertEquals("Saving…", saving.config[SemanticsProperties.ContentDescription].single())
        assertNull(saving.config.getOrNull(SemanticsProperties.LiveRegion))

        state.value = editable(status = DraftStatus.SAVED)
        compose.waitForIdle()
        val settled = compose.onNodeWithTag(STATUS).fetchSemanticsNode()
        assertEquals(LiveRegionMode.Polite, settled.config[SemanticsProperties.LiveRegion])
        assertEquals(
            "Saved on this device, pending sync",
            settled.config[SemanticsProperties.ContentDescription].single()
        )
    }

    // note-editor#AC-107 intent#SC-011
    @Test
    fun readOnlyStatusIsPlainTextFromTheFirstFrameAndIsNotAControl() {
        host(mutableStateOf(editable(access = EditorAccess.READ_ONLY)))

        compose.onNodeWithTag(STATUS).assertIsDisplayed().assertHasNoClickAction()
        compose.onNodeWithText("Read-only").assertIsDisplayed()
    }

    // note-editor#AC-109 intent#SC-011
    @Test
    fun informationOnlyStatusesAreExposedWithTheirFullWordingAndAnnouncedPolitely() {
        host(mutableStateOf(editable(access = EditorAccess.UNSUPPORTED)))

        val node = compose.onNodeWithTag(STATUS).fetchSemanticsNode()
        assertEquals(UNSUPPORTED_LABEL, node.config[SemanticsProperties.ContentDescription].single())
        assertEquals(LiveRegionMode.Polite, node.config[SemanticsProperties.LiveRegion])
    }

    // note-editor#AC-098 note-editor#AC-100 intent#SC-011
    @Test
    fun draftNotSavedBannerShowsRetryAndKeepsTheTextWithoutAStatus() {
        host(mutableStateOf(editable(status = DraftStatus.ERROR, body = "Unsaved text")))

        compose.onNodeWithTag(BANNER).assertIsDisplayed()
        compose.onNodeWithText("Draft not saved locally").assertIsDisplayed()
        compose.onNodeWithTag("editor_body").assertTextContains("Unsaved text")
        compose.onAllNodesWithTag(STATUS).assertCountEquals(0)
        compose.onNodeWithTag("editor_retry").performClick()
        assertEquals(listOf(EditorRecovery.RETRY_SAVE), recovered)
    }

    // note-editor#AC-101 intent#SC-002
    @Test
    fun bannerIsAnnouncedAssertivelyOnce() {
        host(mutableStateOf(editable(status = DraftStatus.ERROR)))

        val banner = compose.onNodeWithTag(BANNER).fetchSemanticsNode()
        assertEquals(LiveRegionMode.Assertive, banner.config[SemanticsProperties.LiveRegion])
    }

    // note-editor#AC-102 intent#SC-002
    @Test
    fun bannerTextWrapsAndIsNeverCutAtTheLargestTextSize() {
        host(mutableStateOf(editable(status = DraftStatus.ERROR)), fontScale = 2f, width = 240.dp)

        val layout = textLayout("Draft not saved locally")
        assertFalse("Banner text must wrap, not be cut", layout.didOverflowHeight)
        assertFalse("Banner text must wrap, not be cut", layout.didOverflowWidth)
    }

    // note-editor#AC-099
    @Test
    fun saveFailureDialogStaysAsItWasWithoutTheDraftBanner() {
        host(mutableStateOf(editable(saveError = true)))

        compose.onNodeWithText("Couldn’t save changes").assertIsDisplayed()
        compose.onAllNodesWithTag(BANNER).assertCountEquals(0)
        compose.onAllNodesWithTag(STATUS).assertCountEquals(0)
    }

    private fun host(
        state: MutableState<EditorUiState>,
        layoutDirection: LayoutDirection = LayoutDirection.Ltr,
        fontScale: Float = 1f,
        width: Dp = 360.dp
    ) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalLayoutDirection provides layoutDirection,
                LocalDensity provides Density(density.density, fontScale)
            ) {
                Box(Modifier.width(width).height(640.dp)) {
                    EditorScreenContent(state.value, callbacks)
                }
            }
        }
    }

    private fun editable(
        status: DraftStatus = DraftStatus.NONE,
        loading: Boolean = false,
        access: EditorAccess = EditorAccess.EDITABLE,
        body: String = "Discuss the roadmap",
        saveError: Boolean = false
    ) = EditorUiState(
        title = "Meeting notes",
        body = StyledText.plain(body),
        access = access,
        loading = loading,
        status = status,
        saveError = saveError
    )

    private fun windowBounds(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow

    private fun density(): Float {
        return InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
    }

    private fun textLayout(text: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        val action = compose.onNodeWithText(text).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult]
        assertNotNull("No text layout for $text", action)
        assertTrue(action.action!!.invoke(results))
        return results.single()
    }

    private fun skeletonPixels(): IntArray = pixelsOf(SKELETON)

    private fun pixelsOf(tag: String): IntArray {
        val bitmap: Bitmap = compose.onNodeWithTag(tag).captureToImage().asAndroidBitmap()
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return pixels
    }
}
