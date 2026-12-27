package com.viby.music.data.remote.potoken

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class PoTokenService(
    private val minter: PoTokenMinter,
    private val visitorDataProvider: suspend () -> String,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val mutex = Mutex()

    @Volatile
    private var cachedSessionToken: PoTokenResult? = null

    @Volatile
    private var failureCooldownUntilMs: Long = 0L

    @Volatile
    var lastError: String? = null
        private set

    /**
     * Mengambil PO Token untuk request InnerTube (/player) dan URL stream (googlevideo).
     * Token sesi di-cache terpisah dari streamingDataPoToken per-videoId agar tidak saling menimpa.
     */
    suspend fun getPoToken(videoId: String? = null, forceRefresh: Boolean = false): PoTokenResult {
        return mutex.withLock {
            val now = clockMs()
            val existing = cachedSessionToken
            val session = if (!forceRefresh && existing != null && now < existing.expiresAtMillis &&
                now - existing.createdAtMillis <= PoTokenResult.DEFAULT_TTL_MILLIS
            ) {
                existing
            } else {
                val visitorData = if (!forceRefresh && existing != null && existing.visitorData.isNotBlank()) {
                    existing.visitorData
                } else {
                    visitorDataProvider().trim().also {
                        require(it.isNotEmpty()) { "visitorData is empty" }
                    }
                }
                val pair = minter.mintPair(visitorData = visitorData, videoId = videoId)
                val freshSession = PoTokenResult(
                    visitorData = pair.visitorData,
                    playerRequestPoToken = pair.playerRequestPoToken,
                    streamingDataPoToken = pair.playerRequestPoToken,
                    createdAtMillis = now,
                    expiresAtMillis = pair.expiresAtMillis,
                    userAgent = pair.userAgent,
                    signatureTimestamp = pair.signatureTimestamp
                )
                cachedSessionToken = freshSession
                failureCooldownUntilMs = 0L
                lastError = null
                if (!videoId.isNullOrBlank()) {
                    return@withLock freshSession.copy(streamingDataPoToken = pair.streamingDataPoToken)
                }
                return@withLock freshSession
            }

            if (videoId.isNullOrBlank()) {
                lastError = null
                return@withLock session
            }

            // Content-bound PO Token untuk stream GVS tanpa mengotori cachedSessionToken
            val pair = minter.mintPair(visitorData = session.visitorData, videoId = videoId)
            lastError = null
            session.copy(
                streamingDataPoToken = pair.streamingDataPoToken,
                userAgent = pair.userAgent.ifBlank { session.userAgent },
                signatureTimestamp = pair.signatureTimestamp ?: session.signatureTimestamp
            )
        }
    }

    /**
     * Versi aman: mengembalikan null jika po_token.html belum siap, sedang dalam failure cooldown,
     * atau minting gagal sehingga pemutaran lagu tidak ikut macet.
     */
    suspend fun getPoTokenOrNull(videoId: String? = null): PoTokenResult? {
        if (!minter.isAvailable()) {
            lastError = "po_token.html missing"
            return null
        }
        val remainingCooldownMs = failureCooldownUntilMs - clockMs()
        if (remainingCooldownMs > 0L) {
            val prev = lastError?.substringBefore(" (cooldown")?.take(60) ?: "previous failure"
            lastError = "$prev (cooldown ${remainingCooldownMs / 1000L + 1L}s)"
            return null
        }
        return try {
            getPoToken(videoId = videoId, forceRefresh = false)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val msg = t.message?.take(80)?.ifBlank { null } ?: t.javaClass.simpleName
            lastError = msg
            failureCooldownUntilMs = clockMs() + FAILURE_COOLDOWN_MS
            minter.close()
            null
        }
    }

    fun invalidate() {
        cachedSessionToken = null
        failureCooldownUntilMs = 0L
        lastError = null
        minter.close()
    }

    companion object {
        private const val FAILURE_COOLDOWN_MS = 30_000L
    }
}
