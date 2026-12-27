package com.viby.music.data.repository

import com.viby.music.data.model.Track
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class MixGeneratorTest {

    private val utc = TimeZone.getTimeZone("UTC")

    private fun utcMs(year: Int, month1Based: Int, day: Int, hour: Int = 12): Long {
        return Calendar.getInstance(utc).apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month1Based - 1)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    @Test
    fun computeFridayCycleKey_rollsOverStrictlyAtFridayMidnight() {
        // 2026-12-24 is Thursday, 2026-12-25 is Friday
        val thursdayLate = utcMs(2026, 12, 24, hour = 23)
        val fridayStart = utcMs(2026, 12, 25, hour = 0)
        val saturday = utcMs(2026, 12, 26, hour = 10)
        val sunday = utcMs(2026, 12, 27, hour = 10)
        val nextThursday = utcMs(2026, 12, 31, hour = 18)
        val nextFriday = utcMs(2027, 1, 1, hour = 0)

        assertEquals("2026-12-18", MixGenerator.computeFridayCycleKey(thursdayLate, utc))
        assertEquals("2026-12-25", MixGenerator.computeFridayCycleKey(fridayStart, utc))
        assertEquals("2026-12-25", MixGenerator.computeFridayCycleKey(saturday, utc))
        assertEquals("2026-12-25", MixGenerator.computeFridayCycleKey(sunday, utc))
        assertEquals("2026-12-25", MixGenerator.computeFridayCycleKey(nextThursday, utc))
        assertEquals("2027-01-01", MixGenerator.computeFridayCycleKey(nextFriday, utc))
    }

    @Test
    fun isRefreshDue_detectsEmptyAndStaleCycles() {
        val friday = utcMs(2026, 12, 25, hour = 8)
        assertTrue(MixGenerator.isRefreshDue(emptyList(), friday, utc))
        assertTrue(MixGenerator.isRefreshDue(listOf("2026-12-18"), friday, utc))
        assertFalse(MixGenerator.isRefreshDue(listOf("2026-12-25", "2026-12-25"), friday, utc))
        assertTrue(MixGenerator.isRefreshDue(listOf("2026-12-25", "2026-12-18"), friday, utc))
    }

    @Test
    fun interleaveByArtist_spreadsSameArtistTracksApart() {
        val input = listOf(
            Track("1", "A1", "Artist A"),
            Track("2", "A2", "Artist A"),
            Track("3", "A3", "Artist A"),
            Track("4", "B1", "Artist B"),
            Track("5", "B2", "Artist B"),
            Track("6", "C1", "Artist C")
        )
        val ordered = MixGenerator.interleaveByArtist(input)
        assertEquals(listOf("1", "4", "6", "2", "5", "3"), ordered.map { it.videoId })
    }

    @Test
    fun buildTasteProfile_ranksTopArtistsIgnoresLocalIdsAndDetectsGenre() {
        val library = listOf(
            Track("local_111111111111", "Local Jazz Piano", "Local File", playCount = 99),
            Track("t1", "Tokyo Night", "Tatsuro", album = "City Pop Gems", isLiked = true, playCount = 5),
            Track("t2", "Shibuya Funk", "Mariya", album = "City Pop Classics", isLiked = true, playCount = 3),
            Track("t3", "Echo", "Clairo", isLiked = false, playCount = 1)
        )
        val profile = MixGenerator.buildTasteProfile(library, "2026-12-25")
        assertEquals("Tatsuro", profile.rankedArtists.first())
        assertFalse(profile.topOnlineTracks.any { it.videoId.startsWith("local_") })
        assertEquals(1, profile.preferredGenreIndex) // City Pop cluster
    }

    @Test
    fun generateAllMixes_buildsFiveFiftyPlusTrackMixesAndRespectsExplicitFilter() = runTest {
        var counter = 0
        val nowMs = utcMs(2026, 12, 25, hour = 10)
        val mixes = MixGenerator.generateAllMixes(
            libraryTracks = listOf(
                Track("seed1", "Neon Sky", "Artist One", isLiked = true, playCount = 4),
                Track("seed2", "Velvet", "Artist Two", isLiked = true, playCount = 2)
            ),
            hideExplicit = true,
            nowMs = nowMs,
            searchRemote = { q ->
                (1..18).map { i ->
                    counter += 1
                    Track(
                        videoId = "id_$counter",
                        title = "$q Track $i",
                        artist = "Band ${i % 6}",
                        isExplicit = (i == 1),
                        thumbnailUrl = "https://example.com/$counter.jpg"
                    )
                }
            },
            radioRemote = { seed ->
                (1..10).map { i ->
                    counter += 1
                    Track(
                        videoId = "rad_$counter",
                        title = "Radio $seed $i",
                        artist = "Radio Artist ${i % 5}",
                        thumbnailUrl = "https://example.com/r_$counter.jpg"
                    )
                }
            },
            timeZone = utc
        )

        assertEquals(5, mixes.size)
        mixes.forEach { mix ->
            assertEquals("2026-12-25", mix.fridayCycleKey)
            assertTrue("Expected >= 50 tracks in ${mix.title}, got ${mix.tracks.size}", mix.tracks.size >= 50)
            assertTrue(mix.tracks.none { it.isExplicit })
            assertEquals(mix.tracks.size, mix.tracks.distinctBy { it.videoId }.size)
        }
    }

    @Test
    fun generateAllMixes_discoverWeeklyPrefersUnknownTracksOverKnownLibraryTracks() = runTest {
        val nowMs = utcMs(2026, 12, 25, hour = 10)
        val knownTrack = Track("known_1", "Known Song", "Familiar Artist", isLiked = true, playCount = 1)
        val freshTracks = (1..60).map { i ->
            Track("fresh_$i", "Fresh Song $i", "New Artist ${i % 10}", thumbnailUrl = "https://example.com/$i.jpg")
        }
        val mixes = MixGenerator.generateAllMixes(
            libraryTracks = listOf(knownTrack),
            hideExplicit = false,
            nowMs = nowMs,
            searchRemote = { listOf(knownTrack) + freshTracks },
            radioRemote = { emptyList() },
            timeZone = utc
        )
        val discover = mixes.first { it.id == MixGenerator.MIX_ID_DISCOVER_WEEKLY }
        assertEquals(MixGenerator.TARGET_TRACK_COUNT, discover.tracks.size)
        assertFalse(discover.tracks.any { it.videoId == "known_1" })
    }
}
