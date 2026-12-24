package com.example.notesapp

import android.animation.ValueAnimator
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.ui.editor.screen.EditorCallbacks
import com.example.notesapp.ui.editor.screen.EditorScreenContent
import com.example.notesapp.ui.editor.viewmodel.EditorUiState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

// Control for NoteEditorReducedMotionTest: run with animator_duration_scale 1. The skeleton must sweep, which proves
// that the frame comparison in the reduced-motion test can detect motion.
private const val MOTION_MESSAGE = "Run with animator_duration_scale 1; ValueAnimator reports animators disabled"

class NoteEditorMotionAllowedTest {
    // The runner turns animations off, so this test turns the animator on for itself, before the screen exists.
    @get:Rule(order = 0)
    val motion = AnimatorScaleRule(1f)

    @get:Rule(order = 1)
    val compose = createComposeRule()

    // note-editor#AC-085 intent#SC-003
    @Test
    fun editorSkeletonSweepsWhenMotionIsAllowed() {
        val message = "Run with animator_duration_scale 1; ValueAnimator reports animators disabled"
        assertTrue(message, ValueAnimator.areAnimatorsEnabled())
        compose.mainClock.autoAdvance = false
        compose.setContent {
            EditorScreenContent(EditorUiState(title = "", body = StyledText.plain(""), loading = true), callbacks)
        }
        val first = pixelsOf("editor_loading_skeleton")
        compose.mainClock.advanceTimeBy(700)
        compose.waitForIdle()
        val after = pixelsOf("editor_loading_skeleton")
        assertFalse("Skeleton must sweep while motion is allowed", first.contentEquals(after))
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

    private fun pixelsOf(tag: String): IntArray {
        val bitmap: Bitmap = compose.onNodeWithTag(tag).captureToImage().asAndroidBitmap()
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return pixels
    }
}
