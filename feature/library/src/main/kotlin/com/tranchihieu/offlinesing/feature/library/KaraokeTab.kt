package com.tranchihieu.offlinesing.feature.library

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.tranchihieu.offlinesing.core.data.model.KaraokeJob
import com.tranchihieu.offlinesing.core.data.model.Song
import com.tranchihieu.offlinesing.core.ui.LocalBottomBarInset
import com.tranchihieu.offlinesing.core.ui.formatDuration
import com.tranchihieu.offlinesing.core.ui.R as UiR
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The name a karaoke is saved and shared under: the song's name, then "karaoke". */
internal fun karaokeFileName(title: String): String {
    val name = title.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()
    return "${name.ifEmpty { "Karaoke" }} karaoke.wav"
}

/** Copies a saved karaoke into the cache under the name it is shared with, which the receiving app shows. */
private fun copyForSharing(context: Context, source: File, name: String): File {
    val directory = File(context.cacheDir, "karaoke_share").apply { mkdirs() }
    directory.listFiles().orEmpty().filter { it.name != name }.forEach { it.delete() }
    return File(directory, name).also { source.copyTo(it, overwrite = true) }
}

@Composable
internal fun KaraokeSavedList(
    items: List<SavedKaraokeItem>,
    reseparatingSongId: Long?,
    jobs: List<KaraokeJob>,
    librarySongs: List<Song>,
    actions: KaraokeTabActions?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingSave by remember { mutableStateOf<SavedKaraokeItem?>(null) }
    var modelPickFor by remember { mutableStateOf<SavedKaraokeItem?>(null) }
    var choosing by remember { mutableStateOf(false) }

    // The library songs that can still be added: not listed, and not in the list of jobs.
    val candidates = remember(librarySongs, items, jobs) {
        librarySongs.filter { song -> jobs.none { it.song.id == song.id } && items.none { it.songId == song.id } }
    }

    val savedToFolder = stringResource(R.string.karaoke_saved_to_folder)
    val saveFailed = stringResource(R.string.karaoke_save_failed)
    val shareTitle = stringResource(R.string.karaoke_share)

    val createDoc = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("audio/wav"),
    ) { destUri ->
        val item = pendingSave
        pendingSave = null
        val srcFile = item?.file
        if (destUri != null && srcFile != null && srcFile.exists()) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(destUri)?.use { out ->
                            srcFile.inputStream().use { input -> input.copyTo(out) }
                        } ?: error("Cannot open destination")
                    }.isSuccess
                }
                Toast.makeText(context, if (ok) savedToFolder else saveFailed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = LocalBottomBarInset.current),
    ) {
        item(key = "choose") {
            ListItem(
                modifier = Modifier.clickable(enabled = actions != null) { choosing = true },
                leadingContent = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
            ) {
                Text(stringResource(R.string.karaoke_add))
            }
        }
        items(jobs, key = { "job-${it.song.id}" }) { job ->
            KaraokeJobRow(job = job, actions = actions)
        }
        if (items.isEmpty() && jobs.isEmpty()) {
            item(key = "empty") {
                Text(
                    text = stringResource(R.string.karaoke_saved_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                )
            }
        }
        items(items, key = { it.songId }) { item ->
            val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
            val busy = reseparatingSongId == item.songId
            val artist = item.artist.ifEmpty { stringResource(UiR.string.unknown_artist) }
            val modelName = KARAOKE_MODELS.firstOrNull { it.first == item.modelKey }?.second ?: item.modelKey
            val sizeMb = item.sizeBytes / (1024.0 * 1024.0)
            val subtitle = buildString {
                append(artist)
                append(" • ")
                append(modelName)
                append(" • 0% mic • ")
                append("%.1f MB".format(sizeMb))
            }

            ListItem(
                modifier = Modifier
                    .onGloballyPositioned { place[0] = it }
                    .clickable(enabled = !busy && actions != null) {
                        actions?.play?.invoke(item, place[0]?.boundsInRoot())
                    },
                supportingContent = {
                    Text(
                        text = if (busy) stringResource(R.string.karaoke_reseparating) else subtitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                trailingContent = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (busy) {
                            CircularProgressIndicator(
                                modifier = Modifier.padding(end = 8.dp).size(20.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Text(formatDuration(item.durationMs))
                        }
                        KaraokeItemMenu(
                            item = item,
                            busy = busy,
                            onReseparate = { modelPickFor = item },
                            onDownload = {
                                pendingSave = item
                                createDoc.launch(karaokeFileName(item.title))
                            },
                            onShare = {
                                val file = item.file
                                if (file != null && file.exists()) {
                                    scope.launch {
                                        val shared = withContext(Dispatchers.IO) {
                                            copyForSharing(context, file, karaokeFileName(item.title))
                                        }
                                        val uri = FileProvider.getUriForFile(
                                            context,
                                            "${context.packageName}.fileprovider",
                                            shared,
                                        )
                                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "audio/wav"
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            putExtra(Intent.EXTRA_SUBJECT, item.title)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(sendIntent, shareTitle))
                                    }
                                }
                            },
                            onDelete = { actions?.delete?.invoke(item) },
                        )
                    }
                },
            ) {
                Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }

    if (choosing) {
        SongChoiceDialog(
            songs = candidates,
            onDismiss = { choosing = false },
            onPick = { song ->
                choosing = false
                actions?.add?.invoke(song)
            },
        )
    }

    modelPickFor?.let { target ->
        ModelPickerDialog(
            currentModelKey = target.modelKey,
            onDismiss = { modelPickFor = null },
            onSelect = { modelKey ->
                modelPickFor = null
                actions?.reseparate?.invoke(target, modelKey)
            },
        )
    }
}

/** A song being separated for the list: how far it has got, and stop, resume or delete it. */
@Composable
private fun KaraokeJobRow(job: KaraokeJob, actions: KaraokeTabActions?) {
    val songId = job.song.id
    val percent = job.percent
    val status = when {
        job.paused && percent != null -> stringResource(R.string.karaoke_job_paused, percent)
        job.paused -> stringResource(R.string.karaoke_job_stopped)
        percent == null -> stringResource(R.string.karaoke_job_waiting)
        else -> stringResource(R.string.karaoke_job_running, percent)
    }
    ListItem(
        supportingContent = {
            Column {
                Text(status, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!job.paused) {
                    if (percent != null) {
                        LinearProgressIndicator(
                            progress = { percent / 100f },
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                    }
                }
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (job.paused) {
                    TextButton(onClick = { actions?.resume?.invoke(songId) }, enabled = actions != null) {
                        Text(stringResource(R.string.karaoke_resume))
                    }
                } else {
                    TextButton(onClick = { actions?.pause?.invoke(songId) }, enabled = actions != null) {
                        Text(stringResource(R.string.karaoke_stop))
                    }
                }
                TextButton(onClick = { actions?.cancel?.invoke(songId) }, enabled = actions != null) {
                    Text(stringResource(R.string.karaoke_cancel))
                }
            }
        },
    ) {
        Text(job.song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SongChoiceDialog(
    songs: List<Song>,
    onDismiss: () -> Unit,
    onPick: (Song) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.karaoke_add_title)) },
        text = {
            if (songs.isEmpty()) {
                Text(stringResource(R.string.karaoke_add_none))
            } else {
                LazyColumn(modifier = Modifier.height(420.dp)) {
                    items(songs, key = { it.id }) { song ->
                        ListItem(
                            modifier = Modifier.clickable { onPick(song) },
                            supportingContent = {
                                Text(
                                    text = song.artist.ifEmpty { stringResource(UiR.string.unknown_artist) },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        ) {
                            Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
private fun KaraokeItemMenu(
    item: SavedKaraokeItem,
    busy: Boolean,
    onReseparate: () -> Unit,
    onDownload: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, enabled = !busy) {
            Icon(
                painter = painterResource(R.drawable.ic_more_vert),
                contentDescription = stringResource(R.string.more_options),
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.karaoke_reseparate)) },
                onClick = {
                    open = false
                    onReseparate()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.karaoke_download)) },
                enabled = item.file?.exists() == true,
                onClick = {
                    open = false
                    onDownload()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.karaoke_share)) },
                enabled = item.file?.exists() == true,
                onClick = {
                    open = false
                    onShare()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.karaoke_delete)) },
                onClick = {
                    open = false
                    onDelete()
                },
            )
        }
    }
}

@Composable
private fun ModelPickerDialog(
    currentModelKey: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
) {
    var selected by remember { mutableStateOf(currentModelKey) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.karaoke_pick_model)) },
        text = {
            Column {
                KARAOKE_MODELS.forEach { (key, name) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selected = key }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected == key, onClick = { selected = key })
                        Text(text = name, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSelect(selected) }) {
                Text(stringResource(R.string.karaoke_reseparate_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}
