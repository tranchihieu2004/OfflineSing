package com.tranchihieu.offlinesing.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.OpticalSizeValue
import dev.chrisbanes.haze.glass.hazeGlass

/** The solid colour under the backdrop of the liquid glass theme, or null in every other theme. */
val LocalGlassBase = staticCompositionLocalOf<Color?> { null }

/** What the glass panels in this part of the screen look through, or null where there is no glass. */
val LocalHazeState = staticCompositionLocalOf<HazeState?> { null }

/** The height of a bar floating over the screen, which lists leave free below their last item. */
val LocalBottomBarInset = compositionLocalOf<Dp> { 0.dp }

// Stretched over the screen, so few pixels are needed and they already look blurred.
private const val BACKDROP_PX = 32
private const val ART_SCRIM = 0.75f
private const val PANEL_TINT = 0.45f

/**
 * Something for glass to bend: soft patches of colour, covered by a blur of [art] when there is one.
 * Draws nothing outside the liquid glass theme.
 */
@Composable
fun GlassBackdrop(art: AudioArt?, modifier: Modifier = Modifier) {
    val base = LocalGlassBase.current ?: return
    val scheme = MaterialTheme.colorScheme
    val patches = listOf(
        scheme.primaryContainer to Offset(0.1f, 0.15f),
        scheme.tertiaryContainer to Offset(0.95f, 0.45f),
        scheme.secondaryContainer to Offset(0.25f, 0.9f),
    )
    Box(
        modifier.fillMaxSize().background(base).drawBehind {
            val radius = size.maxDimension * 0.55f
            patches.forEach { (color, at) ->
                val center = Offset(size.width * at.x, size.height * at.y)
                drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), center, radius), radius, center)
            }
        },
    ) {
        if (art != null) {
            AsyncImage(
                model = art.copy(sizePx = BACKDROP_PX),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().blur(48.dp),
            )
            // Keeps small text readable over covers that are very bright or very dark.
            Box(Modifier.fillMaxSize().background(base.copy(alpha = ART_SCRIM)))
        }
    }
}

/** How one pane of glass looks, and what it looks through. */
class GlassPane(val state: HazeState, val style: GlassStyle)

/** A pane of the given [shape], or null where there is no glass. */
@Composable
fun rememberGlassPane(shape: RoundedCornerShape): GlassPane? {
    val state = LocalHazeState.current ?: return null
    val base = LocalGlassBase.current ?: return null
    return remember(state, shape, base) {
        val style = GlassStyle.regular.then {
            shape(shape)
            // Small panes would otherwise keep part of the backdrop sharp, under their own text.
            optics { copy(depth = OpticalSizeValue.Fixed(1f)) }
            tint(base.copy(alpha = PANEL_TINT))
        }
        GlassPane(state, style)
    }
}

/**
 * Turns an element into [pane], if there is one. Android 13 and newer bend what is behind it,
 * Android 12 only blurs it, and older versions lay a plain veil over it.
 */
fun Modifier.glass(pane: GlassPane?): Modifier =
    if (pane == null) this else hazeGlass(input = HazeInput.Sources(pane.state), style = pane.style)
