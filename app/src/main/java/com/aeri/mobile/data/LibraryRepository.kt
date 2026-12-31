package com.aeri.mobile.data

import android.content.Context
import com.aeri.mobile.model.AppSettings
import com.aeri.mobile.model.LibraryData
import com.aeri.mobile.model.Playlist
import com.aeri.mobile.model.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

class LibraryRepository(private val context: Context) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private val libraryFile = File(context.filesDir, "library.json")
    private val settingsFile = File(context.filesDir, "settings.json")
    val downloadsDir: File = File(context.filesDir, "downloads").apply { mkdirs() }

    private val _library = MutableStateFlow(loadLibrary())
    val library: StateFlow<LibraryData> = _library.asStateFlow()

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val lock = Any()

    private fun loadLibrary(): LibraryData {
        return try {
            if (libraryFile.exists()) {
                val parsed = json.decodeFromString<LibraryData>(libraryFile.readText())
                // Rensa bort filer som inte längre finns på disk
                val verified = parsed.tracks.map { t ->
                    val exists = t.localPath?.let { File(it).exists() } == true
                    if (t.downloaded && !exists) t.copy(downloaded = false, localPath = null) else t
                }
                parsed.copy(tracks = verified)
            } else {
                LibraryData()
            }
        } catch (_: Exception) {
            LibraryData()
        }
    }

    private fun loadSettings(): AppSettings {
        return try {
            if (settingsFile.exists()) {
                json.decodeFromString<AppSettings>(settingsFile.readText())
            } else {
                AppSettings()
            }
        } catch (_: Exception) {
            AppSettings()
        }
    }

    private fun persistLibrary(data: LibraryData) {
        synchronized(lock) {
            runCatching { libraryFile.writeText(json.encodeToString(data)) }
        }
    }

    private fun persistSettings(s: AppSettings) {
        synchronized(lock) {
            runCatching { settingsFile.writeText(json.encodeToString(s)) }
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        _settings.update { cur ->
            val next = transform(cur)
            persistSettings(next)
            next
        }
    }

    fun upsertTrack(track: Track): Track {
        var result = track
        _library.update { cur ->
            val existing = cur.tracks.firstOrNull { it.id == track.id }
            val merged = if (existing != null) {
                track.copy(
                    liked = existing.liked,
                    downloaded = existing.downloaded,
                    localPath = existing.localPath,
                    coverUrl = track.coverUrl ?: existing.coverUrl
                )
            } else {
                track
            }
            result = merged
            val newTracks = if (existing != null) {
                cur.tracks.map { if (it.id == track.id) merged else it }
            } else {
                cur.tracks + merged
            }
            val next = cur.copy(tracks = newTracks)
            persistLibrary(next)
            next
        }
        return result
    }

    fun toggleLike(trackId: String) {
        _library.update { cur ->
            val newTracks = cur.tracks.map {
                if (it.id == trackId) it.copy(liked = !it.liked) else it
            }
            val next = cur.copy(tracks = newTracks)
            persistLibrary(next)
            next
        }
    }

    fun markDownloaded(trackId: String, localPath: String) {
        _library.update { cur ->
            val newTracks = cur.tracks.map {
                if (it.id == trackId) it.copy(downloaded = true, localPath = localPath) else it
            }
            val next = cur.copy(tracks = newTracks)
            persistLibrary(next)
            next
        }
    }

    fun removeDownload(trackId: String) {
        _library.update { cur ->
            val target = cur.tracks.firstOrNull { it.id == trackId }
            target?.localPath?.let { runCatching { File(it).delete() } }
            val newTracks = cur.tracks.map {
                if (it.id == trackId) it.copy(downloaded = false, localPath = null) else it
            }
            val next = cur.copy(tracks = newTracks)
            persistLibrary(next)
            next
        }
    }

    fun clearAllDownloads() {
        _library.update { cur ->
            downloadsDir.listFiles()?.forEach { runCatching { it.delete() } }
            val newTracks = cur.tracks.map { it.copy(downloaded = false, localPath = null) }
            val next = cur.copy(tracks = newTracks)
            persistLibrary(next)
            next
        }
    }

    fun recordPlay(track: Track) {
        val saved = upsertTrack(track)
        _library.update { cur ->
            val hist = (listOf(saved.id) + cur.playHistory.filter { it != saved.id }).take(40)
            val next = cur.copy(playHistory = hist)
            persistLibrary(next)
            next
        }
    }

    fun addSearchHistory(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        _library.update { cur ->
            val hist = (listOf(q) + cur.searchHistory.filter { !it.equals(q, ignoreCase = true) }).take(12)
            val next = cur.copy(searchHistory = hist)
            persistLibrary(next)
            next
        }
    }

    fun createPlaylist(name: String, source: String = "Lokal", tracks: List<Track> = emptyList()): Playlist {
        val cleanName = name.trim().ifEmpty { "Ny spellista" }
        var created = Playlist(id = "pl_${System.currentTimeMillis()}", name = cleanName, source = source)
        _library.update { cur ->
            val trackMap = cur.tracks.associateBy { it.id }.toMutableMap()
            val ids = mutableListOf<String>()
            for (t in tracks) {
                val existing = trackMap[t.id]
                val merged = if (existing != null) {
                    t.copy(
                        liked = existing.liked,
                        downloaded = existing.downloaded,
                        localPath = existing.localPath,
                        coverUrl = t.coverUrl ?: existing.coverUrl
                    )
                } else t
                trackMap[t.id] = merged
                if (!ids.contains(t.id)) ids.add(t.id)
            }
            created = created.copy(trackIds = ids)
            val next = cur.copy(
                tracks = trackMap.values.toList(),
                playlists = listOf(created) + cur.playlists
            )
            persistLibrary(next)
            next
        }
        return created
    }

    fun addTrackToPlaylist(playlistId: String, track: Track) {
        val saved = upsertTrack(track)
        _library.update { cur ->
            val playlists = cur.playlists.map { pl ->
                if (pl.id == playlistId && !pl.trackIds.contains(saved.id)) {
                    pl.copy(trackIds = pl.trackIds + saved.id)
                } else pl
            }
            val next = cur.copy(playlists = playlists)
            persistLibrary(next)
            next
        }
    }

    fun removeTrackFromPlaylist(playlistId: String, trackId: String) {
        _library.update { cur ->
            val playlists = cur.playlists.map { pl ->
                if (pl.id == playlistId) pl.copy(trackIds = pl.trackIds.filter { it != trackId }) else pl
            }
            val next = cur.copy(playlists = playlists)
            persistLibrary(next)
            next
        }
    }

    fun renamePlaylist(playlistId: String, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        _library.update { cur ->
            val playlists = cur.playlists.map { pl ->
                if (pl.id == playlistId) pl.copy(name = clean) else pl
            }
            val next = cur.copy(playlists = playlists)
            persistLibrary(next)
            next
        }
    }

    fun deletePlaylist(playlistId: String) {
        _library.update { cur ->
            val next = cur.copy(playlists = cur.playlists.filter { it.id != playlistId })
            persistLibrary(next)
            next
        }
    }

    fun replaceTrack(oldId: String, newTrack: Track): Track {
        var result = newTrack
        _library.update { cur ->
            val existingNew = cur.tracks.firstOrNull { it.id == newTrack.id }
            val oldTrack = cur.tracks.firstOrNull { it.id == oldId }
            val merged = newTrack.copy(
                liked = existingNew?.liked ?: oldTrack?.liked ?: newTrack.liked,
                downloaded = existingNew?.downloaded ?: false,
                localPath = existingNew?.localPath,
                coverUrl = newTrack.coverUrl ?: existingNew?.coverUrl ?: oldTrack?.coverUrl
            )
            result = merged
            val newTracks = cur.tracks
                .filter { it.id != oldId && it.id != merged.id } + merged
            val newPlaylists = cur.playlists.map { pl ->
                if (pl.trackIds.contains(oldId)) {
                    pl.copy(trackIds = pl.trackIds.map { if (it == oldId) merged.id else it }.distinct())
                } else pl
            }
            val next = cur.copy(tracks = newTracks, playlists = newPlaylists)
            persistLibrary(next)
            next
        }
        return result
    }

    fun downloadsSizeMb(): Double {
        val bytes = downloadsDir.listFiles()?.sumOf { it.length() } ?: 0L
        return bytes / (1024.0 * 1024.0)
    }
}
