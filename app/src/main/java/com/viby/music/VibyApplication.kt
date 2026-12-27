package com.viby.music

import android.app.Application
import com.viby.music.data.local.VibyDatabase
import com.viby.music.data.local.VibyPreferences
import com.viby.music.data.offline.OfflineDownloadManager
import com.viby.music.data.remote.YouTubeMusicClient
import com.viby.music.data.remote.potoken.BotGuardPoTokenMinter
import com.viby.music.data.remote.potoken.PoTokenService
import com.viby.music.data.repository.MusicRepository
import com.viby.music.player.VibyAudioProcessor
import com.viby.music.player.PlayerController
import java.util.Collections

class VibyApplication : Application() {

    lateinit var preferences: VibyPreferences
        private set

    lateinit var repository: MusicRepository
        private set

    lateinit var downloadManager: OfflineDownloadManager
        private set

    lateinit var audioProcessor: VibyAudioProcessor
        private set

    @Volatile
    private var lastStreamUserAgent: String = YouTubeMusicClient.DEFAULT_PLAYER_USER_AGENT

    private val streamUserAgents: MutableMap<String, String> = Collections.synchronizedMap(
        object : LinkedHashMap<String, String>(32, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean {
                return size > MAX_CACHED_USER_AGENTS
            }
        }
    )

    fun registerStreamUserAgent(uri: String, userAgent: String) {
        if (userAgent.isBlank()) return
        lastStreamUserAgent = userAgent
        if (uri.isNotBlank()) {
            streamUserAgents[uri] = userAgent
        }
    }

    fun resolveStreamUserAgent(uri: String?): String {
        if (!uri.isNullOrBlank()) {
            streamUserAgents[uri]?.let { return it }
        }
        return lastStreamUserAgent
    }

    lateinit var playerController: PlayerController
        private set

    companion object {
        private const val MAX_CACHED_USER_AGENTS = 64
    }

    override fun onCreate() {
        super.onCreate()
        preferences = VibyPreferences(this)
        val initialSettings = preferences.settings.value
        audioProcessor = VibyAudioProcessor().apply {
            crossfeedEnabled = initialSettings.crossfeedEnabled
            softLimiterEnabled = initialSettings.softLimiterEnabled
        }
        val database = VibyDatabase.getInstance(this)
        val client = YouTubeMusicClient()
        val poTokenMinter = BotGuardPoTokenMinter(
            context = this,
            httpClient = client.httpClient
        )
        val poTokenService = PoTokenService(
            minter = poTokenMinter,
            visitorDataProvider = { client.ensureVisitorData() }
        )
        client.poTokenService = poTokenService
        repository = MusicRepository(client, database.vibyDao())
        downloadManager = OfflineDownloadManager(
            context = this,
            repository = repository,
            qualityProvider = { preferences.settings.value.audioQuality },
            wifiOnlyProvider = { preferences.settings.value.wifiOnlyDownloads }
        )
        playerController = PlayerController(this, repository, preferences)
    }
}
