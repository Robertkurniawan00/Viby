package com.viby.music.data.local

import android.content.Context
import com.viby.music.data.model.AccentPreset
import com.viby.music.data.model.AudioQuality
import com.viby.music.data.model.LyricsFontSize
import com.viby.music.data.model.RepeatMode
import com.viby.music.data.model.SoundPreset
import com.viby.music.data.model.UserSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class LastSessionIds(
    val videoId: String,
    val positionMs: Long,
    val queueVideoIds: List<String> = emptyList()
)

class VibyPreferences(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<UserSettings> = _settings.asStateFlow()

    private fun loadSettings(): UserSettings {
        val quality = AudioQuality.entries.firstOrNull {
            it.name == prefs.getString(KEY_AUDIO_QUALITY, AudioQuality.BEST.name)
        } ?: AudioQuality.BEST

        val lyricsSize = LyricsFontSize.entries.firstOrNull {
            it.name == prefs.getString(KEY_LYRICS_FONT_SIZE, LyricsFontSize.NORMAL.name)
        } ?: LyricsFontSize.NORMAL

        val accent = AccentPreset.entries.firstOrNull {
            it.name == prefs.getString(KEY_ACCENT_PRESET, AccentPreset.SAGE.name)
        } ?: AccentPreset.SAGE

        val soundPreset = SoundPreset.entries.firstOrNull {
            it.name == prefs.getString(KEY_SOUND_PRESET, SoundPreset.FLAT.name)
        } ?: SoundPreset.FLAT

        return UserSettings(
            audioQuality = quality,
            autoPlayRadio = prefs.getBoolean(KEY_AUTO_PLAY_RADIO, true),
            autoSkipOnError = prefs.getBoolean(KEY_AUTO_SKIP_ON_ERROR, true),
            keepPlayingInBackground = prefs.getBoolean(KEY_KEEP_PLAYING_BG, true),
            hideExplicit = prefs.getBoolean(KEY_HIDE_EXPLICIT, false),
            pureAmoledNoTint = prefs.getBoolean(KEY_PURE_AMOLED, false),
            wifiOnlyDownloads = prefs.getBoolean(KEY_WIFI_ONLY_DOWNLOADS, true),
            offlineModeOnly = prefs.getBoolean(KEY_OFFLINE_MODE_ONLY, false),
            autoDownloadLiked = prefs.getBoolean(KEY_AUTO_DOWNLOAD_LIKED, false),
            sleepTimerFadeOut = prefs.getBoolean(KEY_SLEEP_TIMER_FADE_OUT, true),
            hapticsEnabled = prefs.getBoolean(KEY_HAPTICS_ENABLED, true),
            skipSilence = prefs.getBoolean(KEY_SKIP_SILENCE, false),
            crossfeedEnabled = prefs.getBoolean(KEY_CROSSFEED_ENABLED, false),
            softLimiterEnabled = prefs.getBoolean(KEY_SOFT_LIMITER_ENABLED, true),
            playbackSpeed = prefs.getFloat(KEY_PLAYBACK_SPEED, 1.0f).coerceIn(0.75f, 2.0f),
            playbackPitch = prefs.getFloat(KEY_PLAYBACK_PITCH, 1.0f).coerceIn(0.8f, 1.2f),
            loudnessBoostDb = prefs.getInt(KEY_LOUDNESS_BOOST_DB, 0).coerceIn(0, 6),
            bassBoostLevel = prefs.getInt(KEY_BASS_BOOST_LEVEL, 0).coerceIn(0, 10),
            virtualizerLevel = prefs.getInt(KEY_VIRTUALIZER_LEVEL, 0).coerceIn(0, 10),
            soundPreset = soundPreset,
            lyricsFontSize = lyricsSize,
            accentPreset = accent,
            profileName = prefs.getString(KEY_PROFILE_NAME, "").orEmpty().trim().take(60),
            profilePhotoPath = prefs.getString(KEY_PROFILE_PHOTO_PATH, null)?.takeIf { it.isNotBlank() }
        )
    }

    fun update(transform: (UserSettings) -> UserSettings) {
        synchronized(this) {
            val updated = transform(_settings.value)
            _settings.value = updated
            prefs.edit()
                .putString(KEY_AUDIO_QUALITY, updated.audioQuality.name)
                .putBoolean(KEY_AUTO_PLAY_RADIO, updated.autoPlayRadio)
                .putBoolean(KEY_AUTO_SKIP_ON_ERROR, updated.autoSkipOnError)
                .putBoolean(KEY_KEEP_PLAYING_BG, updated.keepPlayingInBackground)
                .putBoolean(KEY_HIDE_EXPLICIT, updated.hideExplicit)
                .putBoolean(KEY_PURE_AMOLED, updated.pureAmoledNoTint)
                .putBoolean(KEY_WIFI_ONLY_DOWNLOADS, updated.wifiOnlyDownloads)
                .putBoolean(KEY_OFFLINE_MODE_ONLY, updated.offlineModeOnly)
                .putBoolean(KEY_AUTO_DOWNLOAD_LIKED, updated.autoDownloadLiked)
                .putBoolean(KEY_SLEEP_TIMER_FADE_OUT, updated.sleepTimerFadeOut)
                .putBoolean(KEY_HAPTICS_ENABLED, updated.hapticsEnabled)
                .putBoolean(KEY_SKIP_SILENCE, updated.skipSilence)
                .putBoolean(KEY_CROSSFEED_ENABLED, updated.crossfeedEnabled)
                .putBoolean(KEY_SOFT_LIMITER_ENABLED, updated.softLimiterEnabled)
                .putFloat(KEY_PLAYBACK_SPEED, updated.playbackSpeed)
                .putFloat(KEY_PLAYBACK_PITCH, updated.playbackPitch)
                .putInt(KEY_LOUDNESS_BOOST_DB, updated.loudnessBoostDb)
                .putInt(KEY_BASS_BOOST_LEVEL, updated.bassBoostLevel)
                .putInt(KEY_VIRTUALIZER_LEVEL, updated.virtualizerLevel)
                .putString(KEY_SOUND_PRESET, updated.soundPreset.name)
                .putString(KEY_LYRICS_FONT_SIZE, updated.lyricsFontSize.name)
                .putString(KEY_ACCENT_PRESET, updated.accentPreset.name)
                .putString(KEY_PROFILE_NAME, updated.profileName)
                .putString(KEY_PROFILE_PHOTO_PATH, updated.profilePhotoPath)
                .apply()
        }
    }

    fun resetToDefaults() {
        update { current ->
            UserSettings(
                profileName = current.profileName,
                profilePhotoPath = current.profilePhotoPath
            )
        }
    }

    fun savePlaybackMode(shuffleEnabled: Boolean, repeatMode: RepeatMode) {
        prefs.edit()
            .putBoolean(KEY_SHUFFLE_ENABLED, shuffleEnabled)
            .putString(KEY_REPEAT_MODE, repeatMode.name)
            .apply()
    }

    fun loadShuffleEnabled(): Boolean = prefs.getBoolean(KEY_SHUFFLE_ENABLED, false)

    fun loadRepeatMode(): RepeatMode {
        val name = prefs.getString(KEY_REPEAT_MODE, RepeatMode.OFF.name)
        return RepeatMode.entries.firstOrNull { it.name == name } ?: RepeatMode.OFF
    }

    fun saveLastSession(videoId: String, positionMs: Long, queueVideoIds: List<String> = emptyList()) {
        prefs.edit()
            .putString(KEY_LAST_VIDEO_ID, videoId)
            .putLong(KEY_LAST_POSITION_MS, positionMs.coerceAtLeast(0L))
            .putString(KEY_LAST_QUEUE_IDS, queueVideoIds.take(60).joinToString(","))
            .apply()
    }

    fun loadLastSession(): LastSessionIds? {
        val videoId = prefs.getString(KEY_LAST_VIDEO_ID, null)?.takeIf { it.isNotBlank() } ?: return null
        val positionMs = prefs.getLong(KEY_LAST_POSITION_MS, 0L).coerceAtLeast(0L)
        val rawQueue = prefs.getString(KEY_LAST_QUEUE_IDS, "").orEmpty()
        val queueIds = rawQueue.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        return LastSessionIds(videoId = videoId, positionMs = positionMs, queueVideoIds = queueIds)
    }

    companion object {
        private const val PREFS_NAME = "viby_settings"
        private const val KEY_AUDIO_QUALITY = "audio_quality"
        private const val KEY_AUTO_PLAY_RADIO = "auto_play_radio"
        private const val KEY_AUTO_SKIP_ON_ERROR = "auto_skip_on_error"
        private const val KEY_KEEP_PLAYING_BG = "keep_playing_in_background"
        private const val KEY_HIDE_EXPLICIT = "hide_explicit"
        private const val KEY_PURE_AMOLED = "pure_amoled_no_tint"
        private const val KEY_WIFI_ONLY_DOWNLOADS = "wifi_only_downloads"
        private const val KEY_OFFLINE_MODE_ONLY = "offline_mode_only"
        private const val KEY_AUTO_DOWNLOAD_LIKED = "auto_download_liked"
        private const val KEY_SLEEP_TIMER_FADE_OUT = "sleep_timer_fade_out"
        private const val KEY_HAPTICS_ENABLED = "haptics_enabled"
        private const val KEY_SKIP_SILENCE = "skip_silence"
        private const val KEY_CROSSFEED_ENABLED = "crossfeed_enabled"
        private const val KEY_SOFT_LIMITER_ENABLED = "soft_limiter_enabled"
        private const val KEY_PLAYBACK_SPEED = "playback_speed"
        private const val KEY_PLAYBACK_PITCH = "playback_pitch"
        private const val KEY_LOUDNESS_BOOST_DB = "loudness_boost_db"
        private const val KEY_BASS_BOOST_LEVEL = "bass_boost_level"
        private const val KEY_VIRTUALIZER_LEVEL = "virtualizer_level"
        private const val KEY_SOUND_PRESET = "sound_preset"
        private const val KEY_LYRICS_FONT_SIZE = "lyrics_font_size"
        private const val KEY_ACCENT_PRESET = "accent_preset"
        private const val KEY_LAST_VIDEO_ID = "last_video_id"
        private const val KEY_LAST_POSITION_MS = "last_position_ms"
        private const val KEY_LAST_QUEUE_IDS = "last_queue_ids"
        private const val KEY_SHUFFLE_ENABLED = "shuffle_enabled"
        private const val KEY_REPEAT_MODE = "repeat_mode"
        private const val KEY_PROFILE_NAME = "profile_name"
        private const val KEY_PROFILE_PHOTO_PATH = "profile_photo_path"
    }
}
