package com.aeri.mobile

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aeri.mobile.model.NavTab
import com.aeri.mobile.theme.AeriTheme
import com.aeri.mobile.theme.LocalAeriColors
import com.aeri.mobile.ui.HomeScreen
import com.aeri.mobile.ui.ImportPlaylistDialog
import com.aeri.mobile.ui.LibraryScreen
import com.aeri.mobile.ui.MainViewModel
import com.aeri.mobile.ui.MiniPlayerBar
import com.aeri.mobile.ui.NowPlayingSheet
import com.aeri.mobile.ui.PlaylistDetailScreen
import com.aeri.mobile.ui.SearchScreen
import com.aeri.mobile.ui.SettingsScreen

class MainActivity : ComponentActivity() {
    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            val vm: MainViewModel = viewModel()
            val library by vm.library.collectAsState()
            val settings by vm.settings.collectAsState()
            val playerState by vm.playerState.collectAsState()
            val activeDownloads by vm.activeDownloads.collectAsState()
            val searchResults by vm.searchResults.collectAsState()
            val searchLoading by vm.searchLoading.collectAsState()
            val searchError by vm.searchError.collectAsState()
            val importState by vm.importState.collectAsState()

            // Be om notisbehörighet på Android 13+ för bakgrundsuppspelning & nedladdning
            val notifPerm = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) {}
            LaunchedEffect(Unit) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }

            var currentTab by remember { mutableStateOf(NavTab.HOME) }
            var openPlaylistId by remember { mutableStateOf<String?>(null) }
            var showNowPlaying by remember { mutableStateOf(false) }
            var showImport by remember { mutableStateOf(false) }

            AeriTheme(
                settings = settings,
                dynamicAccent = playerState.dynamicAccent
            ) {
                val colors = LocalAeriColors.current
                val bgBrush = if (colors.useAccentGradient) {
                    Brush.verticalGradient(
                        listOf(colors.accent.copy(alpha = 0.14f), colors.bg, colors.bg)
                    )
                } else {
                    Brush.verticalGradient(listOf(colors.bg, colors.bg))
                }

                Scaffold(
                    containerColor = Color.Transparent,
                    bottomBar = {
                        Column(modifier = Modifier.background(colors.bg.copy(alpha = 0.92f))) {
                            MiniPlayerBar(
                                state = playerState,
                                onOpenNowPlaying = { showNowPlaying = true },
                                onTogglePlay = { vm.togglePlayPause() },
                                onNext = { vm.playNext() }
                            )
                            NavigationBar(
                                containerColor = colors.surface,
                                contentColor = colors.textPrimary
                            ) {
                                for (tab in NavTab.entries) {
                                    val icon = when (tab) {
                                        NavTab.HOME -> Icons.Rounded.Home
                                        NavTab.SEARCH -> Icons.Rounded.Search
                                        NavTab.LIBRARY -> Icons.Rounded.LibraryMusic
                                        NavTab.SETTINGS -> Icons.Rounded.Settings
                                    }
                                    NavigationBarItem(
                                        selected = currentTab == tab && openPlaylistId == null,
                                        onClick = {
                                            openPlaylistId = null
                                            currentTab = tab
                                        },
                                        icon = { Icon(icon, contentDescription = tab.label) },
                                        label = { Text(tab.label) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = colors.accent,
                                            selectedTextColor = colors.accent,
                                            indicatorColor = colors.accent.copy(alpha = 0.18f),
                                            unselectedIconColor = colors.textDim,
                                            unselectedTextColor = colors.textDim
                                        )
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(bgBrush)
                            .padding(innerPadding)
                    ) {
                        val selectedPl = openPlaylistId?.let { id ->
                            library.playlists.firstOrNull { it.id == id }
                        }
                        if (selectedPl != null) {
                            PlaylistDetailScreen(
                                playlist = selectedPl,
                                library = library,
                                currentTrackId = playerState.currentTrack?.id,
                                activeDownloads = activeDownloads,
                                onBack = { openPlaylistId = null },
                                onPlayAll = { shuf -> vm.playPlaylist(selectedPl, shuf) },
                                onDownloadAll = { vm.downloadPlaylist(selectedPl) },
                                onRename = { name -> vm.repo.renamePlaylist(selectedPl.id, name) },
                                onDelete = {
                                    vm.repo.deletePlaylist(selectedPl.id)
                                    openPlaylistId = null
                                },
                                onPlayTrack = { vm.playTrack(it) },
                                onDownloadTrack = { vm.downloadTrack(it) },
                                onRemoveDownload = { vm.repo.removeDownload(it.id) },
                                onAddToQueue = { vm.addToQueue(it) },
                                onToggleLike = { vm.repo.toggleLike(it.id) },
                                onRemoveTrack = { vm.repo.removeTrackFromPlaylist(selectedPl.id, it.id) }
                            )
                        } else {
                            when (currentTab) {
                                NavTab.HOME -> HomeScreen(
                                    library = library,
                                    onPlayTrack = { vm.playTrack(it) },
                                    onOpenPlaylist = {
                                        openPlaylistId = it.id
                                        currentTab = NavTab.LIBRARY
                                    },
                                    onOpenSearch = { currentTab = NavTab.SEARCH },
                                    onOpenImport = { showImport = true }
                                )

                                NavTab.SEARCH -> SearchScreen(
                                    library = library,
                                    results = searchResults,
                                    loading = searchLoading,
                                    error = searchError,
                                    currentTrackId = playerState.currentTrack?.id,
                                    activeDownloads = activeDownloads,
                                    onSearch = { vm.search(it) },
                                    onPlayTrack = { vm.playTrack(it) },
                                    onDownloadTrack = { vm.downloadTrack(it) },
                                    onRemoveDownload = { vm.repo.removeDownload(it.id) },
                                    onAddToQueue = { vm.addToQueue(it) },
                                    onToggleLike = { vm.repo.toggleLike(it.id) },
                                    onAddToPlaylist = { pl, tr -> vm.repo.addTrackToPlaylist(pl.id, tr) }
                                )

                                NavTab.LIBRARY -> LibraryScreen(
                                    library = library,
                                    currentTrackId = playerState.currentTrack?.id,
                                    activeDownloads = activeDownloads,
                                    onOpenPlaylist = { openPlaylistId = it.id },
                                    onCreatePlaylist = { name ->
                                        val pl = vm.repo.createPlaylist(name)
                                        openPlaylistId = pl.id
                                    },
                                    onOpenImport = { showImport = true },
                                    onPlayTrack = { vm.playTrack(it) },
                                    onDownloadTrack = { vm.downloadTrack(it) },
                                    onRemoveDownload = { vm.repo.removeDownload(it.id) },
                                    onAddToQueue = { vm.addToQueue(it) },
                                    onToggleLike = { vm.repo.toggleLike(it.id) },
                                    onAddToPlaylist = { pl, tr -> vm.repo.addTrackToPlaylist(pl.id, tr) }
                                )

                                NavTab.SETTINGS -> SettingsScreen(
                                    settings = settings,
                                    downloadsSizeMb = vm.repo.downloadsSizeMb(),
                                    downloadedCount = library.tracks.count { it.downloaded },
                                    onUpdateSettings = { vm.repo.updateSettings(it) },
                                    onClearDownloads = { vm.repo.clearAllDownloads() }
                                )
                            }
                        }
                    }
                }

                if (showNowPlaying && playerState.currentTrack != null) {
                    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                    ModalBottomSheet(
                        onDismissRequest = { showNowPlaying = false },
                        sheetState = sheetState,
                        containerColor = colors.bg,
                        dragHandle = null
                    ) {
                        NowPlayingSheet(
                            state = playerState,
                            activeDownloads = activeDownloads,
                            onDismiss = { showNowPlaying = false },
                            onTogglePlay = { vm.togglePlayPause() },
                            onSeek = { vm.seekTo(it) },
                            onNext = { vm.playNext() },
                            onPrev = { vm.playPrevious() },
                            onToggleShuffle = { vm.toggleShuffle() },
                            onCycleRepeat = { vm.cycleRepeatMode() },
                            onToggleLike = { vm.repo.toggleLike(it.id) },
                            onDownloadTrack = { vm.downloadTrack(it) },
                            onPlayTrack = { vm.playTrack(it) },
                            onRemoveQueueIdx = { vm.removeFromQueue(it) },
                            onClearQueue = { vm.clearQueue() }
                        )
                    }
                }

                if (showImport) {
                    ImportPlaylistDialog(
                        importState = importState,
                        onDismiss = {
                            vm.clearImportError()
                            showImport = false
                        },
                        onImportYouTubeUrl = { u ->
                            vm.importYouTubePlaylist(u) { pl ->
                                showImport = false
                                openPlaylistId = pl.id
                                currentTab = NavTab.LIBRARY
                            }
                        },
                        onImportSpotifyUrl = { u ->
                            vm.importSpotifyUrl(u) { pl ->
                                showImport = false
                                openPlaylistId = pl.id
                                currentTab = NavTab.LIBRARY
                            }
                        },
                        onImportSpotifyJson = { raw, name ->
                            vm.importSpotifyJson(raw, name) { pl ->
                                showImport = false
                                if (pl != null) {
                                    openPlaylistId = pl.id
                                    currentTab = NavTab.LIBRARY
                                }
                            }
                        }
                    )
                }
            }
        }
    }
}
