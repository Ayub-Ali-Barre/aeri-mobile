package com.aeri.mobile.model

import kotlinx.serialization.Serializable

@Serializable
enum class RepeatMode {
    OFF,
    ALL,
    ONE
}

@Serializable
enum class AudioQuality(val label: String) {
    HIGH("Hög"),
    MEDIUM("Medium"),
    LOW("Låg")
}

@Serializable
enum class ThemePresetId(
    val displayName: String,
    val blurb: String,
    val bgHex: Long,
    val accentHex: Long,
    val textDimHex: Long,
    val barAlpha: Float,
    val coverRadiusDp: Int,
    val cardRadiusDp: Int,
    val useAccentGradient: Boolean
) {
    CLASSIC(
        displayName = "Classic",
        blurb = "Ren mörk Aeri-stil med röd accent.",
        bgHex = 0xFF0C0A0E,
        accentHex = 0xFFFF3048,
        textDimHex = 0xFFB2ACBA,
        barAlpha = 0.55f,
        coverRadiusDp = 12,
        cardRadiusDp = 8,
        useAccentGradient = true
    ),
    DYNAMIC(
        displayName = "Dynamic",
        blurb = "Följer färgen från låtens omslagsbild.",
        bgHex = 0xFF0C0A0E,
        accentHex = 0xFFFF3048,
        textDimHex = 0xFFB2ACBA,
        barAlpha = 0.55f,
        coverRadiusDp = 12,
        cardRadiusDp = 10,
        useAccentGradient = true
    ),
    APPLE_MUSIC(
        displayName = "Apple Music",
        blurb = "Mjuk glaseffekt och större rundade omslag.",
        bgHex = 0xFF111116,
        accentHex = 0xFFFA233B,
        textDimHex = 0xFFB4B4BE,
        barAlpha = 0.62f,
        coverRadiusDp = 14,
        cardRadiusDp = 12,
        useAccentGradient = true
    ),
    GLASSY_BLUR(
        displayName = "Glassy Blur",
        blurb = "Genomskinligt glas med isblå accent.",
        bgHex = 0xFF090D14,
        accentHex = 0xFF38BDF8,
        textDimHex = 0xFFA6B4C8,
        barAlpha = 0.45f,
        coverRadiusDp = 14,
        cardRadiusDp = 12,
        useAccentGradient = true
    ),
    DARKY(
        displayName = "Darky",
        blurb = "Djup OLED-svart med diskret kontrast.",
        bgHex = 0xFF040406,
        accentHex = 0xFFFF3048,
        textDimHex = 0xFF9C98A6,
        barAlpha = 0.72f,
        coverRadiusDp = 10,
        cardRadiusDp = 8,
        useAccentGradient = false
    ),
    FLUENT(
        displayName = "Fluent",
        blurb = "Ren modern yta med klarblå accent.",
        bgHex = 0xFF0D1117,
        accentHex = 0xFF3B82F6,
        textDimHex = 0xFF9CA3AF,
        barAlpha = 0.58f,
        coverRadiusDp = 10,
        cardRadiusDp = 8,
        useAccentGradient = true
    ),
    SPOTIFONT(
        displayName = "Spotifont",
        blurb = "Klassisk mörk yta med grön accent.",
        bgHex = 0xFF121212,
        accentHex = 0xFF1DB954,
        textDimHex = 0xFFB3B3B3,
        barAlpha = 0.68f,
        coverRadiusDp = 8,
        cardRadiusDp = 8,
        useAccentGradient = true
    ),
    MINIMAL(
        displayName = "Minimal",
        blurb = "Avskalad monokrom stil utan färggradient.",
        bgHex = 0xFF141418,
        accentHex = 0xFFE4E4E7,
        textDimHex = 0xFFA1A1AA,
        barAlpha = 0.80f,
        coverRadiusDp = 8,
        cardRadiusDp = 6,
        useAccentGradient = false
    )
}

@Serializable
data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "YouTube Music",
    val durationSecs: Int = 0,
    val coverUrl: String? = null,
    val coverColor: Int = 0xFF3B2D6E.toInt(),
    val liked: Boolean = false,
    val downloaded: Boolean = false,
    val localPath: String? = null
) {
    val videoId: String?
        get() = if (id.startsWith("yt:")) id.removePrefix("yt:") else null

    val effectiveCoverUrl: String?
        get() = coverUrl?.takeIf { it.isNotBlank() }
            ?: videoId?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
}

@Serializable
data class Playlist(
    val id: String,
    val name: String,
    val source: String = "Lokal",
    val trackIds: List<String> = emptyList()
)

@Serializable
data class AppSettings(
    val preset: ThemePresetId = ThemePresetId.CLASSIC,
    val glassEffect: Boolean = true,
    val dynamicAccentFromCover: Boolean = true,
    val audioQuality: AudioQuality = AudioQuality.HIGH,
    val wifiOnlyDownloads: Boolean = false,
    val autoCachePlayed: Boolean = false
)

@Serializable
data class LibraryData(
    val tracks: List<Track> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val searchHistory: List<String> = emptyList(),
    val playHistory: List<String> = emptyList()
) {
    fun playlistCoverUrl(pl: Playlist): String? {
        val firstId = pl.trackIds.firstOrNull() ?: return null
        return tracks.firstOrNull { it.id == firstId }?.effectiveCoverUrl
    }
}

data class LyricLine(
    val timeSecs: Float,
    val text: String
)

enum class NavTab(val label: String) {
    HOME("Hem"),
    SEARCH("Sök"),
    LIBRARY("Bibliotek"),
    SETTINGS("Inställningar")
}

enum class LibraryTab(val label: String) {
    PLAYLISTS("Spellistor"),
    LIKED("Gillade"),
    DOWNLOADED("Nedladdat"),
    HISTORY("Historik")
}

enum class NowPlayingTab(val label: String) {
    LYRICS("Låttext"),
    QUEUE("Kö")
}

enum class SearchFilter(val label: String) {
    ALL("Alla"),
    TRACKS("Låtar"),
    OFFLINE("Nedladdat")
}

fun formatSeconds(secs: Int): String {
    val s = secs.coerceAtLeast(0)
    val m = s / 60
    val r = s % 60
    return "$m:%02d".format(r)
}
