package com.viby.music.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.datasource.HttpDataSource
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.viby.music.data.local.VibyPreferences
import com.viby.music.data.model.RepeatMode
import com.viby.music.data.model.SleepTimerOption
import com.viby.music.data.model.Track
import com.viby.music.data.offline.LocalAudioImporter
import com.viby.music.data.repository.MusicRepository
import com.viby.music.ui.util.formatSampleRateLabel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

enum class QueueAddResult {
    ADDED,
    ALREADY_IN_QUEUE
}

data class PlaybackState(
    val currentTrack: Track? = null,
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val codecLabel: String = "",
    val isPlayingOffline: Boolean = false,
    val errorMessage: String? = null,
    val sleepTimerOption: SleepTimerOption = SleepTimerOption.OFF,
    val sleepTimerRemainingSec: Int? = null
)

class PlayerController(
    private val context: Context,
    private val repository: MusicRepository,
    private val preferences: VibyPreferences
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var mediaController: MediaController? = null
    private var controllerDeferred = CompletableDeferred<MediaController>()
    private var connectFailed = false
    private var progressJob: Job? = null
    private var playJob: Job? = null
    private var radioJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var retryCount = 0
    private var consecutiveAutoSkips = 0
    private var hasLoadedMediaItem = false
    private var lastSavedAtMs = 0L
    private var recordedPlayTrackKey: String? = null
    private var reportedSuccessTrackKey: String? = null
    private var currentStreamClientName: String? = null

    private val _state = MutableStateFlow(
        PlaybackState(
            shuffleEnabled = preferences.loadShuffleEnabled(),
            repeatMode = preferences.loadRepeatMode()
        )
    )
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    init {
        connectService()
        restoreLastSession()
    }

    private fun restoreLastSession() {
        scope.launch {
            val saved = preferences.loadLastSession() ?: return@launch
            val track = repository.getTrackDomainById(saved.videoId) ?: return@launch
            val restoredQueue = saved.queueVideoIds
                .mapNotNull { id -> if (id == track.videoId) track else repository.getTrackDomainById(id) }
                .distinctBy { it.videoId }
                .ifEmpty { listOf(track) }
            val restoredIndex = restoredQueue.indexOfFirst { it.videoId == track.videoId }.coerceAtLeast(0)
            val isOffline = repository.hasValidOfflineFile(track.videoId)
            _state.update { current ->
                if (current.currentTrack != null) return@update current
                current.copy(
                    currentTrack = track,
                    queue = restoredQueue,
                    currentIndex = restoredIndex,
                    positionMs = saved.positionMs.coerceAtMost(track.durationMs.takeIf { d -> d > 0L } ?: Long.MAX_VALUE),
                    durationMs = track.durationMs,
                    isPlayingOffline = isOffline
                )
            }
        }
    }

    private fun connectService() {
        connectFailed = false
        val currentDeferred = controllerDeferred
        scope.launch {
            runCatching {
                val token = SessionToken(context, ComponentName(context, MusicPlaybackService::class.java))
                val controller = MediaController.Builder(context, token)
                    .setListener(object : MediaController.Listener {
                        override fun onDisconnected(controller: MediaController) {
                            mediaController = null
                            hasLoadedMediaItem = false
                            connectFailed = true
                            stopProgressPolling()
                            controllerDeferred = CompletableDeferred()
                            _state.update { it.copy(isPlaying = false, isBuffering = false) }
                        }
                    })
                    .buildAsync()
                    .await()
                mediaController = controller
                attachListener(controller)
                currentDeferred.complete(controller)
            }.onFailure { err ->
                connectFailed = true
                currentDeferred.completeExceptionally(err)
            }
        }
    }

    private suspend fun awaitController(): MediaController? {
        mediaController?.let { return it }
        if (connectFailed) {
            controllerDeferred = CompletableDeferred()
            connectService()
        }
        return withTimeoutOrNull(8_000L) {
            runCatching { controllerDeferred.await() }.getOrNull()
        }
    }

    private fun attachListener(controller: MediaController) {
        controller.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying && !hasLoadedMediaItem) return
                _state.update { it.copy(isPlaying = isPlaying) }
                if (isPlaying) {
                    startProgressPolling()
                } else {
                    stopProgressPolling()
                    persistSession(force = true)
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    retryCount = 0
                    consecutiveAutoSkips = 0
                    val activeTrack = _state.value.currentTrack
                    val clientName = currentStreamClientName
                    if (activeTrack != null && !clientName.isNullOrBlank() && reportedSuccessTrackKey != activeTrack.videoId) {
                        reportedSuccessTrackKey = activeTrack.videoId
                        repository.reportStreamSuccess(clientName)
                    }
                }
                val buffering = playbackState == Player.STATE_BUFFERING
                val duration = controller.duration.takeIf { it > 0L } ?: _state.value.durationMs
                val position = controller.currentPosition.coerceAtLeast(0L)
                _state.update {
                    it.copy(
                        isBuffering = buffering,
                        positionMs = position,
                        durationMs = duration
                    )
                }

                if (playbackState == Player.STATE_ENDED) {
                    handleTrackEnded()
                }
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                _state.update {
                    it.copy(positionMs = newPosition.positionMs.coerceAtLeast(0L))
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                val audioFormat = tracks.groups
                    .firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
                    ?.let { group ->
                        (0 until group.length)
                            .firstOrNull { group.isTrackSelected(it) }
                            ?.let { group.getTrackFormat(it) }
                    } ?: return

                val liveLabel = formatLiveCodecLabel(audioFormat, _state.value.codecLabel)
                if (!liveLabel.isNullOrBlank() && liveLabel != _state.value.codecLabel) {
                    _state.update { it.copy(codecLabel = liveLabel) }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val track = _state.value.currentTrack ?: return
                val isLocal = LocalAudioImporter.isLocalTrackId(track.videoId)
                val resumePosition = controller.currentPosition.coerceAtLeast(0L)
                val httpCode = findHttpResponseCode(error)
                if (!isLocal) {
                    repository.reportStreamFailure(track.videoId, currentStreamClientName, httpCode)
                    currentStreamClientName = null
                }

                if (!isLocal && !preferences.settings.value.offlineModeOnly && retryCount < MAX_STREAM_RETRIES) {
                    retryCount += 1
                    loadAndPlayStream(
                        track = track,
                        forceRefresh = true,
                        seekPositionMs = resumePosition
                    )
                } else if (preferences.settings.value.autoSkipOnError && hasNextTrack() && consecutiveAutoSkips < MAX_CONSECUTIVE_AUTO_SKIPS) {
                    consecutiveAutoSkips += 1
                    _events.tryEmit("Skipped \"${track.title}\" (playback error)")
                    skipNext()
                } else {
                    consecutiveAutoSkips = 0
                    hasLoadedMediaItem = false
                    stopProgressPolling()
                    val msg = if (isLocal) {
                        "Local file could not be read. Check if it was moved or deleted."
                    } else {
                        if (httpCode != null) {
                            "Playback failed (HTTP $httpCode). Tap Retry."
                        } else {
                            "Playback failed (${error.errorCodeName}). Tap Retry."
                        }
                    }
                    _state.update {
                        it.copy(
                            isBuffering = false,
                            isPlaying = false,
                            errorMessage = msg
                        )
                    }
                }
            }
        })
    }

    fun playTrack(track: Track, newQueue: List<Track>? = null, startPositionMs: Long = 0L) {
        val rawQueue = when {
            !newQueue.isNullOrEmpty() -> newQueue
            _state.value.queue.any { it.videoId == track.videoId } -> _state.value.queue
            else -> listOf(track)
        }
        val queue = rawQueue.distinctBy { it.videoId }
        val index = queue.indexOfFirst { it.videoId == track.videoId }.coerceAtLeast(0)

        retryCount = 0
        hasLoadedMediaItem = false
        recordedPlayTrackKey = null
        reportedSuccessTrackKey = null
        currentStreamClientName = null
        stopProgressPolling()
        mediaController?.pause()
        restoreVolume()

        _state.update {
            it.copy(
                currentTrack = track,
                queue = queue,
                currentIndex = index,
                isPlaying = false,
                isBuffering = true,
                positionMs = startPositionMs.coerceAtLeast(0L),
                durationMs = track.durationMs,
                codecLabel = "",
                isPlayingOffline = false,
                errorMessage = null
            )
        }

        preferences.saveLastSession(track.videoId, startPositionMs, queue.map { it.videoId })

        loadAndPlayStream(track = track, forceRefresh = false, seekPositionMs = startPositionMs)

        radioJob?.cancel()
        val settings = preferences.settings.value
        val isLocal = LocalAudioImporter.isLocalTrackId(track.videoId)
        if (!isLocal && queue.size <= 1 && settings.autoPlayRadio && !settings.offlineModeOnly) {
            radioJob = scope.launch {
                repository.getRadioUpNext(track.videoId).onSuccess { radioTracks ->
                    val hideExplicit = preferences.settings.value.hideExplicit
                    val filtered = if (hideExplicit) radioTracks.filterNot { it.isExplicit } else radioTracks
                    if (filtered.isNotEmpty()) {
                        _state.update { current ->
                            if (current.currentTrack?.videoId == track.videoId) {
                                val merged = (current.queue + filtered).distinctBy { it.videoId }
                                val activeIdx = merged.indexOfFirst { it.videoId == track.videoId }.coerceAtLeast(0)
                                current.copy(queue = merged, currentIndex = activeIdx)
                            } else {
                                current
                            }
                        }
                        persistSession(force = true)
                    }
                }
            }
        }
    }

    fun retryCurrentTrack() {
        val track = _state.value.currentTrack ?: return
        retryCount = 0
        restoreVolume()
        _state.update {
            it.copy(
                isBuffering = true,
                errorMessage = null,
                codecLabel = "",
                isPlayingOffline = false
            )
        }
        loadAndPlayStream(
            track = track,
            forceRefresh = true,
            seekPositionMs = _state.value.positionMs.coerceAtLeast(0L)
        )
    }

    private fun loadAndPlayStream(
        track: Track,
        forceRefresh: Boolean,
        seekPositionMs: Long
    ) {
        playJob?.cancel()
        playJob = scope.launch {
            val settings = preferences.settings.value
            val source = repository.resolvePlaybackSource(
                videoId = track.videoId,
                preferredQuality = settings.audioQuality,
                offlineModeOnly = settings.offlineModeOnly,
                forceRefresh = forceRefresh
            )
            if (_state.value.currentTrack?.videoId != track.videoId) return@launch

            if (source == null) {
                hasLoadedMediaItem = false
                if (preferences.settings.value.autoSkipOnError && hasNextTrack() && !forceRefresh && consecutiveAutoSkips < MAX_CONSECUTIVE_AUTO_SKIPS) {
                    consecutiveAutoSkips += 1
                    _events.tryEmit("Skipped \"${track.title}\" (unavailable)")
                    skipNext()
                    return@launch
                }
                consecutiveAutoSkips = 0
                stopProgressPolling()
                mediaController?.pause()
                val msg = if (settings.offlineModeOnly) {
                    "Offline Mode is on — download this track first."
                } else {
                    val diag = repository.lastStreamError
                    if (!diag.isNullOrBlank()) "Stream unavailable ($diag)" else "Audio stream unavailable for this track."
                }
                _state.update {
                    it.copy(
                        isBuffering = false,
                        isPlaying = false,
                        errorMessage = msg
                    )
                }
                return@launch
            }

            val controller = awaitController()
            if (_state.value.currentTrack?.videoId != track.videoId) return@launch

            if (controller == null) {
                hasLoadedMediaItem = false
                _state.update {
                    it.copy(
                        isBuffering = false,
                        isPlaying = false,
                        errorMessage = "Playback service unavailable. Tap Retry."
                    )
                }
                return@launch
            }

            val metadataBuilder = MediaMetadata.Builder()
                .setTitle(track.title)
                .setArtist(track.artist)
                .setAlbumTitle(track.album)
            if (track.thumbnailUrl.isNotBlank()) {
                metadataBuilder.setArtworkUri(Uri.parse(track.thumbnailUrl))
            }

            val mediaItem = MediaItem.Builder()
                .setMediaId(track.videoId)
                .setUri(source.uriString)
                .setMediaMetadata(metadataBuilder.build())
                .build()

            if (source.userAgent.isNotBlank() || source.webOrigin.isNotBlank()) {
                (context.applicationContext as? com.viby.music.VibyApplication)
                    ?.registerStreamHeaders(source.uriString, source.userAgent, source.webOrigin)
            }
            currentStreamClientName = source.clientName.takeIf { it.isNotBlank() }

            if (recordedPlayTrackKey != track.videoId) {
                recordedPlayTrackKey = track.videoId
                scope.launch {
                    repository.recordPlay(track)
                }
            }

            controller.volume = 1.0f
            hasLoadedMediaItem = true
            controller.setMediaItem(mediaItem, seekPositionMs)
            controller.prepare()
            controller.play()
            _state.update {
                it.copy(
                    codecLabel = source.codecLabel,
                    isPlayingOffline = source.isOffline,
                    errorMessage = null
                )
            }
        }
    }

    fun addToQueue(track: Track): QueueAddResult {
        if (_state.value.currentTrack == null) {
            playTrack(track, listOf(track))
            return QueueAddResult.ADDED
        }
        var result = QueueAddResult.ALREADY_IN_QUEUE
        _state.update { current ->
            if (current.queue.any { it.videoId == track.videoId }) {
                result = QueueAddResult.ALREADY_IN_QUEUE
                current
            } else {
                result = QueueAddResult.ADDED
                current.copy(queue = current.queue + track)
            }
        }
        return result
    }

    fun playNext(track: Track): QueueAddResult {
        val current = _state.value
        if (current.currentTrack == null) {
            playTrack(track, listOf(track))
            return QueueAddResult.ADDED
        }
        if (current.currentTrack.videoId == track.videoId) {
            return QueueAddResult.ALREADY_IN_QUEUE
        }
        _state.update { state ->
            val without = state.queue.filterNot { it.videoId == track.videoId }.toMutableList()
            val activeIdx = state.currentTrack?.let { active ->
                without.indexOfFirst { it.videoId == active.videoId }
            } ?: -1
            val insertIdx = (activeIdx + 1).coerceIn(0, without.size)
            without.add(insertIdx, track)
            state.copy(queue = without, currentIndex = activeIdx.coerceAtLeast(0))
        }
        return QueueAddResult.ADDED
    }

    fun removeFromQueue(videoId: String) {
        _state.update { current ->
            if (current.currentTrack?.videoId == videoId) return@update current
            val updated = current.queue.filterNot { it.videoId == videoId }
            val newIndex = current.currentTrack?.let { active ->
                updated.indexOfFirst { it.videoId == active.videoId }
            } ?: -1
            current.copy(queue = updated, currentIndex = newIndex)
        }
        persistSession(force = true)
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        _state.update { current ->
            if (fromIndex !in current.queue.indices || toIndex !in current.queue.indices || fromIndex == toIndex) {
                return@update current
            }
            val mutable = current.queue.toMutableList()
            val item = mutable.removeAt(fromIndex)
            mutable.add(toIndex, item)
            val newActiveIdx = current.currentTrack?.let { active ->
                mutable.indexOfFirst { it.videoId == active.videoId }
            } ?: -1
            current.copy(queue = mutable, currentIndex = newActiveIdx)
        }
        persistSession(force = true)
    }

    fun shuffleUpcomingQueue() {
        _state.update { current ->
            val active = current.currentTrack ?: return@update current
            if (current.queue.size <= 2) return@update current
            val others = current.queue.filterNot { it.videoId == active.videoId }.shuffled()
            current.copy(queue = listOf(active) + others, currentIndex = 0)
        }
        persistSession(force = true)
    }

    fun clearUpcomingQueue() {
        _state.update { current ->
            val active = current.currentTrack ?: return@update current
            current.copy(queue = listOf(active), currentIndex = 0)
        }
        persistSession(force = true)
    }

    fun setSleepTimer(option: SleepTimerOption) {
        when (option) {
            SleepTimerOption.OFF -> {
                cancelSleepTimerJob()
                restoreVolume()
                _state.update { it.copy(sleepTimerOption = SleepTimerOption.OFF, sleepTimerRemainingSec = null) }
            }
            SleepTimerOption.END_OF_TRACK -> {
                cancelSleepTimerJob()
                restoreVolume()
                _state.update { it.copy(sleepTimerOption = SleepTimerOption.END_OF_TRACK, sleepTimerRemainingSec = null) }
            }
            SleepTimerOption.CUSTOM -> Unit
            else -> {
                val mins = option.minutes ?: return
                startSleepCountdown(option, mins * 60)
            }
        }
    }

    fun setCustomSleepTimerMinutes(minutes: Int) {
        val clamped = minutes.coerceIn(1, 240)
        startSleepCountdown(SleepTimerOption.CUSTOM, clamped * 60)
    }

    fun extendSleepTimerByMinutes(minutes: Int) {
        val currentRemaining = _state.value.sleepTimerRemainingSec ?: return
        val newRemaining = (currentRemaining + minutes * 60).coerceAtMost(240 * 60)
        restoreVolume()
        startSleepCountdown(_state.value.sleepTimerOption, newRemaining)
    }

    private fun startSleepCountdown(option: SleepTimerOption, totalSeconds: Int) {
        cancelSleepTimerJob()
        restoreVolume()
        _state.update { it.copy(sleepTimerOption = option, sleepTimerRemainingSec = totalSeconds) }
        sleepTimerJob = scope.launch {
            var remaining = totalSeconds
            while (remaining > 0 && isActive) {
                if (preferences.settings.value.sleepTimerFadeOut && remaining <= FADE_OUT_SECONDS) {
                    val targetVolume = (remaining.toFloat() / FADE_OUT_SECONDS.toFloat()).coerceIn(0.05f, 1.0f)
                    mediaController?.volume = targetVolume
                } else {
                    mediaController?.volume = 1.0f
                }
                delay(1000L)
                remaining -= 1
                _state.update { it.copy(sleepTimerRemainingSec = remaining) }
            }
            stopPlaybackForSleepTimer()
        }
    }

    private fun stopPlaybackForSleepTimer() {
        mediaController?.let { controller ->
            controller.playWhenReady = false
            controller.pause()
            controller.volume = 1.0f
        }
        persistSession(force = true)
        _state.update {
            it.copy(
                isPlaying = false,
                sleepTimerOption = SleepTimerOption.OFF,
                sleepTimerRemainingSec = null
            )
        }
        _events.tryEmit("Sleep timer finished — playback paused")
    }

    private fun cancelSleepTimerJob() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
    }

    private fun restoreVolume() {
        mediaController?.volume = 1.0f
    }

    fun togglePlayPause() {
        val current = _state.value
        val track = current.currentTrack ?: return
        val controller = mediaController

        if (controller == null || !hasLoadedMediaItem) {
            val hadError = current.errorMessage != null
            retryCount = 0
            restoreVolume()
            _state.update {
                it.copy(
                    isBuffering = true,
                    errorMessage = null,
                    codecLabel = if (hadError) "" else it.codecLabel,
                    isPlayingOffline = if (hadError) false else it.isPlayingOffline
                )
            }
            loadAndPlayStream(
                track = track,
                forceRefresh = hadError,
                seekPositionMs = current.positionMs.coerceAtLeast(0L)
            )
            return
        }

        restoreVolume()
        if (controller.isPlaying) {
            controller.pause()
        } else {
            if (controller.playbackState == Player.STATE_ENDED) {
                controller.seekTo(0L)
            }
            if (controller.currentMediaItem == null) {
                playTrack(track, current.queue, current.positionMs)
            } else {
                controller.play()
            }
        }
    }

    fun seekTo(positionMs: Long) {
        val dur = _state.value.durationMs
        val clamped = if (dur > 0L) positionMs.coerceIn(0L, dur) else positionMs.coerceAtLeast(0L)
        mediaController?.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped) }
        persistSession(force = true)
    }

    fun seekRelative(deltaMs: Long) {
        seekTo(_state.value.positionMs + deltaMs)
    }

    fun hasNextTrack(): Boolean {
        val current = _state.value
        return when {
            current.queue.isEmpty() -> false
            current.shuffleEnabled && current.queue.size > 1 -> true
            current.currentIndex + 1 < current.queue.size -> true
            current.repeatMode == RepeatMode.ALL -> true
            else -> false
        }
    }

    fun skipNext() {
        val current = _state.value
        if (current.queue.isEmpty()) return

        val nextIndex = when {
            current.shuffleEnabled && current.queue.size > 1 -> {
                (current.queue.indices - current.currentIndex).random()
            }
            current.currentIndex + 1 < current.queue.size -> current.currentIndex + 1
            current.repeatMode == RepeatMode.ALL -> 0
            else -> return
        }
        playTrack(current.queue[nextIndex], current.queue)
    }

    fun skipPrevious() {
        val current = _state.value
        val controller = mediaController
        if (controller != null && controller.currentPosition > 3500L) {
            controller.seekTo(0L)
            _state.update { it.copy(positionMs = 0L) }
            return
        }
        if (current.queue.isEmpty()) return
        val prevIndex = when {
            current.currentIndex > 0 -> current.currentIndex - 1
            current.repeatMode == RepeatMode.ALL -> current.queue.lastIndex
            else -> 0
        }
        playTrack(current.queue[prevIndex], current.queue)
    }

    fun toggleShuffle() {
        _state.update {
            val next = !it.shuffleEnabled
            preferences.savePlaybackMode(next, it.repeatMode)
            it.copy(shuffleEnabled = next)
        }
    }

    fun cycleRepeatMode() {
        _state.update {
            val next = when (it.repeatMode) {
                RepeatMode.OFF -> RepeatMode.ALL
                RepeatMode.ALL -> RepeatMode.ONE
                RepeatMode.ONE -> RepeatMode.OFF
            }
            preferences.savePlaybackMode(it.shuffleEnabled, next)
            it.copy(repeatMode = next)
        }
    }

    private fun handleTrackEnded() {
        val current = _state.value
        if (current.sleepTimerOption == SleepTimerOption.END_OF_TRACK) {
            stopPlaybackForSleepTimer()
            return
        }
        when (current.repeatMode) {
            RepeatMode.ONE -> {
                mediaController?.seekTo(0L)
                mediaController?.play()
            }
            else -> skipNext()
        }
    }

    fun persistCurrentSessionNow() {
        persistSession(force = true)
    }

    fun getUpNextPreview(): Track? {
        val current = _state.value
        return when {
            current.queue.size <= 1 -> null
            current.shuffleEnabled -> null
            current.currentIndex + 1 < current.queue.size -> current.queue[current.currentIndex + 1]
            current.repeatMode == RepeatMode.ALL -> current.queue.firstOrNull()
            else -> null
        }
    }

    fun getRemainingQueueDurationMs(): Long {
        val current = _state.value
        val currentRemaining = (current.durationMs - current.positionMs).coerceAtLeast(0L)
        val upcomingMs = if (current.currentIndex in 0 until current.queue.lastIndex) {
            current.queue.subList(current.currentIndex + 1, current.queue.size)
                .sumOf { it.durationMs.coerceAtLeast(0L) }
        } else {
            0L
        }
        return currentRemaining + upcomingMs
    }

    private fun formatLiveCodecLabel(format: Format, fallbackLabel: String): String? {
        val mime = format.sampleMimeType.orEmpty()
        val codec = when {
            mime.contains("flac", ignoreCase = true) -> "FLAC"
            mime.contains("alac", ignoreCase = true) -> "ALAC"
            mime.contains("raw", ignoreCase = true) || mime.contains("pcm", ignoreCase = true) -> "PCM"
            mime.contains("opus", ignoreCase = true) -> "OPUS"
            mime.contains("vorbis", ignoreCase = true) -> "OGG"
            mime.contains("mp4a", ignoreCase = true) || mime.contains("aac", ignoreCase = true) -> "AAC"
            mime.contains("mpeg", ignoreCase = true) -> "MP3"
            else -> fallbackLabel.substringBefore(' ').takeIf { it.isNotBlank() } ?: return null
        }
        val bitrateKbps = when {
            format.averageBitrate > 0 -> format.averageBitrate / 1000
            format.bitrate > 0 -> format.bitrate / 1000
            else -> 0
        }
        val bitratePart = if (bitrateKbps > 0) " ${bitrateKbps}K" else ""
        val rateLabel = formatSampleRateLabel(format.sampleRate)
        val ratePart = if (rateLabel.isNotEmpty()) " • $rateLabel" else ""
        val channelPart = when (format.channelCount) {
            1 -> " • Mono"
            2 -> " • Stereo"
            in 3..8 -> " • ${format.channelCount}ch"
            else -> ""
        }
        if (bitratePart.isEmpty() && ratePart.isEmpty() && channelPart.isEmpty()) return null
        return "$codec$bitratePart$ratePart$channelPart"
    }

    private fun persistSession(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastSavedAtMs < 5_000L) return
        val snapshot = _state.value
        val track = snapshot.currentTrack ?: return
        lastSavedAtMs = now
        preferences.saveLastSession(
            videoId = track.videoId,
            positionMs = snapshot.positionMs,
            queueVideoIds = snapshot.queue.map { it.videoId }
        )
    }

    private fun startProgressPolling() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val controller = mediaController
                if (controller != null) {
                    val pos = controller.currentPosition.coerceAtLeast(0L)
                    val dur = controller.duration.takeIf { it > 0L } ?: _state.value.durationMs
                    _state.update { it.copy(positionMs = pos, durationMs = dur) }
                    persistSession(force = false)
                }
                delay(400L)
            }
        }
    }

    private fun stopProgressPolling() {
        progressJob?.cancel()
        progressJob = null
    }

    private fun findHttpResponseCode(error: PlaybackException): Int? {
        var cause: Throwable? = error.cause
        var depth = 0
        while (cause != null && depth < 8) {
            if (cause is HttpDataSource.InvalidResponseCodeException) {
                return cause.responseCode
            }
            cause = cause.cause
            depth += 1
        }
        return null
    }

    companion object {
        private const val FADE_OUT_SECONDS = 10
        private const val MAX_CONSECUTIVE_AUTO_SKIPS = 3
        private const val MAX_STREAM_RETRIES = 3
    }
}
