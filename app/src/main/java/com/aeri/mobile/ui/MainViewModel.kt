package com.aeri.mobile.ui

import android.app.Application
import android.content.ComponentName
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.palette.graphics.Palette
import coil.ImageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.aeri.mobile.AeriApp
import com.aeri.mobile.model.AppSettings
import com.aeri.mobile.model.LibraryData
import com.aeri.mobile.model.LyricLine
import com.aeri.mobile.model.Playlist
import com.aeri.mobile.model.RepeatMode
import com.aeri.mobile.model.Track
import com.aeri.mobile.player.PlaybackService
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class PlayerUiState(
    val currentTrack: Track? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionSecs: Float = 0f,
    val durationSecs: Int = 0,
    val shuffle: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val queue: List<Track> = emptyList(),
    val lyrics: List<LyricLine> = emptyList(),
    val lyricsLoading: Boolean = false,
    val dynamicAccent: Color? = null,
    val errorMessage: String? = null
)

data class ImportUiState(
    val importing: Boolean = false,
    val statusText: String = "",
    val error: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as AeriApp
    val repo = app.repository

    val library: StateFlow<LibraryData> = repo.library
    val settings: StateFlow<AppSettings> = repo.settings
    val activeDownloads: StateFlow<Set<String>> = app.downloader.activeTrackIds
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    private val _playerState = MutableStateFlow(PlayerUiState())
    val playerState: StateFlow<PlayerUiState> = _playerState.asStateFlow()

    private val _searchResults = MutableStateFlow<List<Track>>(emptyList())
    val searchResults: StateFlow<List<Track>> = _searchResults.asStateFlow()

    private val _searchLoading = MutableStateFlow(false)
    val searchLoading: StateFlow<Boolean> = _searchLoading.asStateFlow()

    private val _searchError = MutableStateFlow<String?>(null)
    val searchError: StateFlow<String?> = _searchError.asStateFlow()

    private val _importState = MutableStateFlow(ImportUiState())
    val importState: StateFlow<ImportUiState> = _importState.asStateFlow()

    private var controller: MediaController? = null
    private val history = mutableListOf<Track>()
    private var playJob: Job? = null
    private var lyricsJob: Job? = null

    init {
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        future.addListener({
            runCatching {
                val ctrl = future.get()
                controller = ctrl
                ctrl.addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        _playerState.value = _playerState.value.copy(isPlaying = isPlaying)
                    }

                    override fun onPlaybackStateChanged(state: Int) {
                        when (state) {
                            Player.STATE_BUFFERING ->
                                _playerState.value = _playerState.value.copy(isBuffering = true)
                            Player.STATE_READY -> {
                                val durMs = ctrl.duration.takeIf { it > 0 } ?: 0L
                                val curDur = _playerState.value.durationSecs
                                val finalDur = if (durMs > 0) (durMs / 1000).toInt() else curDur
                                _playerState.value = _playerState.value.copy(
                                    isBuffering = false,
                                    durationSecs = finalDur
                                )
                            }
                            Player.STATE_ENDED -> playNext()
                            else -> Unit
                        }
                    }
                })
            }
        }, MoreExecutors.directExecutor())

        // Uppdatera tidslinje reaktivt när musik spelas
        viewModelScope.launch {
            while (true) {
                val ctrl = controller
                if (ctrl != null && ctrl.isPlaying) {
                    val pos = (ctrl.currentPosition.coerceAtLeast(0L) / 1000f)
                    _playerState.value = _playerState.value.copy(positionSecs = pos)
                }
                delay(250)
            }
        }
    }

    fun search(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        repo.addSearchHistory(q)
        viewModelScope.launch {
            _searchLoading.value = true
            _searchError.value = null
            app.youTube.searchTracks(q)
                .onSuccess { _searchResults.value = it }
                .onFailure { _searchError.value = it.message ?: "Sökfel" }
            _searchLoading.value = false
        }
    }

    fun playTrack(track: Track, pushHistory: Boolean = true) {
        val saved = repo.upsertTrack(track)
        val prev = _playerState.value.currentTrack
        if (pushHistory && prev != null && prev.id != saved.id) {
            history.add(prev)
            if (history.size > 50) history.removeAt(0)
        }

        repo.recordPlay(saved)
        _playerState.value = _playerState.value.copy(
            currentTrack = saved,
            positionSecs = 0f,
            durationSecs = saved.durationSecs,
            isBuffering = true,
            errorMessage = null
        )

        extractCoverAccent(saved.effectiveCoverUrl)
        loadLyricsFor(saved)

        // Förladda nästa 2 låtar i kön i bakgrunden för 0 ms byte
        _playerState.value.queue.take(2).forEach { qTrack ->
            if (!qTrack.downloaded) {
                qTrack.videoId?.let { app.youTube.prefetchStream(it, settings.value.audioQuality) }
            }
        }

        if (settings.value.autoCachePlayed && !saved.downloaded && saved.videoId != null) {
            app.downloader.enqueueTrack(saved)
        }

        playJob?.cancel()
        playJob = viewModelScope.launch {
            var activeTrack = saved
            val localFile = activeTrack.localPath?.let { File(it) }?.takeIf { it.exists() }
            val uri: Uri? = if (localFile != null) {
                Uri.fromFile(localFile)
            } else {
                var vid = activeTrack.videoId
                if (vid == null) {
                    val q = if (activeTrack.artist.isNotBlank() && activeTrack.artist != "Okänd artist") {
                        "${activeTrack.artist} ${activeTrack.title}"
                    } else {
                        activeTrack.title
                    }
                    val matched = app.youTube.searchFirst(q)
                    if (matched != null) {
                        activeTrack = repo.replaceTrack(activeTrack.id, matched)
                        vid = activeTrack.videoId
                        _playerState.value = _playerState.value.copy(currentTrack = activeTrack)
                        extractCoverAccent(activeTrack.effectiveCoverUrl)
                    }
                }
                if (vid == null) {
                    _playerState.value = _playerState.value.copy(
                        isBuffering = false,
                        errorMessage = "Kunde inte hitta låten på YouTube Music."
                    )
                    return@launch
                }
                val res = app.youTube.resolveAudioStream(vid, settings.value.audioQuality)
                res.getOrElse { err ->
                    _playerState.value = _playerState.value.copy(
                        isBuffering = false,
                        errorMessage = err.message ?: "Kunde inte spela upp låten."
                    )
                    return@launch
                }.let { Uri.parse(it.url) }
            }

            val ctrl = controller ?: return@launch
            val metadata = MediaMetadata.Builder()
                .setTitle(activeTrack.title)
                .setArtist(activeTrack.artist)
                .setAlbumTitle(activeTrack.album)
                .apply {
                    activeTrack.effectiveCoverUrl?.let { setArtworkUri(Uri.parse(it)) }
                }
                .build()

            val mediaItem = MediaItem.Builder()
                .setUri(uri)
                .setMediaId(activeTrack.id)
                .setMediaMetadata(metadata)
                .build()

            ctrl.setMediaItem(mediaItem)
            ctrl.prepare()
            ctrl.play()
        }
    }

    fun togglePlayPause() {
        val ctrl = controller ?: return
        if (ctrl.isPlaying) {
            ctrl.pause()
        } else if (ctrl.mediaItemCount == 0 && _playerState.value.currentTrack != null) {
            _playerState.value.currentTrack?.let { playTrack(it, pushHistory = false) }
        } else {
            ctrl.play()
        }
    }

    fun seekTo(seconds: Float) {
        val ctrl = controller ?: return
        ctrl.seekTo((seconds.coerceAtLeast(0f) * 1000f).toLong())
        _playerState.value = _playerState.value.copy(positionSecs = seconds)
    }

    fun playNext() {
        val st = _playerState.value
        if (st.repeatMode == RepeatMode.ONE) {
            st.currentTrack?.let { playTrack(it, pushHistory = false) }
            return
        }
        val q = st.queue.toMutableList()
        if (q.isNotEmpty()) {
            val idx = if (st.shuffle && q.size > 1) q.indices.random() else 0
            val next = q.removeAt(idx)
            if (st.repeatMode == RepeatMode.ALL && st.currentTrack != null) {
                q.add(st.currentTrack)
            }
            _playerState.value = st.copy(queue = q)
            playTrack(next, pushHistory = true)
        } else if (st.repeatMode == RepeatMode.ALL) {
            st.currentTrack?.let { playTrack(it, pushHistory = false) }
        } else {
            controller?.pause()
            _playerState.value = st.copy(isPlaying = false, positionSecs = 0f)
        }
    }

    fun playPrevious() {
        val st = _playerState.value
        if (st.positionSecs > 3f) {
            seekTo(0f)
            return
        }
        if (history.isNotEmpty()) {
            val prev = history.removeAt(history.lastIndex)
            val newQ = if (st.currentTrack != null) listOf(st.currentTrack) + st.queue else st.queue
            _playerState.value = st.copy(queue = newQ)
            playTrack(prev, pushHistory = false)
        } else {
            seekTo(0f)
        }
    }

    fun toggleShuffle() {
        val st = _playerState.value
        val nextShuffle = !st.shuffle
        val nextQueue = if (nextShuffle && st.queue.size > 1) st.queue.shuffled() else st.queue
        _playerState.value = st.copy(shuffle = nextShuffle, queue = nextQueue)
    }

    fun cycleRepeatMode() {
        val st = _playerState.value
        val next = when (st.repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        _playerState.value = st.copy(repeatMode = next)
    }

    fun addToQueue(track: Track) {
        val saved = repo.upsertTrack(track)
        val st = _playerState.value
        _playerState.value = st.copy(queue = st.queue + saved)
    }

    fun removeFromQueue(index: Int) {
        val st = _playerState.value
        if (index in st.queue.indices) {
            val q = st.queue.toMutableList().apply { removeAt(index) }
            _playerState.value = st.copy(queue = q)
        }
    }

    fun clearQueue() {
        _playerState.value = _playerState.value.copy(queue = emptyList())
    }

    fun playPlaylist(playlist: Playlist, shuffle: Boolean) {
        val map = library.value.tracks.associateBy { it.id }
        val tracks = playlist.trackIds.mapNotNull { map[it] }
        if (tracks.isEmpty()) return
        val ordered = if (shuffle) tracks.shuffled() else tracks
        _playerState.value = _playerState.value.copy(
            shuffle = shuffle,
            queue = ordered.drop(1)
        )
        playTrack(ordered.first(), pushHistory = true)
    }

    fun downloadTrack(track: Track) {
        app.downloader.enqueueTrack(track)
    }

    fun downloadPlaylist(playlist: Playlist) {
        val map = library.value.tracks.associateBy { it.id }
        val tracks = playlist.trackIds.mapNotNull { map[it] }
        app.downloader.enqueuePlaylist(tracks)
    }

    fun importYouTubePlaylist(urlOrId: String, onSuccess: (Playlist) -> Unit) {
        viewModelScope.launch {
            _importState.value = ImportUiState(importing = true, statusText = "Hämtar YouTube-spellista...")
            app.youTube.fetchPlaylist(urlOrId)
                .onSuccess { imported ->
                    val pl = repo.createPlaylist(imported.name, "YouTube", imported.tracks)
                    _importState.value = ImportUiState()
                    onSuccess(pl)
                }
                .onFailure { err ->
                    _importState.value = ImportUiState(error = err.message ?: "Kunde inte importera.")
                }
        }
    }

    fun importSpotifyUrl(url: String, onSuccess: (Playlist) -> Unit) {
        viewModelScope.launch {
            _importState.value = ImportUiState(importing = true, statusText = "Läser Spotify-spellista...")
            app.spotify.importFromUrl(url) { done, total ->
                _importState.value = ImportUiState(
                    importing = true,
                    statusText = "Matchar låt $done av $total mot YouTube Music..."
                )
            }.onSuccess { imported ->
                val pl = repo.createPlaylist(imported.name, "Spotify", imported.tracks)
                _importState.value = ImportUiState()
                onSuccess(pl)
            }.onFailure { err ->
                _importState.value = ImportUiState(error = err.message ?: "Kunde inte importera Spotify-länk.")
            }
        }
    }

    fun importSpotifyJson(rawJson: String, fallbackName: String, onSuccess: (Playlist?) -> Unit) {
        viewModelScope.launch {
            _importState.value = ImportUiState(importing = true, statusText = "Läser Spotify JSON-fil...")
            app.spotify.importFromJson(rawJson, fallbackName) { done, total ->
                _importState.value = ImportUiState(
                    importing = true,
                    statusText = "Matchar låt $done av $total mot YouTube Music..."
                )
            }.onSuccess { lists ->
                var firstPl: Playlist? = null
                for (imported in lists) {
                    val pl = repo.createPlaylist(imported.name, "Spotify JSON", imported.tracks)
                    if (firstPl == null) firstPl = pl
                }
                _importState.value = ImportUiState()
                onSuccess(firstPl)
            }.onFailure { err ->
                _importState.value = ImportUiState(error = err.message ?: "Kunde inte läsa JSON-filen.")
            }
        }
    }

    fun clearImportError() {
        _importState.value = _importState.value.copy(error = null)
    }

    private fun loadLyricsFor(track: Track) {
        lyricsJob?.cancel()
        lyricsJob = viewModelScope.launch {
            _playerState.value = _playerState.value.copy(lyrics = emptyList(), lyricsLoading = true)
            val lines = app.lyrics.fetchLyrics(track.artist, track.title)
            _playerState.value = _playerState.value.copy(lyrics = lines, lyricsLoading = false)
        }
    }

    private fun extractCoverAccent(coverUrl: String?) {
        if (coverUrl.isNullOrBlank()) {
            _playerState.value = _playerState.value.copy(dynamicAccent = null)
            return
        }
        viewModelScope.launch {
            val color = withContext(Dispatchers.IO) {
                runCatching {
                    val loader = ImageLoader(app)
                    val req = ImageRequest.Builder(app)
                        .data(coverUrl)
                        .allowHardware(false)
                        .size(128)
                        .build()
                    val res = loader.execute(req) as? SuccessResult ?: return@runCatching null
                    val bmp = (res.drawable as? BitmapDrawable)?.bitmap ?: return@runCatching null
                    val pal = Palette.from(bmp).generate()
                    val rgb = pal.getVibrantColor(
                        pal.getLightVibrantColor(pal.getDominantColor(0))
                    )
                    if (rgb != 0) Color(rgb) else null
                }.getOrNull()
            }
            _playerState.value = _playerState.value.copy(dynamicAccent = color)
        }
    }

    override fun onCleared() {
        controller?.release()
        super.onCleared()
    }
}
