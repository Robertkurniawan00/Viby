package com.viby.music.data.remote.potoken

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.net.URI
import java.util.Base64

data class WebPageAttestationContext(
    val eventId: String,
    val visitorData: String?,
    val challengeJson: String,
    val signatureTimestamp: Int? = null
)

data class IntegrityTokenData(
    val tokenJavaScript: String,
    val lifetimeSeconds: Long
)

/**
 * Pure Kotlin parsers and JS payload builders for Meld-style WebView BotGuard PO Token minting.
 * Zero Android dependencies so every parser is directly unit-testable on the JVM.
 */
object PoTokenParsers {
    private val json = Json { ignoreUnknownKeys = true }

    private val EVENT_ID_REGEX = Regex("""(?:"|\\x22)EVENT_ID(?:"|\\x22)\s*:\s*(?:"|\\x22)([A-Za-z0-9_-]{8,128})(?:"|\\x22)""")
    private val VISITOR_DATA_REGEX = Regex("""(?:"|\\x22)VISITOR_DATA(?:"|\\x22)\s*:\s*(?:"|\\x22)([^"\\]+)(?:"|\\x22)""")
    private val BG_CHALLENGE_ESCAPED_REGEX = Regex("""\\x22bgChallenge\\x22\s*:\s*\\x7b""")
    private val BG_CHALLENGE_RAW_REGEX = Regex(""""bgChallenge"\s*:\s*\{""")
    private val STS_REGEX = Regex("""(?:"|\\x22)(?:STS|signatureTimestamp)(?:"|\\x22)\s*:\s*(\d{4,6})""")

    private val ALLOWED_INTERPRETER_HOSTS = setOf("www.google.com", "google.com")

    fun parseWebPageAttestationContext(html: String): WebPageAttestationContext {
        val eventId = EVENT_ID_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?.takeIf { it.isNotBlank() }
            ?: error("EVENT_ID not found in YouTube watch page")

        val visitorData = VISITOR_DATA_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?.takeIf { it.isNotBlank() }

        val challengeJson = extractBgChallengeJson(html)
            ?: error("bgChallenge not found in YouTube watch page")

        val signatureTimestamp = parseSignatureTimestamp(html)

        return WebPageAttestationContext(
            eventId = eventId,
            visitorData = visitorData,
            challengeJson = challengeJson,
            signatureTimestamp = signatureTimestamp
        )
    }

    internal fun parseSignatureTimestamp(html: String): Int? =
        STS_REGEX.find(html)?.groupValues?.getOrNull(1)?.toIntOrNull()

    internal fun extractBgChallengeJson(html: String): String? {
        BG_CHALLENGE_ESCAPED_REGEX.find(html)?.let { match ->
            val braceStart = html.indexOf("\\x7b", match.range.first)
            if (braceStart >= 0) {
                // Real YouTube bgChallenge payloads are ~40KB+ (program alone is ~39KB)
                val windowEnd = (braceStart + MAX_BG_CHALLENGE_SCAN_CHARS).coerceAtMost(html.length)
                val decoded = decodeJsEscapes(html.substring(braceStart, windowEnd))
                extractBalancedJsonObject(decoded, 0)?.let { return it }
            }
        }
        BG_CHALLENGE_RAW_REGEX.find(html)?.let { match ->
            val braceStart = html.indexOf('{', match.range.first)
            if (braceStart >= 0) {
                extractBalancedJsonObject(html, braceStart)?.let { return it }
            }
        }
        return null
    }

    internal fun decodeJsEscapes(input: String): String {
        val sb = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (ch == '\\' && i + 1 < input.length) {
                when (val next = input[i + 1]) {
                    'x' -> {
                        if (i + 3 < input.length) {
                            val code = input.substring(i + 2, i + 4).toIntOrNull(16)
                            if (code != null) {
                                sb.append(code.toChar())
                                i += 4
                                continue
                            }
                        }
                    }
                    'u' -> {
                        if (i + 5 < input.length) {
                            val code = input.substring(i + 2, i + 6).toIntOrNull(16)
                            if (code != null) {
                                sb.append(code.toChar())
                                i += 6
                                continue
                            }
                        }
                    }
                    '/' -> {
                        sb.append('/')
                        i += 2
                        continue
                    }
                    '\'' -> {
                        sb.append('\'')
                        i += 2
                        continue
                    }
                    '\\' -> {
                        // Collapse double-escaped JSON sequences inside JS string literals (e.g. \\" -> \")
                        sb.append('\\')
                        i += 2
                        continue
                    }
                    else -> {
                        sb.append('\\').append(next)
                        i += 2
                        continue
                    }
                }
            }
            sb.append(ch)
            i += 1
        }
        return sb.toString()
    }

    internal fun extractBalancedJsonObject(source: String, startIndex: Int): String? {
        if (startIndex !in source.indices || source[startIndex] != '{') return null
        var depth = 0
        var inString = false
        var escaped = false
        for (i in startIndex until source.length) {
            val ch = source[i]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (ch == '\\') {
                    escaped = true
                } else if (ch == '"') {
                    inString = false
                }
            } else {
                when (ch) {
                    '"' -> inString = true
                    '{' -> depth += 1
                    '}' -> {
                        depth -= 1
                        if (depth == 0) {
                            return source.substring(startIndex, i + 1)
                        }
                    }
                }
            }
        }
        return null
    }

    fun parseAttestationInterpreterUrl(challengeJson: String): String {
        val obj = json.parseToJsonElement(challengeJson) as? JsonObject
            ?: error("bgChallenge is not a JSON object")
        val urlObj = (obj["interpreterUrl"] as? JsonObject)
            ?: (obj["interpreterSafeUrl"] as? JsonObject)
            ?: error("interpreterUrl missing from bgChallenge")
        val rawUrl = (urlObj["privateDoNotAccessOrElseTrustedResourceUrlWrappedValue"] as? JsonPrimitive)
            ?.contentOrNull
            ?.takeIf { it.isNotBlank() }
            ?: error("interpreterUrl wrapped value missing")
        return requireTrustedInterpreterUrl(rawUrl)
    }

    fun requireTrustedInterpreterUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        val normalized = if (trimmed.startsWith("//")) "https:$trimmed" else trimmed
        require(normalized.startsWith("https://", ignoreCase = true)) {
            "Unsupported BotGuard interpreter URL scheme"
        }
        val host = URI(normalized).host?.lowercase().orEmpty()
        val trusted = host in ALLOWED_INTERPRETER_HOSTS ||
            host.endsWith(".gstatic.com") ||
            host.endsWith(".youtube.com") ||
            host.endsWith(".google.com")
        require(trusted) { "Untrusted BotGuard interpreter host: $host" }
        return normalized
    }

    fun buildChallengeJsPayload(challengeJson: String, interpreterJavascript: String): String {
        val original = json.parseToJsonElement(challengeJson) as? JsonObject
            ?: error("bgChallenge is not a JSON object")
        val merged = buildJsonObject {
            original.forEach { (k, v) -> put(k, v) }
            put(
                "interpreterJavascript",
                buildJsonObject {
                    put("privateDoNotAccessOrElseSafeScriptWrappedValue", interpreterJavascript)
                }
            )
        }
        return merged.toString()
    }

    fun parseIntegrityTokenData(responseBody: String): IntegrityTokenData {
        val array = json.parseToJsonElement(responseBody) as? JsonArray
            ?: error("GenerateIT response is not a JSON array")
        val tokenBase64 = (array.getOrNull(0) as? JsonPrimitive)?.contentOrNull
            ?.takeIf { it.isNotBlank() }
            ?: error("Integrity token missing in GenerateIT response")
        val lifetimeSeconds = (array.getOrNull(1) as? JsonPrimitive)
            ?.let { it.longOrNull ?: it.contentOrNull?.toLongOrNull() }
            ?.coerceAtLeast(300L)
            ?: DEFAULT_LIFETIME_SECONDS
        val tokenBytes = decodeBase64Flexible(tokenBase64)
        return IntegrityTokenData(
            tokenJavaScript = bytesToUint8ArrayJs(tokenBytes),
            lifetimeSeconds = lifetimeSeconds
        )
    }

    fun stringToUint8ArrayJs(value: String): String =
        bytesToUint8ArrayJs(value.toByteArray(Charsets.UTF_8))

    fun bytesToUint8ArrayJs(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size * 4 + 18)
        sb.append("new Uint8Array([")
        for (i in bytes.indices) {
            if (i > 0) sb.append(',')
            sb.append(bytes[i].toInt() and 0xFF)
        }
        sb.append("])")
        return sb.toString()
    }

    fun byteCsvToWebSafeBase64(tokenBytesCsv: String): String {
        val trimmed = tokenBytesCsv.trim()
        require(trimmed.isNotEmpty()) { "BotGuard returned empty token bytes" }
        val parts = trimmed.split(',')
        val bytes = ByteArray(parts.size)
        for (i in parts.indices) {
            val v = parts[i].trim().toIntOrNull()
                ?: error("Invalid byte value in token output")
            require(v in 0..255) { "Byte out of range: $v" }
            bytes[i] = v.toByte()
        }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    private fun decodeBase64Flexible(input: String): ByteArray {
        val cleaned = input.trim().replace('-', '+').replace('_', '/')
        val padded = when (cleaned.length % 4) {
            2 -> "$cleaned=="
            3 -> "$cleaned="
            else -> cleaned
        }
        return Base64.getDecoder().decode(padded)
    }

    private const val DEFAULT_LIFETIME_SECONDS = 43_200L
    private const val MAX_BG_CHALLENGE_SCAN_CHARS = 262_144
}
