package com.tranchihieu.offlinesing.feature.player

import android.widget.Toast
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tranchihieu.offlinesing.core.data.settings.KaraokePreferences
import com.tranchihieu.offlinesing.core.playback.Karaoke
import com.tranchihieu.offlinesing.core.ui.glass
import com.tranchihieu.offlinesing.core.ui.rememberGlassPane
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay

private val WIDTH = 36.dp

// The microphone's own part at the bottom, and the whole pill with its slider.
private val MIC_HEIGHT = 36.dp
private val PILL_HEIGHT = 150.dp
private val LEVEL_LIFT = 22.dp

// How much thinner the pill is halfway through opening, and how it gives when pulled past an end.
private const val NARROWING = 0.16f
private const val STRETCH = 0.1f
private const val SQUEEZE = 0.12f

/** How far past an end shows for a finger that has gone [over] of the slider beyond it: never past 1. */
private fun rubberBand(over: Float): Float = over / (0.25f + abs(over))

// How long the pill stays open after it was last touched.
private const val OPEN_MS = 3_000L

// The same in every theme: a white light that rises in the pill, and a dark microphone in it.
private val LIGHT = Color.White
private val ON_LIGHT = Color(0xFF2C2C2E)

/**
 * A small microphone. Tapping it switches it on and opens it into a pill, whose light part is as
 * high as the singer is loud; dragging changes that while the song plays, and dragging all the way
 * up switches off. Left alone the pill closes again, to a lit button that opens it. Only the button
 * takes room in the layout: the pill opens over what is above.
 */
@Composable
internal fun VoiceControl(songId: Long, playing: Boolean, karaoke: Karaoke, modifier: Modifier = Modifier) {
    val settings by karaoke.settings.collectAsStateWithLifecycle()
    val removing by karaoke.removing.collectAsStateWithLifecycle()
    val failedSong by karaoke.failed.collectAsStateWithLifecycle()
    val fading by karaoke.fading.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    var touching by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    val failed = failedSong == songId
    // On, playing, and the singer still at full voice: the song is not ready yet.
    val waiting = settings.enabled && (playing && !removing && settings.voice < 1f) && !failed

    val holding by karaoke.holding.collectAsStateWithLifecycle()

    val expanded = open && settings.enabled
    val held = holding != null
    LaunchedEffect(expanded, touching, fading) {
        if (expanded && !touching && !fading) {
            delay(OPEN_MS)
            open = false
        }
    }
    // Liquid: it overshoots a little, is thinner while it is being drawn out, and swells under a finger.
    val openness by animateFloatAsState(
        if (expanded) 1f else 0f,
        spring(dampingRatio = 0.68f, stiffness = 320f),
        label = "voice",
    )
    val swell by animateFloatAsState(
        if (touching) 1.08f else 1f,
        spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium),
        label = "swell",
    )
    // How far the finger is past each end of the slider, which the pill gives way to and springs back from.
    // Each end has its own spring, so that the overshoot of a spring going back to rest cannot turn a pull
    // from the top into one from the bottom: that would move the bottom of the pill for a moment.
    var beyond by remember { mutableFloatStateOf(0f) }
    val pullUp by animateFloatAsState(
        max(beyond, 0f),
        spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow),
        label = "pullUp",
    )
    val pullDown by animateFloatAsState(
        max(-beyond, 0f),
        spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow),
        label = "pullDown",
    )
    val height = lerp(MIC_HEIGHT, PILL_HEIGHT, openness)
    val width = WIDTH * (1f - NARROWING * sin(PI.toFloat() * openness.coerceIn(0f, 1f)))
    // All of the closed button is lit; of the open pill, as much as the singer is loud.
    val lit = (1f + (settings.voice - 1f) * openness).coerceIn(0f, 1f)

    val ink = MaterialTheme.colorScheme.onSurface
    val slowed by karaoke.slowed.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val slowMessage = stringResource(R.string.model_too_slow)
    LaunchedEffect(slowed) {
        if (slowed) {
            Toast.makeText(context, slowMessage, Toast.LENGTH_LONG).show()
            karaoke.slowedNoticed()
        }
    }
    val current by rememberUpdatedState(settings)
    val shape = RoundedCornerShape(percent = 50)
    val pane = rememberGlassPane(shape)
    val currentlyPlaying by rememberUpdatedState(playing)
    val name = stringResource(R.string.vocals)

    // A tap on the microphone, or by a screen reader.
    fun press() {
        when {
            !current.enabled -> {
                open = true
                karaoke.turnOn(currentlyPlaying)
            }
            !open -> open = true
            else -> karaoke.setEnabled(false)
        }
    }

    Box(modifier.size(WIDTH, MIC_HEIGHT)) {
        Box(
            Modifier.wrapContentHeight(Alignment.Bottom, unbounded = true).size(WIDTH, PILL_HEIGHT),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(
                modifier = Modifier.width(width).height(height.coerceAtLeast(MIC_HEIGHT))
                    .graphicsLayer {
                        val up = pullUp.coerceAtLeast(0f)
                        val down = pullDown.coerceAtLeast(0f)
                        val pull = max(up, down)
                        // Past the top it is drawn out upwards, past the bottom the other way. The pivot stays at
                        // the bottom unless the bottom is what is pulled.
                        transformOrigin = TransformOrigin(0.5f, if (down > up) 0f else 1f)
                        scaleX = swell * (1f - SQUEEZE * pull)
                        scaleY = swell * (1f + STRETCH * pull)
                    }
                    .then(if (pane == null) Modifier else Modifier.glass(pane))
                    .clip(shape)
                    .background(ink.copy(alpha = if (pane == null) 0.16f else 0.08f))
                    .border(1.dp, glassRim(), shape)
                    .pointerInput(Unit) {
                        // The light part's edge stays under the finger.
                        val travel = PILL_HEIGHT.toPx()
                        awaitEachGesture {
                            // Every event is taken, so that the player's card is not pulled along.
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            val slider = current.enabled && open
                            var from = 0f
                            var moved = 0f
                            var slid = false
                            touching = true
                            try {
                                val lifted = drag(down.id) { change ->
                                    moved += change.positionChange().y
                                    change.consume()
                                    if (slider && (slid || abs(moved) > viewConfiguration.touchSlop)) {
                                        if (!slid) from = current.voice
                                        slid = true
                                        dragging = true
                                        val raw = from - moved / travel
                                        val level = raw.coerceIn(KaraokePreferences.MIN_VOICE, 1f)
                                        beyond = rubberBand(raw - level)
                                        karaoke.setVoice(level)
                                    }
                                }
                                if (slid) {
                                    karaoke.released()
                                } else if (lifted && abs(moved) <= viewConfiguration.touchSlop) {
                                    // A tap above the microphone of the open pill sets the level there.
                                    if (slider && down.position.y < size.height - MIC_HEIGHT.toPx()) {
                                        karaoke.setVoice(1f - down.position.y / size.height)
                                        karaoke.released()
                                    } else {
                                        press()
                                    }
                                }
                            } finally {
                                touching = false
                                dragging = false
                                beyond = 0f
                            }
                        }
                    }
                    .semantics(mergeDescendants = true) {
                        contentDescription = name
                        role = Role.Switch
                        toggleableState = ToggleableState(settings.enabled)
                        onClick {
                            press()
                            true
                        }
                        if (settings.enabled) {
                            progressBarRangeInfo =
                                ProgressBarRangeInfo(settings.voice, KaraokePreferences.MIN_VOICE..1f)
                            setProgress {
                                karaoke.setVoice(it)
                                karaoke.released()
                                true
                            }
                        }
                    },
                contentAlignment = Alignment.BottomCenter,
            ) {
                Microphone(ink)
                if (settings.enabled) {
                    // The light part, with its own dark microphone where it reaches over the other one.
                    Box(
                        modifier = Modifier.fillMaxWidth().height(height * lit)
                            .clipToBounds().background(LIGHT),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        Microphone(ON_LIGHT, Modifier.wrapContentHeight(Alignment.Bottom, unbounded = true))
                    }
                }
                Box(Modifier.size(MIC_HEIGHT), contentAlignment = Alignment.Center) {
                    if (waiting || held) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(32.dp),
                            color = MaterialTheme.colorScheme.primary,
                            strokeWidth = 2.dp,
                        )
                    }
                }
            }
            // Above the pill, where the finger does not cover it and the light never runs under it.
            if (expanded && (dragging || fading)) {
                Text(
                    "${(settings.voice * 100).roundToInt()}%",
                    // It rides on the top of the pill, which swells and stretches under the finger.
                    modifier = Modifier.align(Alignment.TopCenter).offset(y = -LEVEL_LIFT)
                        .graphicsLayer {
                            val up = pullUp.coerceAtLeast(0f)
                            val scale = if (pullDown > up) 1f else swell * (1f + STRETCH * up)
                            translationY = -(height.toPx() * scale - PILL_HEIGHT.toPx()).coerceAtLeast(0f)
                        }
                        .wrapContentWidth(unbounded = true)
                        .background(LIGHT.copy(alpha = 0.9f), shape)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = ON_LIGHT,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun Microphone(tint: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(MIC_HEIGHT), contentAlignment = Alignment.Center) {
        Icon(
            painter = painterResource(R.drawable.ic_mic),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
    }
}
