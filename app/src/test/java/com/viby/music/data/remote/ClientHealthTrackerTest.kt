package com.viby.music.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClientHealthTrackerTest {

    @Test
    fun prioritize_movesForbiddenVideoClientToExcludedFallback() {
        var now = 1_000L
        val tracker = ClientHealthTracker(clockMs = { now })
        val order = listOf("VISIONOS", "ANDROID_VR", "IOS", "ANDROID")

        tracker.recordFailure("vid1", "VISIONOS", ClientFailureKind.MEDIA_FORBIDDEN)
        val (primary, excluded) = tracker.prioritize("vid1", order)
        assertEquals(listOf("ANDROID_VR", "IOS", "ANDROID"), primary)
        assertEquals(listOf("VISIONOS"), excluded)

        // Different video should still keep VISIONOS in primary (not excluded),
        // ranked behind healthy clients because its failure streak lowers its score by 18.
        val (otherPrimary, otherExcluded) = tracker.prioritize("vid2", order)
        assertEquals(listOf("ANDROID_VR", "IOS", "ANDROID", "VISIONOS"), otherPrimary)
        assertTrue(otherExcluded.isEmpty())

        // After 5 min TTL, vid1 exclusion expires
        now += 5 * 60 * 1000L + 1L
        val (afterExpiry, afterExcluded) = tracker.prioritize("vid1", order)
        assertTrue(afterExcluded.isEmpty())
        assertTrue(afterPrimaryContains(afterExpiry, "VISIONOS"))
    }

    @Test
    fun repeatedForbidden_triggersGlobalCooldownAndSuccessClearsIt() {
        var now = 0L
        val tracker = ClientHealthTracker(clockMs = { now })
        val order = listOf("VISIONOS", "ANDROID_VR", "IOS")

        tracker.recordFailure("vid1", "VISIONOS", ClientFailureKind.MEDIA_FORBIDDEN)
        assertFalse(tracker.isCoolingDown("VISIONOS"))

        tracker.recordFailure("vid2", "VISIONOS", ClientFailureKind.MEDIA_FORBIDDEN)
        assertTrue(tracker.isCoolingDown("VISIONOS"))

        // Healthy clients move ahead of cooling VISIONOS for a brand-new video
        val (primary, _) = tracker.prioritize("vid3", order)
        assertEquals(listOf("ANDROID_VR", "IOS", "VISIONOS"), primary)

        // Success clears cooldown and failure streak
        tracker.recordSuccess("VISIONOS")
        assertFalse(tracker.isCoolingDown("VISIONOS"))
        assertEquals(0, tracker.snapshot("VISIONOS").consecutiveFailures)

        // After cooldown duration without success it also expires
        tracker.recordFailure("vid4", "ANDROID_VR", ClientFailureKind.MEDIA_FORBIDDEN)
        tracker.recordFailure("vid5", "ANDROID_VR", ClientFailureKind.MEDIA_FORBIDDEN)
        assertTrue(tracker.isCoolingDown("ANDROID_VR"))
        now += 10 * 60 * 1000L + 1L
        assertFalse(tracker.isCoolingDown("ANDROID_VR"))
    }

    @Test
    fun noDirectUrlAndTokenFailures_doNotTriggerGlobalCooldown() {
        val tracker = ClientHealthTracker(clockMs = { 0L })
        tracker.recordFailure("vid1", "WEB_REMIX", ClientFailureKind.TOKEN)
        tracker.recordFailure("vid2", "WEB_REMIX", ClientFailureKind.TOKEN)
        tracker.recordFailure("vid1", "ANDROID", ClientFailureKind.NO_DIRECT_URL)
        tracker.recordFailure("vid2", "ANDROID", ClientFailureKind.NO_DIRECT_URL)

        assertFalse(tracker.isCoolingDown("WEB_REMIX"))
        assertFalse(tracker.isCoolingDown("ANDROID"))
        assertTrue(tracker.isExcludedForVideo("vid1", "WEB_REMIX"))
        assertTrue(tracker.isExcludedForVideo("vid1", "ANDROID"))
    }

    private fun afterPrimaryContains(list: List<String>, name: String): Boolean = list.contains(name)
}
