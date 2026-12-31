package com.aeri.mobile.data

import com.aeri.mobile.model.AudioQuality
import com.aeri.mobile.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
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

class YouTubeClient {
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun searchTracks(query: String): Result<List<Track>> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                put("context", buildJsonObject {
                    put("client", buildJsonObject {
                        put("clientName", "WEB_REMIX")
                        put("clientVersion", "1.20241120.01.00")
                        put("hl", "sv")
                        put("gl", "SE")
                    })
                })
                put("query", query)
                put("params", "EgWKAQIIAWoKEAMQBBAJEAoQBQ%3D%3D")
            }.toString()

            val req = Request.Builder()
                .url("https://music.youtube.com/youtubei/v1/search?prettyPrint=false")
                .addHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                .addHeader("Content-Type", "application/json")
                .addHeader("Origin", "https://music.youtube.com")
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()

            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("YouTube-sökning misslyckades (HTTP ${resp.code})")
                val body = resp.body?.string().orEmpty()
                val root = json.parseToJsonElement(body)
                val out = mutableListOf<Track>()
                collectTracks(root, out)
                out
            }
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
            while (page != null && pagesLoaded < 4 && items.size < 150) {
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

    suspend fun resolveAudioStream(videoId: String, quality: AudioQuality): Result<ResolvedAudioStream> =
        withContext(Dispatchers.IO) {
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
                ResolvedAudioStream(
                    url = url,
                    ext = ext,
                    bitrate = picked.averageBitrate
                )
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

    private fun collectTracks(el: JsonElement, out: MutableList<Track>) {
        if (out.size >= 25) return
        when (el) {
            is JsonObject -> {
                el["musicResponsiveListItemRenderer"]?.let { renderer ->
                    parseRenderer(renderer)?.let { t ->
                        if (out.none { it.id == t.id }) out.add(t)
                    }
                }
                for (v in el.values) collectTracks(v, out)
            }
            is JsonArray -> {
                for (v in el) collectTracks(v, out)
            }
            else -> Unit
        }
    }

    private fun parseRenderer(r: JsonElement): Track? {
        val obj = r as? JsonObject ?: return null
        val vid = obj["playlistItemData"]?.jsonObject?.get("videoId")?.jsonPrimitive?.content
            ?: obj.digString("overlay", "musicItemThumbnailOverlayRenderer", "content", "musicPlayButtonRenderer", "playNavigationEndpoint", "watchEndpoint", "videoId")
            ?: return null

        val cols = obj["flexColumns"]?.jsonArray ?: return null
        val title = cols.getOrNull(0)
            ?.digString("musicResponsiveListItemFlexColumnRenderer", "text", "runs", "0", "text")
            ?: return null

        var artist = "Okänd artist"
        var album = "YouTube Music"
        var durationSecs = 210

        val runs = cols.getOrNull(1)
            ?.dig("musicResponsiveListItemFlexColumnRenderer", "text", "runs") as? JsonArray
        if (runs != null) {
            val parts = runs.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.content }
                .filter { it != " • " && it != " · " && it.isNotBlank() }
            if (parts.isNotEmpty()) artist = parts.first()
            for (p in parts) {
                parseDuration(p)?.let { durationSecs = it }
            }
            if (parts.size >= 3 && parseDuration(parts[1]) == null) {
                album = parts[1]
            }
        }

        val thumb = (obj.dig("thumbnail", "musicThumbnailRenderer", "thumbnail", "thumbnails") as? JsonArray)
            ?.lastOrNull()?.jsonObject?.get("url")?.jsonPrimitive?.content
            ?: "https://i.ytimg.com/vi/$vid/hqdefault.jpg"

        return Track(
            id = "yt:$vid",
            title = title,
            artist = artist,
            album = album,
            durationSecs = durationSecs,
            coverUrl = thumb,
            coverColor = colorFromId(vid)
        )
    }

    private fun JsonElement.dig(vararg keys: String): JsonElement? {
        var cur: JsonElement? = this
        for (k in keys) {
            cur = when (cur) {
                is JsonObject -> cur[k]
                is JsonArray -> k.toIntOrNull()?.let { cur.getOrNull(it) }
                else -> null
            }
            if (cur == null) return null
        }
        return cur
    }

    private fun JsonElement.digString(vararg keys: String): String? =
        dig(*keys)?.jsonPrimitive?.content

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
