package com.viby.music.data.offline

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import com.viby.music.data.model.AudioQuality
import com.viby.music.data.model.DownloadProgress
import com.viby.music.data.model.OfflineRepairReport
import com.viby.music.data.model.Track
import com.viby.music.data.repository.MusicRepository
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.contentLength
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

sealed class DownloadStartResult {
    data object Started : DownloadStartResult()
    data object AlreadyDownloaded : DownloadStartResult()
    data object AlreadyInProgress : DownloadStartResult()
    data object BlockedByWifiOnly : DownloadStartResult()
    data object InvalidTrack : DownloadStartResult()
}

class OfflineDownloadManager(
    private val context: Context,
    private val repository: MusicRepository,
    private val qualityProvider: () -> AudioQuality,
    private val wifiOnlyProvider: () -> Boolean
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()

    private val httpClient = HttpClient(OkHttp) {
        engine {
            config {
                connectTimeout(20, TimeUnit.SECONDS)
                readTimeout(60, TimeUnit.SECONDS)
            }
        }
    }

    private val offlineDir: File by lazy {
        File(context.filesDir, "offline").apply { mkdirs() }
    }

    private val _progressMap = MutableStateFlow<Map<String, DownloadProgress>>(emptyMap())
    val progressMap: StateFlow<Map<String, DownloadProgress>> = _progressMap.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val events: SharedFlow<String> = _events.asSharedFlow()

    fun enqueueDownload(track: Track): DownloadStartResult {
        if (LocalAudioImporter.isLocalTrackId(track.videoId)) {
            _events.tryEmit("\"${track.title}\" is already a local file")
            return DownloadStartResult.AlreadyDownloaded
        }
        if (activeJobs.containsKey(track.videoId)) {
            return DownloadStartResult.AlreadyInProgress
        }
        if (wifiOnlyProvider() && !isOnUnmeteredNetwork()) {
            return DownloadStartResult.BlockedByWifiOnly
        }
        val safeId = sanitizeId(track.videoId)
        if (safeId.isBlank()) {
            _events.tryEmit("Invalid track ID for \"${track.title}\"")
            return DownloadStartResult.InvalidTrack
        }

        val job = scope.launch(start = CoroutineStart.LAZY) {
            if (repository.hasValidOfflineFile(track.videoId)) {
                _events.tryEmit("\"${track.title}\" is already saved offline")
                return@launch
            }

            _progressMap.update { it + (track.videoId to DownloadProgress(track.videoId, track.title)) }
            val tempFile = File(offlineDir, "$safeId.part")
            var targetFile: File? = null

            try {
                var completedStream: com.viby.music.data.model.AudioStreamInfo? = null
                var lastDownloadError: IOException? = null

                for (attempt in 0 until MAX_DOWNLOAD_CLIENT_RETRIES) {
                    val stream = repository.resolveAudioStream(
                        videoId = track.videoId,
                        forceRefresh = true,
                        preferredQuality = qualityProvider()
                    ) ?: throw IOException("Audio stream unavailable")

                    if (!stream.url.startsWith("https://", ignoreCase = true)) {
                        throw IOException("Insecure stream URL blocked")
                    }

                    val extension = when {
                        stream.mimeType.contains("webm", ignoreCase = true) -> "webm"
                        stream.mimeType.contains("mp4", ignoreCase = true) -> "m4a"
                        else -> "audio"
                    }

                    val offlineRoot = offlineDir.canonicalPath + File.separator
                    targetFile = File(offlineDir, "$safeId.$extension")
                    if (!targetFile.canonicalPath.startsWith(offlineRoot) ||
                        !tempFile.canonicalPath.startsWith(offlineRoot)
                    ) {
                        throw IOException("Invalid target path")
                    }
                    if (tempFile.exists()) tempFile.delete()

                    var bytesWritten = 0L
                    var rejectedHttpCode: Int? = null
                    httpClient.prepareGet(stream.url) {
                        if (stream.userAgent.isNotBlank()) {
                            header("User-Agent", stream.userAgent)
                        }
                        if (stream.webOrigin.isNotBlank()) {
                            header("Origin", stream.webOrigin)
                            header("Referer", "${stream.webOrigin}/")
                        }
                        // Force ranged GET so googlevideo serves at full speed instead of ~16 KB/s pure-GET throttle
                        header("Range", "bytes=0-")
                    }.execute { response ->
                        if (!response.status.isSuccess()) {
                            rejectedHttpCode = response.status.value
                            return@execute
                        }
                        val totalBytes = response.contentLength() ?: -1L
                        if (totalBytes > MAX_DOWNLOAD_BYTES) {
                            throw IOException("Audio file exceeds 100 MB safety limit")
                        }
                        _progressMap.update {
                            it + (track.videoId to DownloadProgress(track.videoId, track.title, 0L, totalBytes))
                        }

                        val channel = response.bodyAsChannel()
                        val buffer = ByteArray(16 * 1024)
                        var lastReportedMs = 0L

                        FileOutputStream(tempFile).use { out ->
                            while (!channel.isClosedForRead) {
                                val read = channel.readAvailable(buffer, 0, buffer.size)
                                if (read <= 0) break
                                bytesWritten += read
                                if (bytesWritten > MAX_DOWNLOAD_BYTES) {
                                    throw IOException("Audio file exceeds 100 MB safety limit")
                                }
                                out.write(buffer, 0, read)

                                val now = System.currentTimeMillis()
                                if (now - lastReportedMs >= 150L) {
                                    lastReportedMs = now
                                    _progressMap.update {
                                        it + (track.videoId to DownloadProgress(track.videoId, track.title, bytesWritten, totalBytes))
                                    }
                                }
                            }
                            out.flush()
                        }
                    }

                    val code = rejectedHttpCode
                    if (code != null) {
                        repository.reportStreamFailure(track.videoId, stream.clientName, code)
                        lastDownloadError = IOException("HTTP $code")
                        if (code in setOf(401, 403, 404, 410) && attempt + 1 < MAX_DOWNLOAD_CLIENT_RETRIES) {
                            continue
                        }
                        throw lastDownloadError
                    }

                    if (bytesWritten <= 0L) {
                        throw IOException("Downloaded file is empty")
                    }

                    completedStream = stream
                    repository.reportStreamSuccess(stream.clientName)
                    break
                }

                val stream = completedStream ?: throw (lastDownloadError ?: IOException("Audio stream unavailable"))
                val finalTarget = targetFile ?: throw IOException("Invalid target path")

                if (finalTarget.exists()) finalTarget.delete()
                if (!tempFile.renameTo(finalTarget)) {
                    tempFile.copyTo(finalTarget, overwrite = true)
                    tempFile.delete()
                }

                repository.saveOfflineTrack(
                    track = track,
                    filePath = finalTarget.absolutePath,
                    mimeType = stream.mimeType,
                    bitrateKbps = stream.bitrateKbps,
                    codecLabel = stream.codecLabel,
                    fileSizeBytes = finalTarget.length()
                )
                _events.tryEmit("Saved \"${track.title}\" for offline listening")
            } catch (ce: CancellationException) {
                tempFile.delete()
                throw ce
            } catch (e: Exception) {
                tempFile.delete()
                targetFile?.takeIf { it.exists() }?.delete()
                _events.tryEmit("Download failed: ${e.message ?: "error"}")
            } finally {
                activeJobs.remove(track.videoId)
                _progressMap.update { it - track.videoId }
            }
        }

        val existing = activeJobs.putIfAbsent(track.videoId, job)
        if (existing != null) {
            job.cancel()
            return DownloadStartResult.AlreadyInProgress
        }
        job.start()
        return DownloadStartResult.Started
    }

    fun cancelDownload(videoId: String) {
        activeJobs.remove(videoId)?.cancel()
        _progressMap.update { it - videoId }
    }

    suspend fun removeOfflineTrack(videoId: String) {
        cancelDownload(videoId)
        val removedPath = repository.deleteOfflineTrack(videoId)
        if (removedPath != null && !removedPath.startsWith("content://", ignoreCase = true)) {
            runCatching { File(removedPath).delete() }
        }
    }

    suspend fun removeAllOfflineTracks() {
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        _progressMap.value = emptyMap()
        repository.deleteAllOfflineTracks()
        withContext(Dispatchers.IO) {
            offlineDir.listFiles()?.forEach { it.delete() }
        }
    }

    suspend fun verifyAndRepairStorage(): OfflineRepairReport = withContext(Dispatchers.IO) {
        val dbRows = repository.getAllOfflineTracksSnapshot()
        val trackedPaths = mutableSetOf<String>()
        var staleDbRows = 0

        for (row in dbRows) {
            if (row.filePath.startsWith("content://", ignoreCase = true)) {
                val readable = runCatching {
                    context.contentResolver.openAssetFileDescriptor(Uri.parse(row.filePath), "r")?.use { true } ?: false
                }.getOrDefault(false)
                if (!readable) {
                    repository.deleteOfflineTrack(row.videoId)
                    staleDbRows += 1
                }
                continue
            }

            val file = File(row.filePath)
            if (file.exists() && file.length() > 0L) {
                trackedPaths.add(file.canonicalPath)
            } else {
                repository.deleteOfflineTrack(row.videoId)
                staleDbRows += 1
            }
        }

        var orphanFiles = 0
        var reclaimed = 0L
        offlineDir.listFiles()?.forEach { file ->
            if (!file.isFile) return@forEach
            val isTracked = runCatching { trackedPaths.contains(file.canonicalPath) }.getOrDefault(false)
            val isActivePart = file.extension.equals("part", ignoreCase = true) &&
                activeJobs.keys.any { "${sanitizeId(it)}.part" == file.name }

            if (!isTracked && !isActivePart) {
                reclaimed += file.length()
                if (file.delete()) {
                    orphanFiles += 1
                }
            }
        }

        OfflineRepairReport(
            orphanFilesRemoved = orphanFiles,
            staleDbRowsRemoved = staleDbRows,
            reclaimedBytes = reclaimed
        )
    }

    private fun isOnUnmeteredNetwork(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    private fun sanitizeId(videoId: String): String =
        videoId.replace(Regex("[^A-Za-z0-9_-]"), "").take(32)

    companion object {
        private const val MAX_DOWNLOAD_BYTES = 100L * 1024L * 1024L
        private const val MAX_DOWNLOAD_CLIENT_RETRIES = 3
    }
}
