package com.viby.music.ui.util

import java.util.Locale

fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    return when {
        mb >= 1.0 -> String.format(Locale.ROOT, "%.1f MB", mb)
        kb >= 1.0 -> String.format(Locale.ROOT, "%.0f KB", kb)
        else -> "$bytes B"
    }
}

fun formatDurationMs(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
    }
}

fun formatRemainingSeconds(totalSeconds: Int): String {
    val clamped = totalSeconds.coerceAtLeast(0)
    val mins = clamped / 60
    val secs = clamped % 60
    return String.format(Locale.ROOT, "%d:%02d", mins, secs)
}

fun formatEstimatedHoursMinutes(ms: Long): String {
    val totalMinutes = (ms / 60_000L).coerceAtLeast(0L)
    val hours = totalMinutes / 60L
    val mins = totalMinutes % 60L
    return if (hours > 0L) "${hours}h ${mins}m" else "${mins}m"
}

fun formatSampleRateLabel(sampleRateHz: Int): String = when {
    sampleRateHz == 44100 -> "44.1kHz"
    sampleRateHz == 48000 -> "48kHz"
    sampleRateHz == 88200 -> "88.2kHz"
    sampleRateHz == 96000 -> "96kHz"
    sampleRateHz == 176400 -> "176.4kHz"
    sampleRateHz == 192000 -> "192kHz"
    sampleRateHz > 0 -> "${sampleRateHz / 1000}kHz"
    else -> ""
}

fun formatDbfs(db: Float): String {
    if (db <= -90f) return "-∞ dB"
    return String.format(Locale.ROOT, "%.1f dB", db)
}
