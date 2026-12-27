package com.viby.music.data.repository

import com.viby.music.data.local.GeneratedMixEntity
import com.viby.music.data.local.GeneratedMixTrackCrossRef
import com.viby.music.data.local.GeneratedMixTrackEntry
import com.viby.music.data.local.VibyDao
import com.viby.music.data.local.OfflineTrackEntity
import com.viby.music.data.local.OfflineTrackWithMeta
import com.viby.music.data.local.PlaylistEntity
import com.viby.music.data.local.PlaylistTrackCrossRef
import com.viby.music.data.local.PlaylistTrackEntry
import com.viby.music.data.local.SearchHistoryEntity
import com.viby.music.data.local.TrackEntity
import com.viby.music.data.model.AudioQuality
import com.viby.music.data.model.AudioStreamInfo
import com.viby.music.data.model.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MusicRepositoryTest {

    @Test
    fun resolveAudioStream_cachesUntilExpiryAndSupportsInvalidationForceRefreshAndClear() = runTest {
        var nowMs = 1_000L
        var calls = 0
        val dao = FakeVibyDao()
        val repo = MusicRepository(
            dao = dao,
            searchSongsRemote = { emptyList() },
            quickPicksRemote = { emptyList() },
            radioUpNextRemote = { emptyList() },
            lyricsRemote = { null },
            audioStreamRemote = { id, quality ->
                calls += 1
                AudioStreamInfo(
                    url = "https://example.com/$id/${quality.name}/$calls",
                    mimeType = "audio/webm",
                    bitrateKbps = 140,
                    codecLabel = "OPUS 140K",
                    expiresAtMs = nowMs + 60_000L
                )
            },
            clockMs = { nowMs }
        )

        val first = repo.resolveAudioStream("v1", preferredQuality = AudioQuality.BEST)
        val second = repo.resolveAudioStream("v1", preferredQuality = AudioQuality.BEST)
        assertEquals(first?.url, second?.url)
        assertEquals(1, calls)

        val saver = repo.resolveAudioStream("v1", preferredQuality = AudioQuality.DATA_SAVER)
        assertTrue(saver?.url?.contains("DATA_SAVER") == true)
        assertEquals(2, calls)

        val refreshed = repo.resolveAudioStream("v1", forceRefresh = true, preferredQuality = AudioQuality.BEST)
        assertEquals("https://example.com/v1/BEST/3", refreshed?.url)
        assertEquals(3, calls)

        repo.invalidateAudioStream("v1")
        assertEquals(0, repo.clearStreamCache())
        val afterInvalidate = repo.resolveAudioStream("v1", preferredQuality = AudioQuality.BEST)
        assertEquals("https://example.com/v1/BEST/4", afterInvalidate?.url)
        assertEquals(4, calls)
        assertEquals(1, repo.clearStreamCache())

        repo.resolveAudioStream("v1", preferredQuality = AudioQuality.BEST)
        nowMs += 60_001L
        val afterExpiry = repo.resolveAudioStream("v1", preferredQuality = AudioQuality.BEST)
        assertEquals("https://example.com/v1/BEST/6", afterExpiry?.url)
    }

    @Test
    fun resolvePlaybackSource_respectsOfflineModeAndCleansMissingFiles() = runTest {
        val dao = FakeVibyDao()
        var remoteCalls = 0
        val repo = MusicRepository(
            dao = dao,
            searchSongsRemote = { emptyList() },
            quickPicksRemote = { emptyList() },
            radioUpNextRemote = { emptyList() },
            lyricsRemote = { null },
            audioStreamRemote = { id, _ ->
                remoteCalls += 1
                AudioStreamInfo("https://example.com/$id", "audio/webm", 140, "OPUS 140K", Long.MAX_VALUE)
            }
        )

        val tempFile = File.createTempFile("viby_test_", ".webm").apply {
            writeBytes(byteArrayOf(1, 2, 3, 4))
            deleteOnExit()
        }
        val track = Track("off1", "Offline Song", "Artist")
        repo.saveOfflineTrack(track, tempFile.absolutePath, "audio/webm", 140, "OPUS 140K", 4L)

        // Offline file works even in strict offline mode with zero remote calls
        val offlineSource = repo.resolvePlaybackSource("off1", AudioQuality.BEST, offlineModeOnly = true)
        assertNotNull(offlineSource)
        assertTrue(offlineSource!!.isOffline)
        assertEquals(0, remoteCalls)

        // Non-downloaded track returns null in strict offline mode
        assertNull(repo.resolvePlaybackSource("online_only", AudioQuality.BEST, offlineModeOnly = true))
        assertEquals(0, remoteCalls)

        // Delete file from disk -> cleans stale DB row and falls back when online
        tempFile.delete()
        val fallbackSource = repo.resolvePlaybackSource("off1", AudioQuality.BEST, offlineModeOnly = false)
        assertNotNull(fallbackSource)
        assertFalse(fallbackSource!!.isOffline)
        assertEquals(1, remoteCalls)
        assertTrue(repo.observeOfflineVideoIds().first().isEmpty())
    }

    @Test
    fun listeningStats_aggregatesPlayCountsArtistsAndResetsCleanly() = runTest {
        var nowMs = 100L
        val repo = MusicRepository(
            dao = FakeVibyDao(),
            searchSongsRemote = { emptyList() },
            quickPicksRemote = { emptyList() },
            radioUpNextRemote = { emptyList() },
            lyricsRemote = { null },
            audioStreamRemote = { _, _ -> null },
            clockMs = { nowMs }
        )

        val a = Track("a", "Alpha", "Artist One", durationMs = 180_000L)
        val b = Track("b", "Beta", "Artist Two", durationMs = 200_000L)
        val c = Track("c", "Gamma", "Artist One", durationMs = 120_000L)
        repo.recordPlay(a); nowMs++
        repo.recordPlay(b); nowMs++
        repo.recordPlay(b); nowMs++
        repo.recordPlay(c); nowMs++
        repo.toggleLike(a)

        val stats = repo.observeListeningStats().first()
        assertEquals(4, stats.totalPlays)
        assertEquals(3, stats.uniquePlayedTracks)
        assertEquals(1, stats.likedCount)
        assertEquals(180_000L + 400_000L + 120_000L, stats.estimatedListeningMs)
        assertEquals("Artist One", stats.topArtists.first().artist)
        assertEquals(2, stats.topArtists.first().totalPlays)
        assertEquals("b", stats.topTracks.first().videoId)

        // Remove single item from history
        repo.removeFromRecentlyPlayed("a")
        assertFalse(repo.observeRecentlyPlayed().first().any { it.videoId == "a" })

        // Reset play counts keeps liked & history intact
        repo.resetAllPlayCounts()
        assertEquals(0, repo.observeListeningStats().first().totalPlays)
        assertEquals(1, repo.observeLikedVideoIds().first().size)
    }

    @Test
    fun playlist_pinDuplicateAndOrderWorkCorrectly() = runTest {
        var nowMs = 100L
        val repo = MusicRepository(
            dao = FakeVibyDao(),
            searchSongsRemote = { emptyList() },
            quickPicksRemote = { emptyList() },
            radioUpNextRemote = { emptyList() },
            lyricsRemote = { null },
            audioStreamRemote = { _, _ -> null },
            clockMs = { nowMs }
        )

        val firstId = repo.createPlaylist("Chill", "Evening")
        nowMs = 200L
        val secondId = repo.createPlaylist("Workout", "Gym")
        repo.setPlaylistPinned(firstId, true)

        assertEquals(listOf(firstId, secondId), repo.observePlaylists().first().map { it.id })

        repo.addTrackToPlaylist(firstId, Track("t1", "First", "A", thumbnailUrl = "https://img/1.jpg"))
        nowMs = 300L
        repo.addTrackToPlaylist(firstId, Track("t2", "Second", "B", thumbnailUrl = "https://img/2.jpg"))

        val copyId = repo.duplicatePlaylist(firstId)!!
        val (copyPlaylist, copyTracks) = repo.observePlaylistTracks(copyId).first()
        assertEquals("Chill (Copy)", copyPlaylist?.name)
        assertEquals(listOf("t2", "t1"), copyTracks.map { it.videoId })
        assertFalse(copyPlaylist?.isPinned == true)
    }

    @Test
    fun backupExportAndImport_roundTripsLikedAndPlaylists() = runTest {
        val sourceDao = FakeVibyDao()
        val sourceRepo = MusicRepository(
            dao = sourceDao,
            searchSongsRemote = { emptyList() },
            quickPicksRemote = { emptyList() },
            radioUpNextRemote = { emptyList() },
            lyricsRemote = { null },
            audioStreamRemote = { _, _ -> null }
        )
        val t1 = Track("id1", "Song One", "Artist A", album = "Alb", durationText = "3:00", durationMs = 180_000L)
        val t2 = Track("id2", "Song Two", "Artist B", durationText = "4:00", durationMs = 240_000L)
        sourceRepo.toggleLike(t1)
        val plId = sourceRepo.createPlaylist("Favorites", "Best studio tracks", isPinned = true)
        sourceRepo.addTrackToPlaylist(plId, t1)
        sourceRepo.addTrackToPlaylist(plId, t2)

        val backupJson = sourceRepo.exportLibraryBackupJson()

        val targetRepo = MusicRepository(
            dao = FakeVibyDao(),
            searchSongsRemote = { emptyList() },
            quickPicksRemote = { emptyList() },
            radioUpNextRemote = { emptyList() },
            lyricsRemote = { null },
            audioStreamRemote = { _, _ -> null }
        )
        val summary = targetRepo.importLibraryBackupJson(backupJson).getOrThrow()
        assertEquals(1, summary.likedImported)
        assertEquals(1, summary.playlistsImported)
        assertEquals(2, summary.tracksImported)
        assertEquals(setOf("id1"), targetRepo.observeLikedVideoIds().first())
        val restored = targetRepo.observePlaylists().first().single()
        assertEquals("Favorites", restored.name)
        assertTrue(restored.isPinned)
        assertEquals(2, restored.trackCount)

        // Invalid JSON fails cleanly
        assertTrue(targetRepo.importLibraryBackupJson("""{"app":"Other"}""").isFailure)

        // Security: reject insecure http thumbnail URL & invalid videoId in backup import
        val untrustedJson = """
            {
              "app": "VibyMusic",
              "likedTracks": [
                {"videoId": "../bad", "title": "Traversal Attempt", "thumbnailUrl": "file:///etc/passwd"},
                {"videoId": "valid123", "title": "Safe Song", "thumbnailUrl": "http://insecure.example/pic.jpg"}
              ]
            }
        """.trimIndent()
        val secSummary = targetRepo.importLibraryBackupJson(untrustedJson).getOrThrow()
        assertEquals(1, secSummary.likedImported)
        assertEquals("", targetRepo.getTrackDomainById("valid123")?.thumbnailUrl)
    }

    @Test
    fun getLyrics_cachesAndSupportsForceRefreshAndCacheClear() = runTest {
        var calls = 0
        val repo = MusicRepository(
            dao = FakeVibyDao(),
            searchSongsRemote = { emptyList() },
            quickPicksRemote = { emptyList() },
            radioUpNextRemote = { emptyList() },
            lyricsRemote = { id ->
                calls += 1
                "Lyrics $id #$calls"
            },
            audioStreamRemote = { _, _ -> null }
        )

        assertEquals("Lyrics v1 #1", repo.getLyrics("v1"))
        assertEquals("Lyrics v1 #1", repo.getLyrics("v1"))
        assertEquals(1, calls)

        assertEquals("Lyrics v1 #2", repo.getLyrics("v1", forceRefresh = true))
        assertEquals(2, calls)

        repo.clearStreamCache()
        assertEquals("Lyrics v1 #3", repo.getLyrics("v1"))
        assertEquals(3, calls)
    }

    @Test
    fun searchHistory_savesDeletesAndClears() = runTest {
        var nowMs = 1L
        val repo = MusicRepository(
            dao = FakeVibyDao(),
            searchSongsRemote = { emptyList() },
            quickPicksRemote = { emptyList() },
            radioUpNextRemote = { emptyList() },
            lyricsRemote = { null },
            audioStreamRemote = { _, _ -> null },
            clockMs = { nowMs++ }
        )

        repo.saveSearchQuery("lofi")
        repo.saveSearchQuery("city pop")
        assertEquals(listOf("city pop", "lofi"), repo.observeSearchHistory().first())

        repo.deleteSearchQuery("city pop")
        assertEquals(listOf("lofi"), repo.observeSearchHistory().first())

        repo.clearSearchHistory()
        assertTrue(repo.observeSearchHistory().first().isEmpty())
    }

    @Test
    fun resolvePlaybackSource_preservesContentUriLocalTrackWithoutRemoteCallOrDeletion() = runTest {
        val dao = FakeVibyDao()
        var remoteCalls = 0
        val repo = MusicRepository(
            dao = dao,
            searchSongsRemote = { emptyList() },
            quickPicksRemote = { emptyList() },
            radioUpNextRemote = { emptyList() },
            lyricsRemote = { null },
            audioStreamRemote = { id, _ ->
                remoteCalls += 1
                AudioStreamInfo("https://example.com/$id", "audio/webm", 140, "OPUS 140K", Long.MAX_VALUE)
            }
        )

        val localId = "local_abcdef012345"
        val contentUri = "content://com.android.providers.media.documents/document/audio%3A123"
        val track = Track(localId, "Studio Master", "Local Artist")
        repo.saveOfflineTrack(track, contentUri, "audio/flac", 980, "FLAC 980K • 96kHz", 42_000_000L)

        // Works in offline mode and even with forceRefresh = true without deleting DB row
        val resolvedOffline = repo.resolvePlaybackSource(localId, AudioQuality.BEST, offlineModeOnly = true)
        assertNotNull(resolvedOffline)
        assertTrue(resolvedOffline!!.isOffline)
        assertEquals(contentUri, resolvedOffline.uriString)
        assertEquals("FLAC 980K • 96kHz", resolvedOffline.codecLabel)

        val resolvedForce = repo.resolvePlaybackSource(localId, AudioQuality.BEST, offlineModeOnly = false, forceRefresh = true)
        assertNotNull(resolvedForce)
        assertEquals(contentUri, resolvedForce!!.uriString)
        assertTrue(repo.hasValidOfflineFile(localId))
        assertEquals(0, remoteCalls)

        // Missing local_ track never hits remote InnerTube
        assertNull(repo.resolvePlaybackSource("local_missing0000", AudioQuality.BEST, offlineModeOnly = false))
        assertEquals(0, remoteCalls)
    }

    @Test
    fun playlist_customCoverOverridesTrackThumbnailAndReturnsOldPathOnUpdateAndDelete() = runTest {
        val repo = MusicRepository(
            dao = FakeVibyDao(),
            searchSongsRemote = { emptyList() },
            quickPicksRemote = { emptyList() },
            radioUpNextRemote = { emptyList() },
            lyricsRemote = { null },
            audioStreamRemote = { _, _ -> null }
        )

        val id = repo.createPlaylist("Midnight", "Custom cover test")
        repo.addTrackToPlaylist(id, Track("t1", "Song", "Artist", thumbnailUrl = "https://img/track.jpg"))
        assertEquals("https://img/track.jpg", repo.observePlaylists().first().single().coverUrl)

        val firstCover = "file:///data/app/images/cover_1_1.jpg"
        assertNull(repo.updatePlaylistCover(id, firstCover))
        assertEquals(firstCover, repo.observePlaylists().first().single().coverUrl)
        assertEquals(firstCover, repo.observePlaylistTracks(id).first().first?.coverUrl)

        val secondCover = "file:///data/app/images/cover_1_2.jpg"
        assertEquals(firstCover, repo.updatePlaylistCover(id, secondCover))
        assertEquals(secondCover, repo.getPlaylistCoverPath(id))

        assertEquals(secondCover, repo.deletePlaylist(id))
        assertTrue(repo.observePlaylists().first().isEmpty())
    }

    @Test
    fun weeklyMixes_persistInOrderAndSkipRefreshWithinSameFridayCycle() = runTest {
        val dao = FakeVibyDao()
        val nowMs = 1_798_156_800_000L // Friday 2026-12-25 UTC
        var seq = 0
        val repo = MusicRepository(
            dao = dao,
            searchSongsRemote = { query ->
                (1..12).map { i ->
                    seq += 1
                    Track("trk_$seq", "$query #$i", "Artist ${i % 4}", durationMs = 180_000L)
                }
            },
            quickPicksRemote = { emptyList() },
            radioUpNextRemote = { emptyList() },
            lyricsRemote = { null },
            audioStreamRemote = { _, _ -> null },
            clockMs = { nowMs }
        )

        assertTrue(repo.shouldRefreshWeeklyMixes(nowMs))
        val count = repo.refreshWeeklyMixes(hideExplicit = false, nowMs = nowMs).getOrThrow()
        assertEquals(5, count)

        val persisted = repo.observeGeneratedMixes().first()
        assertEquals(5, persisted.size)
        assertEquals("Release Radar", persisted.first().title)
        assertTrue(persisted.first().tracks.size >= 50)
        assertFalse(repo.shouldRefreshWeeklyMixes(nowMs))

        // 7 days later (next Friday) refresh becomes due again
        assertTrue(repo.shouldRefreshWeeklyMixes(nowMs + 7L * 24L * 60L * 60L * 1000L))
    }

    @Test(expected = CancellationException::class)
    fun searchOfficialSongs_rethrowsCancellationException() = runTest {
        val repo = MusicRepository(
            dao = FakeVibyDao(),
            searchSongsRemote = { throw CancellationException("cancelled") },
            quickPicksRemote = { emptyList() },
            radioUpNextRemote = { emptyList() },
            lyricsRemote = { null },
            audioStreamRemote = { _, _ -> null }
        )
        repo.searchOfficialSongs("test")
    }

    private class FakeVibyDao : VibyDao {
        private val tracks = MutableStateFlow<Map<String, TrackEntity>>(emptyMap())
        private val playlists = MutableStateFlow<Map<Long, PlaylistEntity>>(emptyMap())
        private val refs = MutableStateFlow<List<PlaylistTrackCrossRef>>(emptyList())
        private val offline = MutableStateFlow<Map<String, OfflineTrackEntity>>(emptyMap())
        private val history = MutableStateFlow<Map<String, SearchHistoryEntity>>(emptyMap())
        private val mixes = MutableStateFlow<Map<String, GeneratedMixEntity>>(emptyMap())
        private val mixRefs = MutableStateFlow<List<GeneratedMixTrackCrossRef>>(emptyList())
        private var nextPlaylistId = 1L

        override suspend fun insertTrackIfAbsent(track: TrackEntity) {
            if (!tracks.value.containsKey(track.videoId)) {
                tracks.value = tracks.value + (track.videoId to track)
            }
        }

        override suspend fun getTrackById(videoId: String): TrackEntity? = tracks.value[videoId]

        override suspend fun refreshTrackMetadata(
            videoId: String,
            title: String,
            artist: String,
            album: String,
            durationText: String,
            durationMs: Long,
            thumbnailUrl: String,
            isExplicit: Boolean
        ) {
            val existing = tracks.value[videoId] ?: return
            tracks.value = tracks.value + (videoId to existing.copy(
                title = title,
                artist = artist,
                album = album.ifBlank { existing.album },
                durationText = if (durationText != "0:00") durationText else existing.durationText,
                durationMs = if (durationMs > 0L) durationMs else existing.durationMs,
                thumbnailUrl = thumbnailUrl.ifBlank { existing.thumbnailUrl },
                isExplicit = isExplicit
            ))
        }

        override suspend fun updateLikeStatus(videoId: String, liked: Boolean, likedAt: Long?) {
            val existing = tracks.value[videoId] ?: return
            tracks.value = tracks.value + (videoId to existing.copy(isLiked = liked, likedAt = likedAt))
        }

        override suspend fun recordTrackPlayed(videoId: String, timestamp: Long) {
            val existing = tracks.value[videoId] ?: return
            tracks.value = tracks.value + (videoId to existing.copy(
                lastPlayedAt = timestamp,
                playCount = existing.playCount + 1
            ))
        }

        override suspend fun removeFromRecentlyPlayed(videoId: String) {
            val existing = tracks.value[videoId] ?: return
            tracks.value = tracks.value + (videoId to existing.copy(lastPlayedAt = null))
        }

        override suspend fun clearRecentlyPlayed() {
            tracks.value = tracks.value.mapValues { (_, v) -> v.copy(lastPlayedAt = null) }
        }

        override suspend fun resetAllPlayCounts() {
            tracks.value = tracks.value.mapValues { (_, v) -> v.copy(playCount = 0) }
        }

        override fun observeAllTracks(): Flow<List<TrackEntity>> =
            tracks.map { it.values.toList() }

        override fun observeLikedTracks(): Flow<List<TrackEntity>> =
            tracks.map { map -> map.values.filter { it.isLiked }.sortedByDescending { it.likedAt ?: 0L } }

        override fun observeLikedVideoIds(): Flow<List<String>> =
            tracks.map { map -> map.values.filter { it.isLiked }.map { it.videoId } }

        override fun observeRecentlyPlayed(): Flow<List<TrackEntity>> =
            tracks.map { map -> map.values.filter { it.lastPlayedAt != null }.sortedByDescending { it.lastPlayedAt }.take(50) }

        override fun observeMostPlayed(): Flow<List<TrackEntity>> =
            tracks.map { map ->
                map.values.filter { it.playCount > 0 }
                    .sortedWith(compareByDescending<TrackEntity> { it.playCount }.thenByDescending { it.lastPlayedAt ?: 0L })
                    .take(50)
            }

        override suspend fun insertPlaylist(playlist: PlaylistEntity): Long {
            val id = if (playlist.id == 0L) nextPlaylistId++ else playlist.id
            playlists.value = playlists.value + (id to playlist.copy(id = id))
            return id
        }

        override suspend fun updatePlaylist(playlistId: Long, name: String, description: String) {
            val existing = playlists.value[playlistId] ?: return
            playlists.value = playlists.value + (playlistId to existing.copy(name = name, description = description))
        }

        override suspend fun updatePlaylistCover(playlistId: Long, coverPath: String?) {
            val existing = playlists.value[playlistId] ?: return
            playlists.value = playlists.value + (playlistId to existing.copy(customCoverPath = coverPath))
        }

        override suspend fun getPlaylistByIdSnapshot(playlistId: Long): PlaylistEntity? =
            playlists.value[playlistId]

        override suspend fun updatePlaylistPinned(playlistId: Long, isPinned: Boolean) {
            val existing = playlists.value[playlistId] ?: return
            playlists.value = playlists.value + (playlistId to existing.copy(isPinned = isPinned))
        }

        override suspend fun deletePlaylist(playlistId: Long) {
            playlists.value = playlists.value - playlistId
            refs.value = refs.value.filterNot { it.playlistId == playlistId }
        }

        override suspend fun addTrackToPlaylist(ref: PlaylistTrackCrossRef) {
            if (refs.value.none { it.playlistId == ref.playlistId && it.videoId == ref.videoId }) {
                refs.value = refs.value + ref
            }
        }

        override suspend fun removeTrackFromPlaylist(playlistId: Long, videoId: String) {
            refs.value = refs.value.filterNot { it.playlistId == playlistId && it.videoId == videoId }
        }

        override fun observePlaylists(): Flow<List<PlaylistEntity>> =
            playlists.map { map ->
                map.values.sortedWith(compareByDescending<PlaylistEntity> { it.isPinned }.thenByDescending { it.createdAt })
            }

        override fun observePlaylistById(playlistId: Long): Flow<PlaylistEntity?> =
            playlists.map { it[playlistId] }

        override fun observeAllPlaylistTrackEntries(): Flow<List<PlaylistTrackEntry>> =
            refs.map { list ->
                list.sortedByDescending { it.addedAt }
                    .mapNotNull { ref ->
                        tracks.value[ref.videoId]?.let { PlaylistTrackEntry(ref.playlistId, ref.addedAt, it) }
                    }
            }

        override fun observeTracksForPlaylist(playlistId: Long): Flow<List<TrackEntity>> =
            refs.map { list ->
                list.filter { it.playlistId == playlistId }
                    .sortedByDescending { it.addedAt }
                    .mapNotNull { tracks.value[it.videoId] }
            }

        override suspend fun upsertOfflineTrack(entity: OfflineTrackEntity) {
            offline.value = offline.value + (entity.videoId to entity)
        }

        override suspend fun getOfflineTrack(videoId: String): OfflineTrackEntity? = offline.value[videoId]

        override suspend fun deleteOfflineTrack(videoId: String) {
            offline.value = offline.value - videoId
        }

        override suspend fun deleteAllOfflineTracks() {
            offline.value = emptyMap()
        }

        override suspend fun getAllOfflineTracksSnapshot(): List<OfflineTrackEntity> =
            offline.value.values.toList()

        override fun observeOfflineVideoIds(): Flow<List<String>> =
            offline.map { it.keys.toList() }

        override fun observeOfflineTracks(): Flow<List<OfflineTrackWithMeta>> =
            offline.map { map ->
                map.values.sortedByDescending { it.downloadedAt }.mapNotNull { entity ->
                    tracks.value[entity.videoId]?.let { t ->
                        OfflineTrackWithMeta(
                            filePath = entity.filePath,
                            mimeType = entity.mimeType,
                            bitrateKbps = entity.bitrateKbps,
                            codecLabel = entity.codecLabel,
                            fileSizeBytes = entity.fileSizeBytes,
                            downloadedAt = entity.downloadedAt,
                            track = t
                        )
                    }
                }
            }

        override suspend fun upsertSearchHistory(entry: SearchHistoryEntity) {
            history.value = history.value + (entry.query to entry)
        }

        override suspend fun deleteSearchHistory(query: String) {
            history.value = history.value - query
        }

        override suspend fun clearSearchHistory() {
            history.value = emptyMap()
        }

        override fun observeSearchHistory(): Flow<List<String>> =
            history.map { map -> map.values.sortedByDescending { it.searchedAt }.map { it.query }.take(12) }

        override suspend fun upsertGeneratedMix(mix: GeneratedMixEntity) {
            mixes.value = mixes.value + (mix.id to mix)
        }

        override suspend fun clearTracksForMix(mixId: String) {
            mixRefs.value = mixRefs.value.filterNot { it.mixId == mixId }
        }

        override suspend fun insertGeneratedMixTracks(refs: List<GeneratedMixTrackCrossRef>) {
            mixRefs.value = mixRefs.value + refs
        }

        override fun observeGeneratedMixes(): Flow<List<GeneratedMixEntity>> =
            mixes.map { map -> map.values.sortedBy { it.sortOrder } }

        override fun observeGeneratedMixById(mixId: String): Flow<GeneratedMixEntity?> =
            mixes.map { it[mixId] }

        override suspend fun getGeneratedMixesSnapshot(): List<GeneratedMixEntity> =
            mixes.value.values.sortedBy { it.sortOrder }

        override fun observeAllGeneratedMixTrackEntries(): Flow<List<GeneratedMixTrackEntry>> =
            mixRefs.map { list ->
                list.sortedWith(compareBy<GeneratedMixTrackCrossRef> { it.mixId }.thenBy { it.position })
                    .mapNotNull { ref ->
                        tracks.value[ref.videoId]?.let { GeneratedMixTrackEntry(ref.mixId, ref.position, it) }
                    }
            }

        override fun observeTracksForGeneratedMix(mixId: String): Flow<List<TrackEntity>> =
            mixRefs.map { list ->
                list.filter { it.mixId == mixId }
                    .sortedBy { it.position }
                    .mapNotNull { tracks.value[it.videoId] }
            }
    }
}
