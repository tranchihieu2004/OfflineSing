package com.tranchihieu.offlinesing.feature.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tranchihieu.offlinesing.core.playback.SleepSetting
import com.tranchihieu.offlinesing.core.playback.SleepTimer
import com.tranchihieu.offlinesing.core.ui.formatDuration
import kotlinx.coroutines.delay

private val MINUTES = listOf(10, 15, 30, 45, 60, 90)

/** A moon that opens the choices for the sleep timer, and shows what is left of it once set. */
@Composable
internal fun SleepTimerButton(timer: SleepTimer) {
    val setting by timer.setting.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    val leftMs by produceState(timer.remainingMs(), setting) {
        do {
            value = timer.remainingMs()
            delay(500)
        } while (setting is SleepSetting.At)
    }

    fun choose(action: () -> Unit) {
        action()
        open = false
    }

    Box {
        if (setting == SleepSetting.Off) {
            IconAction(R.drawable.ic_sleep, R.string.sleep_timer, onClick = { open = true })
        } else {
            TextButton(onClick = { open = true }) {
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
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            MINUTES.forEach { minutes ->
                DropdownMenuItem(
                    text = { Text(pluralStringResource(R.plurals.sleep_minutes, minutes, minutes)) },
                    onClick = { choose { timer.after(minutes) } },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.sleep_end_of_song)) },
                onClick = { choose(timer::atEndOfSong) },
            )
            if (setting != SleepSetting.Off) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.sleep_off)) },
                    onClick = { choose(timer::cancel) },
                )
            }
        }
    }
}
