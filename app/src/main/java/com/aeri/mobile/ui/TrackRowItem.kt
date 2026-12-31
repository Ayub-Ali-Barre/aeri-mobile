package com.aeri.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aeri.mobile.model.Playlist
import com.aeri.mobile.model.Track
import com.aeri.mobile.model.formatSeconds
import com.aeri.mobile.theme.CoverArt
import com.aeri.mobile.theme.LocalAeriColors

@Composable
fun TrackRowItem(
    track: Track,
    isDownloading: Boolean,
    isCurrent: Boolean = false,
    playlists: List<Playlist> = emptyList(),
    onClick: () -> Unit,
    onDownload: () -> Unit,
    onRemoveDownload: (() -> Unit)? = null,
    onAddToQueue: () -> Unit,
    onToggleLike: (() -> Unit)? = null,
    onAddToPlaylist: ((Playlist) -> Unit)? = null,
    onRemoveFromPlaylist: (() -> Unit)? = null
) {
    val colors = LocalAeriColors.current
    var menuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(colors.cardRadius))
            .background(if (isCurrent) colors.accent.copy(alpha = 0.14f) else colors.surface.copy(alpha = 0.55f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CoverArt(
            coverUrl = track.effectiveCoverUrl,
            fallbackTitle = track.title,
            fallbackColor = track.coverColor,
            modifier = Modifier.size(46.dp),
            radius = 8.dp
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                color = if (isCurrent) colors.accent else colors.textPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${track.artist} · ${formatSeconds(track.durationSecs)}",
                color = colors.textDim,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (isDownloading) {
            CircularProgressIndicator(
                modifier = Modifier
                    .padding(horizontal = 8.dp)
                    .size(18.dp),
                color = colors.accent,
                strokeWidth = 2.dp
            )
        } else if (track.downloaded) {
            Icon(
                Icons.Rounded.DownloadDone,
                contentDescription = "Offline",
                tint = colors.accent,
                modifier = Modifier
                    .padding(horizontal = 6.dp)
                    .size(18.dp)
            )
        } else {
            IconButton(onClick = onDownload, modifier = Modifier.size(34.dp)) {
                Icon(
                    Icons.Rounded.Download,
                    contentDescription = "Ladda ner",
                    tint = colors.textDim,
                    modifier = Modifier.size(19.dp)
                )
            }
        }

        Box {
            IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(34.dp)) {
                Icon(
                    Icons.Rounded.MoreVert,
                    contentDescription = "Fler val",
                    tint = colors.textDim,
                    modifier = Modifier.size(19.dp)
                )
            }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false }
            ) {
                DropdownMenuItem(
                    text = { Text("Lägg till i kö") },
                    onClick = {
                        menuOpen = false
                        onAddToQueue()
                    }
                )
                if (onToggleLike != null) {
                    DropdownMenuItem(
                        text = { Text(if (track.liked) "Ta bort från Gillade" else "Gilla låt") },
                        onClick = {
                            menuOpen = false
                            onToggleLike()
                        }
                    )
                }
                if (track.downloaded && onRemoveDownload != null) {
                    DropdownMenuItem(
                        text = { Text("Ta bort offline-fil") },
                        onClick = {
                            menuOpen = false
                            onRemoveDownload()
                        }
                    )
                } else if (!track.downloaded) {
                    DropdownMenuItem(
                        text = { Text("Ladda ner offline") },
                        onClick = {
                            menuOpen = false
                            onDownload()
                        }
                    )
                }
                if (onAddToPlaylist != null) {
                    for (pl in playlists) {
                        DropdownMenuItem(
                            text = { Text("+ ${pl.name}") },
                            onClick = {
                                menuOpen = false
                                onAddToPlaylist(pl)
                            }
                        )
                    }
                }
                if (onRemoveFromPlaylist != null) {
                    DropdownMenuItem(
                        text = { Text("Ta bort från spellista") },
                        onClick = {
                            menuOpen = false
                            onRemoveFromPlaylist()
                        }
                    )
                }
            }
        }
    }
}
