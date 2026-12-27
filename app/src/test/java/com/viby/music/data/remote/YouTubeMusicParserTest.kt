package com.viby.music.data.remote

import com.viby.music.data.model.AudioQuality
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeMusicParserTest {

    private val client = YouTubeMusicClient()

    @After
    fun tearDown() {
        client.close()
    }

    @Test
    fun parseSearchShelfTracks_keepsOnlyAtvAndDeduplicates() {
        val raw = """
            {
              "contents": {
                "tabbedSearchResultsRenderer": {
                  "tabs": [{
                    "tabRenderer": {
                      "content": {
                        "sectionListRenderer": {
                          "contents": [{
                            "musicShelfRenderer": {
                              "contents": [
                                ${responsiveItemJson(
                                    videoId = "atv1",
                                    videoType = "MUSIC_VIDEO_TYPE_ATV",
                                    title = "Night Drive",
                                    metaRuns = """[{"text":"Artist A"},{"text":" & "},{"text":"Artist B"},{"text":" • "},{"text":"Midnight Album"},{"text":" • "},{"text":"3:45"}]""",
                                    thumbUrl = "https://lh3.googleusercontent.com/abc=w120-h120-l90-rj",
                                    width = 120,
                                    height = 120,
                                    explicit = true
                                )},
                                ${responsiveItemJson(
                                    videoId = "atv1",
                                    videoType = "MUSIC_VIDEO_TYPE_ATV",
                                    title = "Night Drive",
                                    metaRuns = """[{"text":"Artist A"},{"text":" • "},{"text":"3:45"}]""",
                                    thumbUrl = "https://lh3.googleusercontent.com/abc=w120-h120-l90-rj",
                                    width = 120,
                                    height = 120
                                )},
                                ${responsiveItemJson(
                                    videoId = "omv1",
                                    videoType = "MUSIC_VIDEO_TYPE_OMV",
                                    title = "Night Drive",
                                    metaRuns = """[{"text":"Artist A"},{"text":" • "},{"text":"3:50"}]""",
                                    thumbUrl = "https://i.ytimg.com/vi/omv1/hqdefault.jpg",
                                    width = 480,
                                    height = 360
                                )},
                                ${responsiveItemJson(
                                    videoId = "ugc1",
                                    videoType = "MUSIC_VIDEO_TYPE_UGC",
                                    title = "Cover Song",
                                    metaRuns = """[{"text":"Random User"},{"text":" • "},{"text":"2:10"}]""",
                                    thumbUrl = "https://lh3.googleusercontent.com/def=w120-h120-l90-rj",
                                    width = 120,
                                    height = 120
                                )},
                                ${responsiveItemJson(
                                    videoId = "atv_mv_title",
                                    videoType = "MUSIC_VIDEO_TYPE_ATV",
                                    title = "Fake Track (Official Music Video)",
                                    metaRuns = """[{"text":"Artist C"},{"text":" • "},{"text":"4:00"}]""",
                                    thumbUrl = "https://lh3.googleusercontent.com/ghi=w120-h120-l90-rj",
                                    width = 120,
                                    height = 120
                                )},
                                ${responsiveItemJson(
                                    videoId = "atv_wide_thumb",
                                    videoType = "MUSIC_VIDEO_TYPE_ATV",
                                    title = "Wide Thumb Track",
                                    metaRuns = """[{"text":"Artist D"},{"text":" • "},{"text":"4:00"}]""",
                                    thumbUrl = "https://i.ytimg.com/vi/wide/maxresdefault.jpg",
                                    width = 1280,
                                    height = 720
                                )}
                              ]
                            }
                          }]
                        }
                      }
                    }
                  }]
                }
              }
            }
        """.trimIndent()

        val result = client.parseSearchShelfTracks(raw)
        assertEquals(1, result.size)
        val track = result.first()
        assertEquals("atv1", track.videoId)
        assertEquals("Artist A & Artist B", track.artist)
        assertEquals("Midnight Album", track.album)
        assertEquals("3:45", track.durationText)
        assertEquals(225_000L, track.durationMs)
        assertEquals("https://lh3.googleusercontent.com/abc=w544-h544-l90-rj", track.thumbnailUrl)
        assertTrue(track.isExplicit)
    }

    @Test
    fun parseUpNextRadioTracks_filtersSeedNonAtvAndJoinsCollabArtists() {
        val raw = """
            {
              "contents": {
                "singleColumnMusicWatchNextResultsRenderer": {
                  "tabbedRenderer": {
                    "watchNextTabbedResultsRenderer": {
                      "tabs": [{
                        "tabRenderer": {
                          "content": {
                            "musicQueueRenderer": {
                              "content": {
                                "playlistPanelRenderer": {
                                  "contents": [
                                    {
                                      "playlistPanelVideoRenderer": {
                                        "title": {"runs": [{"text": "Seed Track"}]},
                                        "shortBylineText": {"runs": [{"text": "Seed Artist"}]},
                                        "lengthText": {"runs": [{"text": "3:00"}]},
                                        "navigationEndpoint": {
                                          "watchEndpoint": {
                                            "videoId": "seed",
                                            "watchEndpointMusicSupportedConfigs": {
                                              "watchEndpointMusicConfig": {"musicVideoType": "MUSIC_VIDEO_TYPE_ATV"}
                                            }
                                          }
                                        },
                                        "thumbnail": {"thumbnails": [{"url": "//lh3.googleusercontent.com/s=s120", "width": 120, "height": 120}]}
                                      }
                                    },
                                    {
                                      "playlistPanelVideoRenderer": {
                                        "title": {"runs": [{"text": "Radio ATV"}]},
                                        "shortBylineText": {"runs": [{"text": "One"}, {"text": ", "}, {"text": "Two"}, {"text": " • "}, {"text": "1M plays"}]},
                                        "lengthText": {"runs": [{"text": "2:30"}]},
                                        "navigationEndpoint": {
                                          "watchEndpoint": {
                                            "videoId": "radio1",
                                            "watchEndpointMusicSupportedConfigs": {
                                              "watchEndpointMusicConfig": {"musicVideoType": "MUSIC_VIDEO_TYPE_ATV"}
                                            }
                                          }
                                        },
                                        "thumbnail": {"thumbnails": [{"url": "//lh3.googleusercontent.com/r=s120", "width": 120, "height": 120}]}
                                      }
                                    },
                                    {
                                      "playlistPanelVideoRenderer": {
                                        "title": {"runs": [{"text": "Radio OMV"}]},
                                        "shortBylineText": {"runs": [{"text": "Bad"}]},
                                        "lengthText": {"runs": [{"text": "3:30"}]},
                                        "navigationEndpoint": {
                                          "watchEndpoint": {
                                            "videoId": "omv2",
                                            "watchEndpointMusicSupportedConfigs": {
                                              "watchEndpointMusicConfig": {"musicVideoType": "MUSIC_VIDEO_TYPE_OMV"}
                                            }
                                          }
                                        },
                                        "thumbnail": {"thumbnails": [{"url": "https://lh3.googleusercontent.com/o=s120", "width": 120, "height": 120}]}
                                      }
                                    }
                                  ]
                                }
                              }
                            }
                          }
                        }
                      }]
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val tracks = client.parseUpNextRadioTracks(raw, excludeVideoId = "seed")
        assertEquals(1, tracks.size)
        assertEquals("radio1", tracks.first().videoId)
        assertEquals("One, Two", tracks.first().artist)
        assertEquals("https://lh3.googleusercontent.com/r=s544", tracks.first().thumbnailUrl)
    }

    @Test
    fun parseAudioStreamInfo_prefersOpus251UsesAverageBitrateAndRejectsNonOkStatus() {
        val okJson = """
            {
              "playabilityStatus": {"status": "OK"},
              "streamingData": {
                "expiresInSeconds": "21600",
                "adaptiveFormats": [
                  {
                    "itag": 18,
                    "mimeType": "video/mp4; codecs=\"avc1.42001E, mp4a.40.2\"",
                    "bitrate": 600000,
                    "url": "https://example.com/muxed.mp4"
                  },
                  {
                    "itag": 140,
                    "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"",
                    "bitrate": 130000,
                    "averageBitrate": 128000,
                    "url": "https://example.com/audio.m4a"
                  },
                  {
                    "itag": 251,
                    "mimeType": "audio/webm; codecs=\"opus\"",
                    "bitrate": 165000,
                    "averageBitrate": 138000,
                    "audioSampleRate": "48000",
                    "url": "https://example.com/audio.webm"
                  }
                ]
              }
            }
        """.trimIndent()

        val info = client.parseAudioStreamInfo(okJson, nowMs = 1_000_000L)
        assertNotNull(info)
        assertEquals("https://example.com/audio.webm", info!!.url)
        assertEquals(138, info.bitrateKbps)
        assertEquals("OPUS 138K • 48kHz", info.codecLabel)
        assertEquals(YouTubeMusicClient.DEFAULT_PLAYER_USER_AGENT, info.userAgent)
        assertEquals(1_000_000L + 21_600_000L - 120_000L, info.expiresAtMs)

        val blockedJson = """
            {
              "playabilityStatus": {"status": "LOGIN_REQUIRED"},
              "streamingData": {
                "adaptiveFormats": [
                  {
                    "itag": 251,
                    "mimeType": "audio/webm; codecs=\"opus\"",
                    "url": "https://example.com/blocked.webm"
                  }
                ]
              }
            }
        """.trimIndent()
        assertNull(client.parseAudioStreamInfo(blockedJson))
    }

    @Test
    fun parseAudioStreamInfo_respectsQualityPreference() {
        val raw = """
            {
              "playabilityStatus": {"status": "OK"},
              "streamingData": {
                "expiresInSeconds": "18000",
                "adaptiveFormats": [
                  {
                    "itag": 249,
                    "mimeType": "audio/webm; codecs=\"opus\"",
                    "averageBitrate": 52000,
                    "url": "https://example.com/saver.webm"
                  },
                  {
                    "itag": 140,
                    "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"",
                    "averageBitrate": 128000,
                    "url": "https://example.com/high.m4a"
                  },
                  {
                    "itag": 251,
                    "mimeType": "audio/webm; codecs=\"opus\"",
                    "averageBitrate": 158000,
                    "url": "https://example.com/best.webm"
                  }
                ]
              }
            }
        """.trimIndent()

        assertEquals(
            "https://example.com/best.webm",
            client.parseAudioStreamInfo(raw, preferredQuality = AudioQuality.BEST)?.url
        )
        assertEquals(
            "https://example.com/high.m4a",
            client.parseAudioStreamInfo(raw, preferredQuality = AudioQuality.HIGH)?.url
        )
        assertEquals(
            "https://example.com/saver.webm",
            client.parseAudioStreamInfo(raw, preferredQuality = AudioQuality.DATA_SAVER)?.url
        )
    }

    @Test
    fun parseSearchSuggestions_deduplicatesAndHandlesNulls() {
        val raw = """
            {
              "contents": [{
                "searchSuggestionsSectionRenderer": {
                  "contents": [
                    {
                      "searchSuggestionRenderer": {
                        "navigationEndpoint": {
                          "searchEndpoint": {"query": "lofi beats"}
                        }
                      }
                    },
                    {
                      "searchSuggestionRenderer": {
                        "suggestion": {"runs": [{"text": "LoFi "}, {"text": "Beats"}]}
                      }
                    },
                    {
                      "searchSuggestionRenderer": {
                        "suggestion": {"runs": [{"text": "city pop"}]}
                      }
                    }
                  ]
                }
              }]
            }
        """.trimIndent()
        assertEquals(listOf("lofi beats", "city pop"), client.parseSearchSuggestions(raw))
        assertTrue(client.parseSearchSuggestions("""{"contents": null}""").isEmpty())
    }

    @Test
    fun isAllowedOfficialAudio_blocksMvCoverLyricsKaraokeAndAllowsOfficialInstrumental() {
        // Must ALLOW genuine official studio tracks & official instrumentals
        assertTrue(client.isAllowedOfficialAudio("Midnight Rain", "Artist Name"))
        assertTrue(client.isAllowedOfficialAudio("Midnight Rain (Instrumental)", "Artist Name"))
        assertTrue(client.isAllowedOfficialAudio("Midnight Rain - Official Instrumental", "Artist Name"))
        assertTrue(client.isAllowedOfficialAudio("Cover Me", "Artist Name"))

        // Must BLOCK MV, lyrics, karaoke, covers, edits, live, reactions, podcasts
        assertFalse(client.isAllowedOfficialAudio("Song (Official Music Video)", "Artist"))
        assertFalse(client.isAllowedOfficialAudio("Song [Official Video]", "Artist"))
        assertFalse(client.isAllowedOfficialAudio("Song (M/V)", "Artist"))
        assertFalse(client.isAllowedOfficialAudio("Song (MV)", "Artist"))
        assertFalse(client.isAllowedOfficialAudio("Song (Lyric Video)", "Artist"))
        assertFalse(client.isAllowedOfficialAudio("Song (Lyrics)", "Artist"))
        assertFalse(client.isAllowedOfficialAudio("Song Karaoke", "Artist"))
        assertFalse(client.isAllowedOfficialAudio("Song (Sing Along)", "Artist"))
        assertFalse(client.isAllowedOfficialAudio("Song (Piano Cover)", "Artist"))
        assertFalse(client.isAllowedOfficialAudio("Song (Cover)", "Artist"))
        assertFalse(client.isAllowedOfficialAudio("Song Cover by Someone", "Artist"))
        assertFalse(client.isAllowedOfficialAudio("Song (Slowed + Reverb)", "Artist"))
        assertFalse(client.isAllowedOfficialAudio("Song Nightcore", "Artist"))
        assertFalse(client.isAllowedOfficialAudio("Song 8D Audio", "Artist"))
        assertFalse(client.isAllowedOfficialAudio("Song (Live at Tokyo Dome)", "Artist"))
        assertFalse(client.isAllowedOfficialAudio("Song Fancam", "Artist"))
        assertFalse(client.isAllowedOfficialAudio("Song Reaction Video", "Artist"))
        assertFalse(client.isAllowedOfficialAudio("Full Podcast Episode 12", "Host"))

        // Must BLOCK karaoke / cover / lyric aggregator channels even with clean title
        assertFalse(client.isAllowedOfficialAudio("Clean Title", "Sing King Karaoke"))
        assertFalse(client.isAllowedOfficialAudio("Clean Title", "Acoustic Cover Channel"))
        assertFalse(client.isAllowedOfficialAudio("Clean Title", "Top Lyrics Channel"))
        assertFalse(client.isAllowedOfficialAudio("Clean Title", "Party Tyme"))

        // Must reject non-HTTPS artwork & vertical 9:16 thumbnails
        val httpThumb = Json.parseToJsonElement(
            """[{"url":"http://insecure.example/a.jpg","width":120,"height":120}]"""
        ).jsonArray
        assertNull(client.extractSquareArtworkUrl(httpThumb))

        val verticalThumb = Json.parseToJsonElement(
            """[{"url":"https://lh3.googleusercontent.com/v=s120","width":120,"height":220}]"""
        ).jsonArray
        assertNull(client.extractSquareArtworkUrl(verticalThumb))
    }

    @Test
    fun parseMethods_handleJsonNullAndMalformedInputSafely() {
        assertTrue(client.parseSearchShelfTracks("""{"contents": null}""").isEmpty())
        assertTrue(client.parseHomeQuickPicks("""not-json""").isEmpty())
        assertTrue(client.parseUpNextRadioTracks("""{"contents": {"singleColumnMusicWatchNextResultsRenderer": null}}""", "x").isEmpty())
        assertNull(client.parseLyricsBrowseId("""{"contents": null}"""))
        assertNull(client.parseLyricsText("""{"contents": null}"""))
        assertNull(client.parseAudioStreamInfo("""{"playabilityStatus": null, "streamingData": null}"""))
    }

    @Test
    fun extractSquareArtworkUrl_doesNotMutateNonParameterPathSegments() {
        val thumbs = Json.parseToJsonElement(
            """[{"url":"https://lh3.googleusercontent.com/w99-h99-path/img=w120-h120-l90-rj","width":120,"height":120}]"""
        ).jsonArray
        assertEquals(
            "https://lh3.googleusercontent.com/w99-h99-path/img=w544-h544-l90-rj",
            client.extractSquareArtworkUrl(thumbs)
        )
    }

    @Test
    fun parseDurationToMs_handlesMmSsHhMmSsAndInvalid() {
        assertEquals(222_000L, client.parseDurationToMs("3:42"))
        assertEquals(3_725_000L, client.parseDurationToMs("1:02:05"))
        assertEquals(0L, client.parseDurationToMs("invalid"))
        assertEquals(0L, client.parseDurationToMs("1:-2"))
    }

    @Test
    fun parseAudioStreamInfo_supportsNumericExpiresInSeconds() {
        val raw = """
            {
              "playabilityStatus": {"status": "OK"},
              "streamingData": {
                "expiresInSeconds": 3600,
                "adaptiveFormats": [
                  {
                    "itag": 251,
                    "mimeType": "audio/webm; codecs=\"opus\"",
                    "bitrate": 140000,
                    "audioSampleRate": "48000",
                    "url": "https://rr1---sn.googlevideo.com/videoplayback?itag=251"
                  }
                ]
              }
            }
        """.trimIndent()
        val parsed = client.parseAudioStreamInfo(rawJson = raw, nowMs = 1_000_000L)
        assertNotNull(parsed)
        assertEquals(1_000_000L + 3_600_000L - 120_000L, parsed!!.expiresAtMs)
    }

    @Test
    fun originForBaseUrl_andParseAudioStreamInfo_preserveMatchingWebOrigin() {
        assertEquals(
            "https://music.youtube.com",
            client.originForBaseUrl("https://music.youtube.com/youtubei/v1")
        )
        assertEquals(
            "https://www.youtube.com",
            client.originForBaseUrl("https://www.youtube.com/youtubei/v1")
        )
        val raw = """
            {
              "playabilityStatus": {"status": "OK"},
              "streamingData": {
                "expiresInSeconds": "3600",
                "adaptiveFormats": [
                  {
                    "itag": 251,
                    "mimeType": "audio/webm; codecs=\"opus\"",
                    "bitrate": 140000,
                    "url": "https://rr1---sn.googlevideo.com/videoplayback?itag=251"
                  }
                ]
              }
            }
        """.trimIndent()
        val parsed = client.parseAudioStreamInfo(
            rawJson = raw,
            clientName = "WEB_REMIX",
            webOrigin = "https://music.youtube.com"
        )
        assertNotNull(parsed)
        assertEquals("https://music.youtube.com", parsed!!.webOrigin)
    }

    private fun responsiveItemJson(
        videoId: String,
        videoType: String,
        title: String,
        metaRuns: String,
        thumbUrl: String,
        width: Int,
        height: Int,
        explicit: Boolean = false
    ): String {
        val badge = if (explicit) {
            """[{"musicInlineBadgeRenderer":{"icon":{"iconType":"MUSIC_EXPLICIT_BADGE"}}}]"""
        } else {
            "[]"
        }
        return """
            {
              "musicResponsiveListItemRenderer": {
                "overlay": {
                  "musicItemThumbnailOverlayRenderer": {
                    "content": {
                      "musicPlayButtonRenderer": {
                        "playNavigationEndpoint": {
                          "watchEndpoint": {
                            "videoId": "$videoId",
                            "watchEndpointMusicSupportedConfigs": {
                              "watchEndpointMusicConfig": {"musicVideoType": "$videoType"}
                            }
                          }
                        }
                      }
                    }
                  }
                },
                "flexColumns": [
                  {
                    "musicResponsiveListItemFlexColumnRenderer": {
                      "text": {"runs": [{"text": "$title"}]}
                    }
                  },
                  {
                    "musicResponsiveListItemFlexColumnRenderer": {
                      "text": {"runs": $metaRuns}
                    }
                  }
                ],
                "badges": $badge,
                "thumbnail": {
                  "musicThumbnailRenderer": {
                    "thumbnail": {
                      "thumbnails": [{"url": "$thumbUrl", "width": $width, "height": $height}]
                    }
                  }
                }
              }
            }
        """.trimIndent()
    }
}
