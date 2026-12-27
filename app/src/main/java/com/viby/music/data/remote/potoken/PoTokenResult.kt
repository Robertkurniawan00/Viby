package com.viby.music.data.remote.potoken

data class PoTokenResult(
    val visitorData: String,
    val playerRequestPoToken: String,
    val streamingDataPoToken: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val expiresAtMillis: Long = createdAtMillis + DEFAULT_TTL_MILLIS,
    val userAgent: String = "",
    val signatureTimestamp: Int? = null
) {
    // Token biasanya aman dipakai 6–12 jam sebelum perlu di-refresh
    fun isExpired(ttlMillis: Long = DEFAULT_TTL_MILLIS): Boolean {
        val now = System.currentTimeMillis()
        return now >= expiresAtMillis || (now - createdAtMillis > ttlMillis)
    }

    companion object {
        const val DEFAULT_TTL_MILLIS = 6 * 60 * 60 * 1000L
    }
}
