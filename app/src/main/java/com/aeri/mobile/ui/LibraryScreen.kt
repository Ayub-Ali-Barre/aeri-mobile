package com.aeri.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aeri.mobile.model.LibraryData
import com.aeri.mobile.model.LibraryTab
import com.aeri.mobile.model.Playlist
import com.aeri.mobile.model.Track
import com.aeri.mobile.theme.CoverArt
import com.aeri.mobile.theme.LocalAeriColors

@Composable
fun LibraryScreen(
    library: LibraryData,
    currentTrackId: String?,
    activeDownloads: Set<String>,
    onOpenPlaylist: (Playlist) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onOpenImport: () -> Unit,
    onPlayTrack: (Track) -> Unit,
    onDownloadTrack: (Track) -> Unit,
    onRemoveDownload: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onToggleLike: (Track) -> Unit,
    onAddToPlaylist: (Playlist, Track) -> Unit
) {
    val colors = LocalAeriColors.current
    var tab by remember { mutableStateOf(LibraryTab.PLAYLISTS) }
    var newPlOpen by remember { mutableStateOf(false) }
    var newPlName by remember { mutableStateOf("") }

    if (newPlOpen) {
        AlertDialog(
            onDismissRequest = { newPlOpen = false },
            containerColor = colors.surfaceElevated,
            title = { Text("Ny spellista", color = colors.textPrimary) },
            text = {
                OutlinedTextField(
                    value = newPlName,
                    onValueChange = { newPlName = it },
                    placeholder = { Text("Namn på spellista...") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreatePlaylist(newPlName)
                        newPlName = ""
                        newPlOpen = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent)
                ) {
                    Text("Skapa", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { newPlOpen = false }) {
                    Text("Avbryt", color = colors.textDim)
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Bibliotek",
                color = colors.textPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onOpenImport) {
                    Icon(Icons.Rounded.AddLink, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Importera", fontSize = 12.sp)
                }
                Button(
                    onClick = { newPlOpen = true },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Ny", color = Color.White, fontSize = 12.sp)
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(LibraryTab.entries) { t ->
                FilterChip(
                    selected = tab == t,
                    onClick = { tab = t },
                    label = { Text(t.label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = colors.accent,
                        selectedLabelColor = Color.White
                    )
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        when (tab) {
            LibraryTab.PLAYLISTS -> {
                if (library.playlists.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            "Inga spellistor ännu. Tryck på Importera eller Ny!",
                            color = colors.textDim
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(library.playlists, key = { it.id }) { pl ->
                            val shape = RoundedCornerShape(colors.cardRadius)
                            val dlCount = pl.trackIds.count { id ->
                                library.tracks.firstOrNull { it.id == id }?.downloaded == true
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(shape)
                                    .background(colors.surface)
                                    .border(0.75.dp, colors.borderSubtle, shape)
                                    .clickable { onOpenPlaylist(pl) }
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CoverArt(
                                    coverUrl = library.playlistCoverUrl(pl),
                                    fallbackTitle = pl.name,
                                    fallbackColor = 0xFF33294E.toInt(),
                                    modifier = Modifier.size(56.dp),
                                    radius = 10.dp
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        pl.name,
                                        color = colors.textPrimary,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 15.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${pl.trackIds.size} låtar · $dlCount offline · ${pl.source}",
                                        color = colors.textDim,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }

            LibraryTab.LIKED, LibraryTab.DOWNLOADED, LibraryTab.HISTORY -> {
                val trackMap = library.tracks.associateBy { it.id }
                val list = when (tab) {
                    LibraryTab.LIKED -> library.tracks.filter { it.liked }
                    LibraryTab.DOWNLOADED -> library.tracks.filter { it.downloaded }
                    LibraryTab.HISTORY -> library.playHistory.mapNotNull { trackMap[it] }
                    else -> emptyList()
                }
                if (list.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Inget här ännu.", color = colors.textDim)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(list, key = { "${tab.name}_${it.id}" }) { track ->
                            TrackRowItem(
                                track = track,
                                isDownloading = activeDownloads.contains(track.id),
                                isCurrent = track.id == currentTrackId,
                                playlists = library.playlists,
                                onClick = { onPlayTrack(track) },
                                onDownload = { onDownloadTrack(track) },
                                onRemoveDownload = { onRemoveDownload(track) },
                                onAddToQueue = { onAddToQueue(track) },
                                onToggleLike = { onToggleLike(track) },
                                onAddToPlaylist = { pl -> onAddToPlaylist(pl, track) }
                            )
                        }
                    }
                }
            }
        }
    }
}
