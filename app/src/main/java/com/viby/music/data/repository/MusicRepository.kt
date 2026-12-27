package com.viby.music.data.repository

import com.viby.music.data.local.GeneratedMixEntity
import com.viby.music.data.local.GeneratedMixTrackCrossRef
import com.viby.music.data.local.VibyDao
import com.viby.music.data.local.OfflineTrackEntity
import com.viby.music.data.local.PlaylistEntity
import com.viby.music.data.local.PlaylistTrackCrossRef
import com.viby.music.data.local.SearchHistoryEntity
import com.viby.music.data.local.TrackEntity
import com.viby.music.data.model.ArtistStat
import com.viby.music.data.model.AudioQuality
import com.viby.music.data.model.AudioStreamInfo
import com.viby.music.data.model.GeneratedMix
import com.viby.music.data.model.ListeningStats
import com.viby.music.data.model.LocalPlaylist
import com.viby.music.data.model.MixStyle
import com.viby.music.data.model.OfflineTrackInfo
import com.viby.music.data.model.Track
import com.viby.music.data.offline.LocalAudioImporter
import com.viby.music.data.remote.YouTubeMusicClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class ResolvedPlaybackSource(
    val uriString: String,
    val codecLabel: String,
    val isOffline: Boolean,
    val mimeType: String,
    val userAgent: String = "",
    val clientName: String = "",
    val webOrigin: String = ""
)

data class BackupImportSummary(
    val likedImported: Int,
    val playlistsImported: Int,
    val tracksImported: Int
)

class MusicRepository(
    private val dao: VibyDao,
    private val searchSongsRemote: suspend (String) -> List<Track>,
    private val searchSuggestionsRemote: suspend (String) -> List<String> = { emptyList() },
    private val quickPicksRemote: suspend () -> List<Track>,
    private val radioUpNextRemote: suspend (String) -> List<Track>,
    private val lyricsRemote: suspend (String) -> String?,
    private val audioStreamRemote: suspend (String, AudioQuality) -> AudioStreamInfo?,
    private val streamDiagnosticProvider: () -> String? = { null },
    private val streamFailureReporter: (String, String?, Int?) -> Unit = { _, _, _ -> },
    private val streamSuccessReporter: (String?) -> Unit = {},
    private val onCacheCleared: () -> Unit = {},
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    constructor(
        client: YouTubeMusicClient,
        dao: VibyDao
    ) : this(
        dao = dao,
        searchSongsRemote = client::searchOfficialSongs,
        searchSuggestionsRemote = client::getSearchSuggestions,
        quickPicksRemote = client::getQuickPicks,
        radioUpNextRemote = client::getRadioUpNext,
        lyricsRemote = client::getLyrics,
        audioStreamRemote = client::getAudioStreamInfo,
        streamDiagnosticProvider = { client.lastStreamDiagnostic },
        streamFailureReporter = client::reportStreamFailure,
        streamSuccessReporter = client::reportStreamSuccess,
        onCacheCleared = { client.invalidatePoToken() }
    )

    @Volatile
    var lastStreamError: String? = null
        private set

    private data class StreamCacheKey(val videoId: String, val quality: AudioQuality)

    private val streamCache = ConcurrentHashMap<StreamCacheKey, AudioStreamInfo>()
    private val lyricsCacheLock = Any()
    private val lyricsCache = object : LinkedHashMap<String, String>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean {
            return size > MAX_LYRICS_CACHE_SIZE
        }
    }
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    fun observeLikedTracks(): Flow<List<Track>> =
        dao.observeLikedTracks().map { list -> list.map { it.toDomain() } }

    fun observeLikedVideoIds(): Flow<Set<String>> =
        dao.observeLikedVideoIds().map { it.toSet() }

    fun observeRecentlyPlayed(): Flow<List<Track>> =
        dao.observeRecentlyPlayed().map { list -> list.map { it.toDomain() } }

    fun observeMostPlayed(): Flow<List<Track>> =
        dao.observeMostPlayed().map { list -> list.map { it.toDomain() } }

    fun observeOfflineVideoIds(): Flow<Set<String>> =
        dao.observeOfflineVideoIds().map { it.toSet() }

    fun observeOfflineTracks(): Flow<List<OfflineTrackInfo>> =
        dao.observeOfflineTracks().map { list -> list.map { it.toDomain() } }

    fun observeSearchHistory(): Flow<List<String>> =
        dao.observeSearchHistory()

    fun observeGeneratedMixes(): Flow<List<GeneratedMix>> =
        combine(
            dao.observeGeneratedMixes(),
            dao.observeAllGeneratedMixTrackEntries()
        ) { mixes, entries ->
            val grouped = entries.groupBy { it.mixId }
            mixes.map { entity ->
                val mixTracks = grouped[entity.id].orEmpty().map { it.track.toDomain() }
                entity.toDomain(mixTracks)
            }
        }

    fun observeGeneratedMixDetail(mixId: String): Flow<GeneratedMix?> =
        combine(
            dao.observeGeneratedMixById(mixId),
            dao.observeTracksForGeneratedMix(mixId)
        ) { entity, tracks ->
            entity?.toDomain(tracks.map { it.toDomain() })
        }

    suspend fun shouldRefreshWeeklyMixes(nowMs: Long = clockMs()): Boolean {
        val keys = dao.getGeneratedMixesSnapshot().map { it.fridayCycleKey }
        return MixGenerator.isRefreshDue(keys, nowMs)
    }

    suspend fun refreshWeeklyMixes(
        hideExplicit: Boolean,
        nowMs: Long = clockMs()
    ): Result<Int> = safeCall {
        val librarySnapshot = dao.observeAllTracks().first().map { it.toDomain() }
        val generated = MixGenerator.generateAllMixes(
            libraryTracks = librarySnapshot,
            hideExplicit = hideExplicit,
            nowMs = nowMs,
            searchRemote = searchSongsRemote,
            radioRemote = radioUpNextRemote
        )
        if (generated.isEmpty()) {
            error("Unable to load weekly mixes right now.")
        }
        generated.forEachIndexed { idx, mix ->
            mix.tracks.forEach { track -> ensureTrackStored(track) }
            dao.upsertGeneratedMix(
                GeneratedMixEntity(
                    id = mix.id,
                    title = mix.title,
                    subtitle = mix.subtitle,
                    description = mix.description,
                    style = mix.style.name,
                    primaryColorHex = mix.primaryColorHex,
                    secondaryColorHex = mix.secondaryColorHex,
                    badgeLabel = mix.badgeLabel,
                    fridayCycleKey = mix.fridayCycleKey,
                    updatedAtMs = mix.updatedAtMs,
                    sortOrder = idx
                )
            )
            dao.clearTracksForMix(mix.id)
            dao.insertGeneratedMixTracks(
                mix.tracks.mapIndexed { pos, track ->
                    GeneratedMixTrackCrossRef(
                        mixId = mix.id,
                        videoId = track.videoId,
                        position = pos
                    )
                }
            )
        }
        generated.size
    }

    private fun GeneratedMixEntity.toDomain(tracks: List<Track>): GeneratedMix {
        val parsedStyle = MixStyle.entries.firstOrNull { it.name == style } ?: MixStyle.GENRE_MIX
        return GeneratedMix(
            id = id,
            title = title,
            subtitle = subtitle,
            description = description,
            style = parsedStyle,
            primaryColorHex = primaryColorHex,
            secondaryColorHex = secondaryColorHex,
            badgeLabel = badgeLabel,
            fridayCycleKey = fridayCycleKey,
            updatedAtMs = updatedAtMs,
            tracks = tracks
        )
    }

    fun observeListeningStats(): Flow<ListeningStats> =
        combine(
            dao.observeAllTracks(),
            dao.observeOfflineTracks()
        ) { allTracks, offlineRows ->
            val playedTracks = allTracks.filter { it.playCount > 0 }
            val totalPlays = playedTracks.sumOf { it.playCount }
            val estMs = playedTracks.sumOf { it.playCount.toLong() * it.durationMs.coerceAtLeast(0L) }
            val topArtists = playedTracks
                .groupBy { it.artist.trim().ifBlank { "Unknown Artist" } }
                .map { (artist, items) ->
                    ArtistStat(
                        artist = artist,
                        totalPlays = items.sumOf { it.playCount },
                        trackCount = items.size
                    )
                }
                .sortedWith(compareByDescending<ArtistStat> { it.totalPlays }.thenBy { it.artist.lowercase() })
                .take(5)
            val topTracks = playedTracks
                .sortedWith(compareByDescending<TrackEntity> { it.playCount }.thenByDescending { it.lastPlayedAt ?: 0L })
                .take(10)
                .map { it.toDomain() }

            ListeningStats(
                totalPlays = totalPlays,
                estimatedListeningMs = estMs,
                uniquePlayedTracks = playedTracks.size,
                likedCount = allTracks.count { it.isLiked },
                offlineCount = offlineRows.size,
                offlineBytesTotal = offlineRows.sumOf { it.fileSizeBytes },
                topArtists = topArtists,
                topTracks = topTracks
            )
        }

    fun observePlaylists(): Flow<List<LocalPlaylist>> =
        combine(
            dao.observePlaylists(),
            dao.observeAllPlaylistTrackEntries()
        ) { playlists, entries ->
            val grouped = entries.groupBy { it.playlistId }
            playlists.map { entity ->
                val tracks = grouped[entity.id].orEmpty()
                val effectiveCover = entity.customCoverPath?.takeIf { it.isNotBlank() }
                    ?: tracks.firstOrNull()?.track?.thumbnailUrl
                LocalPlaylist(
                    id = entity.id,
                    name = entity.name,
                    description = entity.description,
                    createdAt = entity.createdAt,
                    isPinned = entity.isPinned,
                    trackCount = tracks.size,
                    coverUrl = effectiveCover,
                    customCoverPath = entity.customCoverPath
                )
            }
        }

    fun observePlaylistTracks(playlistId: Long): Flow<Pair<LocalPlaylist?, List<Track>>> =
        combine(
            dao.observePlaylistById(playlistId),
            dao.observeTracksForPlaylist(playlistId)
        ) { entity, tracks ->
            if (entity == null) {
                null to emptyList()
            } else {
                val effectiveCover = entity.customCoverPath?.takeIf { it.isNotBlank() }
                    ?: tracks.firstOrNull()?.thumbnailUrl
                LocalPlaylist(
                    id = entity.id,
                    name = entity.name,
                    description = entity.description,
                    createdAt = entity.createdAt,
                    isPinned = entity.isPinned,
                    trackCount = tracks.size,
                    coverUrl = effectiveCover,
                    customCoverPath = entity.customCoverPath
                ) to tracks.map { it.toDomain() }
            }
        }

    suspend fun searchOfficialSongs(query: String): Result<List<Track>> = safeCall {
        searchSongsRemote(query)
    }

    suspend fun getSearchSuggestions(query: String): List<String> =
        safeCall { searchSuggestionsRemote(query) }.getOrDefault(emptyList())

    suspend fun getQuickPicks(): Result<List<Track>> = safeCall {
        quickPicksRemote()
    }

    suspend fun getRadioUpNext(seedVideoId: String): Result<List<Track>> = safeCall {
        radioUpNextRemote(seedVideoId)
    }

    suspend fun getLyrics(videoId: String, forceRefresh: Boolean = false): String? {
        if (!forceRefresh) {
            synchronized(lyricsCacheLock) {
                lyricsCache[videoId]?.let { return it }
            }
        }
        val fetched = safeCall { lyricsRemote(videoId) }.getOrNull()?.takeIf { it.isNotBlank() }
        if (fetched != null) {
            synchronized(lyricsCacheLock) {
                lyricsCache[videoId] = fetched
            }
        }
        return fetched
    }

    suspend fun resolvePlaybackSource(
        videoId: String,
        preferredQuality: AudioQuality,
        offlineModeOnly: Boolean = false,
        forceRefresh: Boolean = false
    ): ResolvedPlaybackSource? {
        val isLocal = LocalAudioImporter.isLocalTrackId(videoId)
        if (!forceRefresh || offlineModeOnly || isLocal) {
            val offline = dao.getOfflineTrack(videoId)
            if (offline != null) {
                if (isContentUri(offline.filePath)) {
                    return ResolvedPlaybackSource(
                        uriString = offline.filePath,
                        codecLabel = offline.codecLabel,
                        isOffline = true,
                        mimeType = offline.mimeType
                    )
                }
                val file = File(offline.filePath)
                if (file.exists() && file.length() > 0L) {
                    return ResolvedPlaybackSource(
                        uriString = file.toURI().toString(),
                        codecLabel = offline.codecLabel,
                        isOffline = true,
                        mimeType = offline.mimeType
                    )
                } else {
                    dao.deleteOfflineTrack(videoId)
                }
            }
        }

        if (offlineModeOnly || isLocal) {
            return null
        }

        val stream = resolveAudioStream(
            videoId = videoId,
            forceRefresh = forceRefresh,
            preferredQuality = preferredQuality
        ) ?: return null

        return ResolvedPlaybackSource(
            uriString = stream.url,
            codecLabel = stream.codecLabel,
            isOffline = false,
            mimeType = stream.mimeType,
            userAgent = stream.userAgent,
            clientName = stream.clientName,
            webOrigin = stream.webOrigin
        )
    }

    suspend fun resolveAudioStream(
        videoId: String,
        forceRefresh: Boolean = false,
        preferredQuality: AudioQuality = AudioQuality.BEST
    ): AudioStreamInfo? {
        val key = StreamCacheKey(videoId, preferredQuality)
        if (!forceRefresh) {
            val cached = streamCache[key]
            if (cached != null && clockMs() < cached.expiresAtMs) {
                lastStreamError = null
                return cached
            }
        } else {
            streamCache.remove(key)
        }

        val result = safeCall { audioStreamRemote(videoId, preferredQuality) }
        val fresh = result.getOrNull()
        if (fresh != null) {
            streamCache[key] = fresh
            lastStreamError = null
        } else {
            lastStreamError = result.exceptionOrNull()?.let { err ->
                "${err.javaClass.simpleName}: ${err.message?.take(80).orEmpty()}"
            } ?: streamDiagnosticProvider()
        }
        return fresh
    }

    fun invalidateAudioStream(videoId: String) {
        streamCache.keys.removeAll { it.videoId == videoId }
    }

    fun reportStreamFailure(videoId: String, clientName: String?, httpResponseCode: Int?) {
        invalidateAudioStream(videoId)
        streamFailureReporter(videoId, clientName, httpResponseCode)
    }

    fun reportStreamSuccess(clientName: String?) {
        if (!clientName.isNullOrBlank()) {
            streamSuccessReporter(clientName)
        }
    }

    fun clearStreamCache(): Int {
        val count = streamCache.size
        streamCache.clear()
        synchronized(lyricsCacheLock) {
            lyricsCache.clear()
        }
        onCacheCleared()
        return count
    }

    suspend fun hasValidOfflineFile(videoId: String): Boolean {
        val offline = dao.getOfflineTrack(videoId) ?: return false
        if (isContentUri(offline.filePath)) return true
        val file = File(offline.filePath)
        return file.exists() && file.length() > 0L
    }

    private fun isContentUri(path: String): Boolean =
        path.startsWith("content://", ignoreCase = true)

    suspend fun getOfflineTrackInfo(videoId: String): OfflineTrackEntity? =
        dao.getOfflineTrack(videoId)

    suspend fun getAllOfflineTracksSnapshot(): List<OfflineTrackEntity> =
        dao.getAllOfflineTracksSnapshot()

    suspend fun saveOfflineTrack(
        track: Track,
        filePath: String,
        mimeType: String,
        bitrateKbps: Int,
        codecLabel: String,
        fileSizeBytes: Long
    ) {
        ensureTrackStored(track)
        dao.upsertOfflineTrack(
            OfflineTrackEntity(
                videoId = track.videoId,
                filePath = filePath,
                mimeType = mimeType,
                bitrateKbps = bitrateKbps,
                codecLabel = codecLabel,
                fileSizeBytes = fileSizeBytes,
                downloadedAt = clockMs()
            )
        )
    }

    suspend fun deleteOfflineTrack(videoId: String): String? {
        val existing = dao.getOfflineTrack(videoId)
        dao.deleteOfflineTrack(videoId)
        return existing?.filePath
    }

    suspend fun deleteAllOfflineTracks() {
        dao.deleteAllOfflineTracks()
    }

    suspend fun recordPlay(track: Track) {
        val now = clockMs()
        ensureTrackStored(track, lastPlayedAt = now)
        dao.recordTrackPlayed(track.videoId, now)
    }

    suspend fun removeFromRecentlyPlayed(videoId: String) {
        dao.removeFromRecentlyPlayed(videoId)
    }

    suspend fun clearRecentlyPlayed() {
        dao.clearRecentlyPlayed()
    }

    suspend fun resetAllPlayCounts() {
        dao.resetAllPlayCounts()
    }

    suspend fun saveSearchQuery(query: String) {
        val clean = query.trim()
        if (clean.length < 2) return
        dao.upsertSearchHistory(SearchHistoryEntity(query = clean, searchedAt = clockMs()))
    }

    suspend fun deleteSearchQuery(query: String) {
        dao.deleteSearchHistory(query)
    }

    suspend fun clearSearchHistory() {
        dao.clearSearchHistory()
    }

    suspend fun getTrackEntity(videoId: String): TrackEntity? =
        dao.getTrackById(videoId)

    suspend fun getTrackDomainById(videoId: String): Track? =
        dao.getTrackById(videoId)?.toDomain()

    suspend fun toggleLike(track: Track): Boolean {
        val existing = dao.getTrackById(track.videoId)
        val newLikedState = !(existing?.isLiked ?: track.isLiked)
        val now = clockMs()
        if (existing == null) {
            dao.insertTrackIfAbsent(
                TrackEntity.fromDomain(
                    track = track,
                    isLiked = newLikedState,
                    likedAt = if (newLikedState) now else null
                )
            )
        } else {
            dao.updateLikeStatus(
                videoId = track.videoId,
                liked = newLikedState,
                likedAt = if (newLikedState) now else null
            )
        }
        return newLikedState
    }

    suspend fun createPlaylist(
        name: String,
        description: String = "",
        isPinned: Boolean = false,
        customCoverPath: String? = null
    ): Long {
        return dao.insertPlaylist(
            PlaylistEntity(
                name = name.trim().take(120),
                description = description.trim().take(500),
                createdAt = clockMs(),
                isPinned = isPinned,
                customCoverPath = customCoverPath?.takeIf { it.isNotBlank() }
            )
        )
    }

    suspend fun updatePlaylist(playlistId: Long, name: String, description: String) {
        dao.updatePlaylist(playlistId, name.trim().take(120), description.trim().take(500))
    }

    suspend fun updatePlaylistCover(playlistId: Long, coverPath: String?): String? {
        val previous = dao.getPlaylistByIdSnapshot(playlistId)?.customCoverPath
        dao.updatePlaylistCover(playlistId, coverPath?.takeIf { it.isNotBlank() })
        return previous
    }

    suspend fun getPlaylistCoverPath(playlistId: Long): String? =
        dao.getPlaylistByIdSnapshot(playlistId)?.customCoverPath

    suspend fun setPlaylistPinned(playlistId: Long, isPinned: Boolean) {
        dao.updatePlaylistPinned(playlistId, isPinned)
    }

    suspend fun duplicatePlaylist(sourcePlaylistId: Long): Long? {
        val source = dao.observePlaylistById(sourcePlaylistId).first() ?: return null
        val tracks = dao.observeTracksForPlaylist(sourcePlaylistId).first()
        val newId = createPlaylist(
            name = "${source.name} (Copy)",
            description = source.description,
            isPinned = false
        )
        // Insert oldest first so newest-added ordering matches source
        tracks.reversed().forEachIndexed { idx, entity ->
            dao.addTrackToPlaylist(
                PlaylistTrackCrossRef(
                    playlistId = newId,
                    videoId = entity.videoId,
                    addedAt = clockMs() + idx
                )
            )
        }
        return newId
    }

    suspend fun deletePlaylist(playlistId: Long): String? {
        val coverPath = dao.getPlaylistByIdSnapshot(playlistId)?.customCoverPath
        dao.deletePlaylist(playlistId)
        return coverPath
    }

    suspend fun addTrackToPlaylist(playlistId: Long, track: Track) {
        ensureTrackStored(track)
        dao.addTrackToPlaylist(
            PlaylistTrackCrossRef(
                playlistId = playlistId,
                videoId = track.videoId,
                addedAt = clockMs()
            )
        )
    }

    suspend fun removeTrackFromPlaylist(playlistId: Long, videoId: String) {
        dao.removeTrackFromPlaylist(playlistId, videoId)
    }

    suspend fun exportLibraryBackupJson(): String {
        val liked = dao.observeLikedTracks().first()
        val playlists = dao.observePlaylists().first()
        val entriesByPlaylist = dao.observeAllPlaylistTrackEntries().first().groupBy { it.playlistId }

        val payload = buildJsonObject {
            put("app", "VibyMusic")
            put("version", 1)
            put("exportedAt", clockMs())
            put("likedTracks", buildJsonArray {
                liked.forEach { add(trackToJson(it.toDomain())) }
            })
            put("playlists", buildJsonArray {
                playlists.forEach { p ->
                    val tracks = entriesByPlaylist[p.id].orEmpty().map { it.track.toDomain() }
                    add(buildJsonObject {
                        put("name", p.name)
                        put("description", p.description)
                        put("isPinned", p.isPinned)
                        put("tracks", buildJsonArray {
                            tracks.forEach { add(trackToJson(it)) }
                        })
                    })
                }
            })
        }
        return json.encodeToString(JsonObject.serializer(), payload)
    }

    suspend fun importLibraryBackupJson(rawJson: String): Result<BackupImportSummary> = safeCall {
        require(rawJson.toByteArray(Charsets.UTF_8).size <= MAX_BACKUP_BYTES) { "Backup file is too large (max 5 MB)." }
        val root = json.parseToJsonElement(rawJson).jsonObject
        val appTag = root["app"]?.jsonPrimitive?.contentOrNull
        require(appTag == "VibyMusic") { "Not a valid Viby backup file." }

        var likedCount = 0
        var playlistsCount = 0
        var tracksCount = 0
        val now = clockMs()

        val likedArray = (root["likedTracks"] as? JsonArray ?: JsonArray(emptyList()))
            .take(MAX_TRACKS_PER_COLLECTION)
        likedArray.reversed().forEachIndexed { idx, elem ->
            val obj = elem as? JsonObject ?: return@forEachIndexed
            val track = jsonToTrack(obj) ?: return@forEachIndexed
            ensureTrackStored(track)
            dao.updateLikeStatus(track.videoId, true, now + idx)
            likedCount += 1
        }

        val playlistsArray = (root["playlists"] as? JsonArray ?: JsonArray(emptyList()))
            .take(MAX_BACKUP_PLAYLISTS)
        playlistsArray.forEach { elem ->
            val obj = elem as? JsonObject ?: return@forEach
            val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim()?.take(120).orEmpty()
            if (name.isEmpty()) return@forEach
            val description = obj["description"]?.jsonPrimitive?.contentOrNull?.trim()?.take(500).orEmpty()
            val isPinned = obj["isPinned"]?.jsonPrimitive?.booleanOrNull ?: false
            val newId = createPlaylist(name, description, isPinned)
            playlistsCount += 1

            val trackArr = (obj["tracks"] as? JsonArray ?: return@forEach).take(MAX_TRACKS_PER_COLLECTION)
            trackArr.reversed().forEachIndexed { idx, trackElem ->
                val trackObj = trackElem as? JsonObject ?: return@forEachIndexed
                val track = jsonToTrack(trackObj) ?: return@forEachIndexed
                ensureTrackStored(track)
                dao.addTrackToPlaylist(
                    PlaylistTrackCrossRef(
                        playlistId = newId,
                        videoId = track.videoId,
                        addedAt = clockMs() + idx
                    )
                )
                tracksCount += 1
            }
        }

        BackupImportSummary(
            likedImported = likedCount,
            playlistsImported = playlistsCount,
            tracksImported = tracksCount
        )
    }

    private fun trackToJson(track: Track): JsonObject = buildJsonObject {
        put("videoId", track.videoId)
        put("title", track.title)
        put("artist", track.artist)
        put("album", track.album)
        put("durationText", track.durationText)
        put("durationMs", track.durationMs)
        put("thumbnailUrl", track.thumbnailUrl)
        put("isExplicit", track.isExplicit)
    }

    private fun jsonToTrack(obj: JsonObject): Track? {
        val videoId = obj["videoId"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim()?.take(200).orEmpty()
        if (!SAFE_VIDEO_ID_REGEX.matches(videoId) || title.isEmpty()) return null
        val rawThumb = obj["thumbnailUrl"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val safeThumb = if (rawThumb.startsWith("https://", ignoreCase = true)) rawThumb else ""
        return Track(
            videoId = videoId,
            title = title,
            artist = (obj["artist"]?.jsonPrimitive?.contentOrNull?.trim()?.take(200)).orEmpty().ifBlank { "Unknown Artist" },
            album = obj["album"]?.jsonPrimitive?.contentOrNull?.trim()?.take(200).orEmpty(),
            durationText = obj["durationText"]?.jsonPrimitive?.contentOrNull?.trim()?.take(16) ?: "0:00",
            durationMs = (obj["durationMs"]?.jsonPrimitive?.longOrNull ?: 0L).coerceAtLeast(0L),
            thumbnailUrl = safeThumb,
            isExplicit = obj["isExplicit"]?.jsonPrimitive?.booleanOrNull ?: false
        )
    }

    private suspend fun ensureTrackStored(track: Track, lastPlayedAt: Long? = null) {
        dao.insertTrackIfAbsent(TrackEntity.fromDomain(track, lastPlayedAt = lastPlayedAt))
        dao.refreshTrackMetadata(
            videoId = track.videoId,
            title = track.title,
            artist = track.artist,
            album = track.album,
            durationText = track.durationText,
            durationMs = track.durationMs,
            thumbnailUrl = track.thumbnailUrl,
            isExplicit = track.isExplicit
        )
    }

    private suspend inline fun <T> safeCall(block: () -> T): Result<T> {
        return try {
            Result.success(block())
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    companion object {
        private const val MAX_LYRICS_CACHE_SIZE = 50
        private const val MAX_BACKUP_BYTES = 5 * 1024 * 1024
        private const val MAX_BACKUP_PLAYLISTS = 200
        private const val MAX_TRACKS_PER_COLLECTION = 1000
        private val SAFE_VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{3,32}$")
    }
}
