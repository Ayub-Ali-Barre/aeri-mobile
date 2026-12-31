package com.aeri.mobile.ui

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aeri.mobile.model.LibraryData
import com.aeri.mobile.model.Playlist
import com.aeri.mobile.model.SearchFilter
import com.aeri.mobile.model.Track
import com.aeri.mobile.theme.LocalAeriColors

@Composable
fun SearchScreen(
    library: LibraryData,
    results: List<Track>,
    loading: Boolean,
    error: String?,
    currentTrackId: String?,
    activeDownloads: Set<String>,
    onSearch: (String) -> Unit,
    onPlayTrack: (Track) -> Unit,
    onDownloadTrack: (Track) -> Unit,
    onRemoveDownload: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onToggleLike: (Track) -> Unit,
    onAddToPlaylist: (Playlist, Track) -> Unit
) {
    val colors = LocalAeriColors.current
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(SearchFilter.ALL) }

    val offlineMatches = remember(query, library.tracks) {
        val q = query.trim().lowercase()
        library.tracks.filter { t ->
            t.downloaded && (q.isEmpty() || t.title.lowercase().contains(q) || t.artist.lowercase().contains(q))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            "Sök",
            color = colors.textPrimary,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(10.dp))

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Sök låtar eller artister på YouTube Music...") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Rensa")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(21.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch(query) }),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(8.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (f in SearchFilter.entries) {
                FilterChip(
                    selected = filter == f,
                    onClick = { filter = f },
                    label = { Text(f.label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = colors.accent,
                        selectedLabelColor = Color.White
                    )
                )
            }
        }

        if (library.searchHistory.isNotEmpty() && results.isEmpty() && !loading) {
            Spacer(Modifier.height(8.dp))
            Text("Tidigare sökningar", color = colors.textDim, fontSize = 12.sp)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(library.searchHistory) { h ->
                    AssistChip(
                        onClick = {
                            query = h
                            onSearch(h)
                        },
                        label = { Text(h) }
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.accent)
            }
        } else if (error != null) {
            Text(error, color = Color(0xFFFF6B6B), fontSize = 13.sp)
        } else {
            val shown = if (filter == SearchFilter.OFFLINE) offlineMatches else results
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(shown, key = { it.id }) { track ->
                    val merged = library.tracks.firstOrNull { it.id == track.id } ?: track
                    TrackRowItem(
                        track = merged,
                        isDownloading = activeDownloads.contains(merged.id),
                        isCurrent = merged.id == currentTrackId,
                        playlists = library.playlists,
                        onClick = { onPlayTrack(merged) },
                        onDownload = { onDownloadTrack(merged) },
                        onRemoveDownload = { onRemoveDownload(merged) },
                        onAddToQueue = { onAddToQueue(merged) },
                        onToggleLike = { onToggleLike(merged) },
                        onAddToPlaylist = { pl -> onAddToPlaylist(pl, merged) }
                    )
                }
            }
        }
    }
}
