package com.viby.music.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.viby.music.MainActivity
import com.viby.music.VibyApplication
import com.viby.music.R
import com.viby.music.data.model.SoundPreset
import com.viby.music.data.offline.LocalAudioImporter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
class MusicPlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var bassBoost: BassBoost? = null
    @Suppress("DEPRECATION")
    private var virtualizer: android.media.audiofx.Virtualizer? = null
    private var equalizer: Equalizer? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private data class AudioFxConfig(
        val skipSilence: Boolean,
        val crossfeedEnabled: Boolean,
        val softLimiterEnabled: Boolean,
        val speed: Float,
        val pitch: Float,
        val loudnessBoostDb: Int,
        val bassBoostLevel: Int,
        val virtualizerLevel: Int,
        val soundPreset: SoundPreset
    )

    override fun onCreate() {
        super.onCreate()

        // Configure monochrome notification icon & readable channel name for background playback
        val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
            .setChannelName(R.string.playback_channel_name)
            .build()
            .apply {
                setSmallIcon(R.drawable.ic_notification_moon)
            }
        setMediaNotificationProvider(notificationProvider)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val app = application as VibyApplication
        val initialSettings = app.preferences.settings.value

        // 32-bit float internal PCM pipeline + real DSP AudioProcessor (20Hz Butterworth HPF, BS2B crossfeed, tanh soft limiter, RMS/FFT metering)
        app.audioProcessor.crossfeedEnabled = initialSettings.crossfeedEnabled
        app.audioProcessor.softLimiterEnabled = initialSettings.softLimiterEnabled

        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(true)
                    .setEnableAudioTrackPlaybackParams(true)
                    .setAudioProcessors(arrayOf(app.audioProcessor))
                    .build()
            }
        }

        // Larger buffer headroom for stutter-free higher-bitrate Opus/AAC background playback
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 30_000,
                /* maxBufferMs = */ 120_000,
                /* bufferForPlaybackMs = */ 1_500,
                /* bufferForPlaybackAfterRebufferMs = */ 3_000
            )
            .build()

        // Match ExoPlayer HTTP User-Agent per request URI to avoid races during rapid track skips
        // Wrap inside DefaultDataSource so file:// (offline) and content:// (local FLAC/WAV) keep working
        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(30_000)
        val baseDataSourceFactory = DefaultDataSource.Factory(this, httpFactory)
        val dataSourceFactory = ResolvingDataSource.Factory(baseDataSourceFactory) { dataSpec ->
            val scheme = dataSpec.uri.scheme
            if (scheme.equals("https", ignoreCase = true) || scheme.equals("http", ignoreCase = true)) {
                val ua = app.resolveStreamUserAgent(dataSpec.uri.toString())
                val origin = app.resolveStreamOrigin(dataSpec.uri.toString())
                val host = dataSpec.uri.host.orEmpty()
                val headers = buildMap {
                    put("User-Agent", ua)
                    if (origin.isNotBlank()) {
                        put("Origin", origin)
                        put("Referer", "$origin/")
                    }
                    // googlevideo heavily throttles pure GET (~16-25 KB/s) but serves Range: bytes=0- at full speed (1+ MB/s)
                    if (host.endsWith("googlevideo.com", ignoreCase = true) &&
                        dataSpec.position == 0L &&
                        dataSpec.length == C.LENGTH_UNSET.toLong()
                    ) {
                        put("Range", "bytes=0-")
                    }
                }
                dataSpec.withAdditionalHeaders(headers)
            } else {
                dataSpec
            }
        }

        val exoPlayer = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
            .apply {
                skipSilenceEnabled = initialSettings.skipSilence
                playbackParameters = PlaybackParameters(
                    initialSettings.playbackSpeed.coerceIn(0.75f, 2.0f),
                    initialSettings.playbackPitch.coerceIn(0.8f, 1.2f)
                )
            }

        attachAudioEffects(
            audioSessionId = exoPlayer.audioSessionId,
            loudnessDb = initialSettings.loudnessBoostDb,
            bassLevel = initialSettings.bassBoostLevel,
            virtualizerLevel = initialSettings.virtualizerLevel,
            preset = initialSettings.soundPreset
        )

        exoPlayer.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                val s = app.preferences.settings.value
                attachAudioEffects(
                    audioSessionId = audioSessionId,
                    loudnessDb = s.loudnessBoostDb,
                    bassLevel = s.bassBoostLevel,
                    virtualizerLevel = s.virtualizerLevel,
                    preset = s.soundPreset
                )
            }
        })

        // Keep ExoPlayer speed, pitch, skipSilence, LoudnessEnhancer, BassBoost, Virtualizer & Equalizer synced live
        serviceScope.launch {
            app.preferences.settings
                .map {
                    AudioFxConfig(
                        skipSilence = it.skipSilence,
                        crossfeedEnabled = it.crossfeedEnabled,
                        softLimiterEnabled = it.softLimiterEnabled,
                        speed = it.playbackSpeed.coerceIn(0.75f, 2.0f),
                        pitch = it.playbackPitch.coerceIn(0.8f, 1.2f),
                        loudnessBoostDb = it.loudnessBoostDb,
                        bassBoostLevel = it.bassBoostLevel,
                        virtualizerLevel = it.virtualizerLevel,
                        soundPreset = it.soundPreset
                    )
                }
                .distinctUntilChanged()
                .collect { fx ->
                    exoPlayer.skipSilenceEnabled = fx.skipSilence
                    app.audioProcessor.crossfeedEnabled = fx.crossfeedEnabled
                    app.audioProcessor.softLimiterEnabled = fx.softLimiterEnabled
                    exoPlayer.playbackParameters = PlaybackParameters(fx.speed, fx.pitch)
                    applyAudioEffects(fx.loudnessBoostDb, fx.bassBoostLevel, fx.virtualizerLevel, fx.soundPreset)
                }
        }

        val forwardingPlayer = QueueForwardingPlayer(exoPlayer, app.playerController)

        val launchIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val callback = object : MediaSession.Callback {
            override fun onConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo
            ): MediaSession.ConnectionResult {
                val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                    .buildUpon()
                    .add(LIKE_COMMAND)
                    .build()
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(sessionCommands)
                    .build()
            }

            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle
            ): ListenableFuture<SessionResult> {
                if (customCommand.customAction == ACTION_TOGGLE_LIKE) {
                    val track = app.playerController.state.value.currentTrack
                    if (track != null) {
                        serviceScope.launch {
                            val nowLiked = app.repository.toggleLike(track)
                            if (nowLiked &&
                                app.preferences.settings.value.autoDownloadLiked &&
                                !LocalAudioImporter.isLocalTrackId(track.videoId)
                            ) {
                                app.downloadManager.enqueueDownload(track)
                            }
                        }
                    }
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                return super.onCustomCommand(session, controller, customCommand, args)
            }
        }

        mediaSession = MediaSession.Builder(this, forwardingPlayer)
            .setSessionActivity(pendingIntent)
            .setCallback(callback)
            .build()

        // Update lock-screen Like button dynamically when active track or liked set changes
        serviceScope.launch {
            combine(
                app.playerController.state.map { it.currentTrack?.videoId }.distinctUntilChanged(),
                app.repository.observeLikedVideoIds()
            ) { videoId, likedIds ->
                videoId != null && likedIds.contains(videoId)
            }
                .distinctUntilChanged()
                .collect { isLiked ->
                    updateCustomLayout(isLiked)
                }
        }
    }

    private fun updateCustomLayout(isLiked: Boolean) {
        val session = mediaSession ?: return
        val button = CommandButton.Builder()
            .setDisplayName(if (isLiked) "Unlike" else "Like")
            .setIconResId(if (isLiked) R.drawable.ic_notif_heart_filled else R.drawable.ic_notif_heart_outline)
            .setSessionCommand(LIKE_COMMAND)
            .build()
        session.setCustomLayout(listOf(button))
    }

    private fun attachAudioEffects(
        audioSessionId: Int,
        loudnessDb: Int,
        bassLevel: Int,
        virtualizerLevel: Int,
        preset: SoundPreset
    ) {
        if (audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId == 0) return
        releaseAudioEffects()

        runCatching {
            loudnessEnhancer = LoudnessEnhancer(audioSessionId).apply {
                setTargetGain(loudnessDb * 100)
                enabled = loudnessDb > 0
            }
        }
        runCatching {
            bassBoost = BassBoost(0, audioSessionId).apply {
                if (strengthSupported) {
                    setStrength((bassLevel * 100).toShort())
                }
                enabled = bassLevel > 0
            }
        }
        @Suppress("DEPRECATION")
        runCatching {
            virtualizer = android.media.audiofx.Virtualizer(0, audioSessionId).apply {
                if (strengthSupported) {
                    setStrength((virtualizerLevel * 100).toShort())
                }
                enabled = virtualizerLevel > 0
            }
        }
        runCatching {
            equalizer = Equalizer(0, audioSessionId).apply {
                applyEqualizerPreset(this, preset)
            }
        }
    }

    private fun applyAudioEffects(
        loudnessDb: Int,
        bassLevel: Int,
        virtualizerLevel: Int,
        preset: SoundPreset
    ) {
        runCatching {
            loudnessEnhancer?.apply {
                setTargetGain(loudnessDb * 100)
                enabled = loudnessDb > 0
            }
        }
        runCatching {
            bassBoost?.apply {
                if (strengthSupported) {
                    setStrength((bassLevel * 100).toShort())
                }
                enabled = bassLevel > 0
            }
        }
        @Suppress("DEPRECATION")
        runCatching {
            virtualizer?.apply {
                if (strengthSupported) {
                    setStrength((virtualizerLevel * 100).toShort())
                }
                enabled = virtualizerLevel > 0
            }
        }
        runCatching {
            equalizer?.let { eq -> applyEqualizerPreset(eq, preset) }
        }
    }

    private fun applyEqualizerPreset(eq: Equalizer, preset: SoundPreset) {
        val bandCount = eq.numberOfBands.toInt()
        if (bandCount <= 0) return

        val range = eq.bandLevelRange
        val minLevel = range.getOrElse(0) { (-1500).toShort() }.toInt()
        val maxLevel = range.getOrElse(1) { 1500.toShort() }.toInt()

        eq.enabled = preset != SoundPreset.FLAT

        for (band in 0 until bandCount) {
            val pos = if (bandCount == 1) 0.5f else band.toFloat() / (bandCount - 1).toFloat()
            val targetMb = when (preset) {
                SoundPreset.FLAT -> 0
                SoundPreset.BASS_BOOST -> when {
                    pos < 0.30f -> 450
                    pos < 0.55f -> 150
                    else -> -50
                }
                SoundPreset.VOCAL -> when {
                    pos < 0.25f -> -150
                    pos <= 0.70f -> 380
                    else -> 80
                }
                SoundPreset.LATE_NIGHT -> when {
                    pos < 0.25f -> -200
                    pos <= 0.65f -> 120
                    else -> -350
                }
                SoundPreset.TREBLE -> when {
                    pos < 0.35f -> -50
                    pos < 0.65f -> 150
                    else -> 450
                }
            }.coerceIn(minLevel, maxLevel)

            eq.setBandLevel(band.toShort(), targetMb.toShort())
        }
    }

    private fun releaseAudioEffects() {
        runCatching { loudnessEnhancer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { virtualizer?.release() }
        runCatching { equalizer?.release() }
        loudnessEnhancer = null
        bassBoost = null
        virtualizer = null
        equalizer = null
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val app = application as VibyApplication
        app.playerController.persistCurrentSessionNow()
        val keepPlaying = app.preferences.settings.value.keepPlayingInBackground
        val player = mediaSession?.player

        if (!keepPlaying || player == null || !player.playWhenReady || player.playbackState == Player.STATE_ENDED) {
            player?.pause()
            stopSelf()
        }
    }

    override fun onDestroy() {
        val app = application as VibyApplication
        app.playerController.persistCurrentSessionNow()
        serviceScope.cancel()
        releaseAudioEffects()
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }

    companion object {
        const val ACTION_TOGGLE_LIKE = "com.viby.music.ACTION_TOGGLE_LIKE"
        private val LIKE_COMMAND = SessionCommand(ACTION_TOGGLE_LIKE, Bundle.EMPTY)
    }

    private class QueueForwardingPlayer(
        player: Player,
        private val controller: PlayerController
    ) : ForwardingPlayer(player) {

        override fun getAvailableCommands(): Player.Commands {
            return super.getAvailableCommands().buildUpon()
                .add(Player.COMMAND_SEEK_TO_NEXT)
                .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                .build()
        }

        override fun isCommandAvailable(command: Int): Boolean {
            return when (command) {
                Player.COMMAND_SEEK_TO_NEXT,
                Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> controller.state.value.queue.isNotEmpty()
                else -> super.isCommandAvailable(command)
            }
        }

        override fun hasNextMediaItem(): Boolean = controller.hasNextTrack()

        override fun hasPreviousMediaItem(): Boolean = controller.state.value.queue.isNotEmpty()

        override fun seekToNext() {
            controller.skipNext()
        }

        override fun seekToNextMediaItem() {
            controller.skipNext()
        }

        override fun seekToPrevious() {
            controller.skipPrevious()
        }

        override fun seekToPreviousMediaItem() {
            controller.skipPrevious()
        }
    }
}
