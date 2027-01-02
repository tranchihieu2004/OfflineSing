package com.tranchihieu.offlinesing.feature.library

import android.app.ActivityManager
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.tranchihieu.offlinesing.core.data.settings.ThemeMode
import com.tranchihieu.offlinesing.core.ui.LocalBottomBarInset

private val MIN_DURATION_CHOICES = listOf(0, 15, 30, 60)
private const val BYTES_PER_GIB = 1024.0 * 1024.0 * 1024.0

// The models by their keys and their own names, which are the same in every language.
internal val KARAOKE_MODELS = listOf(
    "spleeter" to "Spleeter",
    "mdx_9482" to "MDX 9482",
    "mdx_voc_ft" to "MDX Voc FT",
    "roformer" to "RoFormer",
)

// The processors by their keys; NPU is offered only on phones that have one.
internal val KARAOKE_PROCESSORS = listOf(
    "AUTO" to R.string.processor_auto,
    "CPU" to R.string.processor_cpu,
    "GPU" to R.string.processor_gpu,
    "NPU" to R.string.processor_npu,
)

@Composable
internal fun SettingsScreen(
    state: SettingsUiState,
    onThemeMode: (ThemeMode) -> Unit,
    onMinDuration: (Int) -> Unit,
    onFolderExcluded: (String, Boolean) -> Unit,
    onRescan: () -> Unit,
    onKaraokeModel: (String) -> Unit,
    onProcessor: (String) -> Unit,
    onPrepareAhead: (Boolean) -> Unit,
    onWaitForVoice: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val rootName = stringResource(R.string.root_folder)
    val device = rememberDeviceInfo()

    Scaffold(topBar = { BackTopBar(stringResource(R.string.settings_title), onBack) }) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(bottom = LocalBottomBarInset.current),
        ) {
            item { SectionTitle(stringResource(R.string.settings_theme)) }
            item {
                FlowRow(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = state.themeMode == mode,
                            onClick = { onThemeMode(mode) },
                            label = { Text(stringResource(mode.label)) },
                        )
                    }
                }
            }

            item { SectionTitle(stringResource(R.string.settings_karaoke)) }
            item {
                FlowRow(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    KARAOKE_MODELS.forEach { (key, name) ->
                        FilterChip(
                            selected = state.karaoke.model == key,
                            onClick = { onKaraokeModel(key) },
                            label = { Text(name) },
                        )
                    }
                }
            }
            item {
                Text(
                    text = stringResource(R.string.settings_processor),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            item {
                FlowRow(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    KARAOKE_PROCESSORS.forEach { (key, label) ->
                        if (key != "NPU" || state.npuAvailable) {
                            FilterChip(
                                selected = state.karaoke.processor == key,
                                onClick = { onProcessor(key) },
                                label = { Text(stringResource(label)) },
                            )
                        }
                    }
                }
            }
            item {
                Text(
                    text = stringResource(R.string.settings_karaoke_model_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            item {
                Text(
                    text = stringResource(R.string.settings_too_slow),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
                )
            }
            item {
                FlowRow(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(true to R.string.settings_wait, false to R.string.settings_lighter).forEach { (wait, name) ->
                        FilterChip(
                            selected = state.karaoke.waitForVoice == wait,
                            onClick = { onWaitForVoice(wait) },
                            label = { Text(stringResource(name)) },
                        )
                    }
                }
            }
            item {
                ListItem(
                    modifier = Modifier.toggleable(
                        value = state.karaoke.prepareAhead,
                        role = Role.Switch,
                        onValueChange = onPrepareAhead,
                    ),
                    supportingContent = { Text(stringResource(R.string.settings_prepare_ahead_note)) },
                    trailingContent = { Switch(checked = state.karaoke.prepareAhead, onCheckedChange = null) },
                ) {
                    Text(stringResource(R.string.settings_prepare_ahead))
                }
            }

            item { SectionTitle(stringResource(R.string.settings_min_duration)) }
            item {
                // Chips move to the next line as a whole instead of squeezing their labels.
                FlowRow(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MIN_DURATION_CHOICES.forEach { seconds ->
                        FilterChip(
                            selected = state.minDurationSec == seconds,
                            onClick = { onMinDuration(seconds) },
                            label = { Text(stringResource(R.string.seconds_short, seconds)) },
                        )
                    }
                }
            }

            item { SectionTitle(stringResource(R.string.settings_folders)) }
            items(state.folders, key = { it.key }) { folder ->
                ListItem(
                    modifier = Modifier.toggleable(
                        value = !folder.excluded,
                        role = Role.Switch,
                        onValueChange = { shown -> onFolderExcluded(folder.key, !shown) },
                    ),
                    supportingContent = {
                        Text(pluralStringResource(R.plurals.song_count, folder.songCount, folder.songCount))
                    },
                    trailingContent = { Switch(checked = !folder.excluded, onCheckedChange = null) },
                ) {
                    Text(folder.path.ifEmpty { rootName })
                }
            }
            item {
                Button(onClick = onRescan, modifier = Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.settings_rescan))
                }
            }

            item { SectionTitle(stringResource(R.string.settings_device)) }
            items(device) { (label, value) ->
                ListItem(overlineContent = { Text(stringResource(label)) }) {
                    Text(value)
                }
            }
        }
    }
}

private val ThemeMode.label: Int
    get() = when (this) {
        ThemeMode.SYSTEM -> R.string.theme_system
        ThemeMode.LIGHT -> R.string.theme_light
        ThemeMode.DARK -> R.string.theme_dark
        ThemeMode.GRAY -> R.string.theme_gray
        ThemeMode.GLASS -> R.string.theme_glass
    }

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp),
    )
}

@Composable
private fun rememberDeviceInfo(): List<Pair<Int, String>> {
    val context = LocalContext.current
    return remember {
        val memory = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
        val chip = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}"
        } else {
            Build.HARDWARE
        }
        listOf(
            R.string.info_model to "${Build.MANUFACTURER} ${Build.MODEL}",
            R.string.info_android to "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            R.string.info_chip to chip,
            R.string.info_abi to Build.SUPPORTED_ABIS.joinToString(),
            R.string.info_ram to "%.1f GB".format(memory.totalMem / BYTES_PER_GIB),
            R.string.info_cores to Runtime.getRuntime().availableProcessors().toString(),
        )
    }
}
