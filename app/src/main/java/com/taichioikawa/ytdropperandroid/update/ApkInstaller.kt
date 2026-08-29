package com.taichioikawa.ytdropperandroid.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** リリース APK のダウンロードと、インストーラーの起動を担当する */
class ApkInstaller(private val context: Context) {

    private val updateDir: File
        get() = File(context.cacheDir, "updates").apply { mkdirs() }

    /** 提供元不明のアプリのインストールが許可されているか */
    fun canInstallPackages(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }

    /** 許可されていない場合に設定画面へ誘導する */
    fun requestInstallPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
            .setData(Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    /**
     * APK をダウンロードする。[onProgress] には 0.0 - 100.0 が渡る。
     */
    suspend fun download(
        release: AppRelease,
        onProgress: (Float) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            clearOldApks()
            val target = File(updateDir, "yt-dropper-android-${release.versionName}.apk")
            if (target.exists()) target.delete()

            val connection = (URL(release.apkUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("User-Agent", "yt-dropper-Android")
            }

            try {
                val code = connection.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("APK のダウンロードに失敗しました (HTTP $code)")
                }
                val total = connection.contentLength.toLong()
                    .takeIf { it > 0 } ?: release.apkSizeBytes

                connection.inputStream.use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var downloaded = 0L
                        var lastReported = 0f
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (total > 0) {
                                val percent = downloaded * 100f / total
                                if (percent - lastReported >= 1f) {
                                    lastReported = percent
                                    onProgress(percent.coerceIn(0f, 100f))
                                }
                            }
                        }
                    }
                }
                onProgress(100f)
                target
            } finally {
                connection.disconnect()
            }
        }.onFailure { Log.e(TAG, "failed to download apk", it) }
    }

    /** システムのインストーラーを開く */
    fun install(apk: File): Boolean {
        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        }.getOrNull() ?: return false

        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    private fun clearOldApks() {
        updateDir.listFiles()?.forEach { file ->
            if (file.isFile && file.extension.equals("apk", ignoreCase = true)) {
                file.delete()
            }
        }
    }

    companion object {
        private const val TAG = "ApkInstaller"
        private const val TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 60_000
    }
}
