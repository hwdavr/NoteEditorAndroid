package com.example.notesapp.ui.components

import android.animation.ValueAnimator
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import com.example.notesapp.ui.theme.AppColors

// The sweep of the loading placeholders: Home's timing and travel, shared by every placeholder.
internal const val SHIMMER_SWEEP_MILLIS = 1400
internal const val SHIMMER_START_PX = -300f
internal const val SHIMMER_END_PX = 600f
internal const val SHIMMER_BAND_PX = 180f

// Whether the system asks for no animation: the animator switch (Settings > animation scale, battery saver).
// This is the only place the setting is read.
internal class ReducedMotionReader(private val animatorsEnabled: () -> Boolean) {
    fun isReduced(): Boolean = !animatorsEnabled()

    companion object {
        fun system(): ReducedMotionReader = ReducedMotionReader { ValueAnimator.areAnimatorsEnabled() }
    }
}

// A host (a test or a preview) may supply its own reader; null means the system setting.
internal val LocalReducedMotion = staticCompositionLocalOf<ReducedMotionReader?> { null }

// The sweep position in 0..1, restarting every SHIMMER_SWEEP_MILLIS; null while motion is reduced, so callers draw
// the plain fill. The setting is read when the placeholder appears.
@Composable
internal fun rememberShimmerSweep(): State<Float>? {
    val injected = LocalReducedMotion.current
    val reduced = remember(injected) { (injected ?: ReducedMotionReader.system()).isReduced() }
    if (reduced) return null
    val transition = rememberInfiniteTransition(label = "shimmer")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(SHIMMER_SWEEP_MILLIS, easing = LinearEasing), RepeatMode.Restart),
        label = "shimmer sweep"
    )
}

private fun sweepBrush(base: Color, highlight: Color, position: Float): Brush = Brush.linearGradient(
    colors = listOf(base, highlight, base),
    start = Offset(position - SHIMMER_BAND_PX, 0f),
    end = Offset(position, SHIMMER_BAND_PX)
)

// A brush for blocks that each draw the sweep in their own coordinates (Home's folder strip): the diagonal highlight
// over the caller's base color, or the plain base color while motion is reduced.
@Composable
internal fun rememberShimmerBrush(base: Color, highlight: Color): Brush {
    val (fill, shine) = AppColors.shimmer(base, highlight)
    val sweep = rememberShimmerSweep() ?: return SolidColor(fill)
    val position = SHIMMER_START_PX + (SHIMMER_END_PX - SHIMMER_START_PX) * sweep.value
    return sweepBrush(fill, shine, position)
}

// One placeholder block of a shimmer surface. A fixed width wins over the fraction of the surface width.
internal data class ShimmerBlock(
    val top: Dp,
    val height: Dp,
    val cornerRadius: Dp,
    val widthFraction: Float = 1f,
    val width: Dp = Dp.Unspecified
)

// Draws every block on ONE surface with one sweep that crosses all of them. The blocks start at the reading edge, so
// the surface mirrors in right-to-left layouts. The caller sizes the surface and supplies colors and corner radii.
@Composable
internal fun Shimmer(blocks: List<ShimmerBlock>, base: Color, highlight: Color, modifier: Modifier = Modifier) {
    val (surface, shine) = AppColors.shimmer(base, highlight)
    val sweep = rememberShimmerSweep()
    Canvas(modifier) {
        val fill = sweep?.let {
            // The diagonal band must leave the far corner: travel the width plus the height plus the band.
            val end = size.width + size.height + SHIMMER_BAND_PX
            sweepBrush(surface, shine, SHIMMER_START_PX + (end - SHIMMER_START_PX) * it.value)
        } ?: SolidColor(surface)
        val rtl = layoutDirection == LayoutDirection.Rtl
        blocks.forEach { block ->
            val width = if (block.width == Dp.Unspecified) size.width * block.widthFraction else block.width.toPx()
            val radius = block.cornerRadius.toPx()
            drawRoundRect(
                brush = fill,
                topLeft = Offset(if (rtl) size.width - width else 0f, block.top.toPx()),
                size = Size(width, block.height.toPx()),
                cornerRadius = CornerRadius(radius, radius)
            )
        }
    }
}
