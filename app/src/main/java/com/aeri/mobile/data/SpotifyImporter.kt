package com.aeri.mobile.data

import com.aeri.mobile.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

class SpotifyImporter(private val yt: YouTubeClient) {
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var cachedHashBundle: String? = null
    @Volatile
    private var cachedFetchPlaylistHash: String? = null

    companion object {
        private const val UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36"
        private const val SECRETS_URL =
            "https://code.thetadev.de/ThetaDev/spotify-secrets/raw/branch/main/secrets/secretDict.json"
        private val FALLBACK_SECRET = 61 to intArrayOf(
            44, 55, 47, 42, 70, 40, 34, 114, 76, 74, 50, 111, 120, 97, 75, 76, 94, 102, 43, 69, 49, 120, 118, 80, 64, 78
        )
        private const val PAGE_SIZE = 343
    }

    suspend fun importFromUrl(
        url: String,
        onProgress: (done: Int, total: Int) -> Unit
    ): Result<ImportedPlaylist> = withContext(Dispatchers.IO) {
        runCatching {
            val playlistId = extractSpotifyPlaylistId(url)
                ?: error("Ogiltig Spotify-spellistlänk.")

            // Försök först med Aeri-metoden (Pathfinder GraphQL, hämtar ALLA låtar även >100)
            val pfResult = runCatching { fetchAllViaPathfinder(playlistId) }.getOrNull()
            val (plName, rawItems) = if (pfResult != null && pfResult.second.isNotEmpty()) {
                pfResult
            } else {
                // Fallback: Spotify embed (max 100 låtar)
                fetchTracksViaEmbed(playlistId)
            }

            if (rawItems.isEmpty()) error("Hittade inga låtar i Spotify-spellistan.")
            val resolved = resolveAll(rawItems, onProgress)
            ImportedPlaylist(name = plName, tracks = resolved)
        }
    }

    private fun fetchAllViaPathfinder(playlistId: String): Pair<String, List<Pair<String, String>>> {
        val deviceId = UUID.randomUUID().toString().replace("-", "")
        val html = yt.http.newCall(
            Request.Builder()
                .url("https://open.spotify.com/")
                .addHeader("User-Agent", UA)
                .build()
        ).execute().use { it.body?.string().orEmpty() }

        val bundleUrl = Regex("https://open\\.spotifycdn\\.com/cdn/build/web-player/web-player\\.[a-f0-9]+\\.js")
            .find(html)?.value ?: error("Kunde inte hitta Spotify web-player bundle")
        val clientVersion = Regex("\"clientVersion\":\"([^\"]+)\"").find(html)?.groupValues?.get(1)
            ?: "1.2.52.0"

        val (accessToken, clientId) = fetchAccessToken(deviceId)
        val clientToken = fetchClientToken(clientVersion, clientId, deviceId)
        val queryHash = fetchPlaylistQueryHash(bundleUrl)

        val items = mutableListOf<Pair<String, String>>()
        var offset = 0
        var total = Int.MAX_VALUE
        var plName = "Spotify-spellista"

        while (offset < total) {
            val vars = buildJsonObject {
                put("uri", "spotify:playlist:$playlistId")
                put("offset", offset)
                put("limit", PAGE_SIZE)
                put("enableWatchFeedEntrypoint", false)
            }.toString()
            val ext = buildJsonObject {
                put("persistedQuery", buildJsonObject {
                    put("version", 1)
                    put("sha256Hash", queryHash)
                })
            }.toString()

            val qUrl = "https://api-partner.spotify.com/pathfinder/v1/query".toHttpUrl().newBuilder()
                .addQueryParameter("operationName", "fetchPlaylist")
                .addQueryParameter("variables", vars)
                .addQueryParameter("extensions", ext)
                .build()

            val req = Request.Builder()
                .url(qUrl)
                .post(ByteArray(0).toRequestBody(null))
                .addHeader("Authorization", "Bearer $accessToken")
                .addHeader("Client-Token", clientToken)
                .addHeader("Spotify-App-Version", clientVersion)
                .addHeader("Accept-Language", "en")
                .addHeader("User-Agent", UA)
                .build()

            val body = yt.http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Pathfinder HTTP ${resp.code}")
                resp.body?.string().orEmpty()
            }

            val root = json.parseToJsonElement(body)
            val v2 = root.dig("data", "playlistV2") as? JsonObject ?: error("Ingen playlistV2")
            if (offset == 0) {
                plName = v2["name"]?.jsonPrimitive?.content?.trim().orEmpty()
                    .ifEmpty { "Spotify-spellista" }
                total = v2.dig("content", "totalCount")?.jsonPrimitive?.content?.toIntOrNull() ?: 0
            }
            val arr = (v2.dig("content", "items") as? JsonArray).orEmpty()
            if (arr.isEmpty()) break

            for (el in arr) {
                val trackData = (el as? JsonObject)?.dig("itemV2", "data") as? JsonObject ?: continue
                val title = trackData["name"]?.jsonPrimitive?.content ?: continue
                val artists = (trackData.dig("artists", "items") as? JsonArray)
                    ?.mapNotNull { (it as? JsonObject)?.dig("profile", "name")?.jsonPrimitive?.content }
                    ?.joinToString(", ")
                    .orEmpty()
                items.add(title to artists)
            }
            offset += arr.size
        }
        return plName to items
    }

    private fun fetchAccessToken(deviceId: String): Pair<String, String> {
        val (ver, rawBytes) = fetchLatestTotpSecret()
        val transformed = rawBytes.mapIndexed { i, b -> b xor ((i % 33) + 9) }
        val secretKey = transformed.joinToString("").toByteArray(Charsets.UTF_8)
        val serverSec = fetchServerTimeSecs()
        val totp = generateTotp(secretKey, serverSec)

        val tokenUrl = "https://open.spotify.com/api/token".toHttpUrl().newBuilder()
            .addQueryParameter("reason", "init")
            .addQueryParameter("productType", "web-player")
            .addQueryParameter("totp", totp)
            .addQueryParameter("totpServer", totp)
            .addQueryParameter("totpVer", ver.toString())
            .build()

        val req = Request.Builder()
            .url(tokenUrl)
            .addHeader("User-Agent", UA)
            .addHeader("Cookie", "sp_t=$deviceId")
            .addHeader("Referer", "https://open.spotify.com/")
            .build()

        return yt.http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("Spotify token HTTP ${resp.code}")
            val o = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
            val tok = o["accessToken"]?.jsonPrimitive?.content ?: error("Saknar accessToken")
            val cid = o["clientId"]?.jsonPrimitive?.content ?: error("Saknar clientId")
            tok to cid
        }
    }

    private fun fetchClientToken(clientVersion: String, clientId: String, deviceId: String): String {
        val payload = buildJsonObject {
            put("client_data", buildJsonObject {
                put("client_version", clientVersion)
                put("client_id", clientId)
                put("js_sdk_data", buildJsonObject {
                    put("device_brand", "unknown")
                    put("device_model", "unknown")
                    put("os", "windows")
                    put("os_version", "NT 10.0")
                    put("device_id", deviceId)
                    put("device_type", "computer")
                })
            })
        }.toString()

        val req = Request.Builder()
            .url("https://clienttoken.spotify.com/v1/clienttoken")
            .addHeader("Accept", "application/json")
            .addHeader("User-Agent", UA)
            .post(payload.toRequestBody("application/json".toMediaType()))
            .build()

        return yt.http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("ClientToken HTTP ${resp.code}")
            val o = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
            o.dig("granted_token", "token")?.jsonPrimitive?.content ?: error("Saknar client token")
        }
    }

    private fun fetchPlaylistQueryHash(bundleUrl: String): String {
        if (cachedHashBundle == bundleUrl) {
            cachedFetchPlaylistHash?.let { return it }
        }
        val js = yt.http.newCall(
            Request.Builder().url(bundleUrl).addHeader("User-Agent", UA).build()
        ).execute().use { it.body?.string().orEmpty() }

        val rx = Regex("\"fetchPlaylist\",\"query\",\"([a-f0-9]{64})\"")
        val hash = rx.find(js)?.groupValues?.get(1)
            ?: error("Kunde inte hitta fetchPlaylist-hash i Spotify-bundle")
        cachedHashBundle = bundleUrl
        cachedFetchPlaylistHash = hash
        return hash
    }

    private fun fetchServerTimeSecs(): Long {
        return runCatching {
            val req = Request.Builder()
                .url("https://open.spotify.com/api/server-time")
                .addHeader("User-Agent", UA)
                .build()
            yt.http.newCall(req).execute().use { resp ->
                val o = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                o["serverTime"]?.jsonPrimitive?.longOrNull
            }
        }.getOrNull() ?: (System.currentTimeMillis() / 1000L)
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
        // Matcha de första 8 låtarna direkt (~2 sek) så importen blir supersnabb;
        // resterande låtar matchas automatiskt on-demand vid uppspelning/nedladdning.
        val eagerCount = items.size.coerceAtMost(8)
        val total = eagerCount
        val completed = AtomicInteger(0)
        val sem = Semaphore(4)

        val eager = items.take(eagerCount).mapIndexed { idx, (title, artist) ->
            async(Dispatchers.IO) {
                sem.withPermit {
                    val query = if (artist.isNotBlank()) "$artist $title" else title
                    val match = yt.searchFirst(query) ?: yt.searchFirst(title)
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

        val rest = items.drop(eagerCount).mapIndexed { i, (title, artist) ->
            val idx = eagerCount + i
            Track(
                id = "sp_${idx}_${title.hashCode()}",
                title = title,
                artist = artist.ifBlank { "Okänd artist" },
                album = "Spotify-import",
                durationSecs = 200,
                coverColor = 0xFF1DB954.toInt()
            )
        }
        eager + rest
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
