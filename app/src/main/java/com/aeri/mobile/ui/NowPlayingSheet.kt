package com.aeri.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.aeri.mobile.model.NowPlayingTab
import com.aeri.mobile.model.RepeatMode
import com.aeri.mobile.model.Track
import com.aeri.mobile.model.formatSeconds
import com.aeri.mobile.theme.CoverArt
import com.aeri.mobile.theme.LocalAeriColors

@Composable
fun NowPlayingSheet(
    state: PlayerUiState,
    activeDownloads: Set<String>,
    onDismiss: () -> Unit,
    onTogglePlay: () -> Unit,
    onSeek: (Float) -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleLike: (Track) -> Unit,
    onDownloadTrack: (Track) -> Unit,
    onPlayTrack: (Track) -> Unit,
    onRemoveQueueIdx: (Int) -> Unit,
    onClearQueue: () -> Unit
) {
    val track = state.currentTrack ?: return
    val colors = LocalAeriColors.current
    var tab by remember { mutableStateOf<NowPlayingTab?>(null) }

    val bgBrush = if (colors.useAccentGradient) {
        Brush.verticalGradient(
            listOf(
                colors.accent.copy(alpha = 0.42f),
                colors.accent.copy(alpha = 0.14f),
                colors.bg
            )
        )
    } else {
        Brush.verticalGradient(listOf(colors.bg, colors.bg))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgBrush)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 22.dp)
    ) {
        // Topp-rad
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = onDismiss) {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Stäng", tint = colors.textPrimary)
            }

            // Aeri frostad pill-växlare
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.surface.copy(alpha = 0.65f))
                    .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(20.dp))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                PillTab("Spelare", tab == null) { tab = null }
                for (t in NowPlayingTab.entries) {
                    PillTab(t.label, tab == t) { tab = t }
                }
            }

            val isDownloading = activeDownloads.contains(track.id)
            IconButton(onClick = { if (!track.downloaded && !isDownloading) onDownloadTrack(track) }) {
                when {
                    isDownloading -> CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = colors.accent,
                        strokeWidth = 2.dp
                    )
                    track.downloaded -> Icon(
                        Icons.Rounded.DownloadDone,
                        contentDescription = "Nedladdad offline",
                        tint = colors.accent
                    )
                    else -> Icon(
                        Icons.Rounded.Download,
                        contentDescription = "Ladda ner offline",
                        tint = colors.textPrimary
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        when (tab) {
            null -> {
                Spacer(Modifier.weight(0.5f))
                CoverArt(
                    coverUrl = track.effectiveCoverUrl,
                    fallbackTitle = track.title,
                    fallbackColor = track.coverColor,
                    modifier = Modifier
                        .fillMaxWidth(0.88f)
                        .aspectRatio(1f)
                        .align(Alignment.CenterHorizontally)
                        .shadow(28.dp, RoundedCornerShape(colors.coverRadius)),
                    radius = colors.coverRadius
                )
                Spacer(Modifier.weight(0.5f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            color = colors.textPrimary,
                            fontSize = 25.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = track.artist,
                            color = colors.textDim,
                            fontSize = 16.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { onToggleLike(track) }) {
                        Icon(
                            imageVector = if (track.liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "Gilla",
                            tint = if (track.liked) colors.accent else colors.textDim
                        )
                    }
                }

                if (state.errorMessage != null) {
                    Text(
                        text = state.errorMessage,
                        color = Color(0xFFFF6B6B),
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                Spacer(Modifier.height(10.dp))

                val total = state.durationSecs.coerceAtLeast(1).toFloat()
                var draggingPos by remember(track.id) { mutableStateOf<Float?>(null) }
                val sliderVal = (draggingPos ?: state.positionSecs).coerceIn(0f, total)

                Slider(
                    value = sliderVal,
                    onValueChange = { draggingPos = it },
                    onValueChangeFinished = {
                        draggingPos?.let { onSeek(it) }
                        draggingPos = null
                    },
                    valueRange = 0f..total,
                    colors = SliderDefaults.colors(
                        thumbColor = colors.textPrimary,
                        activeTrackColor = colors.accent,
                        inactiveTrackColor = Color.White.copy(alpha = 0.16f)
                    )
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(formatSeconds(sliderVal.toInt()), color = colors.textDim, fontSize = 12.sp)
                    Text(formatSeconds(state.durationSecs), color = colors.textDim, fontSize = 12.sp)
                }

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 26.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onToggleShuffle) {
                        Icon(
                            Icons.Rounded.Shuffle,
                            contentDescription = "Blanda",
                            tint = if (state.shuffle) colors.accent else colors.textDim
                        )
                    }
                    IconButton(onClick = onPrev, modifier = Modifier.size(48.dp)) {
                        Icon(
                            Icons.Rounded.SkipPrevious,
                            contentDescription = "Föregående",
                            tint = colors.textPrimary,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .shadow(14.dp, CircleShape)
                            .clip(CircleShape)
                            .background(colors.accent)
                            .clickable(onClick = onTogglePlay),
                        contentAlignment = Alignment.Center
                    ) {
                        if (state.isBuffering) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(28.dp),
                                color = Color.White,
                                strokeWidth = 2.5.dp
                            )
                        } else {
                            Icon(
                                imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "Spela/Pausa",
                                tint = Color.White,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                    }
                    IconButton(onClick = onNext, modifier = Modifier.size(48.dp)) {
                        Icon(
                            Icons.Rounded.SkipNext,
                            contentDescription = "Nästa",
                            tint = colors.textPrimary,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    IconButton(onClick = onCycleRepeat) {
                        val icon = if (state.repeatMode == RepeatMode.ONE) {
                            Icons.Rounded.RepeatOne
                        } else {
                            Icons.Rounded.Repeat
                        }
                        Icon(
                            icon,
                            contentDescription = "Upprepa",
                            tint = if (state.repeatMode != RepeatMode.OFF) colors.accent else colors.textDim
                        )
                    }
                }
            }

            NowPlayingTab.LYRICS -> {
                if (state.lyricsLoading) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = colors.accent)
                    }
                } else if (state.lyrics.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Ingen låttext hittades för denna låt.", color = colors.textDim)
                    }
                } else {
                    val listState = rememberLazyListState()
                    val activeIdx = state.lyrics.indexOfLast { it.timeSecs <= state.positionSecs + 0.3f }
                    LaunchedEffect(activeIdx) {
                        if (activeIdx >= 2) {
                            listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0))
                        }
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        itemsIndexed(state.lyrics) { idx, line ->
                            val isActive = idx == activeIdx
                            Text(
                                text = line.text,
                                color = if (isActive) Color.White else colors.textDim.copy(alpha = 0.42f),
                                fontSize = if (isActive) 22.sp else 17.sp,
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                lineHeight = if (isActive) 28.sp else 22.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onSeek(line.timeSecs) }
                                    .padding(vertical = 4.dp, horizontal = 6.dp)
                            )
                        }
                    }
                }
            }

            NowPlayingTab.QUEUE -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Nästa i kön (${state.queue.size})",
                        color = colors.textPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp
                    )
                    if (state.queue.isNotEmpty()) {
                        TextButton(onClick = onClearQueue) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = colors.accent)
                            Spacer(Modifier.width(4.dp))
                            Text("Rensa", color = colors.accent)
                        }
                    }
                }
                if (state.queue.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Kön är tom.", color = colors.textDim)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(state.queue) { idx, qTrack ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.surface)
                                    .clickable { onPlayTrack(qTrack) }
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CoverArt(
                                    coverUrl = qTrack.effectiveCoverUrl,
                                    fallbackTitle = qTrack.title,
                                    fallbackColor = qTrack.coverColor,
                                    modifier = Modifier.size(42.dp),
                                    radius = 8.dp
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        qTrack.title,
                                        color = colors.textPrimary,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        qTrack.artist,
                                        color = colors.textDim,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(onClick = { onRemoveQueueIdx(idx) }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Ta bort", tint = colors.textDim)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PillTab(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalAeriColors.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) colors.accent else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else colors.textDim,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
        )
    }
}
