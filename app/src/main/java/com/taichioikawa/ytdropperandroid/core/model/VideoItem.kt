package com.taichioikawa.ytdropperandroid.core.model

/**
 * yt-dlp から取得した 1 本の動画情報。
 * yt-dropper の `VideoData` / `VideoFormat` に対応する。
 */
data class VideoItem(
    val id: String,
    val url: String,
    val title: String,
    val thumbnail: String,
    val durationSeconds: Int,
    val uploader: String,
    val formats: List<VideoFormatOption>,
    /** 音声のみ (MP3) で保存した場合の推定サイズ (KB) */
    val audioSizeKb: Double?,
) {
    /** 指定したフォーマットで保存した場合の推定サイズ (KB) */
    fun estimatedSizeKb(format: DownloadFormat, videoFormatId: String?): Double? = when (format) {
        DownloadFormat.MP3 -> audioSizeKb
        DownloadFormat.MP4 -> formats.firstOrNull { it.id == videoFormatId }?.sizeKb
            ?: formats.firstOrNull()?.sizeKb
    }
}

/** MP4 ダウンロード時に選べる画質 */
data class VideoFormatOption(
    val id: String,
    val label: String,
    val height: Int,
    /** 映像 + 音声のおおよその合計サイズ (KB) */
    val sizeKb: Double?,
)

/** 出力フォーマット。yt-dropper と同じく MP4 / MP3 の 2 択。 */
enum class DownloadFormat {
    MP4,
    MP3;

    val extension: String
        get() = when (this) {
            MP4 -> "mp4"
            MP3 -> "mp3"
        }

    val mimeType: String
        get() = when (this) {
            MP4 -> "video/mp4"
            MP3 -> "audio/mpeg"
        }
}
