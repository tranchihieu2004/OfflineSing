package com.tranchihieu.offlinesing.feature.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tranchihieu.offlinesing.core.playback.SleepSetting
import com.tranchihieu.offlinesing.core.playback.SleepTimer
import com.tranchihieu.offlinesing.core.ui.formatDuration
import com.tranchihieu.offlinesing.core.ui.glass
import com.tranchihieu.offlinesing.core.ui.rememberGlassPane
import kotlinx.coroutines.delay

private val MINUTES = listOf(10, 15, 30, 45, 60, 90)

private val MENU_WIDTH = 224.dp

// Where the menu grows from and shrinks back to: the clock, above its right end.
private val FROM_CLOCK = TransformOrigin(0.9f, 0f)

/** A clock that opens the choices for the sleep timer, and shows what is left of it once set. */
@Composable
internal fun SleepTimerButton(timer: SleepTimer, onClick: () -> Unit) {
    val setting by timer.setting.collectAsStateWithLifecycle()
    val leftMs by produceState(timer.remainingMs(), setting) {
        do {
            value = timer.remainingMs()
            delay(500)
        } while (setting is SleepSetting.At)
    }

    if (setting == SleepSetting.Off) {
        IconAction(R.drawable.ic_sleep, R.string.sleep_timer, onClick = onClick)
    } else {
        TextButton(onClick = onClick) {
            Icon(painterResource(R.drawable.ic_sleep), contentDescription = stringResource(R.string.sleep_timer))
            Text(
                text = if (setting is SleepSetting.At) {
                    formatDuration(leftMs)
                } else {
                    stringResource(R.string.sleep_end_of_song)
                },
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

/**
 * The choices for the sleep timer, on a pane of glass that springs out of the clock. It lies over
 * the whole screen, so that a tap anywhere else closes it.
 */
@Composable
internal fun SleepMenu(open: Boolean, timer: SleepTimer, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val setting by timer.setting.collectAsStateWithLifecycle()
    BackHandler(enabled = open, onBack = onDismiss)

    fun choose(action: () -> Unit) {
        action()
        onDismiss()
    }

    Box(modifier.fillMaxSize()) {
        if (open) {
            Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onDismiss() } })
        }
        AnimatedVisibility(
            visible = open,
            modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 60.dp, end = 12.dp),
            enter = scaleIn(
                spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow),
                initialScale = 0.3f,
                transformOrigin = FROM_CLOCK,
            ) + fadeIn(),
            exit = scaleOut(targetScale = 0.4f, transformOrigin = FROM_CLOCK) + fadeOut(),
        ) {
            val shape = RoundedCornerShape(28.dp)
            val pane = rememberGlassPane(shape)
            val surface = if (pane == null) {
                Modifier.shadow(8.dp, shape).background(MaterialTheme.colorScheme.surfaceContainerHigh)
            } else {
                Modifier.glass(pane)
            }
            Column(
                Modifier.width(MENU_WIDTH).then(surface).clip(shape)
                    .border(1.dp, glassRim(), shape)
                    // Taps on the pane itself stay with it.
                    .pointerInput(Unit) { detectTapGestures {} }
                    .padding(vertical = 8.dp),
            ) {
                MINUTES.forEach { minutes ->
                    Choice(pluralStringResource(R.plurals.sleep_minutes, minutes, minutes)) {
                        choose { timer.after(minutes) }
                    }
                }
                Choice(stringResource(R.string.sleep_end_of_song)) { choose(timer::atEndOfSong) }
                if (setting != SleepSetting.Off) {
                    Choice(stringResource(R.string.sleep_off)) { choose(timer::cancel) }
                }
            }
        }
    }
}

@Composable
private fun Choice(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
    )
}
