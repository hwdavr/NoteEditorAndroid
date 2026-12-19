package com.example.notesapp

import android.animation.ValueAnimator
import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.ui.components.Shimmer
import com.example.notesapp.ui.components.ShimmerBlock
import com.example.notesapp.ui.editor.screen.EditorCallbacks
import com.example.notesapp.ui.editor.screen.EditorScreenContent
import com.example.notesapp.ui.editor.viewmodel.EditorUiState
import com.example.notesapp.ui.theme.AppColors
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

// Run by the harness with the system animator duration scale set to 0 before the instrumentation process starts:
// ValueAnimator reads that setting when the process starts, so a test cannot switch it on its own. Each test checks
// the precondition first and fails loudly when the setting was not applied.
class NoteEditorReducedMotionTest {
    @get:Rule
    val compose = createComposeRule()

    // note-editor#AC-085 intent#SC-003
    @Test
    fun editorSkeletonStaysStaticWhenTheSystemAnimatorScaleIsZero() {
        assertFalse(
            "Run with animator_duration_scale 0; ValueAnimator reports animators enabled",
            ValueAnimator.areAnimatorsEnabled()
        )
        compose.mainClock.autoAdvance = false
        compose.setContent { EditorScreenContent(loadingState(), callbacks) }
        val first = pixelsOf("editor_loading_skeleton")
        compose.mainClock.advanceTimeBy(700)
        compose.waitForIdle()
        assertArrayEquals("Skeleton must not move under reduced motion", first, pixelsOf("editor_loading_skeleton"))
    }

    // note-editor#AC-105 intent#SC-004
    @Test
    fun everySharedShimmerStaysStaticWhenTheSystemAnimatorScaleIsZero() {
        assertFalse(
            "Run with animator_duration_scale 0; ValueAnimator reports animators enabled",
            ValueAnimator.areAnimatorsEnabled()
        )
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Shimmer(
                listOf(ShimmerBlock(top = 0.dp, height = 40.dp, cornerRadius = 8.dp)),
                AppColors.Gray,
                AppColors.Surface,
                Modifier.size(200.dp, 40.dp).testTag("shared_shimmer_probe")
            )
        }
        val first = pixelsOf("shared_shimmer_probe")
        compose.mainClock.advanceTimeBy(700)
        compose.waitForIdle()
        assertArrayEquals("Shared shimmer must not move under reduced motion", first, pixelsOf("shared_shimmer_probe"))
    }

    private val callbacks = EditorCallbacks(
        title = {},
        body = { _, _ -> },
        back = {},
        more = {},
        dismissMore = {},
        retryLoad = {},
        retryLeave = {},
        discard = {}
    )

    private fun loadingState() = EditorUiState(title = "", body = StyledText.plain(""), loading = true)

    private fun pixelsOf(tag: String): IntArray {
        val bitmap: Bitmap = compose.onNodeWithTag(tag).captureToImage().asAndroidBitmap()
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return pixels
    }
}
