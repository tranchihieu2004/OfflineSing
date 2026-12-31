package com.tranchihieu.offlinesing.feature.player

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.PI
import kotlin.math.sin

/** How much the card draws in on the way, as if it were lifted off the screen. */
private const val PULL_IN = 0.08f

/** Share of the way over which the card fades in above the place it grows from. */
private const val FADE_SHARE = 0.25f

private val CORNER = 32.dp

/**
 * Where the player is drawn on its way between a small place on the screen and the whole of it.
 * The content keeps its full size and is scaled to the width of the card, then cut off at [height].
 */
internal data class MorphFrame(
    val left: Float,
    val top: Float,
    val scale: Float,
    val height: Float,
    val corner: Float,
    val alpha: Float,
)

/** How solid something is that fades in over the first part of the way. */
internal fun fadeAt(progress: Float): Float {
    val share = (progress / FADE_SHARE).coerceIn(0f, 1f)
    return share * share * (3 - 2 * share)
}

/**
 * @param anchor the place the card grows from and shrinks into
 * @param progress 0 at the anchor, 1 filling the screen, a little more while a spring overshoots
 */
internal fun morphFrame(anchor: Rect, screen: Size, progress: Float, corner: Float): MorphFrame {
    val drawnIn = 1f - PULL_IN * sin(PI.toFloat() * progress.coerceIn(0f, 1f))
    val width = lerp(anchor.width, screen.width, progress) * drawnIn
    val height = lerp(anchor.height, screen.height, progress) * drawnIn
    val centerX = lerp(anchor.center.x, screen.width / 2, progress)
    val centerY = lerp(anchor.center.y, screen.height / 2, progress)
    return MorphFrame(
        left = centerX - width / 2,
        top = centerY - height / 2,
        scale = width / screen.width,
        height = height,
        corner = if (progress >= 0.999f) 0f else corner,
        alpha = fadeAt(progress),
    )
}

/** A rounded card as wide as the content and [height] tall, counted from its top. */
private class TopCard(private val height: Float, private val corner: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(0f, 0f, size.width, height, CornerRadius(corner)))
}

/** Draws a full screen element on its way out of, or back into, the sheet's anchor. */
internal fun Modifier.morph(sheet: SheetState): Modifier = graphicsLayer {
    // Before the bar has been measured, the card comes from a strip along the bottom.
    val anchor = sheet.anchor.takeUnless { it.isEmpty }
        ?: Rect(0f, size.height - 80.dp.toPx(), size.width, size.height)
    val frame = morphFrame(anchor, size, 1f - sheet.hidden, CORNER.toPx())
    transformOrigin = TransformOrigin(0f, 0f)
    translationX = frame.left
    translationY = frame.top
    scaleX = frame.scale
    scaleY = frame.scale
    alpha = frame.alpha
    clip = true
    shape = TopCard(frame.height / frame.scale, frame.corner / frame.scale)
}
