package com.tranchihieu.offlinesing.core.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.toBitmap
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext

// Stretched over the screen, so few pixels are needed.
private const val SIDE = 64
private const val BLUR_RADIUS = 5

// The colours drift slowly, so half the usual frame rate is smooth enough.
private const val FRAME_NANOS = 33_000_000L

private val PALETTES = listOf(
    intArrayOf(0xFFFF5E7E.toInt(), 0xFF7B5CFF.toInt(), 0xFF2EC5FF.toInt()),
    intArrayOf(0xFFFF8A3D.toInt(), 0xFFFF3D71.toInt(), 0xFFFFC93D.toInt()),
    intArrayOf(0xFF00C2A8.toInt(), 0xFF3D8BFF.toInt(), 0xFF7CE35B.toInt()),
    intArrayOf(0xFF6A5BFF.toInt(), 0xFFE04FD8.toInt(), 0xFF22D3EE.toInt()),
    intArrayOf(0xFFE8456B.toInt(), 0xFFFFA24C.toInt(), 0xFF8E4DFF.toInt()),
)

private class BackdropImages(val solid: ImageBitmap, val soft: ImageBitmap)

/** A copy of the picture that turns while its centre circles around a point. */
private class Layer(
    val size: Float,
    val x: Float,
    val y: Float,
    val orbit: Float,
    val secondsPerTurn: Float,
    val alpha: Float,
)

private val LAYERS = listOf(
    Layer(size = 1.0f, x = 0.2f, y = 0.25f, orbit = 0.18f, secondsPerTurn = -38f, alpha = 0.9f),
    Layer(size = 0.85f, x = 0.85f, y = 0.55f, orbit = 0.22f, secondsPerTurn = 29f, alpha = 0.85f),
    Layer(size = 0.7f, x = 0.35f, y = 0.85f, orbit = 0.25f, secondsPerTurn = -23f, alpha = 0.8f),
)

/**
 * Something for glass to bend. Blurred copies of [art] drift over one another, or patches of colour
 * chosen by [seed] when there is no picture. Draws nothing outside the liquid glass theme.
 *
 * @param seed identifies the song, or null when nothing is queued
 * @param moving whether the colours drift; they hold still otherwise
 */
@Composable
fun GlassBackdrop(art: AudioArt?, seed: String?, moving: Boolean, modifier: Modifier = Modifier) {
    val base = LocalGlassBase.current ?: return
    val context = LocalContext.current
    val dark = base.luminance() < 0.5f
    val scheme = MaterialTheme.colorScheme
    val idle = intArrayOf(
        scheme.primaryContainer.toArgb(),
        scheme.tertiaryContainer.toArgb(),
        scheme.secondaryContainer.toArgb(),
    )
    // The previous pictures stay up while the next song's are being made.
    val images by produceState<BackdropImages?>(null, art, seed, dark) {
        val pixels = art?.let { coverPixels(context, it) }
        value = withContext(Dispatchers.Default) {
            val colors = seed?.let { PALETTES[Random(it.hashCode()).nextInt(PALETTES.size)] } ?: idle
            imagesOf(pixels ?: colorField(colors, SIDE), dark)
        }
    }
    val seconds = driftingSeconds(moving)

    Box(modifier.fillMaxSize().background(base)) {
        Crossfade(images, animationSpec = tween(900), label = "backdrop") { shown ->
            if (shown != null) {
                Canvas(Modifier.fillMaxSize()) { drawBackdrop(shown, seconds.floatValue) }
            }
        }
    }
}

/** Seconds of movement so far, counting only while [moving]. */
@Composable
private fun driftingSeconds(moving: Boolean): FloatState {
    val seconds = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(moving) {
        // Respects the system setting that turns animations off.
        if (!moving || currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            if (now - last >= FRAME_NANOS) {
                seconds.floatValue += (now - last) / 1e9f
                last = now
            }
        }
    }
    return seconds
}

private fun DrawScope.drawBackdrop(images: BackdropImages, seconds: Float) {
    val diagonal = hypot(size.width, size.height)
    // The bottom copy stays large enough to cover the corners at every angle.
    drawCopy(images.solid, center, diagonal * 1.05f, seconds * 360f / 70f, alpha = 1f)
    LAYERS.forEachIndexed { number, layer ->
        val angle = seconds * 6.2832f / layer.secondsPerTurn + number * 2.1f
        val at = Offset(
            size.width * (layer.x + layer.orbit * cos(angle)),
            size.height * (layer.y + layer.orbit * sin(angle)),
        )
        val degrees = seconds * 360f / layer.secondsPerTurn
        drawCopy(images.soft, at, size.maxDimension * layer.size, degrees, layer.alpha)
    }
}

private fun DrawScope.drawCopy(image: ImageBitmap, at: Offset, side: Float, degrees: Float, alpha: Float) {
    rotate(degrees, at) {
        drawImage(
            image = image,
            dstOffset = IntOffset((at.x - side / 2).roundToInt(), (at.y - side / 2).roundToInt()),
            dstSize = IntSize(side.roundToInt(), side.roundToInt()),
            alpha = alpha,
            filterQuality = FilterQuality.Low,
        )
    }
}

/** The middle of the cover art at [SIDE] pixels, or null when the file has none. */
private suspend fun coverPixels(context: Context, art: AudioArt): IntArray? {
    val request = ImageRequest.Builder(context).data(art.copy(sizePx = SIDE)).build()
    val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult ?: return null
    return withContext(Dispatchers.Default) {
        // A thumbnail may live in graphics memory, where its pixels cannot be read.
        val bitmap = result.image.toBitmap().copy(Bitmap.Config.ARGB_8888, false)
        val side = minOf(bitmap.width, bitmap.height)
        val square = Bitmap.createBitmap(bitmap, (bitmap.width - side) / 2, (bitmap.height - side) / 2, side, side)
        val scaled = Bitmap.createScaledBitmap(square, SIDE, SIDE, true)
        IntArray(SIDE * SIDE).also { scaled.getPixels(it, 0, SIDE, 0, 0, SIDE, SIDE) }
    }
}

private fun imagesOf(pixels: IntArray, dark: Boolean): BackdropImages {
    val smooth = blurred(IntArray(pixels.size) { toned(pixels[it], dark) }, SIDE, BLUR_RADIUS)
    fun image(of: IntArray) = Bitmap.createBitmap(of, SIDE, SIDE, Bitmap.Config.ARGB_8888).asImageBitmap()
    return BackdropImages(solid = image(smooth), soft = image(softened(smooth, SIDE)))
}
