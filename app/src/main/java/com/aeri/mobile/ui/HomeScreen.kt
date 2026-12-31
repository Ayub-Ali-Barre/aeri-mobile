package com.aeri.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aeri.mobile.model.LibraryData
import com.aeri.mobile.model.Playlist
import com.aeri.mobile.model.Track
import com.aeri.mobile.theme.CoverArt
import com.aeri.mobile.theme.LocalAeriColors

@Composable
fun HomeScreen(
    library: LibraryData,
    onPlayTrack: (Track) -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenImport: () -> Unit
) {
    val colors = LocalAeriColors.current
    val trackMap = library.tracks.associateBy { it.id }
    val recentTracks = library.playHistory.mapNotNull { trackMap[it] }
    val offlineTracks = library.tracks.filter { it.downloaded }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item {
            Column {
                Text(
                    "AERI MOBILE",
                    color = colors.accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Din musik, även offline",
                    color = colors.textPrimary,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Snabbåtgärder: Sök + Importera spellista
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onOpenImport,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
                    shape = RoundedCornerShape(colors.cardRadius),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.AddLink, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Importera", color = Color.White, maxLines = 1)
                }
                OutlinedButton(
                    onClick = onOpenSearch,
                    shape = RoundedCornerShape(colors.cardRadius),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = colors.textPrimary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Sök YouTube", color = colors.textPrimary, maxLines = 1)
                }
            }
        }

        if (library.playlists.isNotEmpty()) {
            item {
                Text(
                    "Dina spellistor",
                    color = colors.textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(library.playlists, key = { it.id }) { pl ->
                        val shape = RoundedCornerShape(colors.cardRadius)
                        Column(
                            modifier = Modifier
                                .width(142.dp)
                                .clip(shape)
                                .background(colors.surface)
                                .border(0.75.dp, colors.borderSubtle, shape)
                                .clickable { onOpenPlaylist(pl) }
                                .padding(10.dp)
                        ) {
                            CoverArt(
                                coverUrl = library.playlistCoverUrl(pl),
                                fallbackTitle = pl.name,
                                fallbackColor = 0xFF33294E.toInt(),
                                modifier = Modifier.size(122.dp)
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                pl.name,
                                color = colors.textPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${pl.trackIds.size} låtar · ${pl.source}",
                                color = colors.textDim,
                                fontSize = 11.5.sp,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        if (recentTracks.isNotEmpty()) {
            item {
                Text(
                    "Senast spelade",
                    color = colors.textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(recentTracks.take(12), key = { it.id }) { track ->
                        val shape = RoundedCornerShape(colors.cardRadius)
                        Column(
                            modifier = Modifier
                                .width(136.dp)
                                .clip(shape)
                                .background(colors.surface)
                                .border(0.75.dp, colors.borderSubtle, shape)
                                .clickable { onPlayTrack(track) }
                                .padding(10.dp)
                        ) {
                            CoverArt(
                                coverUrl = track.effectiveCoverUrl,
                                fallbackTitle = track.title,
                                fallbackColor = track.coverColor,
                                modifier = Modifier.size(116.dp)
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                track.title,
                                color = colors.textPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                track.artist,
                                color = colors.textDim,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        if (offlineTracks.isNotEmpty()) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.DownloadDone,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Tillgängligt offline (${offlineTracks.size})",
                        color = colors.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            items(offlineTracks.take(10), key = { "off_${it.id}" }) { track ->
                TrackRowItem(
                    track = track,
                    isDownloading = false,
                    onClick = { onPlayTrack(track) },
                    onDownload = {},
                    onAddToQueue = {}
                )
            }
        }

        if (library.playlists.isEmpty() && recentTracks.isEmpty()) {
            item {
                val shape = RoundedCornerShape(colors.cardRadius)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(colors.surface)
                        .border(0.75.dp, colors.borderSubtle, shape)
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "Kom igång på 10 sekunder",
                        color = colors.textPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                    Text(
                        "Tryck på Importera för att hämta en spellista från Spotify eller YouTube, eller sök efter valfri låt och ladda ner den för offline-lyssning.",
                        color = colors.textDim,
                        fontSize = 13.5.sp
                    )
                }
            }
        }
    }
}
