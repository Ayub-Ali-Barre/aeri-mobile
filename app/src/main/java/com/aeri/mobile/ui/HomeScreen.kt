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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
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
    val quickPicks = (recentTracks + offlineTracks + library.tracks)
        .distinctBy { it.id }
        .take(12)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        // Aeri-header med logga-pill & snabbknappar
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(colors.accent, colors.accent.copy(alpha = 0.7f))
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "Aeri",
                        color = colors.textPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Aeri frostade genvägs-chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(20.dp))
                            .background(colors.accent)
                            .clickable(onClick = onOpenImport)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.AddLink, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Importera", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                    }

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(20.dp))
                            .background(colors.surfaceElevated)
                            .border(0.75.dp, colors.borderSubtle, RoundedCornerShape(20.dp))
                            .clickable(onClick = onOpenSearch)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = null, tint = colors.textPrimary, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Sök musik", color = colors.textPrimary, fontWeight = FontWeight.Medium, fontSize = 13.5.sp)
                    }
                }
            }
        }

        // Aeri Snabbval (2-raders horisontell hylla)
        if (quickPicks.isNotEmpty()) {
            item {
                Text(
                    "Snabbval",
                    color = colors.textPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(10.dp))
                val pairs = quickPicks.chunked(2)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(pairs) { col ->
                        Column(
                            modifier = Modifier.width(248.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            for (track in col) {
                                val shape = RoundedCornerShape(colors.cardRadius)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(shape)
                                        .background(colors.surface)
                                        .border(0.6.dp, colors.borderSubtle, shape)
                                        .clickable { onPlayTrack(track) }
                                        .padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CoverArt(
                                        coverUrl = track.effectiveCoverUrl,
                                        fallbackTitle = track.title,
                                        fallbackColor = track.coverColor,
                                        modifier = Modifier.size(46.dp),
                                        radius = 6.dp
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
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
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (track.downloaded) {
                                        Icon(
                                            Icons.Rounded.DownloadDone,
                                            contentDescription = "Offline",
                                            tint = colors.accent,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Aeri Spellistehylla med stora skuggade omslag
        if (library.playlists.isNotEmpty()) {
            item {
                Text(
                    "Dina spellistor",
                    color = colors.textPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(library.playlists, key = { it.id }) { pl ->
                        val shape = RoundedCornerShape(colors.cardRadius)
                        val offCount = pl.trackIds.count { id -> trackMap[id]?.downloaded == true }
                        Column(
                            modifier = Modifier
                                .width(154.dp)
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
                                modifier = Modifier
                                    .size(134.dp)
                                    .shadow(10.dp, RoundedCornerShape(colors.coverRadius)),
                                radius = colors.coverRadius
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                pl.name,
                                color = colors.textPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${pl.trackIds.size} låtar · $offCount offline",
                                color = colors.textDim,
                                fontSize = 11.5.sp,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        if (offlineTracks.isNotEmpty()) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(colors.accent)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Nedladdat offline (${offlineTracks.size})",
                        color = colors.textPrimary,
                        fontSize = 19.sp,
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
                        "Välkommen till Aeri Mobile",
                        color = colors.textPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                    Text(
                        "Tryck på Importera för att hämta hela spellistor från Spotify eller YouTube, eller tryck på Sök musik för att hitta låtar och ladda ner dem offline.",
                        color = colors.textDim,
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp
                    )
                }
            }
        }
    }
}
