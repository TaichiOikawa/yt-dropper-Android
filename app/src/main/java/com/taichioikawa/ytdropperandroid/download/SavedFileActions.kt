package com.taichioikawa.ytdropperandroid.download

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.taichioikawa.ytdropperandroid.data.db.DownloadJob
import java.io.File

/** 保存済みファイルを開く / 共有するためのヘルパー */
object SavedFileActions {

    fun resolveUri(context: Context, job: DownloadJob): Uri? {
        val raw = job.savedUri?.takeIf { it.isNotBlank() } ?: return null
        val uri = Uri.parse(raw)
        if (uri.scheme != "file") return uri

        val path = uri.path ?: return null
        val file = File(path)
        if (!file.exists()) return null
        return runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull()
    }

    /** 端末の既定アプリでファイルを開く。開けた場合に true。 */
    fun open(context: Context, job: DownloadJob): Boolean {
        val uri = resolveUri(context, job) ?: return false
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, job.format.mimeType)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    fun share(context: Context, job: DownloadJob): Boolean {
        val uri = resolveUri(context, job) ?: return false
        val intent = Intent(Intent.ACTION_SEND)
            .setType(job.format.mimeType)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val chooser = Intent.createChooser(intent, job.fileName ?: job.title)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(chooser) }.isSuccess
    }
}
