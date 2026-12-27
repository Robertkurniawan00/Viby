package com.viby.music.data.offline

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URI

/**
 * Safely imports user-selected images (playlist cover art & profile photo) into app-internal
 * storage (`filesDir/images/`) with bounded size reading, EXIF orientation fix, downscaling,
 * atomic file writes, and canonical path containment checks.
 */
object ImageStorageManager {

    private const val IMAGES_DIR_NAME = "images"
    private const val MAX_INPUT_BYTES = 10 * 1024 * 1024 // 10 MB safety limit
    private const val PLAYLIST_COVER_MAX_PX = 1024
    private const val PROFILE_PHOTO_MAX_PX = 512
    private const val JPEG_QUALITY = 88

    private fun imagesDir(context: Context): File =
        File(context.filesDir, IMAGES_DIR_NAME).apply { mkdirs() }

    suspend fun savePlaylistCover(
        context: Context,
        playlistId: Long,
        sourceUri: Uri
    ): Result<String> = saveResizedImage(
        context = context,
        sourceUri = sourceUri,
        fileNamePrefix = "cover_${playlistId.coerceAtLeast(0L)}",
        maxDimPx = PLAYLIST_COVER_MAX_PX,
        centerCropSquare = true
    )

    suspend fun saveProfilePhoto(
        context: Context,
        sourceUri: Uri
    ): Result<String> = saveResizedImage(
        context = context,
        sourceUri = sourceUri,
        fileNamePrefix = "profile",
        maxDimPx = PROFILE_PHOTO_MAX_PX,
        centerCropSquare = true
    )

    suspend fun deleteStoredImage(context: Context, storedUriOrPath: String?) = withContext(Dispatchers.IO) {
        if (storedUriOrPath.isNullOrBlank()) return@withContext
        val dir = imagesDir(context)
        val rootPath = runCatching { dir.canonicalPath + File.separator }.getOrNull() ?: return@withContext

        val file = runCatching {
            if (storedUriOrPath.startsWith("file://", ignoreCase = true)) {
                File(URI(storedUriOrPath))
            } else if (!storedUriOrPath.contains("://")) {
                File(storedUriOrPath)
            } else {
                return@withContext
            }
        }.getOrNull() ?: return@withContext

        runCatching {
            if (file.exists() && file.canonicalPath.startsWith(rootPath)) {
                file.delete()
            }
        }
    }

    private suspend fun saveResizedImage(
        context: Context,
        sourceUri: Uri,
        fileNamePrefix: String,
        maxDimPx: Int,
        centerCropSquare: Boolean
    ): Result<String> = withContext(Dispatchers.IO) {
        val dir = imagesDir(context)
        val rootPath = dir.canonicalPath + File.separator
        val stamp = System.currentTimeMillis()
        val tempRawFile = File(dir, "${fileNamePrefix}_${stamp}.raw.part")
        val tempOutFile = File(dir, "${fileNamePrefix}_${stamp}.jpg.part")
        val targetFile = File(dir, "${fileNamePrefix}_${stamp}.jpg")

        if (!tempRawFile.canonicalPath.startsWith(rootPath) ||
            !tempOutFile.canonicalPath.startsWith(rootPath) ||
            !targetFile.canonicalPath.startsWith(rootPath)
        ) {
            return@withContext Result.failure(IOException("Invalid image destination path"))
        }

        try {
            // 1. Copy stream to temp file with strict 10 MB bound
            var totalBytes = 0
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(tempRawFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        totalBytes += read
                        if (totalBytes > MAX_INPUT_BYTES) {
                            throw IOException("Selected image exceeds 10 MB limit")
                        }
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            } ?: throw IOException("Unable to read selected image")

            if (totalBytes <= 0) {
                throw IOException("Selected image is empty")
            }

            // 2. Validate dimensions before full decode (prevents OOM on huge photos)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(tempRawFile.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                throw IOException("Unsupported or corrupted image file")
            }

            val sampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDimPx)
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeFile(tempRawFile.absolutePath, decodeOpts)
                ?: throw IOException("Unable to decode selected image")

            // 3. Fix EXIF orientation
            val orientationDegrees = readExifRotationDegrees(tempRawFile.absolutePath)
            val oriented = if (orientationDegrees != 0f) {
                val matrix = Matrix().apply { postRotate(orientationDegrees) }
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }

            // 4. Optional square center-crop + crisp resize to maxDimPx
            val finalBitmap = if (centerCropSquare) {
                val side = minOf(oriented.width, oriented.height)
                val x = (oriented.width - side) / 2
                val y = (oriented.height - side) / 2
                val cropped = Bitmap.createBitmap(oriented, x, y, side, side).also {
                    if (it !== oriented) oriented.recycle()
                }
                if (cropped.width > maxDimPx) {
                    Bitmap.createScaledBitmap(cropped, maxDimPx, maxDimPx, true).also {
                        if (it !== cropped) cropped.recycle()
                    }
                } else {
                    cropped
                }
            } else {
                oriented
            }

            // 5. Write compressed JPEG atomically
            try {
                FileOutputStream(tempOutFile).use { out ->
                    val ok = finalBitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                    out.flush()
                    if (!ok) throw IOException("Failed to encode image")
                }
            } finally {
                finalBitmap.recycle()
            }

            if (targetFile.exists()) targetFile.delete()
            if (!tempOutFile.renameTo(targetFile)) {
                tempOutFile.copyTo(targetFile, overwrite = true)
                tempOutFile.delete()
            }

            Result.success(targetFile.toURI().toString())
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            targetFile.takeIf { it.exists() }?.delete()
            Result.failure(e)
        } finally {
            tempRawFile.takeIf { it.exists() }?.delete()
            tempOutFile.takeIf { it.exists() }?.delete()
        }
    }

    private fun readExifRotationDegrees(path: String): Float = runCatching {
        val exif = ExifInterface(path)
        when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
    }.getOrDefault(0f)

    internal fun computeInSampleSize(rawWidth: Int, rawHeight: Int, maxDim: Int): Int {
        if (rawWidth <= 0 || rawHeight <= 0 || maxDim <= 0) return 1
        var inSampleSize = 1
        val largest = maxOf(rawWidth, rawHeight)
        while ((largest / inSampleSize) > maxDim * 2) {
            inSampleSize *= 2
        }
        return inSampleSize.coerceAtLeast(1)
    }
}
