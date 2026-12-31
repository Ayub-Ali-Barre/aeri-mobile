package com.aeri.mobile.data

import com.aeri.mobile.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

class SpotifyImporter(private val yt: YouTubeClient) {
    private val json = Json { ignoreUnknownKeys = true }

    companion object {
        private const val UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36"
        private const val SECRETS_URL =
            "https://code.thetadev.de/ThetaDev/spotify-secrets/raw/branch/main/secrets/secretDict.json"
        private val FALLBACK_SECRET = 61 to intArrayOf(
            44, 55, 47, 42, 70, 40, 34, 114, 76, 74, 50, 111, 120, 97, 75, 76, 94, 102, 43, 69, 49, 120, 118, 80, 64, 78
        )
    }

    suspend fun importFromUrl(
        url: String,
        onProgress: (done: Int, total: Int) -> Unit
    ): Result<ImportedPlaylist> = withContext(Dispatchers.IO) {
        runCatching {
            val playlistId = extractSpotifyPlaylistId(url)
                ?: error("Ogiltig Spotify-spellistlänk.")

            // Försök först med Spotifys Web API (paginerar ALLA låtar, även >100)
            val apiResult = runCatching { fetchAllTracksViaWebApi(playlistId) }.getOrNull()
            val (plName, rawItems) = if (apiResult != null && apiResult.second.isNotEmpty()) {
                apiResult
            } else {
                // Fallback: Spotify embed-sidan (upp till 100 låtar utan inloggning)
                fetchTracksViaEmbed(playlistId)
            }

            if (rawItems.isEmpty()) error("Hittade inga låtar i Spotify-spellistan.")
            val resolved = resolveAll(rawItems, onProgress)
            ImportedPlaylist(name = plName, tracks = resolved)
        }
    }

    private fun fetchAllTracksViaWebApi(playlistId: String): Pair<String, List<Pair<String, String>>> {
        val token = fetchAnonymousAccessToken() ?: error("Ingen Spotify-token")

        val metaReq = Request.Builder()
            .url("https://api.spotify.com/v1/playlists/$playlistId?fields=name,tracks(total)")
            .addHeader("Authorization", "Bearer $token")
            .addHeader("User-Agent", UA)
            .build()
        val plName = yt.http.newCall(metaReq).execute().use { resp ->
            if (!resp.isSuccessful) error("Spotify API HTTP ${resp.code}")
            val o = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
            o["name"]?.jsonPrimitive?.content ?: "Spotify-spellista"
        }

        val items = mutableListOf<Pair<String, String>>()
        var nextUrl: String? =
            "https://api.spotify.com/v1/playlists/$playlistId/tracks?limit=100&offset=0&fields=items(track(name,artists(name))),next"

        var pages = 0
        while (nextUrl != null && pages < 20) {
            val req = Request.Builder()
                .url(nextUrl)
                .addHeader("Authorization", "Bearer $token")
                .addHeader("User-Agent", UA)
                .build()
            yt.http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Spotify tracks HTTP ${resp.code}")
                val o = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                val arr = (o["items"] as? JsonArray).orEmpty()
                for (el in arr) {
                    val tr = (el as? JsonObject)?.get("track") as? JsonObject ?: continue
                    val title = tr["name"]?.jsonPrimitive?.content ?: continue
                    val artists = (tr["artists"] as? JsonArray)
                        ?.mapNotNull { (it as? JsonObject)?.get("name")?.jsonPrimitive?.content }
                        ?.joinToString(", ")
                        .orEmpty()
                    items.add(title to artists)
                }
                nextUrl = o["next"]?.jsonPrimitive?.content?.takeIf { it.startsWith("http") }
            }
            pages++
        }
        return plName to items
    }

    private fun fetchAnonymousAccessToken(): String? {
        val (ver, rawBytes) = fetchLatestTotpSecret()
        val transformed = rawBytes.mapIndexed { i, b -> b xor ((i % 33) + 9) }
        val joined = transformed.joinToString("")
        val secretKey = joined.toByteArray(Charsets.UTF_8)
        val tsSec = System.currentTimeMillis() / 1000L
        val totp = generateTotp(secretKey, tsSec)

        val tokenUrl =
            "https://open.spotify.com/api/token?reason=init&productType=web-player&totp=$totp&totpVer=$ver&ts=${tsSec * 1000}"
        val req = Request.Builder()
            .url(tokenUrl)
            .addHeader("User-Agent", UA)
            .addHeader("Referer", "https://open.spotify.com/")
            .build()

        return yt.http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val o = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
            o["accessToken"]?.jsonPrimitive?.content
        }
    }

    private fun fetchLatestTotpSecret(): Pair<Int, IntArray> {
        return runCatching {
            val req = Request.Builder().url(SECRETS_URL).addHeader("User-Agent", UA).build()
            yt.http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching FALLBACK_SECRET
                val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                val bestKey = obj.keys.mapNotNull { it.toIntOrNull() }.maxOrNull()
                    ?: return@runCatching FALLBACK_SECRET
                val arr = obj[bestKey.toString()]?.jsonArray
                    ?.mapNotNull { it.jsonPrimitive.content.toIntOrNull() }
                    ?.toIntArray()
                    ?: return@runCatching FALLBACK_SECRET
                bestKey to arr
            }
        }.getOrDefault(FALLBACK_SECRET)
    }

    private fun generateTotp(secret: ByteArray, epochSecs: Long): String {
        val counter = epochSecs / 30L
        val data = ByteBuffer.allocate(8).putLong(counter).array()
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(secret, "HmacSHA1"))
        val hash = mac.doFinal(data)
        val offset = hash[hash.size - 1].toInt() and 0x0F
        val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
            ((hash[offset + 1].toInt() and 0xFF) shl 16) or
            ((hash[offset + 2].toInt() and 0xFF) shl 8) or
            (hash[offset + 3].toInt() and 0xFF)
        return "%06d".format(binary % 1_000_000)
    }

    private fun fetchTracksViaEmbed(playlistId: String): Pair<String, List<Pair<String, String>>> {
        val embedUrl = "https://open.spotify.com/embed/playlist/$playlistId"
        val req = Request.Builder()
            .url(embedUrl)
            .addHeader("User-Agent", UA)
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

        val rawItems = trackList.mapNotNull { item ->
            val o = item as? JsonObject ?: return@mapNotNull null
            val title = o["title"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val artist = o["subtitle"]?.jsonPrimitive?.content.orEmpty()
            title to artist
        }
        return plName to rawItems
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
    ): List<Track> = coroutineScope {
        val total = items.size
        val completed = AtomicInteger(0)
        val sem = Semaphore(6)

        items.mapIndexed { idx, (title, artist) ->
            async(Dispatchers.IO) {
                sem.withPermit {
                    val query = if (artist.isNotBlank()) "$artist $title" else title
                    val match = yt.searchFirst(query)
                    val done = completed.incrementAndGet()
                    onProgress(done, total)
                    match ?: Track(
                        id = "sp_${idx}_${title.hashCode()}",
                        title = title,
                        artist = artist.ifBlank { "Okänd artist" },
                        album = "Spotify-import",
                        durationSecs = 200,
                        coverColor = 0xFF1DB954.toInt()
                    )
                }
            }
        }.awaitAll()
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
