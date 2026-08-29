package com.taichioikawa.ytdropperandroid.util

import java.util.Locale

/** 秒を mm:ss / h:mm:ss に整形する */
fun formatDuration(seconds: Int): String {
    if (seconds <= 0) return "--:--"
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val secs = seconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, secs)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, secs)
    }
}

/** KB 単位の値を KB / MB / GB に整形する (yt-dropper の formatFileSize と同じ挙動) */
fun formatFileSizeKb(kb: Double?): String {
    if (kb == null || kb <= 0.0) return "N/A"
    return when {
        kb < 1024 -> String.format(Locale.US, "%.2f KB", kb)
        kb < 1024.0 * 1024.0 -> String.format(Locale.US, "%.2f MB", kb / 1024.0)
        else -> String.format(Locale.US, "%.2f GB", kb / (1024.0 * 1024.0))
    }
}

fun formatFileSizeBytes(bytes: Long?): String =
    formatFileSizeKb(bytes?.takeIf { it > 0 }?.let { it / 1024.0 })
