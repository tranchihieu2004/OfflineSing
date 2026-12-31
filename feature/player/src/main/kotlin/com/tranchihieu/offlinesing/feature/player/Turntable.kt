package com.tranchihieu.offlinesing.feature.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.min
import com.tranchihieu.offlinesing.core.ui.Artwork
import com.tranchihieu.offlinesing.core.ui.AudioArt
import kotlinx.coroutines.flow.first

private const val NANOS_PER_SECOND = 1_000_000_000f

// A slow frame must not make the arm or the record leap.
private const val MAX_STEP_SECONDS = 0.05f

private val VINYL = Color(0xFF141414)
private val GROOVE = Color(0xFF2A2A2A)
private val RIM = Color(0xFF3A3A3A)
private val METAL = Color(0xFFC3C7CF)
private val HEADSHELL = Color(0xFF2F3238)

/** A record player: the record turns while playing and the needle moves inwards with the song. */
@Composable
internal fun Turntable(art: AudioArt?, playing: Boolean, progress: Float, modifier: Modifier = Modifier) {
    val motion = remember { TurntableMotion(playing, progress) }
    val isPlaying by rememberUpdatedState(playing)
    val target by rememberUpdatedState(progress)

    LaunchedEffect(motion) {
        while (true) {
            // No frames are requested while the record stands still.
            snapshotFlow { motion.isSettled(isPlaying, target) }.first { settled -> !settled }
            var last = withFrameNanos { it }
            while (!motion.isSettled(isPlaying, target)) {
                withFrameNanos { now ->
                    val seconds = ((now - last) / NANOS_PER_SECOND).coerceAtMost(MAX_STEP_SECONDS)
                    motion.step(seconds, isPlaying, target)
                    last = now
                }
            }
        }
    }

    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = min(maxWidth, maxHeight)
        Box(Modifier.size(side)) {
            Canvas(Modifier.fillMaxSize()) { drawRecord() }
            Artwork(
                art = art,
                modifier = Modifier
                    .offset(x = side * (RECORD_X - LABEL_RADIUS), y = side * (RECORD_Y - LABEL_RADIUS))
                    .size(side * (LABEL_RADIUS * 2))
                    .graphicsLayer { rotationZ = motion.recordDegrees }
                    .clip(CircleShape),
                // Beside the spindle rather than under it, where it also shows the record turning.
                noteModifier = Modifier
                    .offset(y = -side * (LABEL_RADIUS * 0.5f))
                    .size(side * (LABEL_RADIUS * 0.7f)),
            )
            Canvas(Modifier.fillMaxSize()) {
                drawSpindle()
                drawToneArm(armDegrees(motion.needle), motion.lift)
            }
        }
    }
}

private fun DrawScope.at(x: Float, y: Float) = Offset(size.width * x, size.width * y)

private fun DrawScope.drawRecord() {
    val side = size.width
    val center = at(RECORD_X, RECORD_Y)
    val radius = side * RECORD_RADIUS
    drawCircle(VINYL, radius, center)
    drawCircle(RIM, radius, center, style = Stroke(side * 0.006f))

    var groove = LAST_GROOVE
    while (groove < FIRST_GROOVE) {
        drawCircle(GROOVE, side * groove, center, style = Stroke(side * 0.002f))
        groove += 0.011f
    }

    // Light catching the grooves. It stays put while the record turns beneath it.
    val shine = Color.White.copy(alpha = 0.10f)
    drawCircle(
        brush = Brush.sweepGradient(
            0.00f to Color.Transparent,
            0.11f to shine,
            0.22f to Color.Transparent,
            0.50f to Color.Transparent,
            0.61f to shine,
            0.72f to Color.Transparent,
            1.00f to Color.Transparent,
            center = center,
        ),
        radius = radius,
        center = center,
    )
}

private fun DrawScope.drawSpindle() {
    val center = at(RECORD_X, RECORD_Y)
    drawCircle(METAL, size.width * 0.014f, center)
    drawCircle(HEADSHELL, size.width * 0.005f, center)
}
