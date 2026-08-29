package com.taichioikawa.ytdropperandroid.update

/** GitHub Releases から取得したアプリの最新リリース */
data class AppRelease(
    val tagName: String,
    val versionName: String,
    val releaseNotes: String,
    val apkUrl: String,
    val apkSizeBytes: Long,
    val htmlUrl: String,
)

/**
 * `v1.2.3` のようなバージョン文字列を数値ごとに比較する。
 * a > b なら正、a < b なら負、同じなら 0。
 */
fun compareVersions(a: String, b: String): Int {
    val left = normalizeVersion(a)
    val right = normalizeVersion(b)
    val size = maxOf(left.size, right.size)
    for (index in 0 until size) {
        val leftPart = left.getOrElse(index) { 0 }
        val rightPart = right.getOrElse(index) { 0 }
        if (leftPart != rightPart) return leftPart.compareTo(rightPart)
    }
    return 0
}

private fun normalizeVersion(value: String): List<Int> =
    value.trim()
        .removePrefix("v")
        .removePrefix("V")
        .substringBefore('-')
        .split('.')
        .mapNotNull { part ->
            val digits = part.takeWhile { it.isDigit() }
            digits.toIntOrNull()
        }

/** 現在のバージョンより新しければ true */
fun AppRelease.isNewerThan(currentVersionName: String): Boolean =
    compareVersions(versionName, currentVersionName) > 0
