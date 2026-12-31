package com.tranchihieu.offlinesing.core.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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

private const val PANEL_TINT = 0.45f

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
