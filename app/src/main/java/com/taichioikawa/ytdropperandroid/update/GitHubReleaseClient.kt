package com.taichioikawa.ytdropperandroid.update

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * GitHub Releases API からアプリの最新リリースを取得する。
 * 追加の HTTP ライブラリを持ち込まないよう HttpURLConnection を使う。
 */
class GitHubReleaseClient(private val repository: String) {

    suspend fun fetchLatestRelease(): Result<AppRelease?> = withContext(Dispatchers.IO) {
        runCatching {
            val url = URL("https://api.github.com/repos/$repository/releases/latest")
            val connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                setRequestProperty("User-Agent", "yt-dropper-android")
            }

            try {
                val code = connection.responseCode
                if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                    // リリースがまだ 1 つも無い場合
                    return@runCatching null
                }
                if (code !in 200..299) {
                    throw IllegalStateException("GitHub API がエラーを返しました (HTTP $code)")
                }
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                parseRelease(body)
            } finally {
                connection.disconnect()
            }
        }.onFailure { Log.w(TAG, "failed to fetch latest release", it) }
    }

    private fun parseRelease(body: String): AppRelease? {
        val json = JSONObject(body)
        if (json.optBoolean("draft", false)) return null

        val tagName = json.optString("tag_name").takeIf { it.isNotBlank() } ?: return null
        val assets = json.optJSONArray("assets")
        var apkUrl: String? = null
        var apkSize = 0L

        if (assets != null) {
            for (index in 0 until assets.length()) {
                val asset = assets.optJSONObject(index) ?: continue
                val name = asset.optString("name")
                if (name.endsWith(".apk", ignoreCase = true)) {
                    apkUrl = asset.optString("browser_download_url").takeIf { it.isNotBlank() }
                    apkSize = asset.optLong("size", 0L)
                    break
                }
            }
        }

        val downloadUrl = apkUrl ?: return null

        return AppRelease(
            tagName = tagName,
            versionName = tagName.removePrefix("v").removePrefix("V"),
            releaseNotes = json.optString("body").trim(),
            apkUrl = downloadUrl,
            apkSizeBytes = apkSize,
            htmlUrl = json.optString("html_url"),
        )
    }

    companion object {
        private const val TAG = "GitHubReleaseClient"
        private const val TIMEOUT_MS = 15_000
    }
}
