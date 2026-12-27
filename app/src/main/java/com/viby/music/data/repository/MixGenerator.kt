package com.viby.music.data.repository

import com.viby.music.data.model.GeneratedMix
import com.viby.music.data.model.MixStyle
import com.viby.music.data.model.Track
import com.viby.music.data.offline.LocalAudioImporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

/**
 * Generates Spotify-style weekly and daily mixes ("Release Radar", "Discover Weekly",
 * "Daily Mix 1/2", and a rotating "Genre Mix") targeting 50+ unique official ATV tracks per mix.
 *
 * Refreshes automatically once per Friday cycle (00:00 local time) or manually on user request.
 */
object MixGenerator {

    const val TARGET_TRACK_COUNT = 52

    const val MIX_ID_RELEASE_RADAR = "release_radar"
    const val MIX_ID_DISCOVER_WEEKLY = "discover_weekly"
    const val MIX_ID_ARTIST_1 = "artist_mix_1"
    const val MIX_ID_ARTIST_2 = "artist_mix_2"
    const val MIX_ID_GENRE = "genre_mix_1"

    private val CURATED_RELEASE_QUERIES = listOf(
        "new indie pop songs official audio",
        "latest r&b soul songs official audio",
        "new alternative rock official audio",
        "new pop hits official audio",
        "new chill electronic official audio",
        "new acoustic ballad official audio"
    )

    private val CURATED_GENRE_CLUSTERS = listOf(
        GenreCluster("Lo-Fi & Chill Mix", "Late-night study beats & mellow grooves", listOf("lofi beats instrumental", "chillhop beats", "ambient chill instrumental", "downtempo chill"), 0xFFB8C4BA, 0xFF141816),
        GenreCluster("City Pop Mix", "Vintage Tokyo synth grooves & warm brass", listOf("japanese city pop", "80s city pop classic", "future funk city pop", "retro synth pop"), 0xFFE3B4B8, 0xFF1F1617),
        GenreCluster("Jazz & Soul Mix", "Warm piano trios, neo-soul & smooth horns", listOf("jazz piano trio", "neo soul chill", "bossa nova jazz", "smooth jazz instrumental"), 0xFFDFBE99, 0xFF1D1813),
        GenreCluster("Synthwave Mix", "Analog synth melodies & midnight highway energy", listOf("synthwave retrowave", "outrun instrumental", "dreamwave synth", "darksynth melodic"), 0xFFA5B8D0, 0xFF13171E),
        GenreCluster("Indie & Dream Pop", "Airy guitars, warm reverb & indie essentials", listOf("indie pop official audio", "dream pop shoegaze", "bedroom pop chill", "alternative indie"), 0xFFC7C2B8, 0xFF181715),
        GenreCluster("Acoustic & Ballad", "Stripped-down studio warmth & vocal focus", listOf("acoustic pop official audio", "indie folk acoustic", "k-ballad official audio", "piano ballad official audio"), 0xFF9FC6B4, 0xFF121A16)
    )

    private val GENRE_KEYWORDS = mapOf(
        0 to listOf("lofi", "lo-fi", "chill", "study", "beat", "ambient"),
        1 to listOf("city pop", "tokyo", "shibuya", "tatsuro", "mariya", "funk"),
        2 to listOf("jazz", "piano", "bossa", "soul", "neo-soul", "trumpet", "sax"),
        3 to listOf("synth", "retro", "wave", "electronic", "neon", "electro"),
        4 to listOf("indie", "dream", "bedroom", "alt", "shoegaze", "tame", "clairo"),
        5 to listOf("acoustic", "folk", "ballad", "unplugged", "guitar", "k-ballad")
    )

    private val CURATED_ARTIST_CLUSTERS = listOf(
        listOf("Tame Impala", "Khruangbin", "Men I Trust", "Clairo"),
        listOf("Fujii Kaze", "Nujabes", "Lamp", "Tom Misch"),
        listOf("Daniel Caesar", "SZA", "Frank Ocean", "Steve Lacy")
    )

    internal data class GenreCluster(
        val title: String,
        val description: String,
        val queries: List<String>,
        val primaryColorHex: Long,
        val secondaryColorHex: Long
    )

    internal data class UserTasteProfile(
        val rankedArtists: List<String>,
        val topOnlineTracks: List<Track>,
        val preferredGenreIndex: Int
    )

    /**
     * Returns the YYYY-MM-DD key of the most recent Friday at or before [epochMs].
     * Changes automatically at Friday 00:00 in [timeZone].
     */
    fun computeFridayCycleKey(
        epochMs: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = epochMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val dayOfWeek = cal.get(Calendar.DAY_OF_WEEK)
        val daysSinceFriday = (dayOfWeek - Calendar.FRIDAY + 7) % 7
        cal.add(Calendar.DAY_OF_MONTH, -daysSinceFriday)

        val year = cal.get(Calendar.YEAR)
        val month = (cal.get(Calendar.MONTH) + 1).toString().padStart(2, '0')
        val day = cal.get(Calendar.DAY_OF_MONTH).toString().padStart(2, '0')
        return "$year-$month-$day"
    }

    /**
     * Returns true when persisted mixes are missing or belong to an earlier Friday cycle.
     */
    fun isRefreshDue(
        existingCycleKeys: List<String>,
        nowMs: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Boolean {
        if (existingCycleKeys.isEmpty()) return true
        val currentKey = computeFridayCycleKey(nowMs, timeZone)
        return existingCycleKeys.any { it != currentKey }
    }

    /**
     * Formats a human-friendly short date from epochMs (e.g. "Fri, 25 Dec").
     */
    fun formatCycleDateShort(
        epochMs: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = epochMs }
        val dayNames = arrayOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
        val monthNames = arrayOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
        val dow = dayNames[(cal.get(Calendar.DAY_OF_WEEK) - 1).coerceIn(0, 6)]
        val mon = monthNames[cal.get(Calendar.MONTH).coerceIn(0, 11)]
        val day = cal.get(Calendar.DAY_OF_MONTH)
        return "$dow, $day $mon"
    }

    internal fun buildTasteProfile(
        libraryTracks: List<Track>,
        cycleKey: String
    ): UserTasteProfile {
        val artistScores = mutableMapOf<String, Int>()
        val artistDisplay = mutableMapOf<String, String>()

        for (track in libraryTracks) {
            val cleanArtist = track.artist
                .split(Regex("""\s*(?:&|,|feat\.?|ft\.?|×|x)\s*""", RegexOption.IGNORE_CASE))
                .firstOrNull()?.trim().orEmpty()
            if (cleanArtist.isBlank() || cleanArtist.equals("Unknown Artist", ignoreCase = true) || cleanArtist.equals("Local File", ignoreCase = true)) {
                continue
            }
            val key = cleanArtist.lowercase(Locale.ROOT)
            val weight = (track.playCount * 3) + (if (track.isLiked) 5 else 0) + 1
            artistScores[key] = (artistScores[key] ?: 0) + weight
            artistDisplay.putIfAbsent(key, cleanArtist)
        }

        val rankedArtists = artistScores.entries
            .sortedByDescending { it.value }
            .mapNotNull { artistDisplay[it.key] }
            .take(10)

        val topOnlineTracks = libraryTracks
            .filter { !LocalAudioImporter.isLocalTrackId(it.videoId) }
            .sortedByDescending { (it.playCount * 3) + (if (it.isLiked) 6 else 0) }
            .take(8)

        // Infer genre from user's titles/albums/artists, falling back to Friday rotation
        val corpus = libraryTracks.joinToString(" ") { "${it.title} ${it.artist} ${it.album}" }.lowercase(Locale.ROOT)
        val genreHits = GENRE_KEYWORDS.mapValues { (_, keywords) ->
            keywords.count { kw -> corpus.contains(kw) }
        }
        val bestHit = genreHits.maxByOrNull { it.value }
        val cycleHash = abs(cycleKey.hashCode())
        val preferredGenreIndex = if (bestHit != null && bestHit.value >= 2) {
            bestHit.key
        } else {
            cycleHash % CURATED_GENRE_CLUSTERS.size
        }

        return UserTasteProfile(
            rankedArtists = rankedArtists,
            topOnlineTracks = topOnlineTracks,
            preferredGenreIndex = preferredGenreIndex
        )
    }

    /**
     * Round-robin interleaving across artists so listeners never hear one artist clustered
     * consecutively (mirrors real streaming mix sequencing).
     */
    internal fun interleaveByArtist(tracks: List<Track>): List<Track> {
        if (tracks.size <= 2) return tracks
        val buckets = linkedMapOf<String, ArrayDeque<Track>>()
        for (track in tracks) {
            val key = track.artist.trim().lowercase(Locale.ROOT).ifBlank { track.videoId }
            buckets.getOrPut(key) { ArrayDeque() }.addLast(track)
        }

        val output = ArrayList<Track>(tracks.size)
        var addedAny = true
        while (addedAny) {
            addedAny = false
            for (queue in buckets.values) {
                if (queue.isNotEmpty()) {
                    output.add(queue.removeFirst())
                    addedAny = true
                }
            }
        }
        return output
    }

    suspend fun generateAllMixes(
        libraryTracks: List<Track>,
        hideExplicit: Boolean,
        nowMs: Long,
        searchRemote: suspend (String) -> List<Track>,
        radioRemote: suspend (String) -> List<Track>,
        timeZone: TimeZone = TimeZone.getDefault()
    ): List<GeneratedMix> {
        val cycleKey = computeFridayCycleKey(nowMs, timeZone)
        val cycleHash = abs(cycleKey.hashCode())
        val profile = buildTasteProfile(libraryTracks, cycleKey)
        val knownVideoIds = libraryTracks.map { it.videoId }.toSet()

        fun cleanFilter(raw: List<Track>): List<Track> =
            if (hideExplicit) raw.filterNot { it.isExplicit } else raw

        val results = mutableListOf<GeneratedMix>()

        // 1. Release Radar (Friday refreshed new & latest official studio tracks from favorite artists)
        val radarQueries = buildList {
            profile.rankedArtists.take(5).forEach { artist ->
                add("$artist new song official audio")
            }
            val startIdx = cycleHash % CURATED_RELEASE_QUERIES.size
            for (i in CURATED_RELEASE_QUERIES.indices) {
                add(CURATED_RELEASE_QUERIES[(startIdx + i) % CURATED_RELEASE_QUERIES.size])
            }
        }
        val radarTracks = collectMixTracks(
            queries = radarQueries,
            radioSeeds = profile.topOnlineTracks.take(2).map { it.videoId },
            targetCount = TARGET_TRACK_COUNT,
            excludeIds = emptySet(),
            filter = ::cleanFilter,
            searchRemote = searchRemote,
            radioRemote = radioRemote
        )
        if (radarTracks.isNotEmpty()) {
            val subtitleArtists = radarTracks.map { it.artist }.distinct().take(3).joinToString(", ")
            results.add(
                GeneratedMix(
                    id = MIX_ID_RELEASE_RADAR,
                    title = "Release Radar",
                    subtitle = if (subtitleArtists.isNotBlank()) "Fresh picks with $subtitleArtists" else "Weekly picks",
                    description = "New tracks from your top artists & weekly picks. Updates every Friday.",
                    style = MixStyle.RELEASE_RADAR,
                    primaryColorHex = 0xFFE35D28,
                    secondaryColorHex = 0xFF14161D,
                    badgeLabel = "FRIDAY",
                    fridayCycleKey = cycleKey,
                    updatedAtMs = nowMs,
                    tracks = radarTracks
                )
            )
        }

        // 2. Discover Weekly (radio-driven discovery excluding heavily played tracks when possible)
        val discoverSeedTracks = profile.topOnlineTracks.shuffled(kotlin.random.Random(cycleHash))
        val discoverQueries = buildList {
            val nextGenre = CURATED_GENRE_CLUSTERS[(profile.preferredGenreIndex + 1) % CURATED_GENRE_CLUSTERS.size]
            addAll(nextGenre.queries)
            profile.rankedArtists.drop(2).take(3).forEach { add("$it similar artists official audio") }
        }
        val heavilyPlayedIds = libraryTracks.filter { it.playCount >= 3 }.map { it.videoId }.toSet()
        val discoverTracks = collectMixTracks(
            queries = discoverQueries,
            radioSeeds = discoverSeedTracks.take(4).map { it.videoId },
            targetCount = TARGET_TRACK_COUNT,
            excludeIds = heavilyPlayedIds,
            fallbackIfShort = knownVideoIds,
            filter = ::cleanFilter,
            searchRemote = searchRemote,
            radioRemote = radioRemote
        )
        if (discoverTracks.isNotEmpty()) {
            val subtitleArtists = discoverTracks.map { it.artist }.distinct().take(3).joinToString(", ")
            results.add(
                GeneratedMix(
                    id = MIX_ID_DISCOVER_WEEKLY,
                    title = "Discover Weekly",
                    subtitle = subtitleArtists.ifBlank { "New studio gems tailored for you" },
                    description = "Your weekly mixtape of fresh studio discoveries inspired by your listening habits. Updates every Friday.",
                    style = MixStyle.DISCOVER_WEEKLY,
                    primaryColorHex = 0xFFE5DFD3,
                    secondaryColorHex = 0xFF181C24,
                    badgeLabel = "WEEKLY",
                    fridayCycleKey = cycleKey,
                    updatedAtMs = nowMs,
                    tracks = discoverTracks
                )
            )
        }

        // 3. Daily Mix 1 (Top Artists Cluster #1)
        val mix1Artists = if (profile.rankedArtists.size >= 2) {
            profile.rankedArtists.take(3)
        } else {
            CURATED_ARTIST_CLUSTERS[cycleHash % CURATED_ARTIST_CLUSTERS.size]
        }
        val mix1Tracks = collectMixTracks(
            queries = mix1Artists.map { "$it official audio" } + listOf("essential ${mix1Artists.first()} studio tracks"),
            radioSeeds = profile.topOnlineTracks.take(2).map { it.videoId },
            targetCount = TARGET_TRACK_COUNT,
            excludeIds = emptySet(),
            filter = ::cleanFilter,
            searchRemote = searchRemote,
            radioRemote = radioRemote
        )
        if (mix1Tracks.isNotEmpty()) {
            results.add(
                GeneratedMix(
                    id = MIX_ID_ARTIST_1,
                    title = "Daily Mix 1",
                    subtitle = mix1Artists.take(3).joinToString(", ") + " & more",
                    description = "A studio blend built around ${mix1Artists.joinToString(", ")} and similar official tracks.",
                    style = MixStyle.ARTIST_MIX,
                    primaryColorHex = 0xFFA2DDD3,
                    secondaryColorHex = 0xFF141716,
                    badgeLabel = "MIX 01",
                    fridayCycleKey = cycleKey,
                    updatedAtMs = nowMs,
                    tracks = mix1Tracks
                )
            )
        }

        // 4. Daily Mix 2 (Next Artists Cluster or Complementary Curated Cluster)
        val mix2Artists = if (profile.rankedArtists.size >= 5) {
            profile.rankedArtists.drop(3).take(3)
        } else {
            CURATED_ARTIST_CLUSTERS[(cycleHash + 1) % CURATED_ARTIST_CLUSTERS.size]
        }
        val mix2Tracks = collectMixTracks(
            queries = mix2Artists.map { "$it official audio" } + listOf("${mix2Artists.first()} best songs"),
            radioSeeds = profile.topOnlineTracks.drop(2).take(2).map { it.videoId },
            targetCount = TARGET_TRACK_COUNT,
            excludeIds = emptySet(),
            filter = ::cleanFilter,
            searchRemote = searchRemote,
            radioRemote = radioRemote
        )
        if (mix2Tracks.isNotEmpty()) {
            results.add(
                GeneratedMix(
                    id = MIX_ID_ARTIST_2,
                    title = "Daily Mix 2",
                    subtitle = mix2Artists.take(3).joinToString(", ") + " & more",
                    description = "A curated mix inspired by ${mix2Artists.joinToString(", ")} and complementary studio artists.",
                    style = MixStyle.ARTIST_MIX,
                    primaryColorHex = 0xFFE4C5A2,
                    secondaryColorHex = 0xFF191613,
                    badgeLabel = "MIX 02",
                    fridayCycleKey = cycleKey,
                    updatedAtMs = nowMs,
                    tracks = mix2Tracks
                )
            )
        }

        // 5. Rotating Genre / Mood Mix
        val genreCluster = CURATED_GENRE_CLUSTERS[profile.preferredGenreIndex]
        val genreTracks = collectMixTracks(
            queries = genreCluster.queries + listOf("${genreCluster.title.removeSuffix(" Mix")} official audio"),
            radioSeeds = emptyList(),
            targetCount = TARGET_TRACK_COUNT,
            excludeIds = emptySet(),
            filter = ::cleanFilter,
            searchRemote = searchRemote,
            radioRemote = radioRemote
        )
        if (genreTracks.isNotEmpty()) {
            results.add(
                GeneratedMix(
                    id = MIX_ID_GENRE,
                    title = genreCluster.title,
                    subtitle = genreCluster.description,
                    description = "${genreCluster.description}. Updates every Friday.",
                    style = MixStyle.GENRE_MIX,
                    primaryColorHex = genreCluster.primaryColorHex,
                    secondaryColorHex = genreCluster.secondaryColorHex,
                    badgeLabel = "GENRE MIX",
                    fridayCycleKey = cycleKey,
                    updatedAtMs = nowMs,
                    tracks = genreTracks
                )
            )
        }

        return results
    }

    private suspend fun collectMixTracks(
        queries: List<String>,
        radioSeeds: List<String>,
        targetCount: Int,
        excludeIds: Set<String>,
        fallbackIfShort: Set<String> = emptySet(),
        filter: (List<Track>) -> List<Track>,
        searchRemote: suspend (String) -> List<Track>,
        radioRemote: suspend (String) -> List<Track>
    ): List<Track> {
        val unique = linkedMapOf<String, Track>()
        val overflow = linkedMapOf<String, Track>()

        fun addBatch(batch: List<Track>) {
            for (track in filter(batch)) {
                if (unique.size >= targetCount) break
                if (track.videoId in excludeIds || track.videoId in fallbackIfShort) {
                    overflow.putIfAbsent(track.videoId, track)
                } else {
                    unique.putIfAbsent(track.videoId, track)
                }
            }
        }

        for (seedId in radioSeeds) {
            if (unique.size >= targetCount) break
            try {
                addBatch(radioRemote(seedId))
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                // Continue with remaining seeds
            }
            delay(80L)
        }

        for (query in queries) {
            if (unique.size >= targetCount) break
            try {
                addBatch(searchRemote(query))
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                // Continue with remaining queries
            }
            delay(80L)
        }

        if (unique.size < targetCount && overflow.isNotEmpty()) {
            for ((id, track) in overflow) {
                if (unique.size >= targetCount) break
                unique.putIfAbsent(id, track)
            }
        }

        return interleaveByArtist(unique.values.toList()).take(targetCount)
    }
}
