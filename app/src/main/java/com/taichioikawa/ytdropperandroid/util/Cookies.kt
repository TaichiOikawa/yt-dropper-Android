package com.taichioikawa.ytdropperandroid.util

/**
 * Netscape 形式の cookies.txt かどうかを検証する。
 * yt-dropper の `isNetscapeCookies()` と同じ判定。
 */
fun isNetscapeCookies(text: String): Boolean {
    val lines = text.split('\n')
        .filter { it.isNotBlank() && !it.startsWith("#") }

    if (lines.isEmpty()) return false

    return lines.all { line ->
        val parts = line.trimEnd('\r').split('\t')
        parts.size == 7 &&
            (parts[1] == "TRUE" || parts[1] == "FALSE") &&
            (parts[3] == "TRUE" || parts[3] == "FALSE") &&
            parts[4].all { it.isDigit() } && parts[4].isNotEmpty()
    }
}
