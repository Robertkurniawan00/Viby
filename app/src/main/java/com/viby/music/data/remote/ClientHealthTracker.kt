package com.viby.music.data.remote

import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min

enum class ClientFailureKind {
    MEDIA_FORBIDDEN, // HTTP 403 from googlevideo or pre-flight probe
    PLAYABILITY,     // Non-OK playabilityStatus (LOGIN_REQUIRED, UNPLAYABLE, etc.)
    PLAYER_REQUEST,  // HTTP error or exception calling /player
    NO_DIRECT_URL,   // No direct HTTPS adaptive audio URL (e.g. signatureCipher only)
    MEDIA_FAILURE,   // Other ExoPlayer/network playback error
    TOKEN            // PO Token unavailable or rejected
}

data class ClientHealthSnapshot(
    val successes: Int = 0,
    val failures: Int = 0,
    val consecutiveFailures: Int = 0,
    val lastFailure: ClientFailureKind? = null,
    val cooldownUntilMs: Long = 0L
)

/**
 * Tracks per-client and per-(videoId, client) health so HTTP 403 and failing clients
 * immediately cool down and rotation moves straight to healthier InnerTube clients.
 * Adapted from FrancescoGrazioso/Meld's ClientHealthTracker & DefaultStreamResolver.
 */
class ClientHealthTracker(
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private data class VideoClientKey(val videoId: String, val clientName: String)

    private val clientHealth = ConcurrentHashMap<String, ClientHealthSnapshot>()
    private val videoExcludedUntil = ConcurrentHashMap<VideoClientKey, Long>()

    fun score(clientName: String, nowMs: Long = clockMs()): Int {
        val h = clientHealth[clientName] ?: return 0
        val successBonus = min(h.successes, MAX_SUCCESS_BONUS_COUNT) * SUCCESS_BONUS
        val failurePenalty = min(h.consecutiveFailures, MAX_CONSECUTIVE_FAILURES) * FAILURE_PENALTY
        val cooldownPenalty = if (h.cooldownUntilMs > nowMs) COOLDOWN_PENALTY else 0
        return successBonus - failurePenalty - cooldownPenalty
    }

    fun isCoolingDown(clientName: String, nowMs: Long = clockMs()): Boolean {
        return (clientHealth[clientName]?.cooldownUntilMs ?: 0L) > nowMs
    }

    fun isExcludedForVideo(videoId: String, clientName: String, nowMs: Long = clockMs()): Boolean {
        val key = VideoClientKey(videoId, clientName)
        val until = videoExcludedUntil[key] ?: return false
        if (until <= nowMs) {
            videoExcludedUntil.remove(key, until)
            return false
        }
        return true
    }

    /**
     * Orders [candidates] with healthy, non-excluded clients first while preserving
     * relative preference order on ties. Excluded-for-video clients are placed in the
     * fallback list only if every non-excluded candidate fails.
     */
    fun prioritize(
        videoId: String,
        candidates: List<String>,
        nowMs: Long = clockMs()
    ): Pair<List<String>, List<String>> {
        val distinct = candidates.distinct()
        val active = mutableListOf<Pair<Int, String>>()
        val cooling = mutableListOf<Pair<Int, String>>()
        val excluded = mutableListOf<String>()

        for ((idx, name) in distinct.withIndex()) {
            when {
                isExcludedForVideo(videoId, name, nowMs) -> excluded.add(name)
                isCoolingDown(name, nowMs) -> cooling.add(idx to name)
                else -> active.add(idx to name)
            }
        }

        val orderedActive = active
            .sortedWith(compareByDescending<Pair<Int, String>> { score(it.second, nowMs) }.thenBy { it.first })
            .map { it.second }
        val orderedCooling = cooling
            .sortedWith(compareByDescending<Pair<Int, String>> { score(it.second, nowMs) }.thenBy { it.first })
            .map { it.second }

        return (orderedActive + orderedCooling) to excluded
    }

    fun recordSuccess(clientName: String?) {
        if (clientName.isNullOrBlank()) return
        clientHealth.compute(clientName) { _, prev ->
            val current = prev ?: ClientHealthSnapshot()
            current.copy(
                successes = current.successes + 1,
                consecutiveFailures = 0,
                cooldownUntilMs = 0L
            )
        }
    }

    fun recordFailure(
        videoId: String?,
        clientName: String?,
        kind: ClientFailureKind,
        nowMs: Long = clockMs()
    ) {
        if (clientName.isNullOrBlank()) return

        if (!videoId.isNullOrBlank()) {
            if (videoExcludedUntil.size > MAX_VIDEO_EXCLUSIONS) {
                videoExcludedUntil.entries.removeIf { it.value <= nowMs }
            }
            val ttl = when (kind) {
                ClientFailureKind.MEDIA_FORBIDDEN -> VIDEO_FORBIDDEN_TTL_MS
                else -> VIDEO_FAILURE_TTL_MS
            }
            videoExcludedUntil[VideoClientKey(videoId, clientName)] = nowMs + ttl
        }

        // NO_DIRECT_URL and TOKEN are expected for some tracks/clients; don't globally penalize heavily
        if (kind == ClientFailureKind.NO_DIRECT_URL || kind == ClientFailureKind.TOKEN) return

        clientHealth.compute(clientName) { _, prev ->
            val current = prev ?: ClientHealthSnapshot()
            val streak = current.consecutiveFailures + 1
            val cooldownMs = when {
                kind == ClientFailureKind.MEDIA_FORBIDDEN && streak >= FAILURES_BEFORE_COOLDOWN ->
                    FORBIDDEN_COOLDOWN_MS
                streak >= FAILURES_BEFORE_COOLDOWN ->
                    DEFAULT_COOLDOWN_MS
                else -> 0L
            }
            current.copy(
                failures = current.failures + 1,
                consecutiveFailures = streak,
                lastFailure = kind,
                cooldownUntilMs = if (cooldownMs > 0L) maxOf(current.cooldownUntilMs, nowMs + cooldownMs) else current.cooldownUntilMs
            )
        }
    }

    fun snapshot(clientName: String): ClientHealthSnapshot =
        clientHealth[clientName] ?: ClientHealthSnapshot()

    fun clearVideoFailures(videoId: String) {
        videoExcludedUntil.keys.removeIf { it.videoId == videoId }
    }

    fun reset() {
        clientHealth.clear()
        videoExcludedUntil.clear()
    }

    companion object {
        private const val MAX_SUCCESS_BONUS_COUNT = 5
        private const val SUCCESS_BONUS = 2
        private const val MAX_CONSECUTIVE_FAILURES = 5
        private const val FAILURE_PENALTY = 18
        private const val COOLDOWN_PENALTY = 1_000
        private const val FAILURES_BEFORE_COOLDOWN = 2
        private const val VIDEO_FAILURE_TTL_MS = 2 * 60 * 1000L
        private const val VIDEO_FORBIDDEN_TTL_MS = 5 * 60 * 1000L
        private const val DEFAULT_COOLDOWN_MS = 2 * 60 * 1000L
        private const val FORBIDDEN_COOLDOWN_MS = 10 * 60 * 1000L
        private const val MAX_VIDEO_EXCLUSIONS = 256
    }
}
