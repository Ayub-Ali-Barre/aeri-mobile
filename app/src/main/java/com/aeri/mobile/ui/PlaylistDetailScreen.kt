package com.aeri.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aeri.mobile.model.LibraryData
import com.aeri.mobile.model.Playlist
import com.aeri.mobile.model.Track
import com.aeri.mobile.model.formatSeconds
import com.aeri.mobile.theme.CoverArt
import com.aeri.mobile.theme.LocalAeriColors

@Composable
fun PlaylistDetailScreen(
    playlist: Playlist,
    library: LibraryData,
    currentTrackId: String?,
    activeDownloads: Set<String>,
    onBack: () -> Unit,
    onPlayAll: (Boolean) -> Unit,
    onDownloadAll: () -> Unit,
    onRename: (String) -> Unit,
    onDelete: () -> Unit,
    onPlayTrack: (Track) -> Unit,
    onDownloadTrack: (Track) -> Unit,
    onRemoveDownload: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onToggleLike: (Track) -> Unit,
    onRemoveTrack: (Track) -> Unit
) {
    val colors = LocalAeriColors.current
    val trackMap = library.tracks.associateBy { it.id }
    val tracks = playlist.trackIds.mapNotNull { trackMap[it] }
    val totalSecs = tracks.sumOf { it.durationSecs }
    val downloadedCount = tracks.count { it.downloaded }
    val allDownloaded = tracks.isNotEmpty() && downloadedCount == tracks.size

    var renameOpen by remember { mutableStateOf(false) }
    var renameBuf by remember(playlist.id) { mutableStateOf(playlist.name) }

    if (renameOpen) {
        AlertDialog(
            onDismissRequest = { renameOpen = false },
            containerColor = colors.surfaceElevated,
            title = { Text("Byt namn på spellista", color = colors.textPrimary) },
            text = {
                OutlinedTextField(
                    value = renameBuf,
                    onValueChange = { renameBuf = it },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRename(renameBuf)
                        renameOpen = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent)
                ) {
                    Text("Spara", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { renameOpen = false }) {
                    Text("Avbryt", color = colors.textDim)
                }
            }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(
                if (colors.useAccentGradient) {
                    Brush.verticalGradient(listOf(colors.accent.copy(alpha = 0.18f), colors.bg, colors.bg))
                } else {
                    Brush.verticalGradient(listOf(colors.bg, colors.bg))
                }
            ),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Tillbaka", tint = colors.textPrimary)
                }
                Row {
                    IconButton(onClick = {
                        renameBuf = playlist.name
                        renameOpen = true
                    }) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Byt namn", tint = colors.textDim)
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Ta bort", tint = colors.textDim)
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CoverArt(
                    coverUrl = library.playlistCoverUrl(playlist),
                    fallbackTitle = playlist.name,
                    fallbackColor = 0xFF33294E.toInt(),
                    modifier = Modifier.size(110.dp),
                    radius = colors.coverRadius
                )
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        playlist.name,
                        color = colors.textPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "${tracks.size} låtar · ${formatSeconds(totalSecs)}",
                        color = colors.textDim,
                        fontSize = 13.sp
                    )
                    Text(
                        "$downloadedCount/${tracks.size} nedladdade offline · ${playlist.source}",
                        color = colors.accent,
                        fontSize = 12.sp
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onPlayAll(false) },
                    enabled = tracks.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
                    shape = RoundedCornerShape(colors.cardRadius),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Spela", color = Color.White)
                }
                OutlinedButton(
                    onClick = { onPlayAll(true) },
                    enabled = tracks.isNotEmpty(),
                    shape = RoundedCornerShape(colors.cardRadius),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Blanda")
                }
                OutlinedButton(
                    onClick = onDownloadAll,
                    enabled = tracks.isNotEmpty() && !allDownloaded,
                    shape = RoundedCornerShape(colors.cardRadius)
                ) {
                    Icon(
                        if (allDownloaded) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                        contentDescription = "Ladda ner alla",
                        tint = if (allDownloaded) colors.accent else colors.textPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        if (tracks.isEmpty()) {
            item {
                Text(
                    "Den här spellistan är tom. Lägg till låtar från Sök!",
                    color = colors.textDim,
                    modifier = Modifier.padding(top = 16.dp)
                )
            }
        } else {
            items(tracks, key = { it.id }) { track ->
                TrackRowItem(
                    track = track,
                    isDownloading = activeDownloads.contains(track.id),
                    isCurrent = track.id == currentTrackId,
                    onClick = { onPlayTrack(track) },
                    onDownload = { onDownloadTrack(track) },
                    onRemoveDownload = { onRemoveDownload(track) },
                    onAddToQueue = { onAddToQueue(track) },
                    onToggleLike = { onToggleLike(track) },
                    onRemoveFromPlaylist = { onRemoveTrack(track) }
                )
            }
        }
    }
}
