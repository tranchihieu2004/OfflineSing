package com.tranchihieu.offlinesing.feature.library

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.tranchihieu.offlinesing.core.ui.LocalBottomBarInset
import com.tranchihieu.offlinesing.core.ui.formatDuration
import com.tranchihieu.offlinesing.core.ui.R as UiR
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun KaraokeSavedList(
    items: List<SavedKaraokeItem>,
    reseparatingSongId: Long?,
    actions: KaraokeTabActions?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingSave by remember { mutableStateOf<SavedKaraokeItem?>(null) }
    var modelPickFor by remember { mutableStateOf<SavedKaraokeItem?>(null) }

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
                val msg = if (ok) {
                    context.getString(R.string.karaoke_saved_to_folder)
                } else {
                    context.getString(R.string.karaoke_save_failed)
                }
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    if (items.isEmpty()) {
        Column(
            modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.karaoke_saved_empty),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
        }
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = LocalBottomBarInset.current),
    ) {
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
                                val safeTitle = item.title.replace(Regex("[\\\\/:*?\"<>|]"), "_")
                                createDoc.launch("$safeTitle ($modelName - 0% Mic).wav")
                            },
                            onShare = {
                                val file = item.file
                                if (file != null && file.exists()) {
                                    val uri = FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        file,
                                    )
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "audio/wav"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        putExtra(Intent.EXTRA_SUBJECT, item.title)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(
                                        Intent.createChooser(
                                            sendIntent,
                                            context.getString(R.string.karaoke_share),
                                        ),
                                    )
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
