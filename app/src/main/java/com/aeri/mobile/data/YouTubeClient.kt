package com.aeri.mobile.data

import com.aeri.mobile.model.AudioQuality
import com.aeri.mobile.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.net.URLEncoder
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

    private val json = Json { ignoreUnknownKeys = true }
    private val prefetchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val streamCache = ConcurrentHashMap<String, CachedStream>()
    private val searchCache = ConcurrentHashMap<String, CachedSearch>()
    private val inFlightStreams = ConcurrentHashMap<String, Boolean>()

    companion object {
        private const val UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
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
            val encoded = URLEncoder.encode(query.trim(), "UTF-8")
            val url = "https://www.youtube.com/results?search_query=$encoded&sp=EgIQAQ%253D%253D"
            val req = Request.Builder()
                .url(url)
                .addHeader("User-Agent", UA)
                .addHeader("Cookie", "SOCS=CAISAiAD")
                .addHeader("Accept-Language", "en-US,en;q=0.9")
                .build()

            val html = http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("YouTube-sökning misslyckades (HTTP ${resp.code})")
                resp.body?.string().orEmpty()
            }

            val marker = "var ytInitialData = "
            val start = html.indexOf(marker)
            if (start < 0) error("Kunde inte läsa sökresultat från YouTube.")
            val jsonStart = start + marker.length
            val jsonEnd = html.indexOf(";</script>", jsonStart)
            if (jsonEnd < 0) error("Ofullständigt sökresultat från YouTube.")

            val root = json.parseToJsonElement(html.substring(jsonStart, jsonEnd))
            val tracks = mutableListOf<Track>()
            collectVideoRenderers(root, tracks)

            if (tracks.isNotEmpty()) {
                searchCache[key] = CachedSearch(tracks, now)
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

    private fun collectVideoRenderers(el: JsonElement, out: MutableList<Track>) {
        if (out.size >= 25) return
        when (el) {
            is JsonObject -> {
                el["videoRenderer"]?.let { vr ->
                    parseVideoRenderer(vr as? JsonObject)?.let { t ->
                        if (out.none { it.id == t.id }) out.add(t)
                    }
                }
                for (v in el.values) collectVideoRenderers(v, out)
            }
            is JsonArray -> {
                for (v in el) collectVideoRenderers(v, out)
            }
            else -> Unit
        }
    }

    private fun parseVideoRenderer(vr: JsonObject?): Track? {
        if (vr == null) return null
        val vid = vr["videoId"]?.jsonPrimitive?.content ?: return null
        val title = (vr.dig("title", "runs") as? JsonArray)
            ?.firstOrNull()?.jsonObject?.get("text")?.jsonPrimitive?.content
            ?: return null
        val artist = (vr.dig("ownerText", "runs") as? JsonArray)
            ?.firstOrNull()?.jsonObject?.get("text")?.jsonPrimitive?.content
            ?: "YouTube"
        val lengthText = vr.dig("lengthText", "simpleText")?.jsonPrimitive?.content
        val durationSecs = lengthText?.let { parseDuration(it) } ?: 0
        if (durationSecs == 0) return null // hoppa över livestreams

        val thumb = (vr.dig("thumbnail", "thumbnails") as? JsonArray)
            ?.lastOrNull()?.jsonObject?.get("url")?.jsonPrimitive?.content
            ?: "https://i.ytimg.com/vi/$vid/hqdefault.jpg"

        return Track(
            id = "yt:$vid",
            title = title,
            artist = artist,
            album = "YouTube Music",
            durationSecs = durationSecs,
            coverUrl = thumb,
            coverColor = colorFromId(vid)
        )
    }

    private fun JsonElement.dig(vararg keys: String): JsonElement? {
        var cur: JsonElement? = this
        for (k in keys) {
            cur = (cur as? JsonObject)?.get(k) ?: return null
        }
        return cur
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

    private fun parseDuration(s: String): Int? {
        val parts = s.trim().split(":")
        return when (parts.size) {
            2 -> {
                val m = parts[0].toIntOrNull() ?: return null
                val sec = parts[1].toIntOrNull() ?: return null
                m * 60 + sec
            }
            3 -> {
                val h = parts[0].toIntOrNull() ?: return null
                val m = parts[1].toIntOrNull() ?: return null
                val sec = parts[2].toIntOrNull() ?: return null
                h * 3600 + m * 60 + sec
            }
            else -> null
        }
    }

    private fun colorFromId(id: String): Int {
        val h = abs(id.hashCode())
        val r = 45 + (h and 0x7F)
        val g = 45 + ((h shr 7) and 0x7F)
        val b = 75 + ((h shr 14) and 0x7F)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
}
