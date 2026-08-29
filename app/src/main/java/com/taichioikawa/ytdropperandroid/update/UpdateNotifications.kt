package com.taichioikawa.ytdropperandroid.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.taichioikawa.ytdropperandroid.MainActivity
import com.taichioikawa.ytdropperandroid.R

/** 更新に関する通知 */
class UpdateNotifications(private val context: Context) {

    fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_UPDATES,
            context.getString(R.string.notification_channel_updates),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.notification_channel_updates_description)
        }
        manager.createNotificationChannel(channel)
    }

    fun notifyAppUpdateAvailable(release: AppRelease) {
        val intent = Intent(context, MainActivity::class.java)
            .setAction(MainActivity.ACTION_SHOW_APP_UPDATE)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pendingIntent = PendingIntent.getActivity(
            context,
            APP_UPDATE_NOTIFICATION_ID,
            intent,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            },
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_UPDATES)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(context.getString(R.string.notification_app_update_available))
            .setContentText(context.getString(R.string.notification_app_update_version, release.versionName))
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(APP_UPDATE_NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // 通知権限が無い場合は何もしない
        }
    }

    fun notifyYtDlpUpdated(version: String?) {
        val notification = NotificationCompat.Builder(context, CHANNEL_UPDATES)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(context.getString(R.string.notification_ytdlp_updated))
            .setContentText(version ?: "")
            .setAutoCancel(true)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(YTDLP_UPDATE_NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // 通知権限が無い場合は何もしない
        }
    }

    companion object {
        const val CHANNEL_UPDATES = "updates"
        const val APP_UPDATE_NOTIFICATION_ID = 2001
        const val YTDLP_UPDATE_NOTIFICATION_ID = 2002
    }
}
