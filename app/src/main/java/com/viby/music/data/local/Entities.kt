package com.viby.music.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.viby.music.data.model.OfflineTrackInfo
import com.viby.music.data.model.Track

@Entity(tableName = "tracks")
data class TrackEntity(
    @PrimaryKey val videoId: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationText: String,
    val durationMs: Long,
    val thumbnailUrl: String,
    val isExplicit: Boolean,
    val isLiked: Boolean = false,
    val likedAt: Long? = null,
    val lastPlayedAt: Long? = null,
    val playCount: Int = 0
) {
    fun toDomain() = Track(
        videoId = videoId,
        title = title,
        artist = artist,
        album = album,
        durationText = durationText,
        durationMs = durationMs,
        thumbnailUrl = thumbnailUrl,
        isExplicit = isExplicit,
        isLiked = isLiked,
        playCount = playCount
    )

    companion object {
        fun fromDomain(
            track: Track,
            isLiked: Boolean = track.isLiked,
            likedAt: Long? = null,
            lastPlayedAt: Long? = null,
            playCount: Int = track.playCount
        ) = TrackEntity(
            videoId = track.videoId,
            title = track.title,
            artist = track.artist,
            album = track.album,
            durationText = track.durationText,
            durationMs = track.durationMs,
            thumbnailUrl = track.thumbnailUrl,
            isExplicit = track.isExplicit,
            isLiked = isLiked,
            likedAt = likedAt,
            lastPlayedAt = lastPlayedAt,
            playCount = playCount
        )
    }
}

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val description: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val isPinned: Boolean = false,
    val customCoverPath: String? = null
)

@Entity(
    tableName = "playlist_tracks",
    primaryKeys = ["playlistId", "videoId"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["videoId"],
            childColumns = ["videoId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("videoId")]
)
data class PlaylistTrackCrossRef(
    val playlistId: Long,
    val videoId: String,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "offline_tracks",
    foreignKeys = [
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["videoId"],
            childColumns = ["videoId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class OfflineTrackEntity(
    @PrimaryKey val videoId: String,
    val filePath: String,
    val mimeType: String,
    val bitrateKbps: Int,
    val codecLabel: String,
    val fileSizeBytes: Long,
    val downloadedAt: Long
)

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey val query: String,
    val searchedAt: Long
)

@Entity(tableName = "generated_mixes")
data class GeneratedMixEntity(
    @PrimaryKey val id: String,
    val title: String,
    val subtitle: String,
    val description: String,
    val style: String,
    val primaryColorHex: Long,
    val secondaryColorHex: Long,
    val badgeLabel: String,
    val fridayCycleKey: String,
    val updatedAtMs: Long,
    val sortOrder: Int
)

@Entity(
    tableName = "generated_mix_tracks",
    primaryKeys = ["mixId", "videoId"],
    foreignKeys = [
        ForeignKey(
            entity = GeneratedMixEntity::class,
            parentColumns = ["id"],
            childColumns = ["mixId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["videoId"],
            childColumns = ["videoId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("videoId")]
)
data class GeneratedMixTrackCrossRef(
    val mixId: String,
    val videoId: String,
    val position: Int
)

data class GeneratedMixTrackEntry(
    val mixId: String,
    val position: Int,
    @Embedded val track: TrackEntity
)

data class PlaylistTrackEntry(
    val playlistId: Long,
    val addedAt: Long,
    @Embedded val track: TrackEntity
)

data class OfflineTrackWithMeta(
    val filePath: String,
    val mimeType: String,
    val bitrateKbps: Int,
    val codecLabel: String,
    val fileSizeBytes: Long,
    val downloadedAt: Long,
    @Embedded val track: TrackEntity
) {
    fun toDomain() = OfflineTrackInfo(
        track = track.toDomain(),
        filePath = filePath,
        mimeType = mimeType,
        bitrateKbps = bitrateKbps,
        codecLabel = codecLabel,
        fileSizeBytes = fileSizeBytes,
        downloadedAt = downloadedAt
    )
}
