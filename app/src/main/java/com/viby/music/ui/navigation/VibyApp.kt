package com.viby.music.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.viby.music.data.model.LocalPlaylist
import com.viby.music.data.model.SoundPreset
import com.viby.music.data.model.Track
import com.viby.music.data.repository.MixGenerator
import com.viby.music.player.VibyAudioProcessor
import com.viby.music.player.QueueAddResult
import com.viby.music.ui.components.AddToPlaylistSheet
import com.viby.music.ui.components.AudioEffectsSheet
import com.viby.music.ui.components.CreatePlaylistDialog
import com.viby.music.ui.components.MiniPlayer
import com.viby.music.ui.components.MixCoverArt
import com.viby.music.ui.components.ProfileEditDialog
import com.viby.music.ui.components.SleepTimerSheet
import com.viby.music.ui.components.SplashOverlay
import com.viby.music.ui.components.TrackDetailsDialog
import com.viby.music.ui.screens.CollectionDetailScreen
import com.viby.music.ui.screens.DownloadsScreen
import com.viby.music.ui.screens.HomeScreen
import com.viby.music.ui.screens.LibraryScreen
import com.viby.music.ui.screens.NowPlayingSheet
import com.viby.music.ui.screens.SearchScreen
import com.viby.music.ui.screens.SettingsScreen
import com.viby.music.ui.screens.StatsScreen
import com.viby.music.ui.theme.LocalVibyLayout
import com.viby.music.ui.theme.VibyColors
import com.viby.music.ui.theme.VibyLayoutInfo
import com.viby.music.ui.theme.classifyWidth
import com.viby.music.ui.theme.vibyAccent
import com.viby.music.ui.viewmodel.VibyViewModel
import com.viby.music.ui.viewmodel.TrackDetailsInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class MainTab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Rounded.Home),
    SEARCH("Search", Icons.Rounded.Search),
    LIBRARY("Library", Icons.Rounded.LibraryMusic)
}

private sealed class AppOverlay {
    data object None : AppOverlay()
    data object LikedSongs : AppOverlay()
    data object Downloads : AppOverlay()
    data object RecentlyPlayed : AppOverlay()
    data object MostPlayed : AppOverlay()
    data object Stats : AppOverlay()
    data object Settings : AppOverlay()
    data class PlaylistDetail(val playlistId: Long) : AppOverlay()
    data class MixDetail(val mixId: String) : AppOverlay()
}

@Composable
fun VibyApp(
    viewModel: VibyViewModel,
    audioProcessor: VibyAudioProcessor
) {
    val context = LocalContext.current
    var showSplash by remember { mutableStateOf(true) }
    val homeState by viewModel.homeState.collectAsState()
    val homeFilter by viewModel.homeFilter.collectAsState()
    val searchState by viewModel.searchState.collectAsState()
    val searchResults by viewModel.searchResults.collectAsState()
    val searchSuggestions by viewModel.searchSuggestions.collectAsState()
    val searchHistory by viewModel.searchHistory.collectAsState()
    val playbackState by viewModel.playbackState.collectAsState()
    val userSettings by viewModel.userSettings.collectAsState()
    val likedTracks by viewModel.likedTracks.collectAsState()
    val likedVideoIds by viewModel.likedVideoIds.collectAsState()
    val recentlyPlayed by viewModel.recentlyPlayed.collectAsState()
    val mostPlayed by viewModel.mostPlayed.collectAsState()
    val offlineTracks by viewModel.offlineTracks.collectAsState()
    val offlineVideoIds by viewModel.offlineVideoIds.collectAsState()
    val downloadProgress by viewModel.downloadProgress.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val generatedMixes by viewModel.generatedMixes.collectAsState()
    val isRefreshingMixes by viewModel.isRefreshingMixes.collectAsState()
    val listeningStats by viewModel.listeningStats.collectAsState()
    val lyricsText by viewModel.lyricsText.collectAsState()
    val isLoadingLyrics by viewModel.isLoadingLyrics.collectAsState()

    var selectedTab by remember { mutableStateOf(MainTab.HOME) }
    var activeOverlay by remember { mutableStateOf<AppOverlay>(AppOverlay.None) }
    var showNowPlaying by remember { mutableStateOf(false) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var showSaveQueueDialog by remember { mutableStateOf(false) }
    var showSleepTimerSheet by remember { mutableStateOf(false) }
    var showAudioEffectsSheet by remember { mutableStateOf(false) }
    var showProfileDialog by remember { mutableStateOf(false) }
    var playlistIdPendingCover by remember { mutableStateOf<Long?>(null) }
    var playlistToEdit by remember { mutableStateOf<LocalPlaylist?>(null) }
    var trackPendingPlaylist by remember { mutableStateOf<Track?>(null) }
    var trackPendingNewPlaylist by remember { mutableStateOf<Track?>(null) }
    var trackDetailsToShow by remember { mutableStateOf<TrackDetailsInfo?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    fun showMessage(message: String) {
        coroutineScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    fun showUndoMessage(message: String, onUndo: () -> Unit) {
        coroutineScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = message,
                actionLabel = "Undo",
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                onUndo()
            }
        }
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        coroutineScope.launch {
            runCatching {
                val jsonText = viewModel.exportBackupJson()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(jsonText.toByteArray(Charsets.UTF_8))
                    } ?: error("Unable to open destination file")
                }
            }.onSuccess {
                showMessage("Library backup exported")
            }.onFailure { err ->
                showMessage("Export failed: ${err.message ?: "error"}")
            }
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        coroutineScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        val maxBytes = 5 * 1024 * 1024
                        val buffer = ByteArray(8192)
                        val out = java.io.ByteArrayOutputStream()
                        var total = 0
                        while (true) {
                            val read = stream.read(buffer)
                            if (read <= 0) break
                            total += read
                            if (total > maxBytes) error("Backup file exceeds 5 MB limit")
                            out.write(buffer, 0, read)
                        }
                        out.toByteArray().toString(Charsets.UTF_8)
                    } ?: error("Unable to read backup file")
                }
            }.onSuccess { rawJson ->
                viewModel.importBackupJson(rawJson)
            }.onFailure { err ->
                showMessage("Import failed: ${err.message ?: "error"}")
            }
        }
    }

    val importLocalAudioLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importLocalAudioUris(context, uris)
        }
    }

    val pickProfilePhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.setProfilePhotoFromUri(context, uri)
        }
    }

    val pickPlaylistCoverLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val targetId = playlistIdPendingCover
        playlistIdPendingCover = null
        if (uri != null && targetId != null) {
            viewModel.updatePlaylistCoverFromUri(context, targetId, uri)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { message ->
            showMessage(message)
        }
    }

    fun handleAddToQueue(track: Track) {
        when (viewModel.addToQueue(track)) {
            QueueAddResult.ADDED -> showMessage("Added \"${track.title}\" to queue")
            QueueAddResult.ALREADY_IN_QUEUE -> showMessage("Already in queue")
        }
    }

    fun handlePlayNext(track: Track) {
        when (viewModel.playNext(track)) {
            QueueAddResult.ADDED -> showMessage("Playing \"${track.title}\" next")
            QueueAddResult.ALREADY_IN_QUEUE -> showMessage("Already playing now")
        }
    }

    fun handleSearchArtist(artist: String) {
        showNowPlaying = false
        activeOverlay = AppOverlay.None
        selectedTab = MainTab.SEARCH
        viewModel.submitSearch(artist)
    }

    fun handleShowDetails(track: Track) {
        coroutineScope.launch {
            trackDetailsToShow = viewModel.loadTrackDetails(track)
        }
    }

    BackHandler(enabled = showNowPlaying || activeOverlay != AppOverlay.None) {
        if (showNowPlaying) {
            showNowPlaying = false
        } else {
            activeOverlay = AppOverlay.None
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(VibyColors.PitchBlack)
    ) {
        val layoutInfo = VibyLayoutInfo(
            widthClass = classifyWidth(maxWidth),
            screenWidth = maxWidth,
            screenHeight = maxHeight
        )
        val accent = vibyAccent()
        val constrainedWidthMod = if (layoutInfo.contentMaxWidth != Dp.Unspecified) {
            Modifier.widthIn(max = layoutInfo.contentMaxWidth)
        } else {
            Modifier
        }

        CompositionLocalProvider(LocalVibyLayout provides layoutInfo) {
            Box(modifier = Modifier.fillMaxSize()) {
                Row(modifier = Modifier.fillMaxSize()) {
                    if (layoutInfo.useNavRail) {
                        NavigationRail(
                            containerColor = VibyColors.PitchBlack,
                            modifier = Modifier
                                .fillMaxHeight()
                                .statusBarsPadding()
                                .navigationBarsPadding()
                                .displayCutoutPadding()
                                .width(80.dp)
                        ) {
                            Spacer(modifier = Modifier.weight(1f))
                            MainTab.entries.forEach { tab ->
                                val selected = selectedTab == tab && activeOverlay == AppOverlay.None
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = {
                                        selectedTab = tab
                                        activeOverlay = AppOverlay.None
                                    },
                                    icon = { Icon(imageVector = tab.icon, contentDescription = tab.label) },
                                    label = { Text(text = tab.label, fontSize = 11.sp) },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = accent,
                                        selectedTextColor = VibyColors.TextPrimary,
                                        unselectedIconColor = VibyColors.TextMuted,
                                        unselectedTextColor = VibyColors.TextMuted,
                                        indicatorColor = accent.copy(alpha = 0.14f)
                                    )
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f))
                        }
                        VerticalDivider(color = VibyColors.Hairline, thickness = 0.6.dp)
                    }

                    Scaffold(
                        modifier = Modifier.weight(1f),
                        containerColor = VibyColors.PitchBlack,
                        snackbarHost = {
                            SnackbarHost(hostState = snackbarHostState) { data ->
                                Snackbar(
                                    snackbarData = data,
                                    containerColor = VibyColors.CardSurface,
                                    contentColor = VibyColors.TextPrimary,
                                    actionColor = accent
                                )
                            }
                        },
                        bottomBar = {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(VibyColors.PitchBlack)
                                    .navigationBarsPadding(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                if (playbackState.currentTrack != null) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(constrainedWidthMod)
                                    ) {
                                        MiniPlayer(
                                            playbackState = playbackState,
                                            isLiked = likedVideoIds.contains(playbackState.currentTrack?.videoId),
                                            hapticsEnabled = userSettings.hapticsEnabled,
                                            onOpenNowPlaying = { showNowPlaying = true },
                                            onTogglePlayPause = { viewModel.playerController.togglePlayPause() },
                                            onSkipNext = { viewModel.playerController.skipNext() },
                                            onSkipPrevious = { viewModel.playerController.skipPrevious() },
                                            onToggleLike = {
                                                playbackState.currentTrack?.let { viewModel.toggleLike(it) }
                                            }
                                        )
                                    }
                                }
                                if (!layoutInfo.useNavRail) {
                                    HorizontalDivider(color = VibyColors.Hairline, thickness = 0.6.dp)
                                    NavigationBar(
                                        containerColor = VibyColors.PitchBlack,
                                        tonalElevation = 0.dp
                                    ) {
                                        MainTab.entries.forEach { tab ->
                                            val selected = selectedTab == tab && activeOverlay == AppOverlay.None
                                            NavigationBarItem(
                                                selected = selected,
                                                onClick = {
                                                    selectedTab = tab
                                                    activeOverlay = AppOverlay.None
                                                },
                                                icon = {
                                                    Icon(
                                                        imageVector = tab.icon,
                                                        contentDescription = tab.label
                                                    )
                                                },
                                                label = {
                                                    Text(text = tab.label, fontSize = 11.sp)
                                                },
                                                colors = NavigationBarItemDefaults.colors(
                                                    selectedIconColor = VibyColors.TextPrimary,
                                                    selectedTextColor = VibyColors.TextPrimary,
                                                    unselectedIconColor = VibyColors.TextMuted,
                                                    unselectedTextColor = VibyColors.TextMuted,
                                                    indicatorColor = VibyColors.PitchBlack
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    ) { innerPadding ->
                        val bottomPadding = innerPadding.calculateBottomPadding() + 16.dp
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = innerPadding.calculateTopPadding()),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(constrainedWidthMod)
                            ) {
                                when (val overlay = activeOverlay) {
                    is AppOverlay.Settings -> {
                        SettingsScreen(
                            settings = userSettings,
                            sleepTimerOption = playbackState.sleepTimerOption,
                            sleepTimerRemainingSec = playbackState.sleepTimerRemainingSec,
                            offlineTrackCount = offlineTracks.size,
                            offlineBytesTotal = offlineTracks.sumOf { it.fileSizeBytes },
                            bottomPadding = bottomPadding,
                            onBack = { activeOverlay = AppOverlay.None },
                            onOpenProfile = { showProfileDialog = true },
                            onOpenStats = { activeOverlay = AppOverlay.Stats },
                            onSelectQuality = { viewModel.updateAudioQuality(it) },
                            onSelectAccent = { viewModel.setAccentPreset(it) },
                            onToggleAutoPlayRadio = { viewModel.setAutoPlayRadio(it) },
                            onToggleAutoSkipOnError = { viewModel.setAutoSkipOnError(it) },
                            onToggleKeepPlayingInBackground = { viewModel.setKeepPlayingInBackground(it) },
                            onToggleHideExplicit = { viewModel.setHideExplicit(it) },
                            onTogglePureAmoled = { viewModel.setPureAmoled(it) },
                            onToggleOfflineMode = { viewModel.setOfflineModeOnly(it) },
                            onToggleWifiOnlyDownloads = { viewModel.setWifiOnlyDownloads(it) },
                            onToggleAutoDownloadLiked = { viewModel.setAutoDownloadLiked(it) },
                            onToggleSleepFadeOut = { viewModel.setSleepTimerFadeOut(it) },
                            onToggleHaptics = { viewModel.setHapticsEnabled(it) },
                            onOpenAudioEffects = { showAudioEffectsSheet = true },
                            onOpenSleepTimer = { showSleepTimerSheet = true },
                            onVerifyRepairOffline = { viewModel.verifyAndRepairOfflineStorage() },
                            onExportBackup = { exportBackupLauncher.launch("viby-backup.json") },
                            onImportBackup = { importBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                            onClearStreamCache = { viewModel.clearStreamCache() },
                            onClearSearchHistory = { viewModel.clearSearchHistory() },
                            onClearListeningHistory = { viewModel.clearRecentlyPlayed() },
                            onRemoveAllDownloads = { viewModel.removeAllOfflineTracks() },
                            onResetSettings = { viewModel.resetAllSettings() }
                        )
                    }
                    is AppOverlay.Stats -> {
                        StatsScreen(
                            stats = listeningStats,
                            likedVideoIds = likedVideoIds,
                            offlineVideoIds = offlineVideoIds,
                            downloadProgress = downloadProgress,
                            activeVideoId = playbackState.currentTrack?.videoId,
                            bottomPadding = bottomPadding,
                            onBack = { activeOverlay = AppOverlay.None },
                            onResetStats = { viewModel.resetAllStats() },
                            onPlayTrack = { track, queue -> viewModel.playTrack(track, queue) },
                            onToggleLike = { viewModel.toggleLike(it) },
                            onPlayNext = ::handlePlayNext,
                            onAddToQueue = ::handleAddToQueue,
                            onAddToPlaylist = { trackPendingPlaylist = it },
                            onDownloadTrack = { viewModel.downloadTrack(it) },
                            onCancelDownload = { viewModel.cancelDownload(it) },
                            onRemoveOfflineTrack = { viewModel.removeOfflineTrack(it) },
                            onSearchArtist = ::handleSearchArtist,
                            onShowDetails = ::handleShowDetails
                        )
                    }
                    is AppOverlay.Downloads -> {
                        DownloadsScreen(
                            offlineTracks = offlineTracks,
                            activeDownloads = downloadProgress,
                            likedVideoIds = likedVideoIds,
                            activeVideoId = playbackState.currentTrack?.videoId,
                            pureAmoledNoTint = userSettings.pureAmoledNoTint,
                            bottomPadding = bottomPadding,
                            onBack = { activeOverlay = AppOverlay.None },
                            onPlayTrack = { track, queue -> viewModel.playTrack(track, queue) },
                            onShufflePlay = {
                                val tracks = offlineTracks.map { it.track }
                                if (tracks.isNotEmpty()) {
                                    val shuffled = tracks.shuffled()
                                    viewModel.playTrack(shuffled.first(), shuffled)
                                }
                            },
                            onToggleLike = { viewModel.toggleLike(it) },
                            onPlayNext = ::handlePlayNext,
                            onAddToQueue = ::handleAddToQueue,
                            onAddToPlaylist = { trackPendingPlaylist = it },
                            onCancelDownload = { viewModel.cancelDownload(it) },
                            onRemoveOfflineTrack = { viewModel.removeOfflineTrack(it) },
                            onRemoveAllOfflineTracks = { viewModel.removeAllOfflineTracks() },
                            onImportLocalAudio = { importLocalAudioLauncher.launch(arrayOf("audio/*")) },
                            onSearchArtist = ::handleSearchArtist,
                            onShowDetails = ::handleShowDetails
                        )
                    }
                    is AppOverlay.LikedSongs -> {
                        CollectionDetailScreen(
                            title = "Liked Songs",
                            subtitle = "${likedTracks.size} tracks",
                            description = "",
                            tracks = likedTracks,
                            likedVideoIds = likedVideoIds,
                            offlineVideoIds = offlineVideoIds,
                            downloadProgress = downloadProgress,
                            activeVideoId = playbackState.currentTrack?.videoId,
                            isPlayingNow = playbackState.isPlaying,
                            pureAmoledNoTint = userSettings.pureAmoledNoTint,
                            bottomPadding = bottomPadding,
                            onBack = { activeOverlay = AppOverlay.None },
                            onPlayTrack = { track, queue -> viewModel.playTrack(track, queue) },
                            onToggleActivePlayPause = { viewModel.playerController.togglePlayPause() },
                            onShufflePlay = { list ->
                                if (list.isNotEmpty()) {
                                    val shuffled = list.shuffled()
                                    viewModel.playTrack(shuffled.first(), shuffled)
                                }
                            },
                            onToggleLike = { viewModel.toggleLike(it) },
                            onPlayNext = ::handlePlayNext,
                            onAddToQueue = ::handleAddToQueue,
                            onAddToPlaylist = { trackPendingPlaylist = it },
                            onDownloadTrack = { viewModel.downloadTrack(it) },
                            onCancelDownload = { viewModel.cancelDownload(it) },
                            onRemoveOfflineTrack = { viewModel.removeOfflineTrack(it) },
                            onDownloadAll = { viewModel.downloadAll(it) },
                            onSearchArtist = ::handleSearchArtist,
                            onShowDetails = ::handleShowDetails
                        )
                    }
                    is AppOverlay.RecentlyPlayed -> {
                        CollectionDetailScreen(
                            title = "Recently Played",
                            subtitle = "${recentlyPlayed.size} tracks in history",
                            description = "",
                            tracks = recentlyPlayed,
                            likedVideoIds = likedVideoIds,
                            offlineVideoIds = offlineVideoIds,
                            downloadProgress = downloadProgress,
                            activeVideoId = playbackState.currentTrack?.videoId,
                            isPlayingNow = playbackState.isPlaying,
                            pureAmoledNoTint = userSettings.pureAmoledNoTint,
                            bottomPadding = bottomPadding,
                            onBack = { activeOverlay = AppOverlay.None },
                            onPlayTrack = { track, queue -> viewModel.playTrack(track, queue) },
                            onToggleActivePlayPause = { viewModel.playerController.togglePlayPause() },
                            onShufflePlay = { list ->
                                if (list.isNotEmpty()) {
                                    val shuffled = list.shuffled()
                                    viewModel.playTrack(shuffled.first(), shuffled)
                                }
                            },
                            onToggleLike = { viewModel.toggleLike(it) },
                            onPlayNext = ::handlePlayNext,
                            onAddToQueue = ::handleAddToQueue,
                            onAddToPlaylist = { trackPendingPlaylist = it },
                            onDownloadTrack = { viewModel.downloadTrack(it) },
                            onCancelDownload = { viewModel.cancelDownload(it) },
                            onRemoveOfflineTrack = { viewModel.removeOfflineTrack(it) },
                            onDownloadAll = { viewModel.downloadAll(it) },
                            onSearchArtist = ::handleSearchArtist,
                            onShowDetails = ::handleShowDetails,
                            onRemoveFromHistory = { track -> viewModel.removeTrackFromHistory(track.videoId) },
                            onClearCollection = { viewModel.clearRecentlyPlayed() }
                        )
                    }
                    is AppOverlay.MostPlayed -> {
                        CollectionDetailScreen(
                            title = "Most Played",
                            subtitle = "${mostPlayed.size} tracks",
                            description = "Ranked by local play count",
                            tracks = mostPlayed,
                            likedVideoIds = likedVideoIds,
                            offlineVideoIds = offlineVideoIds,
                            downloadProgress = downloadProgress,
                            activeVideoId = playbackState.currentTrack?.videoId,
                            isPlayingNow = playbackState.isPlaying,
                            pureAmoledNoTint = userSettings.pureAmoledNoTint,
                            bottomPadding = bottomPadding,
                            onBack = { activeOverlay = AppOverlay.None },
                            onPlayTrack = { track, queue -> viewModel.playTrack(track, queue) },
                            onToggleActivePlayPause = { viewModel.playerController.togglePlayPause() },
                            onShufflePlay = { list ->
                                if (list.isNotEmpty()) {
                                    val shuffled = list.shuffled()
                                    viewModel.playTrack(shuffled.first(), shuffled)
                                }
                            },
                            onToggleLike = { viewModel.toggleLike(it) },
                            onPlayNext = ::handlePlayNext,
                            onAddToQueue = ::handleAddToQueue,
                            onAddToPlaylist = { trackPendingPlaylist = it },
                            onDownloadTrack = { viewModel.downloadTrack(it) },
                            onCancelDownload = { viewModel.cancelDownload(it) },
                            onRemoveOfflineTrack = { viewModel.removeOfflineTrack(it) },
                            onDownloadAll = { viewModel.downloadAll(it) },
                            onSearchArtist = ::handleSearchArtist,
                            onShowDetails = ::handleShowDetails
                        )
                    }
                    is AppOverlay.PlaylistDetail -> {
                        val detailFlow = remember(overlay.playlistId) {
                            viewModel.observePlaylistDetail(overlay.playlistId)
                        }
                        val (playlist, tracks) = detailFlow.collectAsState(initial = null to emptyList()).value
                        CollectionDetailScreen(
                            title = playlist?.name ?: "Playlist unavailable",
                            subtitle = "${tracks.size} tracks • Local Playlist",
                            description = playlist?.description.orEmpty(),
                            coverUrl = playlist?.coverUrl,
                            tracks = tracks,
                            likedVideoIds = likedVideoIds,
                            offlineVideoIds = offlineVideoIds,
                            downloadProgress = downloadProgress,
                            activeVideoId = playbackState.currentTrack?.videoId,
                            isPlayingNow = playbackState.isPlaying,
                            pureAmoledNoTint = userSettings.pureAmoledNoTint,
                            bottomPadding = bottomPadding,
                            onBack = { activeOverlay = AppOverlay.None },
                            onPlayTrack = { track, queue -> viewModel.playTrack(track, queue) },
                            onToggleActivePlayPause = { viewModel.playerController.togglePlayPause() },
                            onShufflePlay = { list ->
                                if (list.isNotEmpty()) {
                                    val shuffled = list.shuffled()
                                    viewModel.playTrack(shuffled.first(), shuffled)
                                }
                            },
                            onToggleLike = { viewModel.toggleLike(it) },
                            onPlayNext = ::handlePlayNext,
                            onAddToQueue = ::handleAddToQueue,
                            onAddToPlaylist = { trackPendingPlaylist = it },
                            onDownloadTrack = { viewModel.downloadTrack(it) },
                            onCancelDownload = { viewModel.cancelDownload(it) },
                            onRemoveOfflineTrack = { viewModel.removeOfflineTrack(it) },
                            onDownloadAll = { viewModel.downloadAll(it) },
                            onSearchArtist = ::handleSearchArtist,
                            onShowDetails = ::handleShowDetails,
                            onEditPlaylist = playlist?.let { target -> { playlistToEdit = target } },
                            onChangeCover = playlist?.let { target ->
                                {
                                    playlistIdPendingCover = target.id
                                    pickPlaylistCoverLauncher.launch(arrayOf("image/*"))
                                }
                            },
                            onDuplicatePlaylist = playlist?.let { target -> { viewModel.duplicatePlaylist(target) } },
                            onDeletePlaylist = playlist?.let { target ->
                                {
                                    viewModel.deletePlaylist(context, target.id)
                                    activeOverlay = AppOverlay.None
                                    showMessage("Playlist deleted")
                                }
                            },
                            onRemoveFromPlaylist = if (playlist != null) {
                                { track ->
                                    viewModel.removeTrackFromPlaylist(overlay.playlistId, track.videoId)
                                    showUndoMessage("Removed from \"${playlist.name}\"") {
                                        viewModel.addTrackToPlaylist(overlay.playlistId, track)
                                    }
                                }
                            } else null
                        )
                    }
                    is AppOverlay.MixDetail -> {
                        val mixFlow = remember(overlay.mixId) {
                            viewModel.observeMixDetail(overlay.mixId)
                        }
                        val mix = mixFlow.collectAsState(initial = null).value
                        val mixTracks = mix?.tracks.orEmpty()
                        CollectionDetailScreen(
                            title = mix?.title ?: "Made For You Mix",
                            subtitle = if (mix != null) {
                                "${mixTracks.size} tracks · Updated ${MixGenerator.formatCycleDateShort(mix.updatedAtMs)}"
                            } else {
                                "Weekly mix"
                            },
                            description = mix?.description.orEmpty(),
                            customCoverContent = mix?.let { target ->
                                {
                                    MixCoverArt(
                                        mix = target,
                                        showTypography = false,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            },
                            isRefreshingMix = isRefreshingMixes,
                            tracks = mixTracks,
                            likedVideoIds = likedVideoIds,
                            offlineVideoIds = offlineVideoIds,
                            downloadProgress = downloadProgress,
                            activeVideoId = playbackState.currentTrack?.videoId,
                            isPlayingNow = playbackState.isPlaying,
                            pureAmoledNoTint = userSettings.pureAmoledNoTint,
                            bottomPadding = bottomPadding,
                            onBack = { activeOverlay = AppOverlay.None },
                            onPlayTrack = { track, queue -> viewModel.playTrack(track, queue) },
                            onToggleActivePlayPause = { viewModel.playerController.togglePlayPause() },
                            onShufflePlay = { list ->
                                if (list.isNotEmpty()) {
                                    val shuffled = list.shuffled()
                                    viewModel.playTrack(shuffled.first(), shuffled)
                                }
                            },
                            onToggleLike = { viewModel.toggleLike(it) },
                            onPlayNext = ::handlePlayNext,
                            onAddToQueue = ::handleAddToQueue,
                            onAddToPlaylist = { trackPendingPlaylist = it },
                            onDownloadTrack = { viewModel.downloadTrack(it) },
                            onCancelDownload = { viewModel.cancelDownload(it) },
                            onRemoveOfflineTrack = { viewModel.removeOfflineTrack(it) },
                            onDownloadAll = { viewModel.downloadAll(it) },
                            onSearchArtist = ::handleSearchArtist,
                            onShowDetails = ::handleShowDetails,
                            onRefreshMix = { viewModel.refreshWeeklyMixes(manual = true) },
                            onSaveMixAsPlaylist = if (mix != null && mixTracks.isNotEmpty()) {
                                {
                                    viewModel.saveTracksAsPlaylist(
                                        context = context,
                                        name = mix.title,
                                        description = mix.description,
                                        tracks = mixTracks
                                    )
                                }
                            } else null
                        )
                    }
                    AppOverlay.None -> {
                        when (selectedTab) {
                            MainTab.HOME -> HomeScreen(
                                homeState = homeState,
                                homeFilter = homeFilter,
                                offlineModeOnly = userSettings.offlineModeOnly,
                                profileName = userSettings.profileName,
                                profilePhotoPath = userSettings.profilePhotoPath,
                                recentlyPlayed = recentlyPlayed,
                                likedTracks = likedTracks,
                                offlineTracks = offlineTracks,
                                mostPlayedCount = mostPlayed.size,
                                playlists = playlists,
                                generatedMixes = generatedMixes,
                                isRefreshingMixes = isRefreshingMixes,
                                likedVideoIds = likedVideoIds,
                                offlineVideoIds = offlineVideoIds,
                                downloadProgress = downloadProgress,
                                activeVideoId = playbackState.currentTrack?.videoId,
                                bottomPadding = bottomPadding,
                                onSelectHomeFilter = { viewModel.setHomeFilter(it) },
                                onPlayTrack = { track, queue -> viewModel.playTrack(track, queue) },
                                onToggleLike = { viewModel.toggleLike(it) },
                                onPlayNext = ::handlePlayNext,
                                onAddToQueue = ::handleAddToQueue,
                                onAddToPlaylist = { trackPendingPlaylist = it },
                                onDownloadTrack = { viewModel.downloadTrack(it) },
                                onCancelDownload = { viewModel.cancelDownload(it) },
                                onRemoveOfflineTrack = { viewModel.removeOfflineTrack(it) },
                                onSearchArtist = ::handleSearchArtist,
                                onShowDetails = ::handleShowDetails,
                                onOpenLikedSongs = { activeOverlay = AppOverlay.LikedSongs },
                                onOpenDownloads = { activeOverlay = AppOverlay.Downloads },
                                onOpenMostPlayed = { activeOverlay = AppOverlay.MostPlayed },
                                onOpenRecentlyPlayed = { activeOverlay = AppOverlay.RecentlyPlayed },
                                onOpenPlaylist = { activeOverlay = AppOverlay.PlaylistDetail(it) },
                                onOpenMix = { activeOverlay = AppOverlay.MixDetail(it) },
                                onRefreshMixes = { viewModel.refreshWeeklyMixes(manual = true) },
                                onOpenProfile = { showProfileDialog = true },
                                onOpenSettings = { activeOverlay = AppOverlay.Settings },
                                onDisableOfflineMode = { viewModel.setOfflineModeOnly(false) },
                                onRefresh = { viewModel.loadHomeFeed() }
                            )
                            MainTab.SEARCH -> SearchScreen(
                                searchState = searchState,
                                results = searchResults,
                                suggestions = searchSuggestions,
                                searchHistory = searchHistory,
                                hideExplicit = userSettings.hideExplicit,
                                globalOfflineMode = userSettings.offlineModeOnly,
                                likedVideoIds = likedVideoIds,
                                offlineVideoIds = offlineVideoIds,
                                downloadProgress = downloadProgress,
                                activeVideoId = playbackState.currentTrack?.videoId,
                                bottomPadding = bottomPadding,
                                onQueryChanged = { viewModel.onSearchQueryChanged(it) },
                                onFillSuggestion = { viewModel.fillSearchQuery(it) },
                                onSubmitSearch = { viewModel.submitSearch(it) },
                                onSelectSort = { viewModel.setSearchSort(it) },
                                onToggleOfflineOnly = { viewModel.setSearchOfflineOnly(it) },
                                onDeleteHistoryItem = { viewModel.deleteSearchQuery(it) },
                                onClearHistory = { viewModel.clearSearchHistory() },
                                onRetry = { viewModel.retrySearch() },
                                onPlayTrack = { track, queue -> viewModel.playTrack(track, queue) },
                                onToggleLike = { viewModel.toggleLike(it) },
                                onPlayNext = ::handlePlayNext,
                                onAddToQueue = ::handleAddToQueue,
                                onAddToPlaylist = { trackPendingPlaylist = it },
                                onDownloadTrack = { viewModel.downloadTrack(it) },
                                onCancelDownload = { viewModel.cancelDownload(it) },
                                onRemoveOfflineTrack = { viewModel.removeOfflineTrack(it) },
                                onSearchArtist = ::handleSearchArtist,
                                onShowDetails = ::handleShowDetails
                            )
                            MainTab.LIBRARY -> LibraryScreen(
                                profilePhotoPath = userSettings.profilePhotoPath,
                                likedTracksCount = likedTracks.size,
                                offlineTracksCount = offlineTracks.size,
                                recentTracksCount = recentlyPlayed.size,
                                mostPlayedCount = mostPlayed.size,
                                totalPlays = listeningStats.totalPlays,
                                playlists = playlists,
                                bottomPadding = bottomPadding,
                                onOpenProfile = { showProfileDialog = true },
                                onOpenLikedSongs = { activeOverlay = AppOverlay.LikedSongs },
                                onOpenDownloads = { activeOverlay = AppOverlay.Downloads },
                                onOpenRecentlyPlayed = { activeOverlay = AppOverlay.RecentlyPlayed },
                                onOpenMostPlayed = { activeOverlay = AppOverlay.MostPlayed },
                                onOpenStats = { activeOverlay = AppOverlay.Stats },
                                onOpenPlaylist = { activeOverlay = AppOverlay.PlaylistDetail(it) },
                                onOpenSettings = { activeOverlay = AppOverlay.Settings },
                                onCreatePlaylistClick = {
                                    trackPendingNewPlaylist = null
                                    showCreatePlaylistDialog = true
                                },
                                onEditPlaylist = { playlistToEdit = it },
                                onTogglePinPlaylist = { viewModel.togglePlaylistPinned(it) },
                                onDuplicatePlaylist = { viewModel.duplicatePlaylist(it) },
                                onDeletePlaylist = { playlistId ->
                                    viewModel.deletePlaylist(context, playlistId)
                                    showMessage("Playlist deleted")
                                }
                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Full-Screen Now Playing Overlay (covers NavigationRail & Scaffold on all screen sizes)
                AnimatedVisibility(
            visible = showNowPlaying && playbackState.currentTrack != null,
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it })
        ) {
            val activeId = playbackState.currentTrack?.videoId
            val hasActiveFx = userSettings.soundPreset != SoundPreset.FLAT ||
                userSettings.bassBoostLevel > 0 ||
                userSettings.virtualizerLevel > 0 ||
                userSettings.loudnessBoostDb > 0 ||
                userSettings.crossfeedEnabled ||
                kotlin.math.abs(userSettings.playbackPitch - 1.0f) >= 0.01f ||
                userSettings.skipSilence
            NowPlayingSheet(
                playbackState = playbackState,
                audioProcessor = audioProcessor,
                playbackSpeed = userSettings.playbackSpeed,
                lyricsFontSize = userSettings.lyricsFontSize,
                hapticsEnabled = userSettings.hapticsEnabled,
                isLiked = activeId != null && likedVideoIds.contains(activeId),
                isOffline = activeId != null && offlineVideoIds.contains(activeId),
                downloadProgress = activeId?.let { downloadProgress[it] },
                upNextTrack = viewModel.playerController.getUpNextPreview(),
                remainingQueueMs = viewModel.playerController.getRemainingQueueDurationMs(),
                hasActiveAudioFx = hasActiveFx,
                pureAmoledNoTint = userSettings.pureAmoledNoTint,
                lyricsText = lyricsText,
                isLoadingLyrics = isLoadingLyrics,
                onDismiss = { showNowPlaying = false },
                onTogglePlayPause = { viewModel.playerController.togglePlayPause() },
                onSkipNext = { viewModel.playerController.skipNext() },
                onSkipPrevious = { viewModel.playerController.skipPrevious() },
                onRetry = { viewModel.retryPlayback() },
                onSeekTo = { viewModel.playerController.seekTo(it) },
                onSeekRelative = { viewModel.playerController.seekRelative(it) },
                onToggleShuffle = { viewModel.playerController.toggleShuffle() },
                onCycleRepeat = { viewModel.playerController.cycleRepeatMode() },
                onCycleSpeed = { viewModel.cyclePlaybackSpeed() },
                onToggleLike = { playbackState.currentTrack?.let { viewModel.toggleLike(it) } },
                onAddToPlaylist = { trackPendingPlaylist = it },
                onDownloadTrack = { viewModel.downloadTrack(it) },
                onCancelDownload = { viewModel.cancelDownload(it) },
                onRemoveOfflineTrack = { viewModel.removeOfflineTrack(it) },
                onOpenSleepTimer = { showSleepTimerSheet = true },
                onOpenAudioEffects = { showAudioEffectsSheet = true },
                onSearchArtist = ::handleSearchArtist,
                onStartRadio = { viewModel.startRadioFromTrack(it) },
                onShowDetails = ::handleShowDetails,
                onRetryLyrics = { activeId?.let { viewModel.loadLyricsFor(it, forceRefresh = true) } },
                onSelectLyricsFontSize = { viewModel.setLyricsFontSize(it) },
                onNotify = { viewModel.notifyMessage(it) },
                onPlayQueueTrack = { viewModel.playTrack(it, playbackState.queue) },
                onRemoveFromQueue = { videoId ->
                    val removed = playbackState.queue.firstOrNull { it.videoId == videoId }
                    viewModel.removeFromQueue(videoId)
                    if (removed != null) {
                        showUndoMessage("Removed \"${removed.title}\" from queue") {
                            viewModel.playNext(removed)
                        }
                    }
                },
                onMoveQueueItem = { from, to -> viewModel.moveQueueItem(from, to) },
                onShuffleUpcomingQueue = { viewModel.shuffleUpcomingQueue() },
                onClearUpcomingQueue = { viewModel.clearUpcomingQueue() },
                onSaveQueueAsPlaylist = { showSaveQueueDialog = true }
            )
        }
            }
        }
    }

    if (showCreatePlaylistDialog) {
        CreatePlaylistDialog(
            onDismiss = {
                showCreatePlaylistDialog = false
                trackPendingNewPlaylist = null
            },
            onCreate = { name, description, coverUri, _ ->
                val initialTrack = trackPendingNewPlaylist
                viewModel.createPlaylist(context, name, description, initialTrack, coverUri)
                if (initialTrack != null) {
                    showMessage("Created \"${name.trim()}\" and added track")
                } else {
                    showMessage("Created playlist \"${name.trim()}\"")
                }
            }
        )
    }

    if (showSaveQueueDialog) {
        CreatePlaylistDialog(
            title = "Save Queue as Playlist",
            confirmLabel = "Save",
            onDismiss = { showSaveQueueDialog = false },
            onCreate = { name, description, coverUri, _ ->
                viewModel.saveQueueAsPlaylist(context, name, description, coverUri)
            }
        )
    }

    playlistToEdit?.let { target ->
        CreatePlaylistDialog(
            title = "Edit Playlist",
            confirmLabel = "Save",
            initialName = target.name,
            initialDescription = target.description,
            initialCoverUrl = target.coverUrl,
            hasCustomCover = !target.customCoverPath.isNullOrBlank(),
            onDismiss = { playlistToEdit = null },
            onCreate = { name, description, newCoverUri, removeCover ->
                viewModel.updatePlaylist(context, target.id, name, description, newCoverUri, removeCover)
            }
        )
    }

    if (showProfileDialog) {
        ProfileEditDialog(
            currentName = userSettings.profileName,
            currentPhotoPath = userSettings.profilePhotoPath,
            onDismiss = { showProfileDialog = false },
            onSaveName = { viewModel.updateProfileName(it) },
            onPickPhoto = { pickProfilePhotoLauncher.launch(arrayOf("image/*")) },
            onRemovePhoto = { viewModel.removeProfilePhoto(context) }
        )
    }

    trackPendingPlaylist?.let { pending ->
        AddToPlaylistSheet(
            track = pending,
            playlists = playlists,
            onDismiss = { trackPendingPlaylist = null },
            onSelectPlaylist = { playlist ->
                viewModel.addTrackToPlaylist(playlist.id, pending)
                showMessage("Added to \"${playlist.name}\"")
            },
            onCreateNewPlaylist = {
                trackPendingNewPlaylist = pending
                trackPendingPlaylist = null
                showCreatePlaylistDialog = true
            }
        )
    }

    if (showSleepTimerSheet) {
        SleepTimerSheet(
            currentOption = playbackState.sleepTimerOption,
            remainingSec = playbackState.sleepTimerRemainingSec,
            fadeOutEnabled = userSettings.sleepTimerFadeOut,
            onDismiss = { showSleepTimerSheet = false },
            onSelect = { viewModel.setSleepTimer(it) },
            onSelectCustomMinutes = { viewModel.setCustomSleepTimerMinutes(it) },
            onExtend5Min = { viewModel.extendSleepTimer() },
            onToggleFadeOut = { viewModel.setSleepTimerFadeOut(it) }
        )
    }

    if (showAudioEffectsSheet) {
        AudioEffectsSheet(
            settings = userSettings,
            onDismiss = { showAudioEffectsSheet = false },
            onSelectSoundPreset = { viewModel.setSoundPreset(it) },
            onChangeBassBoost = { viewModel.setBassBoostLevel(it) },
            onChangeVirtualizer = { viewModel.setVirtualizerLevel(it) },
            onChangeLoudnessBoost = { viewModel.setLoudnessBoostDb(it) },
            onSelectSpeed = { viewModel.setPlaybackSpeed(it) },
            onSelectPitch = { viewModel.setPlaybackPitch(it) },
            onToggleSkipSilence = { viewModel.setSkipSilence(it) },
            onToggleCrossfeed = { viewModel.setCrossfeedEnabled(it) },
            onToggleSoftLimiter = { viewModel.setSoftLimiterEnabled(it) }
        )
    }

    trackDetailsToShow?.let { details ->
        TrackDetailsDialog(
            details = details,
            onDismiss = { trackDetailsToShow = null }
        )
    }

    if (showSplash) {
        SplashOverlay(onFinished = { showSplash = false })
    }
}
