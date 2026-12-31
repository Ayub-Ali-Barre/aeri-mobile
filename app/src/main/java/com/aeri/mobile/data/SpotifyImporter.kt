package com.aeri.mobile.data

import com.aeri.mobile.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request

class SpotifyImporter(private val yt: YouTubeClient) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun importFromUrl(
        url: String,
        onProgress: (done: Int, total: Int) -> Unit
    ): Result<ImportedPlaylist> = withContext(Dispatchers.IO) {
        runCatching {
            val playlistId = extractSpotifyPlaylistId(url)
                ?: error("Ogiltig Spotify-spellistlänk.")

            val embedUrl = "https://open.spotify.com/embed/playlist/$playlistId"
            val req = Request.Builder()
                .url(embedUrl)
                .addHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                .build()

            val html = yt.http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Kunde inte hämta Spotify-spellistan (HTTP ${resp.code}). Kontrollera att den är publik.")
                resp.body?.string().orEmpty()
            }

            val marker = "<script id=\"__NEXT_DATA__\" type=\"application/json\">"
            val start = html.indexOf(marker)
            if (start < 0) error("Kunde inte läsa spårdata från Spotify-sidan.")
            val jsonStart = start + marker.length
            val jsonEnd = html.indexOf("</script>", jsonStart)
            if (jsonEnd < 0) error("Trasig Spotify-embed.")

            val root = json.parseToJsonElement(html.substring(jsonStart, jsonEnd))
            val entity = root.dig("props", "pageProps", "state", "data", "entity") as? JsonObject
                ?: error("Spotify-spellistan kunde inte tolkas.")

            val plName = entity["name"]?.jsonPrimitive?.content ?: "Spotify-spellista"
            val trackList = (entity["trackList"] as? JsonArray).orEmpty()
            if (trackList.isEmpty()) error("Hittade inga låtar i Spotify-spellistan.")

            val rawItems = trackList.mapNotNull { item ->
                val o = item as? JsonObject ?: return@mapNotNull null
                val title = o["title"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val artist = o["subtitle"]?.jsonPrimitive?.content.orEmpty()
                title to artist
            }

            val resolved = resolveAll(rawItems, onProgress)
            ImportedPlaylist(name = plName, tracks = resolved)
        }
    }

    suspend fun importFromJson(
        rawJson: String,
        fallbackName: String,
        onProgress: (done: Int, total: Int) -> Unit
    ): Result<List<ImportedPlaylist>> = withContext(Dispatchers.IO) {
        runCatching {
            val root = json.parseToJsonElement(rawJson) as? JsonObject
                ?: error("Ogiltig JSON-fil.")
            val out = mutableListOf<ImportedPlaylist>()

            val playlists = root["playlists"] as? JsonArray
            if (playlists != null) {
                for (pl in playlists) {
                    val o = pl as? JsonObject ?: continue
                    val name = o["name"]?.jsonPrimitive?.content ?: fallbackName
                    val items = (o["items"] as? JsonArray).orEmpty().mapNotNull { item ->
                        val t = (item as? JsonObject)?.get("track") as? JsonObject ?: return@mapNotNull null
                        val title = t["trackName"]?.jsonPrimitive?.content ?: return@mapNotNull null
                        val artist = t["artistName"]?.jsonPrimitive?.content.orEmpty()
                        title to artist
                    }
                    if (items.isNotEmpty()) {
                        out.add(ImportedPlaylist(name, resolveAll(items, onProgress)))
                    }
                }
            }

            val tracks = root["tracks"] as? JsonArray
            if (tracks != null && out.isEmpty()) {
                val items = tracks.mapNotNull { t ->
                    val o = t as? JsonObject ?: return@mapNotNull null
                    val title = o["track"]?.jsonPrimitive?.content ?: return@mapNotNull null
                    val artist = o["artist"]?.jsonPrimitive?.content.orEmpty()
                    title to artist
                }
                if (items.isNotEmpty()) {
                    out.add(ImportedPlaylist("Spotify Gillade låtar", resolveAll(items, onProgress)))
                }
            }

            if (out.isEmpty()) error("Hittade inga spellistor i JSON-filen (stöder Playlist1.json & YourLibrary.json).")
            out
        }
    }

    private suspend fun resolveAll(
        items: List<Pair<String, String>>,
        onProgress: (done: Int, total: Int) -> Unit
    ): List<Track> {
        val capped = items.take(50)
        val total = capped.size
        val result = mutableListOf<Track>()
        for ((idx, pair) in capped.withIndex()) {
            val (title, artist) = pair
            onProgress(idx + 1, total)
            val query = if (artist.isNotBlank()) "$artist $title" else title
            val match = yt.searchFirst(query)
            if (match != null) {
                result.add(match)
            } else {
                result.add(
                    Track(
                        id = "sp_${idx}_${title.hashCode()}",
                        title = title,
                        artist = artist.ifBlank { "Okänd artist" },
                        album = "Spotify-import",
                        durationSecs = 200,
                        coverColor = 0xFF1DB954.toInt()
                    )
                )
            }
        }
        return result
    }

    private fun extractSpotifyPlaylistId(input: String): String? {
        val trimmed = input.trim()
        val match = Regex("playlist/([a-zA-Z0-9]+)").find(trimmed)
        if (match != null) return match.groupValues[1]
        if (trimmed.matches(Regex("[a-zA-Z0-9]{16,32}"))) return trimmed
        return null
    }

    private fun JsonElement.dig(vararg keys: String): JsonElement? {
        var cur: JsonElement? = this
        for (k in keys) {
            cur = (cur as? JsonObject)?.get(k) ?: return null
        }
        return cur
    }
}
