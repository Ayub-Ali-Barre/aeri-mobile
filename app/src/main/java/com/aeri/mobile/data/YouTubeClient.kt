package com.aeri.mobile.data

import com.aeri.mobile.model.AudioQuality
import com.aeri.mobile.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs

data class ResolvedAudioStream(
    val url: String,
    val ext: String,
    val bitrate: Int
)

data class ImportedPlaylist(
    val name: String,
    val tracks: List<Track>
)

private data class CachedStream(
    val stream: ResolvedAudioStream,
    val quality: AudioQuality,
    val cachedAtMs: Long
)

private data class CachedSearch(
    val tracks: List<Track>,
    val cachedAtMs: Long
)

class YouTubeClient {
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val prefetchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val streamCache = ConcurrentHashMap<String, CachedStream>()
    private val searchCache = ConcurrentHashMap<String, CachedSearch>()
    private val inFlightStreams = ConcurrentHashMap<String, Boolean>()

    companion object {
        private const val STREAM_TTL_MS = 4 * 60 * 60 * 1000L // 4 timmar
        private const val SEARCH_TTL_MS = 10 * 60 * 1000L // 10 minuter
    }

    suspend fun searchTracks(query: String): Result<List<Track>> = withContext(Dispatchers.IO) {
        val key = query.trim().lowercase()
        val now = System.currentTimeMillis()
        searchCache[key]?.let { cached ->
            if (now - cached.cachedAtMs < SEARCH_TTL_MS) {
                return@withContext Result.success(cached.tracks)
            }
        }

        runCatching {
            val yt = ServiceList.YouTube
            val qh = runCatching {
                yt.searchQHFactory.fromQuery(query, listOf("music_songs"), "")
            }.getOrElse {
                yt.searchQHFactory.fromQuery(query, emptyList(), "")
            }

            val info = SearchInfo.getInfo(yt, qh)
            var items = info.relatedItems.filterIsInstance<StreamInfoItem>()
            if (items.isEmpty()) {
                val fallbackQh = yt.searchQHFactory.fromQuery(query, emptyList(), "")
                items = SearchInfo.getInfo(yt, fallbackQh)
                    .relatedItems
                    .filterIsInstance<StreamInfoItem>()
            }

            val tracks = items.take(25).mapNotNull { item ->
                val vid = extractVideoId(item.url) ?: return@mapNotNull null
                val thumb = item.thumbnails.lastOrNull()?.url
                    ?: "https://i.ytimg.com/vi/$vid/hqdefault.jpg"
                Track(
                    id = "yt:$vid",
                    title = item.name.orEmpty().ifBlank { "Okänd låt" },
                    artist = item.uploaderName.orEmpty().ifBlank { "Okänd artist" },
                    album = "YouTube Music",
                    durationSecs = item.duration.toInt().coerceAtLeast(0),
                    coverUrl = thumb,
                    coverColor = colorFromId(vid)
                )
            }
            if (tracks.isNotEmpty()) {
                searchCache[key] = CachedSearch(tracks, now)
                // Förladda första 2 träffarna i bakgrunden så uppspelning startar direkt
                tracks.take(2).forEach { t ->
                    t.videoId?.let { prefetchStream(it, AudioQuality.HIGH) }
                }
            }
            tracks
        }
    }

    suspend fun searchFirst(query: String): Track? =
        searchTracks(query).getOrNull()?.firstOrNull()

    suspend fun fetchPlaylist(urlOrId: String): Result<ImportedPlaylist> = withContext(Dispatchers.IO) {
        runCatching {
            val normalizedUrl = normalizePlaylistUrl(urlOrId)
            val info = PlaylistInfo.getInfo(normalizedUrl)
            val items = mutableListOf<StreamInfoItem>()
            items.addAll(info.relatedItems.filterIsInstance<StreamInfoItem>())

            var page = info.nextPage
            var pagesLoaded = 0
            while (page != null && pagesLoaded < 6 && items.size < 250) {
                val more = PlaylistInfo.getMoreItems(ServiceList.YouTube, normalizedUrl, page)
                items.addAll(more.items.filterIsInstance<StreamInfoItem>())
                page = more.nextPage
                pagesLoaded++
            }

            val tracks = items.mapNotNull { item ->
                val vid = extractVideoId(item.url) ?: return@mapNotNull null
                val thumb = item.thumbnails.lastOrNull()?.url
                    ?: "https://i.ytimg.com/vi/$vid/hqdefault.jpg"
                Track(
                    id = "yt:$vid",
                    title = item.name.orEmpty().ifBlank { "Okänd låt" },
                    artist = item.uploaderName.orEmpty().ifBlank { "Okänd artist" },
                    album = info.name.orEmpty().ifBlank { "YouTube-spellista" },
                    durationSecs = item.duration.toInt().coerceAtLeast(0),
                    coverUrl = thumb,
                    coverColor = colorFromId(vid)
                )
            }
            ImportedPlaylist(
                name = info.name.orEmpty().ifBlank { "YouTube-spellista" },
                tracks = tracks
            )
        }
    }

    fun prefetchStream(videoId: String, quality: AudioQuality) {
        val now = System.currentTimeMillis()
        val cached = streamCache[videoId]
        if (cached != null && cached.quality == quality && now - cached.cachedAtMs < STREAM_TTL_MS) {
            return
        }
        if (inFlightStreams.putIfAbsent(videoId, true) != null) return
        prefetchScope.launch {
            try {
                resolveAudioStream(videoId, quality)
            } finally {
                inFlightStreams.remove(videoId)
            }
        }
    }

    suspend fun resolveAudioStream(videoId: String, quality: AudioQuality): Result<ResolvedAudioStream> =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            streamCache[videoId]?.let { cached ->
                if (cached.quality == quality && now - cached.cachedAtMs < STREAM_TTL_MS) {
                    return@withContext Result.success(cached.stream)
                }
            }

            runCatching {
                val info = StreamInfo.getInfo("https://www.youtube.com/watch?v=$videoId")
                val streams = info.audioStreams
                if (streams.isEmpty()) error("Inga ljudströmmar hittades för denna låt.")

                // Föredra m4a (AAC) som ExoPlayer & offline-uppspelning hanterar snabbast, annars webm/opus
                val m4a = streams.filter { it.format?.suffix.equals("m4a", ignoreCase = true) }
                val pool = m4a.ifEmpty { streams }
                val sorted = pool.sortedBy { it.averageBitrate }
                val picked = when (quality) {
                    AudioQuality.HIGH -> sorted.last()
                    AudioQuality.MEDIUM -> sorted[sorted.size / 2]
                    AudioQuality.LOW -> sorted.first()
                }
                val url = picked.content
                if (url.isBlank()) error("Tom ljudström-URL.")
                val ext = picked.format?.suffix?.lowercase() ?: "m4a"
                val resolved = ResolvedAudioStream(
                    url = url,
                    ext = ext,
                    bitrate = picked.averageBitrate
                )
                streamCache[videoId] = CachedStream(resolved, quality, System.currentTimeMillis())
                resolved
            }
        }

    private fun normalizePlaylistUrl(input: String): String {
        val trimmed = input.trim()
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            return trimmed.replace("music.youtube.com", "www.youtube.com")
        }
        return "https://www.youtube.com/playlist?list=$trimmed"
    }

    private fun extractVideoId(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val match = Regex("[?&]v=([a-zA-Z0-9_-]{11})").find(url)
            ?: Regex("youtu\\.be/([a-zA-Z0-9_-]{11})").find(url)
        return match?.groupValues?.getOrNull(1)
    }

    private fun colorFromId(id: String): Int {
        val h = abs(id.hashCode())
        val r = 45 + (h and 0x7F)
        val g = 45 + ((h shr 7) and 0x7F)
        val b = 75 + ((h shr 14) and 0x7F)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
}
