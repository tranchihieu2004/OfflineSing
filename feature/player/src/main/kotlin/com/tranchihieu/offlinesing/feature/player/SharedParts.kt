package com.tranchihieu.offlinesing.feature.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.util.lerp

/*
 * The pieces that the mini player and the full player both have. While one turns into the other,
 * each piece travels from its place on the bar to its place on the screen.
 */

/** How a piece is made to cover its counterpart. */
internal enum class Fit {
    /** Grows as a whole, centre to centre: pictures and buttons. */
    WHOLE,

    /** Grows with its letters, keeping the start of the line in place. */
    TEXT,
}

internal enum class Part(val fit: Fit) {
    COVER(Fit.WHOLE),
    TITLE(Fit.TEXT),
    PLAY(Fit.WHOLE),
    NEXT(Fit.WHOLE),
    QUEUE(Fit.WHOLE),
}

/**
 * How to draw a piece of the player: scaled about [pivot], then moved by [shift].
 *
 * @param width how much of the piece's own width may show, which for a line of text starts as
 * narrow as its place on the bar
 */
internal data class PartTransform(
    val pivot: Offset,
    val scaleX: Float,
    val scaleY: Float,
    val shift: Offset,
    val width: Float,
)

// Letters of the two sizes differ only a little, whatever the number of lines.
private const val SMALLEST_TEXT = 0.7f
private const val LARGEST_TEXT = 1.2f

// Just past the sliver at which the player is composed, before anything has moved.
private const val SWAP_AT = 0.002f

// Pieces that the bar does not have come in over the last part of the way.
private const val LATE_FROM = 0.5f

/**
 * @param from where the piece is on the bar
 * @param to where it rests on the full player
 * @param progress 0 on the bar, 1 on the full player
 */
internal fun partTransform(from: Rect, to: Rect, fit: Fit, progress: Float): PartTransform {
    val start = if (fit == Fit.TEXT) from.centerLeft else from.center
    val end = if (fit == Fit.TEXT) to.centerLeft else to.center
    val scale = when (fit) {
        Fit.WHOLE -> from.width / to.width
        Fit.TEXT -> (from.height / to.height).coerceIn(SMALLEST_TEXT, LARGEST_TEXT)
    }
    // Pieces rise ahead of the card's size, which keeps the rows apart while they are still close.
    val risen = progress * (2f - progress)
    return PartTransform(
        pivot = end,
        scaleX = lerp(scale, 1f, progress),
        scaleY = lerp(scale, 1f, progress),
        shift = Offset((start.x - end.x) * (1f - progress), (start.y - end.y) * (1f - risen)),
        width = lerp(from.width / scale, to.width, progress).coerceAtMost(to.width),
    )
}

/**
 * Whether the player's pieces have replaced the bar's. They swap at once rather than fade, as two
 * copies of a piece would be seen apart while the finger pulls one of them away.
 */
internal fun takenOver(progress: Float): Boolean = progress > SWAP_AT

internal val LocalSheet = compositionLocalOf<SheetState?> { null }

/** A piece on the mini player. It steps aside while its counterpart is on the way. */
@Composable
internal fun Modifier.barPart(part: Part): Modifier {
    val sheet = LocalSheet.current ?: return this
    return onGloballyPositioned { coordinates ->
        // Counted from the bar itself, so that the jelly moving the bar does not count.
        sheet.barContent?.takeIf { it.isAttached }?.let {
            sheet.barParts[part] = it.localBoundingBoxOf(coordinates, clipBounds = false)
        }
    }.graphicsLayer {
        if (sheet.sharing && takenOver(1f - sheet.hidden) && part in sheet.playerParts) alpha = 0f
    }
}

/**
 * A piece on the full player.
 *
 * @param focus the part of the element that matches the piece on the bar, when not all of it does
 */
@Composable
internal fun Modifier.playerPart(part: Part, focus: (Rect) -> Rect = { it }): Modifier {
    val sheet = LocalSheet.current ?: return this
    return onGloballyPositioned { coordinates ->
        sheet.playerContent?.takeIf { it.isAttached }?.let {
            sheet.playerParts[part] = it.localBoundingBoxOf(coordinates, clipBounds = false)
        }
    }.graphicsLayer {
        if (!sheet.sharing) return@graphicsLayer
        val progress = 1f - sheet.hidden
        val bounds = sheet.playerParts[part]
        val from = sheet.barParts[part]?.translate(sheet.bar.topLeft)
        if (bounds == null || from == null) {
            alpha = fadeAt(progress)
            return@graphicsLayer
        }
        val transform = partTransform(from, focus(bounds), part.fit, progress)
        alpha = if (takenOver(progress)) 1f else 0f
        if (part.fit == Fit.TEXT && progress < 1f) {
            clip = true
            shape = Card(transform.width, bounds.height, corner = 0f)
        }
        transformOrigin = TransformOrigin(
            (transform.pivot.x - bounds.left) / bounds.width,
            (transform.pivot.y - bounds.top) / bounds.height,
        )
        scaleX = transform.scaleX
        scaleY = transform.scaleY
        translationX = transform.shift.x
        translationY = transform.shift.y
    }
}

/** For what sits at the top of the screen: it keeps to the top edge of the card instead. */
@Composable
internal fun Modifier.ridesCard(): Modifier {
    val sheet = LocalSheet.current ?: return this
    return graphicsLayer {
        if (sheet.sharing) translationY = sheet.bar.top * sheet.hidden.coerceIn(0f, 1f)
    }
}

/** Something the bar does not have, which appears once the player is well on its way. */
@Composable
internal fun Modifier.arrivesLate(): Modifier {
    val sheet = LocalSheet.current ?: return this
    return graphicsLayer {
        if (sheet.sharing) alpha = lateness(1f - sheet.hidden)
    }
}

/** Like [arrivesLate], for what sits next to [leader] and should stay next to it on the way. */
@Composable
internal fun Modifier.comesWith(leader: Part): Modifier {
    val sheet = LocalSheet.current ?: return this
    return graphicsLayer {
        if (!sheet.sharing) return@graphicsLayer
        val progress = 1f - sheet.hidden
        alpha = lateness(progress)
        val bounds = sheet.playerParts[leader] ?: return@graphicsLayer
        val from = sheet.barParts[leader]?.translate(sheet.bar.topLeft) ?: return@graphicsLayer
        translationY = partTransform(from, bounds, leader.fit, progress).shift.y
    }
}

private fun lateness(progress: Float) = ((progress - LATE_FROM) / (1f - LATE_FROM)).coerceIn(0f, 1f)
