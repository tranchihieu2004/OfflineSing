package com.tranchihieu.offlinesing.feature.player

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tranchihieu.offlinesing.core.data.lyrics.LyricLine
import com.tranchihieu.offlinesing.core.data.lyrics.LyricsCandidate
import com.tranchihieu.offlinesing.core.data.lyrics.lyricsKey
import com.tranchihieu.offlinesing.core.playback.PlayerConnection
import com.tranchihieu.offlinesing.core.playback.QueueItem
import com.tranchihieu.offlinesing.core.ui.formatDuration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// How often the lines are checked against the position while the song plays.
private const val LYRIC_POLL_MS = 60L

/** The lyrics page of the player: the song's lyrics, followed while it plays, or what to do when there are none. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LyricsPage(
    item: QueueItem,
    isPlaying: Boolean,
    seekCount: Int,
    player: PlayerConnection,
    modifier: Modifier = Modifier,
) {
    val model: LyricsViewModel = hiltViewModel()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val track = remember(item.uid) {
        LyricsTrack(
            key = lyricsKey(item.artist, item.title),
            title = item.title,
            artist = item.artist,
            durationSec = item.durationMs / 1000.0,
            audio = item.fileUri,
        )
    }
    LaunchedEffect(track) { model.open(track) }
    LaunchedEffect(model) {
        model.notices.collect { Toast.makeText(context, context.getString(it), Toast.LENGTH_SHORT).show() }
    }
    val held by model.held.collectAsStateWithLifecycle()
    val search by model.search.collectAsStateWithLifecycle()
    var sheetOpen by remember(track.key) { mutableStateOf(false) }

    // The position the lines follow: read often while the song plays, and again after a seek.
    var position by remember { mutableLongStateOf(0L) }
    LaunchedEffect(track.key, isPlaying, seekCount) {
        do {
            position = player.position()
            delay(LYRIC_POLL_MS)
        } while (isPlaying)
        position = player.position()
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    }.getOrNull()
                }
                if (text == null) {
                    Toast.makeText(context, context.getString(R.string.lyrics_read_failed), Toast.LENGTH_SHORT).show()
                } else {
                    model.importText(text)
                }
            }
        }
    }
    val findOnline = {
        sheetOpen = true
        model.findOnline()
    }
    val importFile = { importLauncher.launch(arrayOf("*/*")) }

    Box(modifier) {
        when (val now = held) {
            Held.Loading -> Unit
            Held.None -> EmptyLyrics(onFind = findOnline, onImport = importFile)
            is Held.Have -> LyricsLines(
                lyrics = now.lyrics,
                position = position,
                onSeek = { player.seekTo(it) },
            )
        }
        if (held is Held.Have) {
            IconAction(
                icon = R.drawable.ic_search,
                label = R.string.lyrics_find_again,
                onClick = findOnline,
                modifier = Modifier.align(Alignment.TopEnd),
            )
        }
    }

    if (sheetOpen) {
        FindSheet(
            title = track.title,
            artist = track.artist,
            search = search,
            onSearch = { title, artist -> model.searchAgain(title, artist) },
            onChoose = { candidate ->
                model.choose(candidate)
                sheetOpen = false
            },
            onImport = importFile,
            onDismiss = { sheetOpen = false },
        )
    }
}

@Composable
private fun EmptyLyrics(onFind: () -> Unit, onImport: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.lyrics_none),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Button(onClick = onFind, modifier = Modifier.padding(top = 20.dp).fillMaxWidth()) {
            Text(stringResource(R.string.lyrics_find))
        }
        OutlinedButton(onClick = onImport, modifier = Modifier.padding(top = 10.dp).fillMaxWidth()) {
            Text(stringResource(R.string.lyrics_import))
        }
    }
}

/** The lines of the song. Timed lines move on with the song and a tap on one seeks to it. */
@Composable
private fun LyricsLines(lyrics: Lyrics, position: Long, onSeek: (Long) -> Unit) {
    if (lyrics.timed.isEmpty()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
            contentPadding = PaddingValues(vertical = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            items(lyrics.plain) { line ->
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                )
            }
        }
        return
    }
    val active = activeLine(lyrics.timed, position)
    val list = rememberLazyListState()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The line being sung sits a little above the middle of the screen.
        val offset = with(LocalDensity.current) { (maxHeight / 2 - 32.dp).roundToPx() }
        LaunchedEffect(active) {
            if (active >= 0) list.animateScrollToItem(active, -offset)
        }
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
        ) {
            itemsIndexed(lyrics.timed) { index, line ->
                TimedLine(line, current = index == active, onClick = { onSeek(line.timeMs) })
            }
        }
    }
}

@Composable
private fun TimedLine(line: LyricLine, current: Boolean, onClick: () -> Unit) {
    val color = if (current) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    Text(
        text = line.text,
        style = if (current) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium,
        fontWeight = if (current) FontWeight.Bold else FontWeight.Normal,
        color = color,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp),
    )
}

/** The line sung at [positionMs]: the last one that has begun, or -1 before the first. */
internal fun activeLine(lines: List<LyricLine>, positionMs: Long): Int {
    var low = 0
    var high = lines.size - 1
    var found = -1
    while (low <= high) {
        val middle = (low + high) ushr 1
        if (lines[middle].timeMs <= positionMs) {
            found = middle
            low = middle + 1
        } else {
            high = middle - 1
        }
    }
    return found
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FindSheet(
    title: String,
    artist: String,
    search: Search,
    onSearch: (String, String) -> Unit,
    onChoose: (LyricsCandidate) -> Unit,
    onImport: () -> Unit,
    onDismiss: () -> Unit,
) {
    var typedTitle by remember { mutableStateOf(title) }
    var typedArtist by remember { mutableStateOf(artist) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text(stringResource(R.string.lyrics_sheet_title), style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                value = typedTitle,
                onValueChange = { typedTitle = it },
                label = { Text(stringResource(R.string.lyrics_field_title)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )
            OutlinedTextField(
                value = typedArtist,
                onValueChange = { typedArtist = it },
                label = { Text(stringResource(R.string.lyrics_field_artist)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onImport) { Text(stringResource(R.string.lyrics_import)) }
                Button(onClick = { onSearch(typedTitle, typedArtist) }) { Text(stringResource(R.string.lyrics_search)) }
            }
            when (search) {
                Search.Idle -> Unit
                Search.Busy -> Row(
                    Modifier.fillMaxWidth().padding(top = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.lyrics_searching), Modifier.padding(start = 12.dp))
                }
                Search.Offline -> Text(
                    stringResource(R.string.lyrics_offline),
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 16.dp),
                )
                is Search.Found -> if (search.results.isEmpty()) {
                    Text(stringResource(R.string.lyrics_no_result), modifier = Modifier.padding(top = 16.dp))
                } else {
                    LazyColumn(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                        items(search.results) { candidate ->
                            ResultRow(candidate, onClick = { onChoose(candidate) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultRow(candidate: LyricsCandidate, onClick: () -> Unit) {
    val kind = stringResource(if (candidate.hasSynced) R.string.lyrics_synced else R.string.lyrics_plain)
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp)) {
        Text(candidate.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
        Text(
            "${candidate.artist} • ${formatDuration((candidate.durationSec * 1000).toLong())} • $kind",
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
        )
    }
}
