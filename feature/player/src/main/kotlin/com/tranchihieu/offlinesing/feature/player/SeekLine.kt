package com.tranchihieu.offlinesing.feature.player

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import kotlin.math.sqrt

private val DOT = 12.dp
private val LINE = 3.dp
private val LINE_HELD = 7.dp
private val TRACK_HEIGHT = 28.dp

// The light that trails the place playing: how long it is and how far it reaches above and below.
private val TAIL = 132.dp
private val TAIL_REACH = 13.dp
private const val TAIL_LAYERS = 12
private const val TAIL_ALPHA = 0.085f

// The stretch of the line itself that turns white as it nears the place playing.
private val EMBER = 72.dp
private const val EMBER_ALPHA = 0.9f

/**
 * The line through a song. While it plays, a light trails the place it has got to; under a finger
 * the line thickens and a dot comes up to be dragged.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SeekLine(
    position: Float,
    duration: Float,
    playing: Boolean,
    onDrag: (Float) -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val range = 0f..duration
    val line = remember(range) { SliderState(position, trackRange = range) }
    line.value = position

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val dragged by interaction.collectIsDraggedAsState()
    val held = pressed || dragged
    val grown by animateFloatAsState(
        if (held) 1f else 0f,
        spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
        label = "held",
    )
    val lit = playing && !held
    // The light comes back slowly and gets out of a finger's way at once.
    val light by animateFloatAsState(if (lit) 1f else 0f, tween(if (lit) 900 else 150), label = "light")

    val colors = MaterialTheme.colorScheme
    val active = colors.primary
    val inactive = colors.onSurface.copy(alpha = 0.18f)
    // Light is white in every theme. A light screen needs more of it to show.
    val glow = if (colors.onSurface.luminance() > 0.5f) 1f else 1.6f

    Slider(
        state = line,
        onValueChange = onDrag,
        onValueChangeFinished = onRelease,
        modifier = modifier,
        interactionSource = interaction,
        thumb = {
            Canvas(Modifier.size(DOT)) {
                // Under the light there is no dot.
                drawCircle(active, radius = size.minDimension / 2 * (1f + 0.5f * grown) * (1f - light))
            }
        },
        track = { slider ->
            Canvas(Modifier.fillMaxWidth().height(TRACK_HEIGHT)) {
                val share = (slider.value / duration).coerceIn(0f, 1f)
                val head = size.width * share
                val thick = lerp(LINE, LINE_HELD, grown).toPx().coerceAtLeast(1f)
                val top = (size.height - thick) / 2
                val round = CornerRadius(thick / 2)
                drawRoundRect(inactive, Offset(0f, top), Size(size.width, thick), round)
                drawRoundRect(active, Offset(0f, top), Size(head, thick), round)
                if (light > 0f) {
                    drawTail(head, glow * light)
                    val from = (head - EMBER.toPx()).coerceAtLeast(0f)
                    if (head > from) {
                        val ember = Brush.horizontalGradient(
                            listOf(Color.Transparent, Color.White.copy(alpha = EMBER_ALPHA * light)),
                            startX = head - EMBER.toPx(),
                            endX = head,
                        )
                        drawRoundRect(ember, Offset(from, top), Size(head - from, thick), round)
                    }
                }
            }
        },
    )
}

/** Soft layers, one over the other, widest close behind [head] and closing to a point at it. */
private fun DrawScope.drawTail(head: Float, strength: Float) {
    // No longer than what has been played, so that it never hangs off the start of the line.
    val length = TAIL.toPx().coerceAtMost(head)
    if (length < 1f) return
    val spread = sqrt(length / TAIL.toPx())
    val middle = size.height / 2
    val path = Path()
    val brush = Brush.horizontalGradient(
        0f to Color.Transparent,
        0.65f to Color.White.copy(alpha = (TAIL_ALPHA * 0.5f * strength).coerceAtMost(1f)),
        1f to Color.White.copy(alpha = (TAIL_ALPHA * strength).coerceAtMost(1f)),
        startX = head - length,
        endX = head,
    )
    for (layer in 1..TAIL_LAYERS) {
        val reach = TAIL_REACH.toPx() * spread * layer / TAIL_LAYERS
        // Above the line from the head to the end of the tail, and back below it.
        path.reset()
        path.moveTo(head, middle)
        path.cubicTo(
            head - length * 0.04f, middle - reach * 0.7f,
            head - length * 0.1f, middle - reach,
            head - length * 0.2f, middle - reach,
        )
        path.cubicTo(
            head - length * 0.45f, middle - reach,
            head - length * 0.7f, middle - reach * 0.2f,
            head - length, middle,
        )
        path.cubicTo(
            head - length * 0.7f, middle + reach * 0.2f,
            head - length * 0.45f, middle + reach,
            head - length * 0.2f, middle + reach,
        )
        path.cubicTo(
            head - length * 0.1f, middle + reach,
            head - length * 0.04f, middle + reach * 0.7f,
            head, middle,
        )
        path.close()
        drawPath(path, brush)
    }
}
