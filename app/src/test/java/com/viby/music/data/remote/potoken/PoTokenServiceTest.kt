package com.viby.music.data.remote.potoken

import com.viby.music.data.remote.YouTubeMusicClient
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class PoTokenServiceTest {

    @Test
    fun poTokenResult_isExpired_respectsTtlAndExpiryTimestamp() {
        val now = System.currentTimeMillis()
        val fresh = PoTokenResult(
            visitorData = "vd",
            playerRequestPoToken = "pot",
            createdAtMillis = now
        )
        val staleByTtl = PoTokenResult(
            visitorData = "vd",
            playerRequestPoToken = "pot",
            createdAtMillis = now - PoTokenResult.DEFAULT_TTL_MILLIS - 1_000L
        )
        val staleByExpiry = PoTokenResult(
            visitorData = "vd",
            playerRequestPoToken = "pot",
            createdAtMillis = now,
            expiresAtMillis = now - 1L
        )
        assertFalse(fresh.isExpired())
        assertTrue(staleByTtl.isExpired())
        assertTrue(staleByExpiry.isExpired())
    }

    @Test
    fun getPoToken_cachesSessionTokenWithoutPollutingItWithVideoBoundToken() = runTest {
        val mintedIdentifiers = mutableListOf<String>()
        var visitorCalls = 0
        val service = PoTokenService(
            minter = PoTokenMinter { identifier ->
                mintedIdentifiers.add(identifier)
                "pot_for_$identifier"
            },
            visitorDataProvider = {
                visitorCalls++
                "visitor_$visitorCalls"
            }
        )

        val first = service.getPoToken()
        assertEquals("visitor_1", first.visitorData)
        assertEquals("pot_for_visitor_1", first.playerRequestPoToken)
        assertEquals("pot_for_visitor_1", first.streamingDataPoToken)
        assertEquals(listOf("visitor_1"), mintedIdentifiers)

        // Call with videoId should reuse session token and NOT pollute cachedSessionToken
        val withVideo = service.getPoToken(videoId = "abc123")
        assertEquals("pot_for_visitor_1", withVideo.playerRequestPoToken)
        assertEquals("pot_for_abc123", withVideo.streamingDataPoToken)

        // Subsequent session call without videoId must still return session token (not abc123's)
        val cachedAfterVideo = service.getPoToken()
        assertEquals(first, cachedAfterVideo)
        assertEquals("pot_for_visitor_1", cachedAfterVideo.streamingDataPoToken)
        assertEquals(1, visitorCalls)

        // Force refresh should fetch new visitorData and mint new session token
        val refreshed = service.getPoToken(forceRefresh = true)
        assertEquals("visitor_2", refreshed.visitorData)
        assertEquals("pot_for_visitor_2", refreshed.playerRequestPoToken)
        assertEquals(2, visitorCalls)

        // Invalidate should clear cache
        service.invalidate()
        val afterInvalidate = service.getPoToken()
        assertEquals("visitor_3", afterInvalidate.visitorData)
    }

    @Test
    fun getPoTokenOrNull_skipsVisitorProviderWhenMinterUnavailable() = runTest {
        var visitorCalls = 0
        var mintCalls = 0
        val unavailableMinter = object : PoTokenMinter {
            override fun isAvailable(): Boolean = false
            override suspend fun mint(identifier: String): String {
                mintCalls++
                return "should_not_run"
            }
        }
        val service = PoTokenService(
            minter = unavailableMinter,
            visitorDataProvider = {
                visitorCalls++
                "visitor_1"
            }
        )
        assertNull(service.getPoTokenOrNull("video_1"))
        assertEquals(0, visitorCalls)
        assertEquals(0, mintCalls)
    }

    @Test
    fun getPoTokenOrNull_appliesFailureCooldownAndResetsOnInvalidate() = runTest {
        var now = 1_000L
        var mintCalls = 0
        val failingService = PoTokenService(
            minter = PoTokenMinter {
                mintCalls++
                error("BotGuard init failed")
            },
            visitorDataProvider = { "visitor_1" },
            clockMs = { now }
        )
        assertNull(failingService.getPoTokenOrNull("video_1"))
        assertEquals(1, mintCalls)
        assertEquals("BotGuard init failed", failingService.lastError)

        // Within 30s cooldown, minter should not be invoked again
        now += 10_000L
        assertNull(failingService.getPoTokenOrNull("video_2"))
        assertEquals(1, mintCalls)
        assertTrue(failingService.lastError.orEmpty().contains("cooldown"))

        // After invalidate, cooldown resets immediately
        failingService.invalidate()
        assertNull(failingService.lastError)
        assertNull(failingService.getPoTokenOrNull("video_3"))
        assertEquals(2, mintCalls)
    }

    @Test
    fun poTokenParsers_parsesLarge45KbBgChallengeWithoutTruncation() {
        val largeProgram = "A".repeat(45_000)
        val fakeHtml = """
            <script>
            var cfg = {"EVENT_ID":"QNMwa9DmFvbG4vEPm9njqQQ","VISITOR_DATA":"Cgt2aXNpdG9yMTIz"};
            var payload = '\x22bgChallenge\x22:\x7b\x22interpreterUrl\x22:\x7b\x22privateDoNotAccessOrElseTrustedResourceUrlWrappedValue\x22:\x22\/\/www.google.com\/js\/th\/abc123.js\x22\x7d,\x22program\x22:\x22$largeProgram\x22,\x22globalName\x22:\x22trayride\x22\x7d';
            </script>
        """.trimIndent()

        val ctx = PoTokenParsers.parseWebPageAttestationContext(fakeHtml)
        assertEquals("QNMwa9DmFvbG4vEPm9njqQQ", ctx.eventId)
        assertTrue(ctx.challengeJson.contains("\"globalName\":\"trayride\""))
        assertTrue(ctx.challengeJson.length > 45_000)
    }

    @Test
    fun poTokenParsers_parsesHexEscapedWatchPageAttestationContext() {
        val fakeHtml = """
            <script>
            var cfg = {"EVENT_ID":"QNMwa9DmFvbG4vEPm9njqQQ","VISITOR_DATA":"Cgt2aXNpdG9yMTIz"};
            var payload = '\x22bgChallenge\x22:\x7b\x22interpreterUrl\x22:\x7b\x22privateDoNotAccessOrElseTrustedResourceUrlWrappedValue\x22:\x22\/\/www.google.com\/js\/th\/abc123.js\x22\x7d,\x22interpreterHash\x22:\x22abc123\x22,\x22program\x22:\x22prog\x3d\x3d\x22,\x22globalName\x22:\x22trayride\x22\x7d';
            </script>
        """.trimIndent()

        val ctx = PoTokenParsers.parseWebPageAttestationContext(fakeHtml)
        assertEquals("QNMwa9DmFvbG4vEPm9njqQQ", ctx.eventId)
        assertEquals("Cgt2aXNpdG9yMTIz", ctx.visitorData)

        val interpreterUrl = PoTokenParsers.parseAttestationInterpreterUrl(ctx.challengeJson)
        assertEquals("https://www.google.com/js/th/abc123.js", interpreterUrl)

        val merged = PoTokenParsers.buildChallengeJsPayload(ctx.challengeJson, "console.log('ok');")
        assertTrue(merged.contains("\"interpreterJavascript\""))
        assertTrue(merged.contains("privateDoNotAccessOrElseSafeScriptWrappedValue"))
        assertTrue(merged.contains("\"globalName\":\"trayride\""))
    }

    @Test(expected = IllegalArgumentException::class)
    fun poTokenParsers_rejectsUntrustedInterpreterHost() {
        PoTokenParsers.requireTrustedInterpreterUrl("https://evil.example.com/js/th/abc.js")
    }

    @Test
    fun poTokenParsers_parsesIntegrityTokenAndEncodesByteCsv() {
        val rawBytes = byteArrayOf(1, 2, 250.toByte(), 255.toByte())
        val b64 = Base64.getEncoder().encodeToString(rawBytes)
        val parsed = PoTokenParsers.parseIntegrityTokenData("""["$b64", 43200]""")
        assertEquals("new Uint8Array([1,2,250,255])", parsed.tokenJavaScript)
        assertEquals(43_200L, parsed.lifetimeSeconds)

        val webSafe = PoTokenParsers.byteCsvToWebSafeBase64("1,2,250,255")
        assertEquals(Base64.getUrlEncoder().withoutPadding().encodeToString(rawBytes), webSafe)
        assertEquals("new Uint8Array([65,66])", PoTokenParsers.stringToUint8ArrayJs("AB"))
    }

    @Test
    fun appendPoTokenToUrl_appendsQueryParamSafely() {
        val client = YouTubeMusicClient()
        try {
            assertEquals(
                "https://rr1---sn.googlevideo.com/videoplayback?itag=251&pot=abc%2B123",
                client.appendPoTokenToUrl(
                    "https://rr1---sn.googlevideo.com/videoplayback?itag=251",
                    "abc+123"
                )
            )
            assertEquals(
                "https://rr1---sn.googlevideo.com/videoplayback?pot=xyz",
                client.appendPoTokenToUrl(
                    "https://rr1---sn.googlevideo.com/videoplayback",
                    "xyz"
                )
            )
            assertEquals(
                "https://rr1---sn.googlevideo.com/videoplayback?itag=251&pot=existing",
                client.appendPoTokenToUrl(
                    "https://rr1---sn.googlevideo.com/videoplayback?itag=251&pot=existing",
                    "new_pot"
                )
            )
        } finally {
            client.close()
        }
    }
}
