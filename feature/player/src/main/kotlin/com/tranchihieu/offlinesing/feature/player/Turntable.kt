package com.tranchihieu.offlinesing.feature.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.min
import coil3.compose.AsyncImage
import com.tranchihieu.offlinesing.core.ui.AudioArt
import com.tranchihieu.offlinesing.core.ui.R as UiR
import kotlinx.coroutines.flow.first

private const val NANOS_PER_SECOND = 1_000_000_000f

// A slow frame must not make the arm or the record leap.
private const val MAX_STEP_SECONDS = 0.05f

// The picture covers the whole record, which is far larger than a list thumbnail.
private const val DISC_PICTURE_PX = 1024

private val VINYL = Color(0xFF141414)
private val GROOVE = Color(0xFF2A2A2A)
private val RIM = Color(0xFF3A3A3A)
private val METAL = Color(0xFFC3C7CF)
private val HOLE = Color(0xFF2F3238)

/**
 * A record player: the record turns while playing and the needle moves inwards with the song,
 * raised for as long as [seeking] says that a finger is choosing where to go.
 */
@Composable
internal fun Turntable(
    art: AudioArt?,
    playing: Boolean,
    progress: Float,
    seeking: Boolean,
    modifier: Modifier = Modifier,
) {
    val motion = remember { TurntableMotion(playing, progress) }
    val isPlaying by rememberUpdatedState(playing)
    val target by rememberUpdatedState(progress)
    val isSeeking by rememberUpdatedState(seeking)

    LaunchedEffect(motion) {
        while (true) {
            // No frames are requested while the record stands still.
            snapshotFlow { motion.isSettled(isPlaying, target) }.first { settled -> !settled }
            var last = withFrameNanos { it }
            while (!motion.isSettled(isPlaying, target)) {
                withFrameNanos { now ->
                    val seconds = ((now - last) / NANOS_PER_SECOND).coerceAtMost(MAX_STEP_SECONDS)
                    motion.step(seconds, isPlaying, target, isSeeking)
                    last = now
                }
            }
        }
    }

    // Only known once loading has been tried: most files without art look the same until then.
    var hasPicture by remember(art) { mutableStateOf(false) }

    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = min(maxWidth, maxHeight)
        Box(Modifier.size(side).playerPart(Part.COVER, focus = ::recordIn)) {
            Canvas(Modifier.fillMaxSize()) { drawVinyl() }
            if (art != null) {
                AsyncImage(
                    model = art.copy(sizePx = DISC_PICTURE_PX),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    onSuccess = { hasPicture = true },
                    modifier = Modifier
                        .onRecord(side, RECORD_RADIUS)
                        .graphicsLayer { rotationZ = motion.recordDegrees }
                        .clip(CircleShape),
                )
            }
            if (!hasPicture) NoteLabel(side, Modifier.graphicsLayer { rotationZ = motion.recordDegrees })
            // Drawn over the picture, so that the grooves look pressed into it.
            Canvas(Modifier.fillMaxSize()) { drawSurface(hasPicture) }
            Canvas(Modifier.fillMaxSize().arrivesLate()) {
                if (hasPicture) drawSpindle()
                drawToneArm(armDegrees(motion.needle), motion.lift)
            }
        }
    }
}

/** Where the record lies within the square the turntable is drawn in. */
private fun recordIn(square: Rect) = Rect(
    center = Offset(square.left + square.width * RECORD_X, square.top + square.width * RECORD_Y),
    radius = square.width * RECORD_RADIUS,
)

/** Places a disc of [radius], a share of [side], at the centre of the record. */
private fun Modifier.onRecord(side: Dp, radius: Float): Modifier = this
    .offset(x = side * (RECORD_X - radius), y = side * (RECORD_Y - radius))
    .size(side * (radius * 2))

/** The label of a record without cover art, with a note at its centre. */
@Composable
private fun NoteLabel(side: Dp, modifier: Modifier) {
    Box(
        modifier = Modifier
            .onRecord(side, LABEL_RADIUS)
            .then(modifier)
            .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(UiR.drawable.ic_music_note),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(side * (LABEL_RADIUS * 1.2f)),
        )
    }
}

private fun DrawScope.at(x: Float, y: Float) = Offset(size.width * x, size.width * y)

private fun DrawScope.drawVinyl() {
    drawCircle(VINYL, size.width * RECORD_RADIUS, at(RECORD_X, RECORD_Y))
}

/** Grooves, rim and reflections. They stay put while the record turns beneath them. */
private fun DrawScope.drawSurface(picture: Boolean) {
    val side = size.width
    val center = at(RECORD_X, RECORD_Y)
    val radius = side * RECORD_RADIUS

    if (picture) {
        // Each groove is a shaded wall next to a lit one, which reads as a dent in the picture.
        var groove = RECORD_RADIUS * 0.14f
        while (groove < FIRST_GROOVE) {
            drawCircle(Color.Black.copy(alpha = 0.28f), side * groove, center, style = Stroke(side * 0.0022f))
            drawCircle(Color.White.copy(alpha = 0.12f), side * (groove + 0.0024f), center, style = Stroke(side * 0.0014f))
            groove += 0.0085f
        }
        // The wider gaps that separate the tracks of a record.
        for (share in listOf(0.52f, 0.74f)) {
            drawCircle(Color.Black.copy(alpha = 0.40f), radius * share, center, style = Stroke(side * 0.007f))
        }
        drawCircle(
            brush = Brush.radialGradient(
                0.72f to Color.Transparent,
                1.00f to Color.Black.copy(alpha = 0.45f),
                center = center,
                radius = radius,
            ),
            radius = radius,
            center = center,
        )
        // The bare vinyl edge around the picture.
        drawCircle(VINYL, radius - side * 0.008f, center, style = Stroke(side * 0.016f))
    } else {
        var groove = LAST_GROOVE
        while (groove < FIRST_GROOVE) {
            drawCircle(GROOVE, side * groove, center, style = Stroke(side * 0.002f))
            groove += 0.011f
        }
    }
    drawCircle(RIM, radius, center, style = Stroke(side * 0.006f))

    val shine = Color.White.copy(alpha = if (picture) 0.18f else 0.10f)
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
    drawCircle(HOLE, size.width * 0.005f, center)
}
