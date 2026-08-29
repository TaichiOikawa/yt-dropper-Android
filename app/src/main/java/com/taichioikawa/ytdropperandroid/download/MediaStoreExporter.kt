package com.taichioikawa.ytdropperandroid.download

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import com.taichioikawa.ytdropperandroid.core.model.DownloadFormat
import com.taichioikawa.ytdropperandroid.data.SaveLocation
import java.io.File
import java.io.OutputStream

/**
 * yt-dlp が書き出した一時ファイルを、端末のギャラリー / ミュージック / ダウンロードへ保存する。
 *
 * Android 10 (API 29) 以降は MediaStore に直接書き込み、
 * それ以前は公開ディレクトリへコピーしてからメディアスキャンを促す。
 */
class MediaStoreExporter(private val context: Context) {

    data class ExportResult(
        val uri: Uri?,
        val displayName: String,
        val sizeBytes: Long,
    )

    /**
     * @param onProgress コピー済みバイト数と合計バイト数。保存ステップの進捗表示に使う。
     */
    fun export(
        source: File,
        baseName: String,
        format: DownloadFormat,
        location: SaveLocation,
        subDirectory: String,
        onProgress: ((copied: Long, total: Long) -> Unit)? = null,
    ): ExportResult {
        val extension = source.extension.ifBlank { format.extension }
        val displayName = "${sanitizeFileName(baseName)}.$extension"
        val size = source.length()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val uri = exportViaMediaStore(source, displayName, format, location, subDirectory, onProgress)
            ExportResult(uri, displayName, size)
        } else {
            val file =
                exportToPublicDirectory(source, displayName, format, location, subDirectory, onProgress)
            ExportResult(file?.let { Uri.fromFile(it) }, file?.name ?: displayName, size)
        }
    }

    /** 進捗を報告しながらコピーする。[InputStream.copyTo] の代わり。 */
    private fun copyReporting(source: File, output: OutputStream, onProgress: ((Long, Long) -> Unit)?) {
        val total = source.length()
        var copied = 0L
        source.inputStream().use { input ->
            val buffer = ByteArray(COPY_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                output.write(buffer, 0, read)
                copied += read
                onProgress?.invoke(copied, total)
            }
        }
        output.flush()
    }

    private fun exportViaMediaStore(
        source: File,
        displayName: String,
        format: DownloadFormat,
        location: SaveLocation,
        subDirectory: String,
        onProgress: ((Long, Long) -> Unit)?,
    ): Uri? {
        val collection = when {
            location == SaveLocation.DOWNLOADS -> MediaStore.Downloads.EXTERNAL_CONTENT_URI
            format == DownloadFormat.MP3 ->
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

            else -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val relativePath = "${publicDirectoryName(format, location)}/$subDirectory"

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, format.mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        val resolver = context.contentResolver
        val uri = try {
            resolver.insert(collection, values)
        } catch (error: Exception) {
            Log.e(TAG, "failed to create MediaStore entry", error)
            null
        } ?: return null

        return try {
            val output = resolver.openOutputStream(uri)
                ?: throw IllegalStateException("openOutputStream returned null")
            output.use { stream -> copyReporting(source, stream, onProgress) }

            resolver.update(
                uri,
                ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
                null,
                null,
            )
            uri
        } catch (error: Exception) {
            Log.e(TAG, "failed to write to MediaStore", error)
            runCatching { resolver.delete(uri, null, null) }
            null
        }
    }

    private fun exportToPublicDirectory(
        source: File,
        displayName: String,
        format: DownloadFormat,
        location: SaveLocation,
        subDirectory: String,
        onProgress: ((Long, Long) -> Unit)?,
    ): File? = try {
        val root = Environment.getExternalStoragePublicDirectory(
            publicDirectoryName(format, location),
        )
        val targetDir = File(root, subDirectory).apply { mkdirs() }
        val target = uniqueFile(targetDir, displayName)
        target.outputStream().use { output -> copyReporting(source, output, onProgress) }
        MediaScannerConnection.scanFile(
            context,
            arrayOf(target.absolutePath),
            arrayOf(format.mimeType),
            null,
        )
        target
    } catch (error: Exception) {
        Log.e(TAG, "failed to copy into public directory", error)
        null
    }

    private fun publicDirectoryName(format: DownloadFormat, location: SaveLocation): String = when {
        location == SaveLocation.DOWNLOADS -> Environment.DIRECTORY_DOWNLOADS
        format == DownloadFormat.MP3 -> Environment.DIRECTORY_MUSIC
        else -> Environment.DIRECTORY_MOVIES
    }

    private fun uniqueFile(directory: File, displayName: String): File {
        val candidate = File(directory, displayName)
        if (!candidate.exists()) return candidate
        val base = displayName.substringBeforeLast('.', displayName)
        val extension = displayName.substringAfterLast('.', "")
        for (index in 1..999) {
            val suffixed = if (extension.isEmpty()) "$base ($index)" else "$base ($index).$extension"
            val next = File(directory, suffixed)
            if (!next.exists()) return next
        }
        return candidate
    }

    companion object {
        private const val TAG = "MediaStoreExporter"
        private const val MAX_NAME_LENGTH = 120
        private const val COPY_BUFFER_SIZE = 256 * 1024

        private val ILLEGAL_FILE_NAME_CHARS = Regex("""[\\/:*?"<>|]""")
        private val CONTROL_CHARS = Regex("\\p{Cntrl}")
        private val REPEATED_SPACES = Regex("\\s+")

        /** ファイル名に使えない文字を落とす (yt-dropper の safe_title 相当) */
        fun sanitizeFileName(raw: String): String {
            val cleaned = raw
                .replace(ILLEGAL_FILE_NAME_CHARS, "")
                .replace(CONTROL_CHARS, "")
                .replace(REPEATED_SPACES, " ")
                .trim()
                .trim('.')
            return cleaned.take(MAX_NAME_LENGTH).trim().ifBlank { "download" }
        }
    }
}
