package com.viby.music.data.offline

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.viby.music.data.model.Track
import com.viby.music.data.repository.MusicRepository
import com.viby.music.ui.util.formatDurationMs
import com.viby.music.ui.util.formatSampleRateLabel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.util.Locale

data class LocalImportResult(
    val importedCount: Int,
    val failedCount: Int
)

object LocalAudioImporter {

    const val LOCAL_ID_PREFIX = "local_"

    fun isLocalTrackId(videoId: String): Boolean = videoId.startsWith(LOCAL_ID_PREFIX)

    suspend fun importUris(
        context: Context,
        uris: List<Uri>,
        repository: MusicRepository
    ): LocalImportResult = withContext(Dispatchers.IO) {
        var imported = 0
        var failed = 0

        for (uri in uris) {
            try {
                // Keep persistent read access across app restarts
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }

                val (displayName, reportedSize) = queryDisplayNameAndSize(context, uri)
                val mimeType = context.contentResolver.getType(uri).orEmpty().ifBlank { "audio/*" }
                val fileSize = if (reportedSize > 0L) {
                    reportedSize
                } else {
                    runCatching {
                        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                            afd.length.coerceAtLeast(0L)
                        } ?: 0L
                    }.getOrDefault(0L)
                }

                val retriever = MediaMetadataRetriever()
                var title = ""
                var artist = ""
                var album = ""
                var durationMs = 0L
                var bitrateBps = 0
                var sampleRateHz = 0

                try {
                    retriever.setDataSource(context, uri)
                    title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty().trim()
                    artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty().trim()
                    album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty().trim()
                    durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                    bitrateBps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                        ?.toIntOrNull()?.coerceAtLeast(0) ?: 0
                    sampleRateHz = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)
                        ?.toIntOrNull()?.coerceAtLeast(0) ?: 0
                } finally {
                    runCatching { retriever.release() }
                }

                val cleanName = displayName.substringBeforeLast('.').ifBlank { "Local Audio" }
                val finalTitle = title.ifBlank { cleanName }.take(200)
                val finalArtist = artist.ifBlank { "Local File" }.take(200)
                val finalAlbum = album.take(200)
                val bitrateKbps = (bitrateBps / 1000).coerceAtLeast(0)
                val codecLabel = buildLocalCodecLabel(displayName, mimeType, bitrateKbps, sampleRateHz)
                val id = LOCAL_ID_PREFIX + sha256Short(uri.toString())

                val track = Track(
                    videoId = id,
                    title = finalTitle,
                    artist = finalArtist,
                    album = finalAlbum,
                    durationText = if (durationMs > 0L) formatDurationMs(durationMs) else "0:00",
                    durationMs = durationMs,
                    thumbnailUrl = "",
                    isExplicit = false
                )

                repository.saveOfflineTrack(
                    track = track,
                    filePath = uri.toString(),
                    mimeType = mimeType,
                    bitrateKbps = bitrateKbps,
                    codecLabel = codecLabel,
                    fileSizeBytes = fileSize
                )
                imported += 1
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                failed += 1
            }
        }

        LocalImportResult(importedCount = imported, failedCount = failed)
    }

    internal fun buildLocalCodecLabel(
        displayName: String,
        mimeType: String,
        bitrateKbps: Int,
        sampleRateHz: Int
    ): String {
        val ext = displayName.substringAfterLast('.', "").uppercase(Locale.ROOT)
        val format = when {
            mimeType.contains("flac", ignoreCase = true) || ext == "FLAC" -> "FLAC"
            mimeType.contains("wav", ignoreCase = true) || ext == "WAV" -> "WAV"
            mimeType.contains("opus", ignoreCase = true) || ext == "OPUS" -> "OPUS"
            mimeType.contains("mp4", ignoreCase = true) || ext == "M4A" || ext == "ALAC" -> ext.ifBlank { "M4A" }
            mimeType.contains("mpeg", ignoreCase = true) || ext == "MP3" -> "MP3"
            mimeType.contains("ogg", ignoreCase = true) || ext == "OGG" -> "OGG"
            else -> ext.ifBlank { "LOCAL" }
        }
        val bitratePart = if (bitrateKbps > 0) " ${bitrateKbps}K" else ""
        val rateLabel = formatSampleRateLabel(sampleRateHz)
        val ratePart = if (rateLabel.isNotEmpty()) " • $rateLabel" else ""
        return "$format$bitratePart$ratePart"
    }

    private fun queryDisplayNameAndSize(context: Context, uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment?.substringAfterLast('/').orEmpty()
        var size = 0L
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        name = cursor.getString(nameIdx).orEmpty()
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        size = cursor.getLong(sizeIdx)
                    }
                }
            }
        }
        return name to size
    }

    private fun sha256Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(Locale.ROOT, it) }.take(12)
    }
}
