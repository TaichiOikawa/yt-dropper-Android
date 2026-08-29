package com.taichioikawa.ytdropperandroid.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import com.taichioikawa.ytdropperandroid.core.model.DownloadFormat

/** ダウンロードの進行状態。yt-dropper の DownloadJob.status に対応する。 */
enum class DownloadStatus {
    QUEUED,
    DOWNLOADING,
    DONE,
    ERROR,
    CANCELED;

    val isFinished: Boolean get() = this == DONE || this == ERROR || this == CANCELED
    val isActive: Boolean get() = this == QUEUED || this == DOWNLOADING
}

@Entity(tableName = "download_jobs")
data class DownloadJob(
    @PrimaryKey val id: String,
    val url: String,
    val title: String,
    val thumbnail: String = "",
    val uploader: String = "",
    val durationSeconds: Int = 0,
    val format: DownloadFormat = DownloadFormat.MP4,
    val formatId: String? = null,
    val formatLabel: String? = null,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    /** 0.0 - 100.0 */
    val progress: Float = 0f,
    /** 残り秒数。不明なときは -1 */
    val etaSeconds: Long = -1,
    val error: String? = null,
    val fileName: String? = null,
    val fileSizeBytes: Long? = null,
    /** 端末に保存したあとの content:// URI */
    val savedUri: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

class DownloadConverters {
    @TypeConverter
    fun toFormat(value: String): DownloadFormat = DownloadFormat.valueOf(value)

    @TypeConverter
    fun fromFormat(value: DownloadFormat): String = value.name

    @TypeConverter
    fun toStatus(value: String): DownloadStatus = DownloadStatus.valueOf(value)

    @TypeConverter
    fun fromStatus(value: DownloadStatus): String = value.name
}
