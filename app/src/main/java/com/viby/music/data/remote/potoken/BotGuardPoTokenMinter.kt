package com.viby.music.data.remote.potoken

import android.annotation.SuppressLint
import android.content.Context
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonPrimitive
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class MintedPoTokenPair(
    val visitorData: String,
    val playerRequestPoToken: String,
    val streamingDataPoToken: String,
    val expiresAtMillis: Long,
    val userAgent: String = "",
    val signatureTimestamp: Int? = null
)

fun interface PoTokenMinter {
    suspend fun mint(identifier: String): String
    fun isAvailable(): Boolean = true
    suspend fun mintPair(visitorData: String, videoId: String?): MintedPoTokenPair {
        val playerPot = mint(visitorData)
        val streamPot = if (!videoId.isNullOrBlank()) mint(videoId) else playerPot
        return MintedPoTokenPair(
            visitorData = visitorData,
            playerRequestPoToken = playerPot,
            streamingDataPoToken = streamPot,
            expiresAtMillis = System.currentTimeMillis() + PoTokenResult.DEFAULT_TTL_MILLIS
        )
    }
    fun close() {}
}

/**
 * Zero-login persistent BotGuard PO Token minter adapted from FrancescoGrazioso/Meld.
 *
 * Uses `app/src/main/assets/po_token.html` inside a locked-down headless Android WebView
 * (`blockNetworkLoads = true`, keeping the system WebView's real User-Agent so BotGuard's
 * engine fingerprint matches WAA requests). Only sends `Cookie: SOCS=CAI` — no account login.
 */
class BotGuardPoTokenMinter(
    private val context: Context,
    private val httpClient: HttpClient
) : PoTokenMinter {

    private val sessionMutex = Mutex()
    private var activeSession: BotGuardSession? = null
    private var sessionVisitorData: String? = null
    private var cachedPlayerToken: String? = null

    private val poTokenHtml: String? by lazy {
        runCatching {
            context.applicationContext.assets.open(ASSET_NAME)
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
                .takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    override fun isAvailable(): Boolean = poTokenHtml != null

    override suspend fun mint(identifier: String): String = sessionMutex.withLock {
        val session = ensureSessionLocked(
            visitorData = identifier,
            challengeVideoId = DEFAULT_CHALLENGE_VIDEO_ID
        )
        session.generate(identifier)
    }

    override suspend fun mintPair(visitorData: String, videoId: String?): MintedPoTokenPair =
        sessionMutex.withLock {
            val challengeId = videoId?.takeIf { SAFE_VIDEO_ID_REGEX.matches(it) } ?: DEFAULT_CHALLENGE_VIDEO_ID
            val session = ensureSessionLocked(visitorData = visitorData, challengeVideoId = challengeId)
            val effectiveVisitor = session.effectiveVisitorData
            val playerToken = cachedPlayerToken ?: session.generate(effectiveVisitor).also {
                cachedPlayerToken = it
            }
            val streamToken = if (!videoId.isNullOrBlank()) {
                session.generate(videoId)
            } else {
                playerToken
            }
            MintedPoTokenPair(
                visitorData = effectiveVisitor,
                playerRequestPoToken = playerToken,
                streamingDataPoToken = streamToken,
                expiresAtMillis = session.expiresAtMs,
                userAgent = session.userAgent,
                signatureTimestamp = session.signatureTimestamp
            )
        }

    override fun close() {
        val old = activeSession
        activeSession = null
        sessionVisitorData = null
        cachedPlayerToken = null
        old?.close()
    }

    private suspend fun ensureSessionLocked(
        visitorData: String,
        challengeVideoId: String
    ): BotGuardSession {
        val existing = activeSession
        if (existing != null && !existing.isDead && !existing.isExpired &&
            (sessionVisitorData == visitorData || existing.matchesVisitorData(visitorData))
        ) {
            return existing
        }
        val html = poTokenHtml ?: error("PO Token minter unavailable: assets/$ASSET_NAME not bundled")
        existing?.close()
        activeSession = null
        sessionVisitorData = null
        cachedPlayerToken = null

        return try {
            val created = BotGuardSession.create(
                context = context.applicationContext,
                httpClient = httpClient,
                poTokenHtml = html,
                visitorData = visitorData,
                challengeVideoId = challengeVideoId
            )
            activeSession = created
            sessionVisitorData = created.effectiveVisitorData
            created
        } catch (ce: CancellationException) {
            close()
            throw ce
        } catch (e: Exception) {
            close()
            throw e
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private class BotGuardSession private constructor(
        private val webView: WebView,
        private val httpClient: HttpClient,
        private val poTokenHtml: String,
        private val requestedVisitorData: String,
        private val challengeVideoId: String,
        private val initialization: CancellableContinuation<BotGuardSession>
    ) {
        private val scope = MainScope()
        private val initializationCompleted = AtomicBoolean(false)
        private val requestCounter = AtomicLong()
        private val pendingTokens = ConcurrentHashMap<String, CancellableContinuation<String>>()
        private val exceptionHandler = CoroutineExceptionHandler { _, error -> failInitialization(error) }

        // Keep WebView's real User-Agent so BotGuard engine fingerprint matches WAA requests
        val userAgent: String = webView.settings.userAgentString

        @Volatile
        var effectiveVisitorData: String = requestedVisitorData
            private set

        @Volatile
        var signatureTimestamp: Int? = null
            private set

        fun matchesVisitorData(candidate: String): Boolean =
            candidate.isNotBlank() && (candidate == requestedVisitorData || candidate == effectiveVisitorData)

        @Volatile
        var expiresAtMs: Long = System.currentTimeMillis() + PoTokenResult.DEFAULT_TTL_MILLIS
            private set

        @Volatile
        private var closed = false

        @Volatile
        var isDead = false
            private set

        val isExpired: Boolean
            get() = System.currentTimeMillis() >= expiresAtMs

        init {
            webView.settings.apply {
                javaScriptEnabled = true
                blockNetworkLoads = true
                allowFileAccess = false
                allowContentAccess = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                javaScriptCanOpenWindowsAutomatically = false
                setSupportMultipleWindows(false)
            }
            webView.addJavascriptInterface(this, BRIDGE_NAME)
            webView.webChromeClient = WebChromeClient()
            webView.webViewClient = object : WebViewClient() {
                override fun onRenderProcessGone(
                    view: WebView,
                    detail: RenderProcessGoneDetail
                ): Boolean {
                    isDead = true
                    val error = RuntimeException("BotGuard WebView renderer exited")
                    failInitialization(error)
                    failPendingTokens(error)
                    return true
                }
            }
        }

        private fun initialize() {
            scope.launch(exceptionHandler) {
                val bootstrapped = poTokenHtml.replaceFirst(
                    "</script>",
                    "\n$BRIDGE_NAME.downloadAndRunBotguard()</script>"
                )
                webView.loadDataWithBaseURL(YOUTUBE_ORIGIN, bootstrapped, "text/html", "utf-8", null)
            }
        }

        @JavascriptInterface
        fun downloadAndRunBotguard() {
            scope.launch(exceptionHandler) {
                val html = withContext(Dispatchers.IO) {
                    val response = httpClient.get("$WATCH_PAGE_URL?v=$challengeVideoId&app=desktop") {
                        header("User-Agent", userAgent)
                        header("Accept", "text/html")
                        if (requestedVisitorData.isNotBlank()) {
                            header("X-Goog-Visitor-Id", requestedVisitorData)
                        }
                        header("Cookie", CONSENT_COOKIE)
                    }
                    if (!response.status.isSuccess()) {
                        error("Watch page attestation failed: HTTP ${response.status.value}")
                    }
                    response.bodyAsText().takeIf { it.isNotBlank() }
                        ?: error("Empty YouTube watch page response")
                }

                val attestation = PoTokenParsers.parseWebPageAttestationContext(html)
                if (!attestation.visitorData.isNullOrBlank()) {
                    effectiveVisitorData = attestation.visitorData
                }
                signatureTimestamp = attestation.signatureTimestamp
                val interpreterUrl = PoTokenParsers.parseAttestationInterpreterUrl(attestation.challengeJson)

                val interpreterJs = withContext(Dispatchers.IO) {
                    val response = httpClient.get(interpreterUrl) {
                        header("User-Agent", userAgent)
                    }
                    if (!response.status.isSuccess()) {
                        error("BotGuard interpreter download failed: HTTP ${response.status.value}")
                    }
                    response.bodyAsText().takeIf { it.isNotBlank() }
                        ?: error("Empty BotGuard interpreter JS")
                }

                val challengePayload = PoTokenParsers.buildChallengeJsPayload(
                    challengeJson = attestation.challengeJson,
                    interpreterJavascript = interpreterJs
                )
                val eventIdJson = JsonPrimitive(attestation.eventId).toString()
                webView.evaluateJavascript(
                    """
                    try {
                        globalThis.yt = { config_: { EVENT_ID: $eventIdJson } };
                        window.yt = globalThis.yt;
                        const data = $challengePayload;
                        runBotGuard(data).then(function(result) {
                            globalThis.webPoSignalOutput = result.webPoSignalOutput;
                            $BRIDGE_NAME.onRunBotguardResult(result.botguardResponse);
                        }).catch(function(error) {
                            $BRIDGE_NAME.onJsInitializationError(String(error));
                        });
                    } catch (error) {
                        $BRIDGE_NAME.onJsInitializationError(String(error));
                    }
                    """.trimIndent(),
                    null
                )
            }
        }

        @JavascriptInterface
        fun onRunBotguardResult(botguardResponse: String) {
            scope.launch(exceptionHandler) {
                val responseBody = withContext(Dispatchers.IO) {
                    val body = """["$REQUEST_KEY",${JsonPrimitive(botguardResponse)}]"""
                    val response = httpClient.post(GENERATE_IT_URL) {
                        contentType(CONTENT_TYPE_JSON_PROTOBUF)
                        header("User-Agent", userAgent)
                        header("Accept", "application/json")
                        header("x-goog-api-key", GOOGLE_API_KEY)
                        header("x-user-agent", "grpc-web-javascript/0.1")
                        setBody(body)
                    }
                    if (!response.status.isSuccess()) {
                        error("GenerateIT failed: HTTP ${response.status.value}")
                    }
                    response.bodyAsText().takeIf { it.isNotBlank() }
                        ?: error("Empty GenerateIT response")
                }

                val integrity = PoTokenParsers.parseIntegrityTokenData(responseBody)
                expiresAtMs = System.currentTimeMillis() +
                    (integrity.lifetimeSeconds - EXPIRY_MARGIN_SECONDS).coerceAtLeast(60L) * 1000L

                webView.evaluateJavascript(
                    """
                    try {
                        globalThis.integrityToken = ${integrity.tokenJavaScript};
                        createPoTokenMinter(webPoSignalOutput, integrityToken).then(function() {
                            $BRIDGE_NAME.onMinterCreated();
                        }).catch(function(error) {
                            $BRIDGE_NAME.onJsInitializationError(String(error));
                        });
                    } catch (error) {
                        $BRIDGE_NAME.onJsInitializationError(String(error));
                    }
                    """.trimIndent(),
                    null
                )
            }
        }

        @JavascriptInterface
        fun onJsInitializationProgress(stage: String) {
            // Optional progress hook invoked by po_token.html
        }

        @JavascriptInterface
        fun onMinterCreated() {
            if (initializationCompleted.compareAndSet(false, true) && initialization.isActive) {
                initialization.resume(this)
            }
        }

        @JavascriptInterface
        fun onJsInitializationError(error: String) {
            failInitialization(RuntimeException("BotGuard init error: $error"))
        }

        suspend fun generate(identifier: String): String {
            if (closed || isDead || isExpired) error("BotGuard minter is unavailable")
            val requestKey = requestCounter.incrementAndGet().toString()
            return try {
                withTimeout(GENERATE_TIMEOUT_MS) {
                    withContext(Dispatchers.Main) {
                        suspendCancellableCoroutine { continuation ->
                            pendingTokens[requestKey] = continuation
                            continuation.invokeOnCancellation { pendingTokens.remove(requestKey) }
                            val idBytesJs = PoTokenParsers.stringToUint8ArrayJs(identifier)
                            webView.evaluateJavascript(
                                """
                                (function() {
                                    const requestKey = "$requestKey";
                                    try {
                                        obtainPoToken($idBytesJs).then(function(token) {
                                            $BRIDGE_NAME.onTokenResult(requestKey, token.join(","));
                                        }).catch(function(error) {
                                            $BRIDGE_NAME.onTokenError(requestKey, String(error));
                                        });
                                    } catch (error) {
                                        $BRIDGE_NAME.onTokenError(requestKey, String(error));
                                    }
                                })();
                                """.trimIndent(),
                                null
                            )
                        }
                    }
                }
            } catch (_: TimeoutCancellationException) {
                isDead = true
                pendingTokens.remove(requestKey)
                error("BotGuard token generation timed out")
            }
        }

        @JavascriptInterface
        fun onTokenResult(requestKey: String, tokenBytesCsv: String) {
            val continuation = pendingTokens.remove(requestKey) ?: return
            runCatching { PoTokenParsers.byteCsvToWebSafeBase64(tokenBytesCsv) }
                .onSuccess { continuation.resume(it) }
                .onFailure { continuation.resumeWithException(it) }
        }

        @JavascriptInterface
        fun onTokenError(requestKey: String, error: String) {
            pendingTokens.remove(requestKey)?.resumeWithException(RuntimeException("BotGuard mint error: $error"))
        }

        private fun failInitialization(error: Throwable) {
            close()
            if (initializationCompleted.compareAndSet(false, true) && initialization.isActive) {
                initialization.resumeWithException(error)
            }
        }

        private fun failPendingTokens(error: Throwable) {
            pendingTokens.values.forEach { continuation ->
                if (continuation.isActive) continuation.resumeWithException(error)
            }
            pendingTokens.clear()
        }

        fun close() {
            if (closed) return
            closed = true
            scope.cancel()
            failPendingTokens(RuntimeException("BotGuard minter closed"))
            if (Looper.myLooper() == Looper.getMainLooper()) {
                destroyWebView()
            } else {
                webView.post { destroyWebView() }
            }
        }

        private fun destroyWebView() {
            runCatching {
                webView.loadUrl("about:blank")
                webView.removeJavascriptInterface(BRIDGE_NAME)
                webView.removeAllViews()
                webView.destroy()
            }
        }

        companion object {
            suspend fun create(
                context: Context,
                httpClient: HttpClient,
                poTokenHtml: String,
                visitorData: String,
                challengeVideoId: String
            ): BotGuardSession {
                var created: BotGuardSession? = null
                try {
                    return withTimeout(INIT_TIMEOUT_MS) {
                        withContext(Dispatchers.Main) {
                            suspendCancellableCoroutine { continuation ->
                                val webView = WebView(context.applicationContext)
                                val session = BotGuardSession(
                                    webView = webView,
                                    httpClient = httpClient,
                                    poTokenHtml = poTokenHtml,
                                    requestedVisitorData = visitorData,
                                    challengeVideoId = challengeVideoId,
                                    initialization = continuation
                                )
                                created = session
                                continuation.invokeOnCancellation { session.close() }
                                session.initialize()
                            }
                        }
                    }
                } catch (ce: CancellationException) {
                    withContext(NonCancellable + Dispatchers.Main) {
                        created?.close()
                    }
                    throw ce
                } catch (e: Exception) {
                    withContext(NonCancellable + Dispatchers.Main) {
                        created?.close()
                    }
                    throw e
                }
            }
        }
    }

    companion object {
        private const val ASSET_NAME = "po_token.html"
        private const val BRIDGE_NAME = "PoTokenBridge"
        private const val YOUTUBE_ORIGIN = "https://www.youtube.com"
        private const val WATCH_PAGE_URL = "https://www.youtube.com/watch"
        private const val GENERATE_IT_URL = "https://www.youtube.com/api/jnn/v1/GenerateIT"
        private const val REQUEST_KEY = "O43z0dpjhgX20SCx4KAo"
        private const val CONSENT_COOKIE = "SOCS=CAI"
        private const val GOOGLE_API_KEY = "AIzaSyDyT5W0Jh49F30Pqqtyfdf7pDLFKLJoAnw"
        private const val DEFAULT_CHALLENGE_VIDEO_ID = "dQw4w9WgXcQ"
        private const val INIT_TIMEOUT_MS = 20_000L
        private const val GENERATE_TIMEOUT_MS = 6_000L
        private const val EXPIRY_MARGIN_SECONDS = 600L
        private val SAFE_VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{3,32}$")
        private val CONTENT_TYPE_JSON_PROTOBUF = ContentType.parse("application/json+protobuf")
    }
}
