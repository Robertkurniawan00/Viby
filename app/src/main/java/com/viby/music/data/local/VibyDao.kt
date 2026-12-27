package com.viby.music.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface VibyDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTrackIfAbsent(track: TrackEntity)

    @Query("SELECT * FROM tracks WHERE videoId = :videoId")
    suspend fun getTrackById(videoId: String): TrackEntity?

    @Query(
        """
        UPDATE tracks
        SET title = :title,
            artist = :artist,
            album = CASE WHEN :album != '' THEN :album ELSE album END,
            durationText = CASE WHEN :durationText != '0:00' THEN :durationText ELSE durationText END,
            durationMs = CASE WHEN :durationMs > 0 THEN :durationMs ELSE durationMs END,
            thumbnailUrl = CASE WHEN :thumbnailUrl != '' THEN :thumbnailUrl ELSE thumbnailUrl END,
            isExplicit = :isExplicit
        WHERE videoId = :videoId
        """
    )
    suspend fun refreshTrackMetadata(
        videoId: String,
        title: String,
        artist: String,
        album: String,
        durationText: String,
        durationMs: Long,
        thumbnailUrl: String,
        isExplicit: Boolean
    )

    @Query("UPDATE tracks SET isLiked = :liked, likedAt = :likedAt WHERE videoId = :videoId")
    suspend fun updateLikeStatus(videoId: String, liked: Boolean, likedAt: Long?)

    @Query("UPDATE tracks SET lastPlayedAt = :timestamp, playCount = playCount + 1 WHERE videoId = :videoId")
    suspend fun recordTrackPlayed(videoId: String, timestamp: Long)

    @Query("UPDATE tracks SET lastPlayedAt = NULL WHERE videoId = :videoId")
    suspend fun removeFromRecentlyPlayed(videoId: String)

    @Query("UPDATE tracks SET lastPlayedAt = NULL")
    suspend fun clearRecentlyPlayed()

    @Query("UPDATE tracks SET playCount = 0")
    suspend fun resetAllPlayCounts()

    @Query("SELECT * FROM tracks")
    fun observeAllTracks(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE isLiked = 1 ORDER BY likedAt DESC")
    fun observeLikedTracks(): Flow<List<TrackEntity>>

    @Query("SELECT videoId FROM tracks WHERE isLiked = 1")
    fun observeLikedVideoIds(): Flow<List<String>>

    @Query("SELECT * FROM tracks WHERE lastPlayedAt IS NOT NULL ORDER BY lastPlayedAt DESC LIMIT 50")
    fun observeRecentlyPlayed(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE playCount > 0 ORDER BY playCount DESC, lastPlayedAt DESC LIMIT 50")
    fun observeMostPlayed(): Flow<List<TrackEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Query("UPDATE playlists SET name = :name, description = :description WHERE id = :playlistId")
    suspend fun updatePlaylist(playlistId: Long, name: String, description: String)

    @Query("UPDATE playlists SET customCoverPath = :coverPath WHERE id = :playlistId")
    suspend fun updatePlaylistCover(playlistId: Long, coverPath: String?)

    @Query("SELECT * FROM playlists WHERE id = :playlistId")
    suspend fun getPlaylistByIdSnapshot(playlistId: Long): PlaylistEntity?

    @Query("UPDATE playlists SET isPinned = :isPinned WHERE id = :playlistId")
    suspend fun updatePlaylistPinned(playlistId: Long, isPinned: Boolean)

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addTrackToPlaylist(ref: PlaylistTrackCrossRef)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId AND videoId = :videoId")
    suspend fun removeTrackFromPlaylist(playlistId: Long, videoId: String)

    @Query("SELECT * FROM playlists ORDER BY isPinned DESC, createdAt DESC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists WHERE id = :playlistId")
    fun observePlaylistById(playlistId: Long): Flow<PlaylistEntity?>

    @Query(
        """
        SELECT pt.playlistId AS playlistId, pt.addedAt AS addedAt, t.*
        FROM playlist_tracks pt
        INNER JOIN tracks t ON t.videoId = pt.videoId
        ORDER BY pt.addedAt DESC
        """
    )
    fun observeAllPlaylistTrackEntries(): Flow<List<PlaylistTrackEntry>>

    @Query(
        """
        SELECT t.*
        FROM tracks t
        INNER JOIN playlist_tracks pt ON pt.videoId = t.videoId
        WHERE pt.playlistId = :playlistId
        ORDER BY pt.addedAt DESC
        """
    )
    fun observeTracksForPlaylist(playlistId: Long): Flow<List<TrackEntity>>

    // Offline Tracks
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOfflineTrack(entity: OfflineTrackEntity)

    @Query("SELECT * FROM offline_tracks WHERE videoId = :videoId")
    suspend fun getOfflineTrack(videoId: String): OfflineTrackEntity?

    @Query("DELETE FROM offline_tracks WHERE videoId = :videoId")
    suspend fun deleteOfflineTrack(videoId: String)

    @Query("DELETE FROM offline_tracks")
    suspend fun deleteAllOfflineTracks()

    @Query("SELECT videoId FROM offline_tracks")
    fun observeOfflineVideoIds(): Flow<List<String>>

    @Query("SELECT * FROM offline_tracks")
    suspend fun getAllOfflineTracksSnapshot(): List<OfflineTrackEntity>

    @Query(
        """
        SELECT o.filePath, o.mimeType, o.bitrateKbps, o.codecLabel, o.fileSizeBytes, o.downloadedAt, t.*
        FROM offline_tracks o
        INNER JOIN tracks t ON t.videoId = o.videoId
        ORDER BY o.downloadedAt DESC
        """
    )
    fun observeOfflineTracks(): Flow<List<OfflineTrackWithMeta>>

    // Search History
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSearchHistory(entry: SearchHistoryEntity)

    @Query("DELETE FROM search_history WHERE query = :query")
    suspend fun deleteSearchHistory(query: String)

    @Query("DELETE FROM search_history")
    suspend fun clearSearchHistory()

    @Query("SELECT query FROM search_history ORDER BY searchedAt DESC LIMIT 12")
    fun observeSearchHistory(): Flow<List<String>>

    // Generated Weekly / Made For You Mixes
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGeneratedMix(mix: GeneratedMixEntity)

    @Query("DELETE FROM generated_mix_tracks WHERE mixId = :mixId")
    suspend fun clearTracksForMix(mixId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGeneratedMixTracks(refs: List<GeneratedMixTrackCrossRef>)

    @Query("SELECT * FROM generated_mixes ORDER BY sortOrder ASC")
    fun observeGeneratedMixes(): Flow<List<GeneratedMixEntity>>

    @Query("SELECT * FROM generated_mixes WHERE id = :mixId")
    fun observeGeneratedMixById(mixId: String): Flow<GeneratedMixEntity?>

    @Query("SELECT * FROM generated_mixes ORDER BY sortOrder ASC")
    suspend fun getGeneratedMixesSnapshot(): List<GeneratedMixEntity>

    @Query(
        """
        SELECT gmt.mixId AS mixId, gmt.position AS position, t.*
        FROM generated_mix_tracks gmt
        INNER JOIN tracks t ON t.videoId = gmt.videoId
        ORDER BY gmt.mixId ASC, gmt.position ASC
        """
    )
    fun observeAllGeneratedMixTrackEntries(): Flow<List<GeneratedMixTrackEntry>>

    @Query(
        """
        SELECT t.*
        FROM tracks t
        INNER JOIN generated_mix_tracks gmt ON gmt.videoId = t.videoId
        WHERE gmt.mixId = :mixId
        ORDER BY gmt.position ASC
        """
    )
    fun observeTracksForGeneratedMix(mixId: String): Flow<List<TrackEntity>>
}
