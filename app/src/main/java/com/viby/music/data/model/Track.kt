package com.viby.music.data.model

data class Track(
    val videoId: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationText: String = "0:00",
    val durationMs: Long = 0L,
    val thumbnailUrl: String = "",
    val isExplicit: Boolean = false,
    val isLiked: Boolean = false,
    val playCount: Int = 0
)

data class AudioStreamInfo(
    val url: String,
    val mimeType: String,
    val bitrateKbps: Int,
    val codecLabel: String,
    val expiresAtMs: Long,
    val userAgent: String = "",
    val clientName: String = "",
    val contentLengthBytes: Long = -1L,
    val webOrigin: String = ""
)

data class LocalPlaylist(
    val id: Long = 0L,
    val name: String,
    val description: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val isPinned: Boolean = false,
    val trackCount: Int = 0,
    val coverUrl: String? = null,
    val customCoverPath: String? = null
)

data class OfflineTrackInfo(
    val track: Track,
    val filePath: String,
    val mimeType: String,
    val bitrateKbps: Int,
    val codecLabel: String,
    val fileSizeBytes: Long,
    val downloadedAt: Long
)

data class DownloadProgress(
    val videoId: String,
    val title: String = "",
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = -1L
) {
    val fraction: Float?
        get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null
}

data class ArtistStat(
    val artist: String,
    val totalPlays: Int,
    val trackCount: Int
)

data class ListeningStats(
    val totalPlays: Int = 0,
    val estimatedListeningMs: Long = 0L,
    val uniquePlayedTracks: Int = 0,
    val likedCount: Int = 0,
    val offlineCount: Int = 0,
    val offlineBytesTotal: Long = 0L,
    val topArtists: List<ArtistStat> = emptyList(),
    val topTracks: List<Track> = emptyList()
)

data class OfflineRepairReport(
    val orphanFilesRemoved: Int,
    val staleDbRowsRemoved: Int,
    val reclaimedBytes: Long
)

enum class MixStyle {
    RELEASE_RADAR,
    DISCOVER_WEEKLY,
    ARTIST_MIX,
    GENRE_MIX
}

data class GeneratedMix(
    val id: String,
    val title: String,
    val subtitle: String,
    val description: String,
    val style: MixStyle,
    val primaryColorHex: Long,
    val secondaryColorHex: Long,
    val badgeLabel: String,
    val fridayCycleKey: String,
    val updatedAtMs: Long,
    val tracks: List<Track> = emptyList()
)

enum class RepeatMode {
    OFF, ALL, ONE
}

enum class AudioQuality(val label: String, val description: String) {
    BEST("Best (Opus)", "Highest available quality (prefers Opus)"),
    HIGH("High (128K)", "Balanced quality & data usage"),
    DATA_SAVER("Data Saver", "Lowest bitrate audio stream (<= 96 kbps)")
}

enum class CollectionSort(val label: String) {
    RECENT("Newest"),
    TITLE("Title A–Z"),
    ARTIST("Artist A–Z"),
    DURATION("Duration")
}

enum class PlaylistSort(val label: String) {
    PINNED_RECENT("Pinned & Newest"),
    NAME("Name A–Z"),
    MOST_TRACKS("Most Tracks")
}

enum class SearchSort(val label: String) {
    RELEVANCE("Relevance"),
    TITLE("Title A–Z"),
    SHORTEST("Shortest"),
    LONGEST("Longest")
}

enum class HomeFilter(val label: String) {
    ALL("All"),
    OFFLINE("Offline"),
    LIKED("Liked"),
    RECENT("Recent")
}

enum class LyricsFontSize(val label: String, val sizeSp: Float, val lineHeightSp: Float) {
    SMALL("Small", 14f, 22f),
    NORMAL("Normal", 16f, 26f),
    LARGE("Large", 20f, 32f)
}

enum class AccentPreset(val label: String, val argb: Long) {
    SAGE("Sage", 0xFF86B09A),
    BONE("Bone", 0xFFE8E4DA),
    TERRACOTTA("Terracotta", 0xFFD97852),
    SLATE("Slate", 0xFF8DA8C4),
    SAND("Sand", 0xFFCBB28D)
}

enum class SoundPreset(val label: String, val description: String) {
    FLAT("Flat", "Original studio balance"),
    BASS_BOOST("Bass Boost", "Punchy low-end warmth"),
    VOCAL("Vocal", "Clear mids for voice & lyrics"),
    LATE_NIGHT("Late Night", "Soft highs & gentle bass"),
    TREBLE("Crisp", "Bright detail & clarity")
}

enum class SleepTimerOption(val label: String, val minutes: Int?) {
    OFF("Off", null),
    MIN_5("5 min", 5),
    MIN_10("10 min", 10),
    MIN_15("15 min", 15),
    MIN_30("30 min", 30),
    MIN_45("45 min", 45),
    MIN_60("60 min", 60),
    MIN_90("90 min", 90),
    MIN_120("120 min", 120),
    CUSTOM("Custom", null),
    END_OF_TRACK("End of track", -1)
}

data class UserSettings(
    val audioQuality: AudioQuality = AudioQuality.BEST,
    val autoPlayRadio: Boolean = true,
    val autoSkipOnError: Boolean = true,
    val keepPlayingInBackground: Boolean = true,
    val hideExplicit: Boolean = false,
    val pureAmoledNoTint: Boolean = false,
    val wifiOnlyDownloads: Boolean = true,
    val offlineModeOnly: Boolean = false,
    val autoDownloadLiked: Boolean = false,
    val sleepTimerFadeOut: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val skipSilence: Boolean = false,
    val crossfeedEnabled: Boolean = false,
    val softLimiterEnabled: Boolean = true,
    val playbackSpeed: Float = 1.0f,
    val playbackPitch: Float = 1.0f,
    val loudnessBoostDb: Int = 0,
    val bassBoostLevel: Int = 0,
    val virtualizerLevel: Int = 0,
    val soundPreset: SoundPreset = SoundPreset.FLAT,
    val lyricsFontSize: LyricsFontSize = LyricsFontSize.NORMAL,
    val accentPreset: AccentPreset = AccentPreset.SAGE,
    val profileName: String = "",
    val profilePhotoPath: String? = null
)
