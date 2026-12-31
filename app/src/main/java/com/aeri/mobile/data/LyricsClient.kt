package com.aeri.mobile.data

import com.aeri.mobile.model.LyricLine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class LyricsClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun fetchLyrics(artist: String, title: String): List<LyricLine> = withContext(Dispatchers.IO) {
        runCatching {
            val a = URLEncoder.encode(artist, "UTF-8")
            val t = URLEncoder.encode(title, "UTF-8")
            val req = Request.Builder()
                .url("https://lrclib.net/api/get?artist_name=$a&track_name=$t")
                .addHeader("User-Agent", "AeriMobile/0.5.0")
                .build()

            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                val synced = obj["syncedLyrics"]?.jsonPrimitive?.content
                if (!synced.isNullOrBlank()) {
                    val parsed = parseLrc(synced)
                    if (parsed.isNotEmpty()) return@runCatching parsed
                }
                val plain = obj["plainLyrics"]?.jsonPrimitive?.content
                if (!plain.isNullOrBlank()) {
                    plain.lines()
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .mapIndexed { idx, line -> LyricLine(idx * 5f, line) }
                } else {
                    emptyList()
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun parseLrc(raw: String): List<LyricLine> {
        val out = mutableListOf<LyricLine>()
        val rx = Regex("^\\[(\\d+):(\\d+(?:\\.\\d+)?)](.*)$")
        for (line in raw.lines()) {
            val m = rx.find(line.trim()) ?: continue
            val min = m.groupValues[1].toFloatOrNull() ?: continue
            val sec = m.groupValues[2].toFloatOrNull() ?: continue
            val txt = m.groupValues[3].trim()
            if (txt.isNotEmpty()) {
                out.add(LyricLine(min * 60f + sec, txt))
            }
        }
        return out
    }
}
