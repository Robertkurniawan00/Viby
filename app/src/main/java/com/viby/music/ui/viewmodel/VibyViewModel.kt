package com.viby.music.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.viby.music.data.local.VibyPreferences
import com.viby.music.data.model.AccentPreset
import com.viby.music.data.model.AudioQuality
import com.viby.music.data.model.DownloadProgress
import com.viby.music.data.model.GeneratedMix
import com.viby.music.data.model.HomeFilter
import com.viby.music.data.model.ListeningStats
import com.viby.music.data.model.LocalPlaylist
import com.viby.music.data.model.LyricsFontSize
import com.viby.music.data.model.OfflineTrackInfo
import com.viby.music.data.model.SearchSort
import com.viby.music.data.model.SleepTimerOption
import com.viby.music.data.model.SoundPreset
import com.viby.music.data.model.Track
import com.viby.music.data.model.UserSettings
import com.viby.music.data.offline.DownloadStartResult
import com.viby.music.data.offline.ImageStorageManager
import com.viby.music.data.offline.LocalAudioImporter
import com.viby.music.data.offline.OfflineDownloadManager
import com.viby.music.data.repository.MusicRepository
import com.viby.music.player.PlaybackState
import com.viby.music.player.PlayerController
import com.viby.music.player.QueueAddResult
import com.viby.music.ui.util.formatFileSize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeUiState(
    val isLoading: Boolean = true,
    val quickPicks: List<Track> = emptyList(),
    val error: String? = null
)

data class SearchUiState(
    val query: String = "",
    val isSearching: Boolean = false,
    val rawResults: List<Track> = emptyList(),
    val sort: SearchSort = SearchSort.RELEVANCE,
    val offlineOnly: Boolean = false,
    val error: String? = null
)

data class TrackDetailsInfo(
    val track: Track,
    val playCount: Int,
    val isOffline: Boolean,
    val codecLabel: String,
    val fileSizeBytes: Long?
)

class VibyViewModel(
    private val repository: MusicRepository,
    val playerController: PlayerController,
    private val preferences: VibyPreferences,
    private val downloadManager: OfflineDownloadManager
) : ViewModel() {

    val playbackState: StateFlow<PlaybackState> = playerController.state
    val userSettings: StateFlow<UserSettings> = preferences.settings

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    val downloadProgress: StateFlow<Map<String, DownloadProgress>> = downloadManager.progressMap

    val likedTracks: StateFlow<List<Track>> = repository.observeLikedTracks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val likedVideoIds: StateFlow<Set<String>> = repository.observeLikedVideoIds()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val recentlyPlayed: StateFlow<List<Track>> = repository.observeRecentlyPlayed()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val mostPlayed: StateFlow<List<Track>> = repository.observeMostPlayed()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val offlineTracks: StateFlow<List<OfflineTrackInfo>> = repository.observeOfflineTracks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val offlineVideoIds: StateFlow<Set<String>> = repository.observeOfflineVideoIds()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val searchHistory: StateFlow<List<String>> = repository.observeSearchHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playlists: StateFlow<List<LocalPlaylist>> = repository.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val listeningStats: StateFlow<ListeningStats> = repository.observeListeningStats()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ListeningStats())

    val generatedMixes: StateFlow<List<GeneratedMix>> = combine(
        repository.observeGeneratedMixes(),
        userSettings
    ) { mixes, settings ->
        if (settings.hideExplicit) {
            mixes.map { mix -> mix.copy(tracks = mix.tracks.filterNot { it.isExplicit }) }
        } else {
            mixes
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _isRefreshingMixes = MutableStateFlow(false)
    val isRefreshingMixes: StateFlow<Boolean> = _isRefreshingMixes.asStateFlow()

    private val _homeFilter = MutableStateFlow(HomeFilter.ALL)
    val homeFilter: StateFlow<HomeFilter> = _homeFilter.asStateFlow()

    private val _rawHomeState = MutableStateFlow(HomeUiState())
    val homeState: StateFlow<HomeUiState> = combine(_rawHomeState, userSettings) { home, settings ->
        if (settings.hideExplicit) {
            home.copy(quickPicks = home.quickPicks.filterNot { it.isExplicit })
        } else {
            home
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeUiState())

    private val _rawSearchState = MutableStateFlow(SearchUiState())
    val searchResults: StateFlow<List<Track>> = combine(
        _rawSearchState,
        userSettings,
        offlineTracks
    ) { search, settings, offline ->
        val base = if (search.offlineOnly || settings.offlineModeOnly) {
            val q = search.query.trim().lowercase()
            offline.map { it.track }.filter {
                q.isEmpty() ||
                    it.title.lowercase().contains(q) ||
                    it.artist.lowercase().contains(q) ||
                    it.album.lowercase().contains(q)
            }
        } else {
            search.rawResults
        }
        val filtered = if (settings.hideExplicit) base.filterNot { it.isExplicit } else base
        when (search.sort) {
            SearchSort.RELEVANCE -> filtered
            SearchSort.TITLE -> filtered.sortedBy { it.title.lowercase() }
            SearchSort.SHORTEST -> filtered.sortedBy { if (it.durationMs > 0L) it.durationMs else Long.MAX_VALUE }
            SearchSort.LONGEST -> filtered.sortedByDescending { it.durationMs }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val searchState: StateFlow<SearchUiState> = _rawSearchState.asStateFlow()

    private val _lyricsText = MutableStateFlow<String?>(null)
    val lyricsText: StateFlow<String?> = _lyricsText.asStateFlow()

    private val _isLoadingLyrics = MutableStateFlow(false)
    val isLoadingLyrics: StateFlow<Boolean> = _isLoadingLyrics.asStateFlow()

    private val _searchSuggestions = MutableStateFlow<List<String>>(emptyList())
    val searchSuggestions: StateFlow<List<String>> = _searchSuggestions.asStateFlow()

    private var searchJob: Job? = null
    private var suggestionsJob: Job? = null
    private var lyricsJob: Job? = null
    private var homeJob: Job? = null
    private var mixRefreshJob: Job? = null

    init {
        viewModelScope.launch {
            downloadManager.events.collect { _messages.tryEmit(it) }
        }
        viewModelScope.launch {
            playerController.events.collect { _messages.tryEmit(it) }
        }
        loadHomeFeed()
        autoRefreshWeeklyMixesIfDue()
    }

    private fun autoRefreshWeeklyMixesIfDue() {
        viewModelScope.launch {
            if (preferences.settings.value.offlineModeOnly) return@launch
            if (repository.shouldRefreshWeeklyMixes()) {
                refreshWeeklyMixes(manual = false)
            }
        }
    }

    fun refreshWeeklyMixes(manual: Boolean = true) {
        if (preferences.settings.value.offlineModeOnly) {
            if (manual) _messages.tryEmit("Offline Mode is on — go online to refresh weekly mixes")
            return
        }
        if (mixRefreshJob?.isActive == true) {
            if (manual) _messages.tryEmit("Weekly mixes are already updating…")
            return
        }
        mixRefreshJob = viewModelScope.launch {
            _isRefreshingMixes.value = true
            try {
                val result = repository.refreshWeeklyMixes(
                    hideExplicit = preferences.settings.value.hideExplicit
                )
                result
                    .onSuccess { count ->
                        if (manual) {
                            _messages.tryEmit("Refreshed $count Made For You mixes")
                        }
                    }
                    .onFailure { err ->
                        if (err is CancellationException) throw err
                        if (manual) {
                            _messages.tryEmit("Could not refresh mixes: ${err.message ?: "error"}")
                        }
                    }
            } finally {
                _isRefreshingMixes.value = false
            }
        }
    }

    fun observeMixDetail(mixId: String) = combine(
        repository.observeGeneratedMixDetail(mixId),
        userSettings
    ) { mix, settings ->
        if (mix != null && settings.hideExplicit) {
            mix.copy(tracks = mix.tracks.filterNot { it.isExplicit })
        } else {
            mix
        }
    }

    fun setHomeFilter(filter: HomeFilter) {
        _homeFilter.value = filter
    }

    fun loadHomeFeed() {
        homeJob?.cancel()
        if (preferences.settings.value.offlineModeOnly) {
            _rawHomeState.update { it.copy(isLoading = false, error = null) }
            return
        }
        homeJob = viewModelScope.launch {
            _rawHomeState.update { it.copy(isLoading = true, error = null) }
            repository.getQuickPicks()
                .onSuccess { tracks ->
                    _rawHomeState.update { it.copy(isLoading = false, quickPicks = tracks) }
                }
                .onFailure { err ->
                    if (err is CancellationException) throw err
                    _rawHomeState.update {
                        it.copy(
                            isLoading = false,
                            error = err.message ?: "Unable to connect to YouTube Music."
                        )
                    }
                }
        }
    }

    fun onSearchQueryChanged(newQuery: String) {
        _rawSearchState.update { it.copy(query = newQuery, error = null) }
        searchJob?.cancel()
        suggestionsJob?.cancel()
        if (newQuery.isBlank()) {
            _searchSuggestions.value = emptyList()
            _rawSearchState.update { it.copy(rawResults = emptyList(), isSearching = false) }
            return
        }
        if (_rawSearchState.value.offlineOnly || preferences.settings.value.offlineModeOnly) {
            _searchSuggestions.value = emptyList()
            _rawSearchState.update { it.copy(isSearching = false, error = null) }
            return
        }
        suggestionsJob = viewModelScope.launch {
            delay(220L)
            _searchSuggestions.value = repository.getSearchSuggestions(newQuery)
        }
        searchJob = viewModelScope.launch {
            delay(420L)
            performSearch(newQuery, saveHistory = false)
        }
    }

    fun submitSearch(query: String) {
        searchJob?.cancel()
        suggestionsJob?.cancel()
        _searchSuggestions.value = emptyList()
        _rawSearchState.update { it.copy(query = query, error = null) }
        if (query.isBlank()) return
        if (_rawSearchState.value.offlineOnly || preferences.settings.value.offlineModeOnly) {
            viewModelScope.launch { repository.saveSearchQuery(query) }
            _rawSearchState.update { it.copy(isSearching = false, error = null) }
            return
        }
        searchJob = viewModelScope.launch {
            performSearch(query, saveHistory = true)
        }
    }

    fun fillSearchQuery(query: String) {
        _rawSearchState.update { it.copy(query = query, error = null) }
        onSearchQueryChanged(query)
    }

    fun setSearchSort(sort: SearchSort) {
        _rawSearchState.update { it.copy(sort = sort) }
    }

    fun setSearchOfflineOnly(enabled: Boolean) {
        _rawSearchState.update { it.copy(offlineOnly = enabled, error = null, isSearching = false) }
        if (!enabled && _rawSearchState.value.query.isNotBlank() && !preferences.settings.value.offlineModeOnly) {
            submitSearch(_rawSearchState.value.query)
        }
    }

    fun retrySearch() {
        val q = _rawSearchState.value.query
        if (q.isNotBlank()) submitSearch(q)
    }

    private suspend fun performSearch(query: String, saveHistory: Boolean) {
        _rawSearchState.update { it.copy(isSearching = true, error = null) }
        if (saveHistory) {
            repository.saveSearchQuery(query)
        }
        repository.searchOfficialSongs(query)
            .onSuccess { tracks ->
                _rawSearchState.update { it.copy(isSearching = false, rawResults = tracks) }
            }
            .onFailure { err ->
                if (err is CancellationException) throw err
                _rawSearchState.update {
                    it.copy(isSearching = false, error = err.message ?: "Search failed.")
                }
            }
    }

    fun deleteSearchQuery(query: String) {
        viewModelScope.launch { repository.deleteSearchQuery(query) }
    }

    fun clearSearchHistory() {
        viewModelScope.launch {
            repository.clearSearchHistory()
            _messages.tryEmit("Search history cleared")
        }
    }

    fun removeTrackFromHistory(videoId: String) {
        viewModelScope.launch {
            repository.removeFromRecentlyPlayed(videoId)
            _messages.tryEmit("Removed from listening history")
        }
    }

    fun clearRecentlyPlayed() {
        viewModelScope.launch {
            repository.clearRecentlyPlayed()
            _messages.tryEmit("Listening history cleared")
        }
    }

    fun resetAllStats() {
        viewModelScope.launch {
            repository.resetAllPlayCounts()
            _messages.tryEmit("Play counts reset")
        }
    }

    fun playTrack(track: Track, contextQueue: List<Track>? = null) {
        playerController.playTrack(track, contextQueue)
        if (!preferences.settings.value.offlineModeOnly && !LocalAudioImporter.isLocalTrackId(track.videoId)) {
            loadLyricsFor(track.videoId)
        } else {
            lyricsJob?.cancel()
            _lyricsText.value = null
            _isLoadingLyrics.value = false
        }
    }

    fun startRadioFromTrack(track: Track) {
        if (LocalAudioImporter.isLocalTrackId(track.videoId)) {
            _messages.tryEmit("Radio is only available for online tracks")
            return
        }
        if (preferences.settings.value.offlineModeOnly) {
            _messages.tryEmit("Go online to start radio")
            return
        }
        // Playing with single-track queue triggers auto radio expansion in PlayerController
        playerController.playTrack(track, listOf(track))
        loadLyricsFor(track.videoId)
        _messages.tryEmit("Starting radio from \"${track.title}\"")
    }

    fun retryPlayback() {
        playerController.retryCurrentTrack()
    }

    fun toggleLike(track: Track) {
        viewModelScope.launch {
            val nowLiked = repository.toggleLike(track)
            if (nowLiked && preferences.settings.value.autoDownloadLiked && !offlineVideoIds.value.contains(track.videoId)) {
                downloadManager.enqueueDownload(track)
            }
        }
    }

    fun addToQueue(track: Track): QueueAddResult = playerController.addToQueue(track)

    fun playNext(track: Track): QueueAddResult = playerController.playNext(track)

    fun removeFromQueue(videoId: String) {
        playerController.removeFromQueue(videoId)
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        playerController.moveQueueItem(fromIndex, toIndex)
    }

    fun shuffleUpcomingQueue() {
        playerController.shuffleUpcomingQueue()
        _messages.tryEmit("Upcoming queue shuffled")
    }

    fun clearUpcomingQueue() {
        playerController.clearUpcomingQueue()
        _messages.tryEmit("Upcoming queue cleared")
    }

    fun saveQueueAsPlaylist(context: Context, name: String, description: String = "", coverUri: Uri? = null) {
        saveTracksAsPlaylist(context, name, description, playbackState.value.queue, coverUri)
    }

    fun saveTracksAsPlaylist(
        context: Context,
        name: String,
        description: String = "",
        tracks: List<Track>,
        coverUri: Uri? = null
    ) {
        if (name.isBlank() || tracks.isEmpty()) return
        val appContext = context.applicationContext
        viewModelScope.launch {
            val playlistId = repository.createPlaylist(name, description)
            tracks.forEach { repository.addTrackToPlaylist(playlistId, it) }
            if (coverUri != null) {
                ImageStorageManager.savePlaylistCover(appContext, playlistId, coverUri)
                    .onSuccess { path -> repository.updatePlaylistCover(playlistId, path) }
            }
            _messages.tryEmit("Saved ${tracks.size} tracks to \"${name.trim()}\"")
        }
    }

    fun setSleepTimer(option: SleepTimerOption) {
        playerController.setSleepTimer(option)
        val msg = when (option) {
            SleepTimerOption.OFF -> "Sleep timer turned off"
            SleepTimerOption.END_OF_TRACK -> "Sleep timer set for end of track"
            SleepTimerOption.CUSTOM -> return
            else -> "Sleep timer set for ${option.label}"
        }
        _messages.tryEmit(msg)
    }

    fun setCustomSleepTimerMinutes(minutes: Int) {
        val clamped = minutes.coerceIn(1, 240)
        playerController.setCustomSleepTimerMinutes(clamped)
        _messages.tryEmit("Sleep timer set for $clamped min")
    }

    fun extendSleepTimer() {
        playerController.extendSleepTimerByMinutes(5)
        _messages.tryEmit("Sleep timer extended by 5 min")
    }

    // Offline Downloads
    fun downloadTrack(track: Track) {
        when (downloadManager.enqueueDownload(track)) {
            DownloadStartResult.Started -> _messages.tryEmit("Downloading \"${track.title}\"…")
            DownloadStartResult.AlreadyDownloaded -> _messages.tryEmit("Already saved offline")
            DownloadStartResult.AlreadyInProgress -> _messages.tryEmit("Download already in progress")
            DownloadStartResult.BlockedByWifiOnly -> _messages.tryEmit("Wi-Fi only mode is enabled in Settings")
            DownloadStartResult.InvalidTrack -> _messages.tryEmit("Invalid track ID — cannot download")
        }
    }

    fun downloadAll(tracks: List<Track>) {
        val offlineIds = offlineVideoIds.value
        val toDownload = tracks.filterNot {
            offlineIds.contains(it.videoId) || LocalAudioImporter.isLocalTrackId(it.videoId)
        }
        if (toDownload.isEmpty()) {
            _messages.tryEmit("All online tracks are already saved offline")
            return
        }
        var started = 0
        var blockedWifi = false
        for (track in toDownload) {
            when (downloadManager.enqueueDownload(track)) {
                DownloadStartResult.Started -> started += 1
                DownloadStartResult.BlockedByWifiOnly -> {
                    blockedWifi = true
                    break
                }
                else -> Unit
            }
        }
        if (blockedWifi) {
            _messages.tryEmit("Connect to Wi-Fi or disable Wi-Fi-only in Settings")
        } else if (started > 0) {
            _messages.tryEmit("Downloading $started tracks for offline listening")
        }
    }

    fun cancelDownload(videoId: String) {
        downloadManager.cancelDownload(videoId)
        _messages.tryEmit("Download cancelled")
    }

    fun removeOfflineTrack(videoId: String) {
        viewModelScope.launch {
            downloadManager.removeOfflineTrack(videoId)
            _messages.tryEmit("Removed from offline downloads")
        }
    }

    fun removeAllOfflineTracks() {
        viewModelScope.launch {
            downloadManager.removeAllOfflineTracks()
            _messages.tryEmit("All offline downloads removed")
        }
    }

    fun verifyAndRepairOfflineStorage() {
        viewModelScope.launch {
            val report = downloadManager.verifyAndRepairStorage()
            if (report.orphanFilesRemoved == 0 && report.staleDbRowsRemoved == 0) {
                _messages.tryEmit("Offline storage is healthy")
            } else {
                _messages.tryEmit(
                    "Cleaned ${report.orphanFilesRemoved} orphan file(s), ${report.staleDbRowsRemoved} stale ref(s) (${formatFileSize(report.reclaimedBytes)})"
                )
            }
        }
    }

    fun importLocalAudioUris(context: Context, uris: List<Uri>) {
        if (uris.isEmpty()) return
        val appContext = context.applicationContext
        viewModelScope.launch {
            val result = LocalAudioImporter.importUris(appContext, uris, repository)
            val msg = when {
                result.importedCount > 0 && result.failedCount == 0 ->
                    "Imported ${result.importedCount} local audio file${if (result.importedCount == 1) "" else "s"}"
                result.importedCount > 0 && result.failedCount > 0 ->
                    "Imported ${result.importedCount}, failed ${result.failedCount}"
                else -> "Could not import selected audio file(s)"
            }
            _messages.tryEmit(msg)
        }
    }

    // Playlists
    fun createPlaylist(
        context: Context,
        name: String,
        description: String = "",
        initialTrack: Track? = null,
        coverUri: Uri? = null
    ) {
        if (name.isBlank()) return
        val appContext = context.applicationContext
        viewModelScope.launch {
            val playlistId = repository.createPlaylist(name, description)
            if (initialTrack != null) {
                repository.addTrackToPlaylist(playlistId, initialTrack)
            }
            if (coverUri != null) {
                ImageStorageManager.savePlaylistCover(appContext, playlistId, coverUri)
                    .onSuccess { path ->
                        repository.updatePlaylistCover(playlistId, path)
                    }
                    .onFailure { err ->
                        _messages.tryEmit("Playlist created, but cover failed: ${err.message ?: "error"}")
                    }
            }
        }
    }

    fun updatePlaylist(
        context: Context,
        playlistId: Long,
        name: String,
        description: String,
        newCoverUri: Uri? = null,
        removeCover: Boolean = false
    ) {
        if (name.isBlank()) return
        val appContext = context.applicationContext
        viewModelScope.launch {
            repository.updatePlaylist(playlistId, name, description)
            when {
                newCoverUri != null -> {
                    ImageStorageManager.savePlaylistCover(appContext, playlistId, newCoverUri)
                        .onSuccess { path ->
                            val oldPath = repository.updatePlaylistCover(playlistId, path)
                            if (oldPath != path) {
                                ImageStorageManager.deleteStoredImage(appContext, oldPath)
                            }
                            _messages.tryEmit("Playlist & cover updated")
                        }
                        .onFailure { err ->
                            _messages.tryEmit("Playlist saved, cover failed: ${err.message ?: "error"}")
                        }
                }
                removeCover -> {
                    val oldPath = repository.updatePlaylistCover(playlistId, null)
                    ImageStorageManager.deleteStoredImage(appContext, oldPath)
                    _messages.tryEmit("Playlist updated & cover removed")
                }
                else -> _messages.tryEmit("Playlist updated")
            }
        }
    }

    fun updatePlaylistCoverFromUri(context: Context, playlistId: Long, uri: Uri) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            ImageStorageManager.savePlaylistCover(appContext, playlistId, uri)
                .onSuccess { path ->
                    val oldPath = repository.updatePlaylistCover(playlistId, path)
                    if (oldPath != path) {
                        ImageStorageManager.deleteStoredImage(appContext, oldPath)
                    }
                    _messages.tryEmit("Playlist cover updated")
                }
                .onFailure { err ->
                    _messages.tryEmit("Cover update failed: ${err.message ?: "error"}")
                }
        }
    }

    fun togglePlaylistPinned(playlist: LocalPlaylist) {
        viewModelScope.launch {
            val next = !playlist.isPinned
            repository.setPlaylistPinned(playlist.id, next)
            _messages.tryEmit(if (next) "Pinned \"${playlist.name}\"" else "Unpinned \"${playlist.name}\"")
        }
    }

    fun duplicatePlaylist(playlist: LocalPlaylist) {
        viewModelScope.launch {
            val copyId = repository.duplicatePlaylist(playlist.id)
            if (copyId != null) {
                _messages.tryEmit("Duplicated \"${playlist.name}\"")
            }
        }
    }

    fun deletePlaylist(context: Context, playlistId: Long) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            val oldCover = repository.deletePlaylist(playlistId)
            ImageStorageManager.deleteStoredImage(appContext, oldCover)
        }
    }

    // Profile
    fun updateProfileName(name: String) {
        val clean = name.trim().take(60)
        preferences.update { it.copy(profileName = clean) }
        _messages.tryEmit(if (clean.isNotEmpty()) "Profile name updated" else "Profile name cleared")
    }

    fun setProfilePhotoFromUri(context: Context, uri: Uri) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            ImageStorageManager.saveProfilePhoto(appContext, uri)
                .onSuccess { newPath ->
                    val oldPath = preferences.settings.value.profilePhotoPath
                    preferences.update { it.copy(profilePhotoPath = newPath) }
                    if (oldPath != newPath) {
                        ImageStorageManager.deleteStoredImage(appContext, oldPath)
                    }
                    _messages.tryEmit("Profile photo updated")
                }
                .onFailure { err ->
                    _messages.tryEmit("Profile photo failed: ${err.message ?: "error"}")
                }
        }
    }

    fun removeProfilePhoto(context: Context) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            val oldPath = preferences.settings.value.profilePhotoPath
            preferences.update { it.copy(profilePhotoPath = null) }
            ImageStorageManager.deleteStoredImage(appContext, oldPath)
            _messages.tryEmit("Profile photo removed")
        }
    }

    fun addTrackToPlaylist(playlistId: Long, track: Track) {
        viewModelScope.launch {
            repository.addTrackToPlaylist(playlistId, track)
        }
    }

    fun removeTrackFromPlaylist(playlistId: Long, videoId: String) {
        viewModelScope.launch {
            repository.removeTrackFromPlaylist(playlistId, videoId)
        }
    }

    fun observePlaylistDetail(playlistId: Long) = repository.observePlaylistTracks(playlistId)

    suspend fun exportBackupJson(): String = repository.exportLibraryBackupJson()

    fun importBackupJson(rawJson: String) {
        viewModelScope.launch {
            repository.importLibraryBackupJson(rawJson)
                .onSuccess { summary ->
                    _messages.tryEmit(
                        "Imported ${summary.likedImported} liked, ${summary.playlistsImported} playlists (${summary.tracksImported} tracks)"
                    )
                }
                .onFailure { err ->
                    _messages.tryEmit("Import failed: ${err.message ?: "invalid backup"}")
                }
        }
    }

    suspend fun loadTrackDetails(track: Track): TrackDetailsInfo {
        val entity = repository.getTrackEntity(track.videoId)
        val offline = repository.getOfflineTrackInfo(track.videoId)
        val activeCodec = if (playbackState.value.currentTrack?.videoId == track.videoId) {
            playbackState.value.codecLabel
        } else ""
        return TrackDetailsInfo(
            track = track,
            playCount = entity?.playCount ?: track.playCount,
            isOffline = offline != null,
            codecLabel = offline?.codecLabel ?: activeCodec,
            fileSizeBytes = offline?.fileSizeBytes
        )
    }

    // Settings
    fun updateAudioQuality(quality: AudioQuality) {
        preferences.update { it.copy(audioQuality = quality) }
        _messages.tryEmit("Audio quality: ${quality.label}")
    }

    fun setAutoPlayRadio(enabled: Boolean) {
        preferences.update { it.copy(autoPlayRadio = enabled) }
    }

    fun setAutoSkipOnError(enabled: Boolean) {
        preferences.update { it.copy(autoSkipOnError = enabled) }
    }

    fun setKeepPlayingInBackground(enabled: Boolean) {
        preferences.update { it.copy(keepPlayingInBackground = enabled) }
    }

    fun setSoundPreset(preset: SoundPreset) {
        preferences.update { it.copy(soundPreset = preset) }
        _messages.tryEmit("Sound preset: ${preset.label}")
    }

    fun setBassBoostLevel(level: Int) {
        preferences.update { it.copy(bassBoostLevel = level.coerceIn(0, 10)) }
    }

    fun setVirtualizerLevel(level: Int) {
        preferences.update { it.copy(virtualizerLevel = level.coerceIn(0, 10)) }
    }

    fun setPlaybackPitch(pitch: Float) {
        preferences.update { it.copy(playbackPitch = pitch.coerceIn(0.8f, 1.2f)) }
    }

    fun setHideExplicit(enabled: Boolean) {
        preferences.update { it.copy(hideExplicit = enabled) }
    }

    fun setPureAmoled(enabled: Boolean) {
        preferences.update { it.copy(pureAmoledNoTint = enabled) }
    }

    fun setWifiOnlyDownloads(enabled: Boolean) {
        preferences.update { it.copy(wifiOnlyDownloads = enabled) }
    }

    fun setOfflineModeOnly(enabled: Boolean) {
        preferences.update { it.copy(offlineModeOnly = enabled) }
        if (enabled) {
            _homeFilter.value = HomeFilter.OFFLINE
            _messages.tryEmit("Offline Mode enabled — streaming disabled")
        } else {
            _homeFilter.value = HomeFilter.ALL
            loadHomeFeed()
            _messages.tryEmit("Offline Mode disabled")
        }
    }

    fun setAutoDownloadLiked(enabled: Boolean) {
        preferences.update { it.copy(autoDownloadLiked = enabled) }
    }

    fun setSleepTimerFadeOut(enabled: Boolean) {
        preferences.update { it.copy(sleepTimerFadeOut = enabled) }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        preferences.update { it.copy(hapticsEnabled = enabled) }
    }

    fun setSkipSilence(enabled: Boolean) {
        preferences.update { it.copy(skipSilence = enabled) }
    }

    fun setCrossfeedEnabled(enabled: Boolean) {
        preferences.update { it.copy(crossfeedEnabled = enabled) }
        _messages.tryEmit(if (enabled) "Headphone Crossfeed (BS2B) enabled" else "Headphone Crossfeed disabled")
    }

    fun setSoftLimiterEnabled(enabled: Boolean) {
        preferences.update { it.copy(softLimiterEnabled = enabled) }
        _messages.tryEmit(if (enabled) "Soft-Knee Peak Limiter enabled" else "Soft-Knee Peak Limiter disabled")
    }

    fun setPlaybackSpeed(speed: Float) {
        preferences.update { it.copy(playbackSpeed = speed.coerceIn(0.75f, 2.0f)) }
    }

    fun cyclePlaybackSpeed() {
        val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
        val current = preferences.settings.value.playbackSpeed
        val idx = speeds.indexOfFirst { kotlin.math.abs(it - current) < 0.01f }
        val next = speeds[(idx + 1) % speeds.size]
        setPlaybackSpeed(next)
        _messages.tryEmit("Speed: ${next}x")
    }

    fun setLoudnessBoostDb(db: Int) {
        preferences.update { it.copy(loudnessBoostDb = db.coerceIn(0, 6)) }
    }

    fun setLyricsFontSize(size: LyricsFontSize) {
        preferences.update { it.copy(lyricsFontSize = size) }
    }

    fun setAccentPreset(preset: AccentPreset) {
        preferences.update { it.copy(accentPreset = preset) }
    }

    fun clearStreamCache() {
        val cleared = repository.clearStreamCache()
        _messages.tryEmit("Cleared $cleared cached stream URL${if (cleared == 1) "" else "s"} & lyrics cache")
    }

    fun resetAllSettings() {
        preferences.resetToDefaults()
        _messages.tryEmit("All settings reset to default")
    }

    fun notifyMessage(message: String) {
        _messages.tryEmit(message)
    }

    fun loadLyricsFor(videoId: String, forceRefresh: Boolean = false) {
        lyricsJob?.cancel()
        _lyricsText.value = null
        if (LocalAudioImporter.isLocalTrackId(videoId) || preferences.settings.value.offlineModeOnly) {
            _isLoadingLyrics.value = false
            return
        }
        lyricsJob = viewModelScope.launch {
            _isLoadingLyrics.value = true
            try {
                val result = repository.getLyrics(videoId, forceRefresh = forceRefresh)
                if (playbackState.value.currentTrack?.videoId == videoId) {
                    _lyricsText.value = result
                }
            } finally {
                if (playbackState.value.currentTrack?.videoId == videoId) {
                    _isLoadingLyrics.value = false
                }
            }
        }
    }
}

class VibyViewModelFactory(
    private val repository: MusicRepository,
    private val playerController: PlayerController,
    private val preferences: VibyPreferences,
    private val downloadManager: OfflineDownloadManager
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(VibyViewModel::class.java)) {
            return VibyViewModel(repository, playerController, preferences, downloadManager) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
