package com.taichioikawa.ytdropperandroid.update

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.taichioikawa.ytdropperandroid.YtDropperApplication

/**
 * 1 日 1 回、yt-dlp の自動更新とアプリの更新確認を行う。
 * 新しいアプリのリリースが見つかった場合は通知でお知らせする。
 */
class UpdateWorker(
    context: Context,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        val application = applicationContext as? YtDropperApplication ?: return Result.success()
        val manager = application.container.updateManager
        val notifications = UpdateNotifications(applicationContext)
        notifications.createChannel()

        runCatching { manager.updateYtDlp(force = false) }
            .onSuccess { result ->
                val state = result.getOrNull()
                if (state is UpdateManager.YtDlpUpdateState.Updated) {
                    notifications.notifyYtDlpUpdated(state.version)
                }
            }
            .onFailure { Log.w(TAG, "scheduled yt-dlp update failed", it) }

        runCatching { manager.checkAppUpdate(manual = false) }
            .onSuccess { result ->
                result.getOrNull()?.let(notifications::notifyAppUpdateAvailable)
            }
            .onFailure { Log.w(TAG, "scheduled app update check failed", it) }

        return Result.success()
    }

    companion object {
        private const val TAG = "UpdateWorker"
        const val UNIQUE_WORK_NAME = "yt-dropper-android-auto-update"
    }
}
