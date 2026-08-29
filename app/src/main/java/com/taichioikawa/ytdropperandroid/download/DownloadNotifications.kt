package com.taichioikawa.ytdropperandroid.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.taichioikawa.ytdropperandroid.MainActivity
import com.taichioikawa.ytdropperandroid.R
import com.taichioikawa.ytdropperandroid.data.db.DownloadJob
import com.taichioikawa.ytdropperandroid.data.db.DownloadStatus
import kotlin.math.roundToInt

/** ダウンロードの進捗・完了通知をまとめて扱う */
class DownloadNotifications(private val context: Context) {

    private val manager = NotificationManagerCompat.from(context)

    fun createChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val systemManager = context.getSystemService(NotificationManager::class.java) ?: return

        val progress = NotificationChannel(
            CHANNEL_PROGRESS,
            context.getString(R.string.notification_channel_progress),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.notification_channel_progress_description)
            setShowBadge(false)
        }

        val completed = NotificationChannel(
            CHANNEL_COMPLETED,
            context.getString(R.string.notification_channel_completed),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.notification_channel_completed_description)
        }

        systemManager.createNotificationChannel(progress)
        systemManager.createNotificationChannel(completed)
    }

    /** フォアグラウンドサービス用の進捗通知 */
    fun buildForegroundNotification(activeJobs: List<DownloadJob>): Notification {
        val downloading = activeJobs.filter { it.status == DownloadStatus.DOWNLOADING }
        val title = when {
            activeJobs.isEmpty() -> context.getString(R.string.notification_preparing)
            activeJobs.size == 1 -> activeJobs.first().title
            else -> context.getString(R.string.notification_downloading_count, activeJobs.size)
        }
        // 複数走っているときに先頭 1 件だけ見ると数字が飛ぶので平均を出す
        val progress = if (downloading.isEmpty()) {
            0f
        } else {
            downloading.map { it.progress }.average().toFloat()
        }
        val indeterminate = downloading.isEmpty() || progress <= 0f

        return NotificationCompat.Builder(context, CHANNEL_PROGRESS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(
                if (indeterminate) {
                    context.getString(R.string.notification_preparing)
                } else {
                    context.getString(R.string.notification_progress_percent, progress.roundToInt())
                },
            )
            .setProgress(100, progress.roundToInt(), indeterminate)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openAppIntent())
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                context.getString(R.string.action_cancel_all),
                cancelAllIntent(),
            )
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    fun notifyCompleted(job: DownloadJob, savedUri: Uri?) {
        val builder = NotificationCompat.Builder(context, CHANNEL_COMPLETED)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(context.getString(R.string.notification_completed))
            .setContentText(job.fileName ?: job.title)
            .setStyle(NotificationCompat.BigTextStyle().bigText(job.fileName ?: job.title))
            .setAutoCancel(true)
            .setContentIntent(savedUri?.let { openFileIntent(it, job) } ?: openAppIntent())

        notify(job.id.hashCode(), builder.build())
    }

    fun notifyFailed(job: DownloadJob, message: String) {
        val builder = NotificationCompat.Builder(context, CHANNEL_COMPLETED)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle(context.getString(R.string.notification_failed))
            .setContentText(job.title)
            .setStyle(NotificationCompat.BigTextStyle().bigText("${job.title}\n$message"))
            .setAutoCancel(true)
            .setContentIntent(openAppIntent())

        notify(job.id.hashCode(), builder.build())
    }

    private fun notify(id: Int, notification: Notification) {
        try {
            manager.notify(id, notification)
        } catch (_: SecurityException) {
            // 通知権限が無い場合は何もしない
        }
    }

    private fun openAppIntent(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(context, 0, intent, pendingIntentFlags())
    }

    private fun openFileIntent(uri: Uri, job: DownloadJob): PendingIntent {
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, job.format.mimeType)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(context, job.id.hashCode(), intent, pendingIntentFlags())
    }

    private fun cancelAllIntent(): PendingIntent {
        val intent = Intent(context, DownloadService::class.java)
            .setAction(DownloadService.ACTION_CANCEL_ALL)
        return PendingIntent.getService(context, 1, intent, pendingIntentFlags())
    }

    private fun pendingIntentFlags(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }

    companion object {
        const val CHANNEL_PROGRESS = "downloads_progress"
        const val CHANNEL_COMPLETED = "downloads_completed"
        const val FOREGROUND_NOTIFICATION_ID = 1001
    }
}
