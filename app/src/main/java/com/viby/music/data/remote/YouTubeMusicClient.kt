package com.viby.music.data.remote

import com.viby.music.data.model.AudioQuality
import com.viby.music.data.model.AudioStreamInfo
import com.viby.music.data.model.Track
import com.viby.music.data.remote.potoken.PoTokenResult
import com.viby.music.data.remote.potoken.PoTokenService
import com.viby.music.ui.util.formatSampleRateLabel
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.Closeable
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * InnerTube API client for YouTube Music with strict Audio Track Video (ATV) enforcement.
 * Rejects Official Music Videos (OMV), User Generated Content (UGC), Podcasts, and Livestreams.
 */
class YouTubeMusicClient(
    @Volatile var poTokenService: PoTokenService? = null,
    val healthTracker: ClientHealthTracker = ClientHealthTracker()
) : Closeable {

    private val client = HttpClient(OkHttp) {
        followRedirects = true
        engine {
            config {
                connectTimeout(15, TimeUnit.SECONDS)
                readTimeout(20, TimeUnit.SECONDS)
            }
        }
    }

    internal val httpClient: HttpClient
        get() = client

    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var visitorData: String? = null

    @Volatile
    private var visionOsVisitorData: String? = null

    @Volatile
    var lastStreamDiagnostic: String? = null
        private set

    companion object {
        private const val BASE_URL = "https://music.youtube.com/youtubei/v1"
        private const val YOUTUBE_BASE_URL = "https://www.youtube.com/youtubei/v1"
        private const val GOOGLEAPIS_BASE_URL = "https://youtubei.googleapis.com/youtubei/v1"
        private const val WEB_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        private const val VISIONOS_VERSION = "1.04"
        private const val VISIONOS_DEVICE_MODEL = "RealityDevice17,1"
        private const val VISIONOS_OS_VERSION = "26.6.0.23O770"
        private const val VISIONOS_UA_OS_VERSION = "26_6_0"
        private const val VISIONOS_USER_AGENT =
            "com.google.visionos.youtube/$VISIONOS_VERSION($VISIONOS_DEVICE_MODEL; U; CPU visionOS $VISIONOS_UA_OS_VERSION like Mac OS X; US)"
        private const val ANDROID_VR_VERSION = "1.60.19"
        private const val ANDROID_VR_USER_AGENT =
            "com.google.android.apps.youtube.vr.oculus/$ANDROID_VR_VERSION (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
        private const val ANDROID_VERSION = "20.10.38"
        const val DEFAULT_PLAYER_USER_AGENT = VISIONOS_USER_AGENT
        private const val ANDROID_USER_AGENT =
            "com.google.android.youtube/$ANDROID_VERSION (Linux; U; Android 14) gzip"
        private const val IOS_VERSION = "20.10.4"
        private const val IOS_USER_AGENT =
            "com.google.ios.youtube/$IOS_VERSION (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X)"
        private const val WEB_REMIX_CLIENT_ID = "67"
        private const val VISIONOS_CLIENT_ID = "101"
        private const val ANDROID_VR_CLIENT_ID = "28"
        private const val ANDROID_CLIENT_ID = "3"
        private const val IOS_CLIENT_ID = "5"
        private const val WEB_REMIX_VERSION = "1.20250101.01.00"
        private const val STREAM_PROBE_TIMEOUT_MS = 3_500L
        private const val PROBE_INITIAL_END_BYTE = 524_287L
        private const val PROBE_GATE_CHECK_THRESHOLD_BYTES = 1_600_000L
        private const val PROBE_GATE_START_BYTE = 1_500_000L
        private const val PROBE_GATE_WINDOW_BYTES = 65_535L

        // Protobuf search filter forcing YouTube Music to return only the "Songs" tab
        private const val SONGS_ONLY_PARAMS = "EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D"

        // Strictly accepted musicVideoType: Official Studio Audio Track & Official Instrumental catalog entries only
        internal const val ALLOWED_VIDEO_TYPE = "MUSIC_VIDEO_TYPE_ATV"

        // Hard regex blocklist against MV, lyric video, karaoke, covers, edits, live videos, reactions, podcasts
        // Intentionally allows legitimate studio instrumentals like "Song (Instrumental)" or "Song (Official Instrumental)"
        private val BLOCKED_TITLE_REGEXES = listOf(
            Regex("""\b(official\s+(music\s+)?video|music\s+video|official\s+mv|m/v|mv\s+teaser|teaser|trailer)\b""", RegexOption.IGNORE_CASE),
            Regex("""(\(|\[)\s*(mv|m/v|video|full\s+video|hd\s+video|4k\s+video)\s*(\)|\])""", RegexOption.IGNORE_CASE),
            Regex("""\b(lyric\s+video|lyrics\s+video|with\s+lyrics|karaoke|sing[\s-]?along|no\s+vocals\s+karaoke)\b""", RegexOption.IGNORE_CASE),
            Regex("""(\(|\[)\s*lyrics?\s*(\)|\])""", RegexOption.IGNORE_CASE),
            Regex("""\b(piano|guitar|drum|acoustic|vocal|violin|ukulele|bass|flute|saxophone|cello|band)\s+cover\b""", RegexOption.IGNORE_CASE),
            Regex("""\bcover\s+(by|version)\b""", RegexOption.IGNORE_CASE),
            Regex("""(\(|\[)\s*cover\s*(\)|\])""", RegexOption.IGNORE_CASE),
            Regex("""\b(slowed\s*(\+|and|&)\s*reverb|nightcore|sped\s+up|chipmunk|8d\s+audio|bass\s+boosted)\b""", RegexOption.IGNORE_CASE),
            Regex("""\b(fancam|live\s+at\b|live\s+performance|live\s+session|concert\s+film|reaction\s+video)\b""", RegexOption.IGNORE_CASE),
            Regex("""\b(full\s+podcast|episode\s*#?\d+|behind\s+the\s+scenes|making\s+of|guitar\s+tab|chords?\s+tutorial|unboxing)\b""", RegexOption.IGNORE_CASE),
            Regex("""\btribute\s+to\b""", RegexOption.IGNORE_CASE)
        )

        // Block non-official karaoke/cover/lyric aggregator channels even when title looks clean
        private val BLOCKED_ARTIST_REGEXES = listOf(
            Regex("""\b(karaoke|sing\s+king|party\s+tyme|stingly|lyric\s+video|lyrics?\s+channel|8d\s+tunes|nightcore)\b""", RegexOption.IGNORE_CASE),
            Regex("""\b(piano|guitar|drum|acoustic|vocal|violin|ukulele)\s+cover\b""", RegexOption.IGNORE_CASE),
            Regex("""\btribute\s+band\b""", RegexOption.IGNORE_CASE)
        )

        // Subtitle badges indicating non-song uploads
        private val BLOCKED_META_TYPES = setOf("video", "episode", "podcast")

        private const val SAFE_VIDEO_ID_REGEX_PATTERN = "^[A-Za-z0-9_-]{3,32}$"
        private val SAFE_VIDEO_ID_REGEX = Regex(SAFE_VIDEO_ID_REGEX_PATTERN)
        private const val CPN_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        private val DURATION_REGEX = Regex("^\\d+:\\d{2}(:\\d{2})?$")
        private val PLAYS_REGEX = Regex("\\bplays?\\b", RegexOption.IGNORE_CASE)
        private val THUMB_WH_REGEX = Regex("=w\\d+-h\\d+")
        private val THUMB_SIZE_REGEX = Regex("=s\\d+")
    }

    private fun countryCode(): String {
        val code = Locale.getDefault().country
        return if (code.length == 2) code.uppercase(Locale.ROOT) else "ID"
    }

    private fun visionOsUserAgent(): String =
        "com.google.visionos.youtube/$VISIONOS_VERSION($VISIONOS_DEVICE_MODEL; U; CPU visionOS $VISIONOS_UA_OS_VERSION like Mac OS X; ${countryCode()})"

    private fun generateCpn(): String = buildString(16) {
        val rng = java.security.SecureRandom()
        repeat(16) {
            append(CPN_ALPHABET[rng.nextInt(CPN_ALPHABET.length)])
        }
    }

    private fun userAgentFor(profile: ClientProfile): String =
        if (profile == ClientProfile.VISIONOS) visionOsUserAgent() else profile.userAgent

    private suspend fun ensureVisionOsVisitorData(): String? {
        visionOsVisitorData?.takeIf { it.isNotBlank() }?.let { return it }
        return try {
            val ua = visionOsUserAgent()
            val payload = buildJsonObject {
                putJsonObject("context") {
                    putJsonObject("client") {
                        put("clientName", ClientProfile.VISIONOS.clientName)
                        put("clientVersion", ClientProfile.VISIONOS.clientVersion)
                        put("hl", "en")
                        put("gl", countryCode())
                        ClientProfile.VISIONOS.extraStringFields.forEach { (k, v) -> put(k, v) }
                    }
                }
            }
            val response = client.post("$YOUTUBE_BASE_URL/visitor_id?prettyPrint=false") {
                contentType(ContentType.Application.Json)
                header("User-Agent", ua)
                header("X-Goog-Api-Format-Version", "2")
                setBody(payload.toString())
            }
            if (!response.status.isSuccess()) return null
            val root = parseJsonObjectOrNull(response.bodyAsText())
            val found = root?.get("responseContext").asObjOrNull()
                ?.get("visitorData").asStrOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: root?.get("visitorData").asStrOrNull()?.takeIf { it.isNotBlank() }
            if (found != null) {
                visionOsVisitorData = found
            }
            found
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            null
        }
    }

    private fun webRemixContext(): JsonObject = buildJsonObject {
        putJsonObject("client") {
            put("clientName", "WEB_REMIX")
            put("clientVersion", WEB_REMIX_VERSION)
            put("hl", "en")
            put("gl", countryCode())
        }
    }

    /**
     * Fetches live query suggestions from YouTube Music InnerTube.
     */
    suspend fun getSearchSuggestions(query: String): List<String> {
        val trimmed = query.trim()
        if (trimmed.length < 2) return emptyList()

        val payload = buildJsonObject {
            put("context", webRemixContext())
            put("input", trimmed)
        }

        val responseText = postInnerTube(
            endpoint = "/music/get_search_suggestions",
            payload = payload,
            clientProfile = ClientProfile.WEB_REMIX
        )
        return parseSearchSuggestions(responseText)
    }

    /**
     * Searches official studio songs only. Rejects MVs, covers/UGC, and podcasts.
     */
    suspend fun searchOfficialSongs(query: String): List<Track> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()

        val payload = buildJsonObject {
            put("context", webRemixContext())
            put("query", trimmed)
            put("params", SONGS_ONLY_PARAMS)
        }

        val responseText = postInnerTube(
            endpoint = "/search",
            payload = payload,
            clientProfile = ClientProfile.WEB_REMIX
        )
        return parseSearchShelfTracks(responseText)
    }

    /**
     * Loads Quick Picks / Studio Charts from YouTube Music browse endpoint,
     * keeping strictly MUSIC_VIDEO_TYPE_ATV items.
     */
    suspend fun getQuickPicks(): List<Track> {
        val payload = buildJsonObject {
            put("context", webRemixContext())
            put("browseId", "FEmusic_home")
        }

        val responseText = postInnerTube(
            endpoint = "/browse",
            payload = payload,
            clientProfile = ClientProfile.WEB_REMIX
        )
        val parsed = parseHomeQuickPicks(responseText)
        return if (parsed.size >= 6) {
            parsed.distinctBy { it.videoId }
        } else {
            (parsed + searchOfficialSongs("top songs")).distinctBy { it.videoId }
        }
    }

    /**
     * Generates an infinite radio queue ("Up Next") from a seed track,
     * strictly stripping out any MV or non-ATV entries returned by YouTube's automix.
     */
    suspend fun getRadioUpNext(seedVideoId: String): List<Track> {
        if (!SAFE_VIDEO_ID_REGEX.matches(seedVideoId)) return emptyList()
        val payload = buildJsonObject {
            put("context", webRemixContext())
            put("videoId", seedVideoId)
            put("playlistId", "RDAMVM$seedVideoId")
            put("isAudioOnly", true)
        }

        val responseText = postInnerTube(
            endpoint = "/next",
            payload = payload,
            clientProfile = ClientProfile.WEB_REMIX
        )
        return parseUpNextRadioTracks(responseText, excludeVideoId = seedVideoId)
    }

    /**
     * Fetches plain lyrics text for a track via /next -> lyrics browseId -> /browse.
     */
    suspend fun getLyrics(videoId: String): String? {
        if (!SAFE_VIDEO_ID_REGEX.matches(videoId)) return null
        val nextPayload = buildJsonObject {
            put("context", webRemixContext())
            put("videoId", videoId)
        }
        val nextText = postInnerTube(
            endpoint = "/next",
            payload = nextPayload,
            clientProfile = ClientProfile.WEB_REMIX
        )
        val lyricsBrowseId = parseLyricsBrowseId(nextText) ?: return null

        val browsePayload = buildJsonObject {
            put("context", webRemixContext())
            put("browseId", lyricsBrowseId)
        }
        val browseText = postInnerTube(
            endpoint = "/browse",
            payload = browsePayload,
            clientProfile = ClientProfile.WEB_REMIX
        )
        return parseLyricsText(browseText)
    }

    /**
     * Resolves a pure audio adaptive stream matching the requested quality preference.
     * Never returns muxed video streams.
     *
     * Two-phase zero-login strategy (inspired by FrancescoGrazioso/Meld):
     *  1. Fast tokenless pass across ANDROID_VR / VISIONOS / IOS / ANDROID.
     *  2. If tokenless fails (LOGIN_REQUIRED or HTTP 403 past ~1.4 MB), automatically
     *     mints a zero-login WebView BotGuard PO Token (po_token.html + SOCS=CAI)
     *     and retries ANDROID / IOS / WEB_REMIX with serviceIntegrityDimensions.poToken + &pot=.
     *
     * Every candidate URL is verified with a real Range probe (including >= 1.5 MB when available)
     * so URLs that only allow the first ~1 MB before returning HTTP 403 are rejected before ExoPlayer.
     */
    suspend fun getAudioStreamInfo(
        videoId: String,
        preferredQuality: AudioQuality = AudioQuality.BEST
    ): AudioStreamInfo? {
        if (!SAFE_VIDEO_ID_REGEX.matches(videoId)) {
            lastStreamDiagnostic = "Invalid track ID"
            return null
        }

        val tokenlessOrder = listOf(
            ClientProfile.VISIONOS.clientName,
            ClientProfile.ANDROID_VR.clientName,
            ClientProfile.IOS.clientName,
            ClientProfile.ANDROID.clientName
        )
        val (primaryNames, excludedNames) = healthTracker.prioritize(videoId, tokenlessOrder)
        val reasons = mutableListOf<String>()
        var inconclusiveFallback: AudioStreamInfo? = null

        suspend fun tryClient(profileName: String, poToken: PoTokenResult?): AudioStreamInfo? {
            val profile = ClientProfile.entries.firstOrNull { it.clientName == profileName } ?: return null
            var lastFailureKind: ClientFailureKind? = null
            for (baseUrl in profile.playerBaseUrls) {
                try {
                    val result = resolveAudioStreamWithClient(
                        videoId = videoId,
                        profile = profile,
                        preferredQuality = preferredQuality,
                        baseUrl = baseUrl,
                        poTokenOverride = poToken
                    )
                    val stream = result.stream
                    if (stream != null) {
                        when (val probe = probeStreamUrl(stream.url, stream.userAgent, stream.contentLengthBytes, stream.webOrigin)) {
                            is ProbeResult.Ok -> {
                                healthTracker.recordSuccess(profile.clientName)
                                lastStreamDiagnostic = null
                                return stream
                            }
                            is ProbeResult.Rejected -> {
                                val kind = if (probe.statusCode == 403 || probe.statusCode == 401) {
                                    if (profile == ClientProfile.VISIONOS) {
                                        visionOsVisitorData = null
                                    }
                                    ClientFailureKind.MEDIA_FORBIDDEN
                                } else {
                                    ClientFailureKind.MEDIA_FAILURE
                                }
                                if (lastFailureKind != ClientFailureKind.MEDIA_FORBIDDEN) {
                                    lastFailureKind = kind
                                }
                                val stageLabel = if (probe.pastInitialRange) " @1.5MB" else ""
                                reasons.add("${profile.clientName}${if (poToken != null) "+PO" else ""}: HTTP ${probe.statusCode}$stageLabel")
                                continue
                            }
                            is ProbeResult.Inconclusive -> {
                                if (inconclusiveFallback == null) {
                                    inconclusiveFallback = stream
                                }
                                break
                            }
                        }
                    }
                    if (result.failureKind != null && lastFailureKind != ClientFailureKind.MEDIA_FORBIDDEN) {
                        lastFailureKind = result.failureKind
                    }
                    if (!result.failureReason.isNullOrBlank()) {
                        reasons.add("${profile.clientName}${if (poToken != null) "+PO" else ""}: ${result.failureReason}")
                    }
                    if (result.failureKind == ClientFailureKind.TOKEN ||
                        result.failureKind == ClientFailureKind.NO_DIRECT_URL
                    ) {
                        break
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    if (lastFailureKind != ClientFailureKind.MEDIA_FORBIDDEN) {
                        lastFailureKind = ClientFailureKind.PLAYER_REQUEST
                    }
                    reasons.add("${profile.clientName}${if (poToken != null) "+PO" else ""}: ${e.javaClass.simpleName}(${e.message?.take(60) ?: "err"})")
                }
            }
            if (lastFailureKind != null && poToken == null) {
                healthTracker.recordFailure(videoId, profile.clientName, lastFailureKind)
            }
            return null
        }

        // Phase 1: Fast tokenless clients
        for (name in primaryNames) {
            tryClient(name, poToken = null)?.let { return it }
        }
        for (name in excludedNames) {
            tryClient(name, poToken = null)?.let { return it }
        }

        // Phase 2: Automatic zero-login BotGuard PO Token escalation
        // Try WEB_REMIX first because BotGuard mints a Web attestation token
        val poToken = poTokenService?.getPoTokenOrNull(videoId)
        if (poToken != null) {
            val attestedOrder = listOf(
                ClientProfile.WEB_REMIX.clientName,
                ClientProfile.ANDROID.clientName,
                ClientProfile.IOS.clientName
            )
            var attestedSucceeded = false
            for (name in attestedOrder) {
                tryClient(name, poToken = poToken)?.let {
                    attestedSucceeded = true
                    return it
                }
            }
            if (!attestedSucceeded) {
                poTokenService?.invalidate()
            }
        } else {
            val poErr = poTokenService?.lastError
            if (!poErr.isNullOrBlank()) {
                reasons.add("PO: $poErr")
            }
        }

        inconclusiveFallback?.let {
            lastStreamDiagnostic = null
            return it
        }

        lastStreamDiagnostic = reasons.distinct().joinToString(" | ").ifBlank { "No playable format returned" }
        return null
    }

    fun reportStreamFailure(videoId: String, clientName: String?, httpResponseCode: Int?) {
        val kind = when (httpResponseCode) {
            403, 401 -> {
                if (clientName == ClientProfile.WEB_REMIX.clientName) {
                    poTokenService?.invalidate()
                }
                ClientFailureKind.MEDIA_FORBIDDEN
            }
            in 400..599 -> ClientFailureKind.MEDIA_FAILURE
            else -> ClientFailureKind.MEDIA_FAILURE
        }
        healthTracker.recordFailure(videoId, clientName, kind)
    }

    fun reportStreamSuccess(clientName: String?) {
        healthTracker.recordSuccess(clientName)
    }

    fun invalidatePoToken() {
        poTokenService?.invalidate()
        visitorData = null
        visionOsVisitorData = null
        healthTracker.reset()
    }

    private sealed class ProbeResult {
        data object Ok : ProbeResult()
        data class Rejected(val statusCode: Int, val pastInitialRange: Boolean = false) : ProbeResult()
        data object Inconclusive : ProbeResult()
    }

    private suspend fun probeStreamUrl(
        url: String,
        userAgent: String,
        contentLengthBytes: Long = -1L,
        webOrigin: String = ""
    ): ProbeResult {
        val firstEnd = if (contentLengthBytes in 1L..PROBE_INITIAL_END_BYTE) {
            contentLengthBytes - 1L
        } else {
            PROBE_INITIAL_END_BYTE
        }
        val first = probeRange(url, userAgent, start = 0L, endInclusive = firstEnd, pastInitialRange = false, webOrigin = webOrigin)
        if (first !is ProbeResult.Ok) return first

        // YouTube often serves the first ~1.0–1.4 MB (206) and rejects subsequent reads with HTTP 403
        // when a valid PO Token is missing. Verify a mid-stream range when contentLength exceeds 1.6 MB.
        if (contentLengthBytes > PROBE_GATE_CHECK_THRESHOLD_BYTES) {
            val midStart = PROBE_GATE_START_BYTE.coerceAtMost(contentLengthBytes - 1L)
            val midEnd = (midStart + PROBE_GATE_WINDOW_BYTES).coerceAtMost(contentLengthBytes - 1L)
            return probeRange(url, userAgent, start = midStart, endInclusive = midEnd, pastInitialRange = true, webOrigin = webOrigin)
        }
        return ProbeResult.Ok
    }

    private suspend fun probeRange(
        url: String,
        userAgent: String,
        start: Long,
        endInclusive: Long,
        pastInitialRange: Boolean,
        webOrigin: String = ""
    ): ProbeResult {
        return try {
            withTimeoutOrNull(STREAM_PROBE_TIMEOUT_MS) {
                client.prepareGet(url) {
                    if (userAgent.isNotBlank()) {
                        header("User-Agent", userAgent)
                    }
                    if (webOrigin.isNotBlank()) {
                        header("Origin", webOrigin)
                        header("Referer", "$webOrigin/")
                    }
                    header("Range", "bytes=$start-$endInclusive")
                }.execute { response ->
                    val code = response.status.value
                    when {
                        code in 200..299 -> ProbeResult.Ok
                        code in setOf(401, 403, 404, 410) -> ProbeResult.Rejected(code, pastInitialRange)
                        else -> ProbeResult.Inconclusive
                    }
                }
            } ?: ProbeResult.Inconclusive
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            ProbeResult.Inconclusive
        }
    }

    private data class ClientAttemptResult(
        val stream: AudioStreamInfo?,
        val failureKind: ClientFailureKind? = null,
        val failureReason: String? = null
    )

    /**
     * Returns a cached InnerTube visitorData token or fetches one from InnerTube if absent.
     */
    suspend fun ensureVisitorData(): String {
        visitorData?.takeIf { it.isNotBlank() }?.let { return it }
        runCatching {
            val payload = buildJsonObject {
                put("context", webRemixContext())
            }
            postInnerTube(
                endpoint = "/visitor_id",
                payload = payload,
                clientProfile = ClientProfile.WEB_REMIX
            )
        }
        visitorData?.takeIf { it.isNotBlank() }?.let { return it }

        // Fallback: search suggestions reliably returns responseContext.visitorData
        runCatching {
            val payload = buildJsonObject {
                put("context", webRemixContext())
                put("input", "a")
            }
            postInnerTube(
                endpoint = "/music/get_search_suggestions",
                payload = payload,
                clientProfile = ClientProfile.WEB_REMIX
            )
        }
        return visitorData?.takeIf { it.isNotBlank() }
            ?: error("Unable to obtain YouTube visitorData")
    }

    private suspend fun resolveAudioStreamWithClient(
        videoId: String,
        profile: ClientProfile,
        preferredQuality: AudioQuality,
        baseUrl: String,
        poTokenOverride: PoTokenResult? = null
    ): ClientAttemptResult {
        val poTokenResult = poTokenOverride ?: if (profile.requiresPoToken) {
            poTokenService?.getPoTokenOrNull(videoId)
        } else {
            null
        }
        if (profile.requiresPoToken && poTokenResult == null) {
            return ClientAttemptResult(null, ClientFailureKind.TOKEN, "PO Token unavailable")
        }
        val effectiveUserAgent = if (profile == ClientProfile.WEB_REMIX && !poTokenResult?.userAgent.isNullOrBlank()) {
            poTokenResult!!.userAgent
        } else {
            userAgentFor(profile)
        }
        val effectiveWebOrigin = if (profile.sendWebOrigin) originForBaseUrl(baseUrl) else ""
        // VISIONOS 1.04 requires its own visitorData (matches NewPipeExtractor v0.27.2), never WEB_REMIX's.
        val effectiveVisitor = when {
            poTokenResult != null -> poTokenResult.visitorData.takeIf { it.isNotBlank() }
            profile == ClientProfile.VISIONOS -> ensureVisionOsVisitorData()
            else -> null
        }
        val signatureTimestamp = if (profile == ClientProfile.WEB_REMIX) poTokenResult?.signatureTimestamp else null
        val payload = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", profile.clientName)
                    put("clientVersion", profile.clientVersion)
                    put("hl", "en")
                    put("gl", countryCode())
                    if (!effectiveVisitor.isNullOrBlank()) {
                        put("visitorData", effectiveVisitor)
                    }
                    profile.extraIntFields.forEach { (k, v) -> put(k, v) }
                    profile.extraStringFields.forEach { (k, v) -> put(k, v) }
                }
            }
            put("videoId", videoId)
            if (profile.includeCpn) {
                put("cpn", generateCpn())
            }
            put("contentCheckOk", true)
            put("racyCheckOk", true)
            if (signatureTimestamp != null) {
                putJsonObject("playbackContext") {
                    putJsonObject("contentPlaybackContext") {
                        put("signatureTimestamp", signatureTimestamp)
                    }
                }
            }
            if (poTokenResult != null) {
                putJsonObject("serviceIntegrityDimensions") {
                    put("poToken", poTokenResult.playerRequestPoToken)
                }
            }
        }

        val responseText = postInnerTube(
            endpoint = "/player",
            payload = payload,
            clientProfile = profile,
            baseUrl = baseUrl,
            visitorDataOverride = effectiveVisitor,
            sendCachedVisitor = poTokenResult != null || profile.requiresPoToken,
            userAgentOverride = effectiveUserAgent,
            extraQuery = if (profile == ClientProfile.VISIONOS) "&id=$videoId" else ""
        )
        val stream = parseAudioStreamInfo(
            rawJson = responseText,
            preferredQuality = preferredQuality,
            userAgent = effectiveUserAgent,
            clientName = profile.clientName,
            webOrigin = effectiveWebOrigin
        )?.let { parsed ->
            val streamPot = poTokenResult?.streamingDataPoToken?.takeIf { it.isNotBlank() }
            if (streamPot != null) {
                parsed.copy(url = appendPoTokenToUrl(parsed.url, streamPot))
            } else {
                parsed
            }
        }
        if (stream != null) return ClientAttemptResult(stream)

        val root = parseJsonObjectOrNull(responseText)
        val statusObj = root?.get("playabilityStatus").asObjOrNull()
        val status = statusObj?.get("status").asStrOrNull()
        val reason = statusObj?.get("reason").asStrOrNull()
        return if (status != null && !status.equals("OK", ignoreCase = true)) {
            if (profile == ClientProfile.VISIONOS) {
                visionOsVisitorData = null
            }
            val diag = if (!reason.isNullOrBlank()) "$status (${reason.take(48)})" else status
            ClientAttemptResult(null, ClientFailureKind.PLAYABILITY, diag)
        } else {
            ClientAttemptResult(null, ClientFailureKind.NO_DIRECT_URL, "No direct HTTPS audio URL")
        }
    }

    internal fun appendPoTokenToUrl(url: String, poToken: String): String {
        if (poToken.isBlank() || url.contains("pot=")) return url
        val encoded = URLEncoder.encode(poToken, StandardCharsets.UTF_8.name())
        val separator = if (url.contains("?")) "&" else "?"
        return "$url${separator}pot=$encoded"
    }

    internal fun originForBaseUrl(baseUrl: String): String =
        if (baseUrl.contains("music.youtube.com", ignoreCase = true)) {
            "https://music.youtube.com"
        } else {
            "https://www.youtube.com"
        }

    private suspend fun postInnerTube(
        endpoint: String,
        payload: JsonObject,
        clientProfile: ClientProfile,
        baseUrl: String = BASE_URL,
        visitorDataOverride: String? = null,
        sendCachedVisitor: Boolean = true,
        userAgentOverride: String? = null,
        extraQuery: String = ""
    ): String {
        val effectiveVisitor = visitorDataOverride?.takeIf { it.isNotBlank() }
            ?: if (sendCachedVisitor) visitorData?.takeIf { it.isNotBlank() } else null
        val effectiveUserAgent = userAgentOverride?.takeIf { it.isNotBlank() } ?: clientProfile.userAgent
        val response = client.post("$baseUrl$endpoint?prettyPrint=false$extraQuery") {
            contentType(ContentType.Application.Json)
            header("User-Agent", effectiveUserAgent)
            if (clientProfile.sendClientIdHeaders) {
                header("X-YouTube-Client-Name", clientProfile.clientId)
                header("X-YouTube-Client-Version", clientProfile.clientVersion)
            }
            clientProfile.extraHeaders.forEach { (k, v) -> header(k, v) }
            effectiveVisitor?.let { vd ->
                header("X-Goog-Visitor-Id", vd)
            }
            if (clientProfile.sendWebOrigin) {
                val origin = originForBaseUrl(baseUrl)
                header("Origin", origin)
                header("Referer", "$origin/")
            }
            setBody(payload.toString())
        }
        if (!response.status.isSuccess()) {
            throw IOException("InnerTube $endpoint failed with HTTP ${response.status.value}")
        }
        val text = response.bodyAsText()
        // Cache WEB_REMIX visitorData only from web responses; never pollute it with mobile/visionOS visitorData
        if (clientProfile == ClientProfile.WEB_REMIX && visitorData.isNullOrBlank()) {
            val root = parseJsonObjectOrNull(text)
            val foundVisitor = root?.get("responseContext").asObjOrNull()
                ?.get("visitorData").asStrOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: root?.get("visitorData").asStrOrNull()
                    ?.takeIf { it.isNotBlank() }
            if (foundVisitor != null) {
                visitorData = foundVisitor
            }
        }
        return text
    }

    internal fun parseSearchSuggestions(rawJson: String): List<String> {
        val root = parseJsonObjectOrNull(rawJson) ?: return emptyList()
        val contents = root["contents"].asArrOrNull() ?: return emptyList()
        val suggestions = mutableListOf<String>()

        for (section in contents) {
            val items = section.asObjOrNull()
                ?.get("searchSuggestionsSectionRenderer").asObjOrNull()
                ?.get("contents").asArrOrNull() ?: continue

            for (item in items) {
                val renderer = item.asObjOrNull()
                    ?.get("searchSuggestionRenderer").asObjOrNull() ?: continue
                val text = renderer["navigationEndpoint"].asObjOrNull()
                    ?.get("searchEndpoint").asObjOrNull()
                    ?.get("query").asStrOrNull()
                    ?: renderer["suggestion"].asObjOrNull()
                        ?.get("runs").asArrOrNull()
                        ?.joinToString("") { it.asObjOrNull()?.get("text").asStrOrNull().orEmpty() }
                val clean = text?.trim().orEmpty()
                if (clean.isNotEmpty()) {
                    suggestions.add(clean)
                }
            }
        }
        return suggestions.distinctBy { it.lowercase(Locale.ROOT) }.take(8)
    }

    internal fun parseSearchShelfTracks(rawJson: String): List<Track> {
        val tracks = mutableListOf<Track>()
        val root = parseJsonObjectOrNull(rawJson) ?: return emptyList()

        val tabs = root["contents"].asObjOrNull()
            ?.get("tabbedSearchResultsRenderer").asObjOrNull()
            ?.get("tabs").asArrOrNull() ?: return emptyList()

        val sections = tabs.firstOrNull().asObjOrNull()
            ?.get("tabRenderer").asObjOrNull()
            ?.get("content").asObjOrNull()
            ?.get("sectionListRenderer").asObjOrNull()
            ?.get("contents").asArrOrNull() ?: return emptyList()

        for (section in sections) {
            val shelfItems = section.asObjOrNull()
                ?.get("musicShelfRenderer").asObjOrNull()
                ?.get("contents").asArrOrNull() ?: continue

            for (item in shelfItems) {
                val renderer = item.asObjOrNull()
                    ?.get("musicResponsiveListItemRenderer").asObjOrNull() ?: continue
                parseResponsiveTrackItem(renderer)?.let { tracks.add(it) }
            }
        }
        return tracks.distinctBy { it.videoId }
    }

    internal fun parseHomeQuickPicks(rawJson: String): List<Track> {
        val tracks = mutableListOf<Track>()
        val root = parseJsonObjectOrNull(rawJson) ?: return emptyList()

        val tabs = root["contents"].asObjOrNull()
            ?.get("singleColumnBrowseResultsRenderer").asObjOrNull()
            ?.get("tabs").asArrOrNull() ?: return emptyList()

        val sections = tabs.firstOrNull().asObjOrNull()
            ?.get("tabRenderer").asObjOrNull()
            ?.get("content").asObjOrNull()
            ?.get("sectionListRenderer").asObjOrNull()
            ?.get("contents").asArrOrNull() ?: return emptyList()

        for (section in sections) {
            val carouselItems = section.asObjOrNull()
                ?.get("musicCarouselShelfRenderer").asObjOrNull()
                ?.get("contents").asArrOrNull() ?: continue

            for (item in carouselItems) {
                val renderer = item.asObjOrNull()
                    ?.get("musicResponsiveListItemRenderer").asObjOrNull() ?: continue
                parseResponsiveTrackItem(renderer)?.let { tracks.add(it) }
            }
        }
        return tracks.distinctBy { it.videoId }
    }

    internal fun parseUpNextRadioTracks(rawJson: String, excludeVideoId: String): List<Track> {
        val tracks = mutableListOf<Track>()
        val root = parseJsonObjectOrNull(rawJson) ?: return emptyList()

        val tabs = root["contents"].asObjOrNull()
            ?.get("singleColumnMusicWatchNextResultsRenderer").asObjOrNull()
            ?.get("tabbedRenderer").asObjOrNull()
            ?.get("watchNextTabbedResultsRenderer").asObjOrNull()
            ?.get("tabs").asArrOrNull() ?: return emptyList()

        val contents = tabs.firstOrNull().asObjOrNull()
            ?.get("tabRenderer").asObjOrNull()
            ?.get("content").asObjOrNull()
            ?.get("musicQueueRenderer").asObjOrNull()
            ?.get("content").asObjOrNull()
            ?.get("playlistPanelRenderer").asObjOrNull()
            ?.get("contents").asArrOrNull() ?: return emptyList()

        for (item in contents) {
            val renderer = item.asObjOrNull()
                ?.get("playlistPanelVideoRenderer").asObjOrNull() ?: continue
            val watchEndpoint = renderer["navigationEndpoint"].asObjOrNull()
                ?.get("watchEndpoint").asObjOrNull() ?: continue

            val videoType = watchEndpoint["watchEndpointMusicSupportedConfigs"].asObjOrNull()
                ?.get("watchEndpointMusicConfig").asObjOrNull()
                ?.get("musicVideoType").asStrOrNull()

            // Strict ATV-only filter in Up Next queue as well
            if (videoType != ALLOWED_VIDEO_TYPE) continue

            val videoId = watchEndpoint["videoId"].asStrOrNull()?.trim() ?: continue
            if (videoId == excludeVideoId || !SAFE_VIDEO_ID_REGEX.matches(videoId)) continue

            val title = renderer["title"].asObjOrNull()
                ?.get("runs").asArrOrNull()
                ?.firstOrNull().asObjOrNull()
                ?.get("text").asStrOrNull()?.trim() ?: continue

            val artistRuns = renderer["shortBylineText"].asObjOrNull()
                ?.get("runs").asArrOrNull()
            val artist = parseJoinedByline(artistRuns).ifBlank { "Unknown Artist" }

            if (!isAllowedOfficialAudio(title, artist)) continue

            val durationText = renderer["lengthText"].asObjOrNull()
                ?.get("runs").asArrOrNull()
                ?.firstOrNull().asObjOrNull()
                ?.get("text").asStrOrNull() ?: "0:00"

            val thumbnail = extractSquareArtworkUrl(
                renderer["thumbnail"].asObjOrNull()?.get("thumbnails").asArrOrNull()
            ) ?: continue

            tracks.add(
                Track(
                    videoId = videoId,
                    title = title,
                    artist = artist,
                    durationText = durationText,
                    durationMs = parseDurationToMs(durationText),
                    thumbnailUrl = thumbnail
                )
            )
        }
        return tracks.distinctBy { it.videoId }
    }

    internal fun parseLyricsBrowseId(nextRawJson: String): String? {
        val nextRoot = parseJsonObjectOrNull(nextRawJson) ?: return null
        val tabs = nextRoot["contents"].asObjOrNull()
            ?.get("singleColumnMusicWatchNextResultsRenderer").asObjOrNull()
            ?.get("tabbedRenderer").asObjOrNull()
            ?.get("watchNextTabbedResultsRenderer").asObjOrNull()
            ?.get("tabs").asArrOrNull() ?: return null

        return tabs.firstNotNullOfOrNull { tab ->
            val renderer = tab.asObjOrNull()?.get("tabRenderer").asObjOrNull()
                ?: return@firstNotNullOfOrNull null
            val title = renderer["title"].asStrOrNull().orEmpty()
            if (title.equals("Lyrics", ignoreCase = true)) {
                renderer["endpoint"].asObjOrNull()
                    ?.get("browseEndpoint").asObjOrNull()
                    ?.get("browseId").asStrOrNull()
            } else {
                null
            }
        }
    }

    internal fun parseLyricsText(browseRawJson: String): String? {
        val browseRoot = parseJsonObjectOrNull(browseRawJson) ?: return null
        val sections = browseRoot["contents"].asObjOrNull()
            ?.get("sectionListRenderer").asObjOrNull()
            ?.get("contents").asArrOrNull() ?: return null

        for (section in sections) {
            val lyricsRuns = section.asObjOrNull()
                ?.get("musicDescriptionShelfRenderer").asObjOrNull()
                ?.get("description").asObjOrNull()
                ?.get("runs").asArrOrNull() ?: continue

            val text = lyricsRuns.joinToString("") {
                it.asObjOrNull()?.get("text").asStrOrNull().orEmpty()
            }.trim()
            if (text.isNotEmpty()) return text
        }
        return null
    }

    internal fun parseAudioStreamInfo(
        rawJson: String,
        nowMs: Long = System.currentTimeMillis(),
        preferredQuality: AudioQuality = AudioQuality.BEST,
        userAgent: String = DEFAULT_PLAYER_USER_AGENT,
        clientName: String = "",
        webOrigin: String = ""
    ): AudioStreamInfo? {
        val root = parseJsonObjectOrNull(rawJson) ?: return null
        val playabilityStatus = root["playabilityStatus"].asObjOrNull()
            ?.get("status").asStrOrNull()
        if (playabilityStatus != null && !playabilityStatus.equals("OK", ignoreCase = true)) {
            return null
        }

        val streamingData = root["streamingData"].asObjOrNull() ?: return null
        val adaptiveFormats = streamingData["adaptiveFormats"].asArrOrNull() ?: return null

        val expiresElem = streamingData["expiresInSeconds"]
        val expiresInSeconds = (expiresElem.asLongOrNull() ?: expiresElem.asStrOrNull()?.toLongOrNull())
            ?.coerceAtLeast(300L)
            ?: 18000L

        val audioFormats = adaptiveFormats
            .mapNotNull { it.asObjOrNull() }
            .filter { format ->
                val mime = format["mimeType"].asStrOrNull().orEmpty()
                val url = format["url"].asStrOrNull()?.trim().orEmpty()
                mime.startsWith("audio/", ignoreCase = true) && url.startsWith("https://", ignoreCase = true)
            }

        if (audioFormats.isEmpty()) return null

        fun bitrateOf(format: JsonObject): Int =
            format["averageBitrate"].asIntOrNull() ?: format["bitrate"].asIntOrNull() ?: 0

        val chosen = when (preferredQuality) {
            AudioQuality.BEST -> {
                audioFormats.firstOrNull { it["itag"].asIntOrNull() == 774 }
                    ?: audioFormats.firstOrNull { it["itag"].asIntOrNull() == 141 }
                    ?: audioFormats.firstOrNull { it["itag"].asIntOrNull() == 251 }
                    ?: audioFormats.maxByOrNull { bitrateOf(it) }
            }
            AudioQuality.HIGH -> {
                val under140k = audioFormats.filter { bitrateOf(it) in 100_000..145_000 }
                under140k.firstOrNull { it["itag"].asIntOrNull() == 140 }
                    ?: under140k.maxByOrNull { bitrateOf(it) }
                    ?: audioFormats.firstOrNull { it["itag"].asIntOrNull() == 251 }
                    ?: audioFormats.maxByOrNull { bitrateOf(it) }
            }
            AudioQuality.DATA_SAVER -> {
                val saver = audioFormats.filter { bitrateOf(it) in 1..96_000 }
                saver.minByOrNull { bitrateOf(it) }
                    ?: audioFormats.minByOrNull { bitrateOf(it) }
            }
        } ?: return null

        val url = chosen["url"].asStrOrNull() ?: return null
        val mime = chosen["mimeType"].asStrOrNull() ?: "audio/webm"
        val rawBitrate = bitrateOf(chosen).takeIf { it > 0 } ?: 128000
        val bitrateKbps = (rawBitrate / 1000).coerceAtLeast(1)
        val sampleRateHz = chosen["audioSampleRate"].asStrOrNull()?.toIntOrNull() ?: 0
        val rateText = formatSampleRateLabel(sampleRateHz)
        val sampleRateLabel = if (rateText.isNotEmpty()) " • $rateText" else ""
        val codecPrefix = when {
            mime.contains("opus", ignoreCase = true) -> "OPUS ${bitrateKbps}K"
            mime.contains("mp4a", ignoreCase = true) -> "AAC ${bitrateKbps}K"
            else -> "AUDIO ${bitrateKbps}K"
        }
        val codecLabel = "$codecPrefix$sampleRateLabel"

        val contentLengthElem = chosen["contentLength"]
        val contentLengthBytes = contentLengthElem.asLongOrNull()
            ?: contentLengthElem.asStrOrNull()?.toLongOrNull()
            ?: -1L

        return AudioStreamInfo(
            url = url,
            mimeType = mime,
            bitrateKbps = bitrateKbps,
            codecLabel = codecLabel,
            expiresAtMs = nowMs + ((expiresInSeconds * 1000L) - 120_000L).coerceAtLeast(60_000L),
            userAgent = userAgent,
            clientName = clientName,
            contentLengthBytes = contentLengthBytes,
            webOrigin = webOrigin
        )
    }

    private fun parseResponsiveTrackItem(renderer: JsonObject): Track? {
        val watchEndpoint = renderer["overlay"].asObjOrNull()
            ?.get("musicItemThumbnailOverlayRenderer").asObjOrNull()
            ?.get("content").asObjOrNull()
            ?.get("musicPlayButtonRenderer").asObjOrNull()
            ?.get("playNavigationEndpoint").asObjOrNull()
            ?.get("watchEndpoint").asObjOrNull() ?: return null

        val videoType = watchEndpoint["watchEndpointMusicSupportedConfigs"].asObjOrNull()
            ?.get("watchEndpointMusicConfig").asObjOrNull()
            ?.get("musicVideoType").asStrOrNull()

        // HARD GUARD: Accept ONLY official Audio Track Video (ATV)
        if (videoType != ALLOWED_VIDEO_TYPE) return null

        val videoId = watchEndpoint["videoId"].asStrOrNull()?.trim() ?: return null
        if (!SAFE_VIDEO_ID_REGEX.matches(videoId)) return null
        val flexColumns = renderer["flexColumns"].asArrOrNull() ?: return null

        val title = flexColumns.getOrNull(0).asObjOrNull()
            ?.get("musicResponsiveListItemFlexColumnRenderer").asObjOrNull()
            ?.get("text").asObjOrNull()
            ?.get("runs").asArrOrNull()
            ?.firstOrNull().asObjOrNull()
            ?.get("text").asStrOrNull()?.trim() ?: return null

        val metaRuns = flexColumns.getOrNull(1).asObjOrNull()
            ?.get("musicResponsiveListItemFlexColumnRenderer").asObjOrNull()
            ?.get("text").asObjOrNull()
            ?.get("runs").asArrOrNull() ?: return null

        // Split metadata runs on bullet separator so collaborations like "Artist A & Artist B" stay intact
        val rawGroups = splitRunsByBullet(metaRuns)
        if (rawGroups.any { it.lowercase(Locale.ROOT) in BLOCKED_META_TYPES }) return null

        val groups = rawGroups.filter { group -> !group.equals("Song", ignoreCase = true) }

        val durationText = groups.lastOrNull { it.matches(DURATION_REGEX) } ?: "0:00"
        val nonDurationGroups = groups.filterNot {
            it == durationText || PLAYS_REGEX.containsMatchIn(it)
        }

        val artist = nonDurationGroups.firstOrNull().orEmpty().ifBlank { "Unknown Artist" }
        val album = nonDurationGroups.getOrNull(1).orEmpty()

        if (!isAllowedOfficialAudio(title, artist)) return null

        val isExplicit = renderer["badges"].asArrOrNull()?.any { badge ->
            badge.asObjOrNull()
                ?.get("musicInlineBadgeRenderer").asObjOrNull()
                ?.get("icon").asObjOrNull()
                ?.get("iconType").asStrOrNull() == "MUSIC_EXPLICIT_BADGE"
        } ?: false

        val thumbnail = extractSquareArtworkUrl(
            renderer["thumbnail"].asObjOrNull()
                ?.get("musicThumbnailRenderer").asObjOrNull()
                ?.get("thumbnail").asObjOrNull()
                ?.get("thumbnails").asArrOrNull()
        ) ?: return null

        return Track(
            videoId = videoId,
            title = title,
            artist = artist,
            album = album,
            durationText = durationText,
            durationMs = parseDurationToMs(durationText),
            thumbnailUrl = thumbnail,
            isExplicit = isExplicit
        )
    }

    private fun splitRunsByBullet(runs: JsonArray): List<String> {
        val groups = mutableListOf<String>()
        val current = StringBuilder()

        for (run in runs) {
            val text = run.asObjOrNull()?.get("text").asStrOrNull() ?: continue
            val trimmed = text.trim()
            if (trimmed == "•" || trimmed == "·") {
                val built = current.toString().trim()
                if (built.isNotEmpty()) groups.add(built)
                current.clear()
            } else {
                current.append(text)
            }
        }
        val tail = current.toString().trim()
        if (tail.isNotEmpty()) groups.add(tail)
        return groups
    }

    private fun parseJoinedByline(runs: JsonArray?): String {
        if (runs == null) return ""
        return splitRunsByBullet(runs)
            .firstOrNull { !PLAYS_REGEX.containsMatchIn(it) && !it.matches(DURATION_REGEX) }
            .orEmpty()
    }

    /**
     * Validates that the artwork is square (1:1 studio album art) and upscales it to 544x544.
     * Rejects 16:9 widescreen video thumbnails typically belonging to MVs.
     */
    internal fun extractSquareArtworkUrl(thumbnails: JsonArray?): String? {
        val last = thumbnails?.lastOrNull().asObjOrNull() ?: return null
        val width = last["width"].asIntOrNull() ?: 0
        val height = last["height"].asIntOrNull() ?: 0
        val rawUrl = last["url"].asStrOrNull()?.trim().orEmpty()
        if (rawUrl.isEmpty()) return null

        // Reject widescreen 16:9 or vertical 9:16 non-album video frames
        if (width > 0 && height > 0 && (width > (height * 1.15f) || height > (width * 1.15f))) {
            return null
        }

        val normalizedUrl = if (rawUrl.startsWith("//")) "https:$rawUrl" else rawUrl
        if (!normalizedUrl.startsWith("https://", ignoreCase = true)) return null

        return normalizedUrl
            .replace(THUMB_WH_REGEX, "=w544-h544")
            .replace(THUMB_SIZE_REGEX, "=s544")
    }

    internal fun isAllowedOfficialAudio(title: String, artist: String): Boolean {
        if (title.isBlank()) return false
        if (BLOCKED_TITLE_REGEXES.any { it.containsMatchIn(title) }) return false
        if (BLOCKED_ARTIST_REGEXES.any { it.containsMatchIn(artist) }) return false
        return true
    }

    internal fun parseDurationToMs(durationText: String): Long {
        val parts = durationText.trim().split(":")
        if (parts.size !in 2..3) return 0L
        val nums = parts.map { it.toLongOrNull() ?: return 0L }
        if (nums.any { it < 0L }) return 0L
        return when (nums.size) {
            2 -> (nums[0] * 60 + nums[1]) * 1000L
            3 -> (nums[0] * 3600 + nums[1] * 60 + nums[2]) * 1000L
            else -> 0L
        }
    }

    private fun parseJsonObjectOrNull(rawJson: String): JsonObject? {
        return try {
            json.parseToJsonElement(rawJson) as? JsonObject
        } catch (_: Exception) {
            null
        }
    }

    private fun JsonElement?.asObjOrNull(): JsonObject? = this as? JsonObject
    private fun JsonElement?.asArrOrNull(): JsonArray? = this as? JsonArray
    private fun JsonElement?.asPrimOrNull(): JsonPrimitive? = this as? JsonPrimitive
    private fun JsonElement?.asStrOrNull(): String? = asPrimOrNull()?.contentOrNull
    private fun JsonElement?.asIntOrNull(): Int? = asPrimOrNull()?.intOrNull
    private fun JsonElement?.asLongOrNull(): Long? = asPrimOrNull()?.longOrNull

    override fun close() {
        client.close()
    }

    private enum class ClientProfile(
        val clientName: String,
        val clientId: String,
        val clientVersion: String,
        val userAgent: String,
        val sendWebOrigin: Boolean,
        val requiresPoToken: Boolean = false,
        val sendClientIdHeaders: Boolean = true,
        val includeCpn: Boolean = false,
        val playerBaseUrls: List<String> = listOf(YOUTUBE_BASE_URL),
        val extraHeaders: Map<String, String> = emptyMap(),
        val extraIntFields: Map<String, Int> = emptyMap(),
        val extraStringFields: Map<String, String> = emptyMap()
    ) {
        VISIONOS(
            clientName = "VISIONOS",
            clientId = VISIONOS_CLIENT_ID,
            clientVersion = VISIONOS_VERSION,
            userAgent = VISIONOS_USER_AGENT,
            sendWebOrigin = false,
            requiresPoToken = false,
            sendClientIdHeaders = false,
            includeCpn = true,
            playerBaseUrls = listOf(GOOGLEAPIS_BASE_URL, YOUTUBE_BASE_URL),
            extraHeaders = mapOf("X-Goog-Api-Format-Version" to "2"),
            extraStringFields = mapOf(
                "deviceMake" to "Apple",
                "deviceModel" to VISIONOS_DEVICE_MODEL,
                "osName" to "visionOS",
                "osVersion" to VISIONOS_OS_VERSION,
                "platform" to "MOBILE",
                "clientScreen" to "WATCH"
            )
        ),
        WEB_REMIX(
            clientName = "WEB_REMIX",
            clientId = WEB_REMIX_CLIENT_ID,
            clientVersion = WEB_REMIX_VERSION,
            userAgent = WEB_USER_AGENT,
            sendWebOrigin = true,
            requiresPoToken = true,
            playerBaseUrls = listOf(BASE_URL, YOUTUBE_BASE_URL)
        ),
        ANDROID_VR(
            clientName = "ANDROID_VR",
            clientId = ANDROID_VR_CLIENT_ID,
            clientVersion = ANDROID_VR_VERSION,
            userAgent = ANDROID_VR_USER_AGENT,
            sendWebOrigin = false,
            requiresPoToken = false,
            playerBaseUrls = listOf(YOUTUBE_BASE_URL, GOOGLEAPIS_BASE_URL),
            extraIntFields = mapOf("androidSdkVersion" to 32),
            extraStringFields = mapOf(
                "deviceMake" to "Oculus",
                "deviceModel" to "Quest 3",
                "osName" to "Android",
                "osVersion" to "12L"
            )
        ),
        ANDROID(
            clientName = "ANDROID",
            clientId = ANDROID_CLIENT_ID,
            clientVersion = ANDROID_VERSION,
            userAgent = ANDROID_USER_AGENT,
            sendWebOrigin = false,
            requiresPoToken = false,
            playerBaseUrls = listOf(YOUTUBE_BASE_URL, BASE_URL),
            extraIntFields = mapOf("androidSdkVersion" to 34)
        ),
        IOS(
            clientName = "IOS",
            clientId = IOS_CLIENT_ID,
            clientVersion = IOS_VERSION,
            userAgent = IOS_USER_AGENT,
            sendWebOrigin = false,
            requiresPoToken = false
        )
    }
}
