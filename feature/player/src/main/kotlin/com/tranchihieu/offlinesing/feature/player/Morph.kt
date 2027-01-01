package com.tranchihieu.offlinesing.feature.player

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.drawscope.Stroke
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
private const val FADE_SHARE = 0.15f

private val CORNER = 32.dp

/**
 * Where the player is drawn on its way between a small place on the screen and the whole of it.
 * The card takes the shape of that place, and the content shrinks as a whole to stay inside it.
 */
internal data class MorphFrame(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
    val scale: Float,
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
internal fun morphFrame(
    anchor: Rect,
    screen: Size,
    progress: Float,
    corner: Float,
    pullIn: Float = PULL_IN,
): MorphFrame {
    val drawnIn = 1f - pullIn * sin(PI.toFloat() * progress.coerceIn(0f, 1f))
    val width = lerp(anchor.width, screen.width, progress) * drawnIn
    val height = lerp(anchor.height, screen.height, progress) * drawnIn
    val centerX = lerp(anchor.center.x, screen.width / 2, progress)
    val centerY = lerp(anchor.center.y, screen.height / 2, progress)
    return MorphFrame(
        left = centerX - width / 2,
        top = centerY - height / 2,
        width = width,
        height = height,
        scale = minOf(width / screen.width, height / screen.height),
        corner = if (progress >= 0.999f) 0f else corner,
        alpha = fadeAt(progress),
    )
}

/** A rounded card in the top left corner of the layer. */
internal class Card(private val width: Float, private val height: Float, private val corner: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(0f, 0f, width, height, CornerRadius(corner)))
}

private fun Density.frameOn(sheet: SheetState, screen: Size): MorphFrame {
    // Before the bar has been measured, the card comes from a strip along the bottom.
    val anchor = sheet.anchor.takeUnless { it.isEmpty }
        ?: Rect(0f, screen.height - 80.dp.toPx(), screen.width, screen.height)
    // Pieces on their way to the bar travel in straight lines, which the card must not cut across.
    val pullIn = if (sheet.sharing) 0f else PULL_IN
    return morphFrame(anchor, screen, 1f - sheet.hidden, CORNER.toPx(), pullIn)
}

/** Draws a full screen surface as the card on its way out of, or back into, the sheet's anchor. */
internal fun Modifier.morphCard(sheet: SheetState): Modifier = graphicsLayer {
    val frame = frameOn(sheet, size)
    translationX = frame.left
    translationY = frame.top
    // On the way to and from the bar only the background is faded and cut to the card: the pieces
    // stay solid, and may run a little ahead of it.
    alpha = if (sheet.sharing) 1f else frame.alpha
    clip = !sheet.sharing
    shape = Card(frame.width, frame.height, frame.corner)
}

/** The background of a [morphCard]. */
internal fun Modifier.morphBackground(sheet: SheetState, edge: Color): Modifier = graphicsLayer {
    if (!sheet.sharing) return@graphicsLayer
    val frame = frameOn(sheet, size)
    alpha = fadeAt(1f - sheet.hidden)
    clip = true
    shape = Card(frame.width, frame.height, frame.corner)
}.drawWithContent {
    drawContent()
    // The card keeps an outline, as the bar it turns into has one.
    if (sheet.sharing && sheet.hidden > 0f) {
        val frame = frameOn(sheet, size)
        drawRoundRect(
            color = edge,
            size = Size(frame.width, frame.height),
            cornerRadius = CornerRadius(frame.corner),
            // Half of the line falls outside the card and is cut off.
            style = Stroke(2.dp.toPx()),
        )
    }
}

/**
 * What a [morphCard] holds. Growing out of a row it shrinks as a whole, centred in the card. On the
 * way to and from the bar it stays where it is on the screen, and its pieces move by themselves.
 */
internal fun Modifier.morphContent(sheet: SheetState): Modifier = graphicsLayer {
    val frame = frameOn(sheet, size)
    transformOrigin = TransformOrigin(0f, 0f)
    if (sheet.sharing) {
        translationX = -frame.left
        translationY = -frame.top
    } else {
        scaleX = frame.scale
        scaleY = frame.scale
        translationX = (frame.width - size.width * frame.scale) / 2
        translationY = (frame.height - size.height * frame.scale) / 2
    }
}
