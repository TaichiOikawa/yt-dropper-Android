package com.taichioikawa.ytdropperandroid.download

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import com.taichioikawa.ytdropperandroid.YtDropperApplication
import com.taichioikawa.ytdropperandroid.data.db.DownloadJob
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * ダウンロード中もプロセスが生き続けるようにするフォアグラウンドサービス。
 * 実際のキュー処理は [DownloadCoordinator] が持ち、ここでは通知の更新と
 * 「作業が無くなったら自分を止める」ことだけを担当する。
 */
class DownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var notifications: DownloadNotifications

    override fun onCreate() {
        super.onCreate()
        notifications = DownloadNotifications(this)
        notifications.createChannels()
        // startForeground は onCreate から 5 秒以内に呼ぶ必要がある
        updateForegroundNotification(emptyList())
        observeQueue()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL_ALL) {
            container()?.downloadCoordinator?.cancelAll()
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun observeQueue() {
        val container = container() ?: run {
            stopSelf()
            return
        }

        scope.launch {
            // 最後のジョブが DONE になった時点ではまだ hasWork が true のことがあり、
            // そのあと hasWork が false になっても DB 側は空のまま変化しない。
            // 一覧だけを見ていると終了判定が二度と走らず通知が残るので、
            // hasWork の変化でも起こされるように 2 つをまとめて見る。
            combine(
                container.downloadRepository.observeActive(),
                container.downloadCoordinator.hasWork,
            ) { activeJobs, hasWork -> activeJobs to hasWork }
                .collectLatest { (activeJobs, _) ->
                    if (activeJobs.isNotEmpty()) {
                        updateForegroundNotification(activeJobs)
                        return@collectLatest
                    }
                    // 直後に次のジョブが積まれることがあるので少し待ってから終了する。
                    // 待っている間に何か流れてくれば collectLatest がここを中断する。
                    delay(IDLE_GRACE_MS)
                    if (!container.downloadCoordinator.hasWork.value) {
                        stopForegroundCompat()
                        stopSelf()
                    }
                }
        }
    }

    /** startForeground を繰り返し呼ぶことで通知の内容を更新する */
    private fun updateForegroundNotification(activeJobs: List<DownloadJob>) {
        val notification = notifications.buildForegroundNotification(activeJobs)
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(
                this,
                DownloadNotifications.FOREGROUND_NOTIFICATION_ID,
                notification,
                type,
            )
        } catch (error: Exception) {
            Log.e(TAG, "failed to start foreground service", error)
        }
    }

    private fun stopForegroundCompat() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    private fun container() = (applicationContext as? YtDropperApplication)?.container

    companion object {
        private const val TAG = "DownloadService"
        private const val IDLE_GRACE_MS = 1_500L

        const val ACTION_CANCEL_ALL = "com.taichioikawa.ytdropperandroid.action.CANCEL_ALL"

        fun start(context: Context) {
            val intent = Intent(context, DownloadService::class.java)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (error: Exception) {
                // バックグラウンドからの起動が拒否されてもダウンロード自体は
                // アプリのスコープで継続する
                Log.w(TAG, "could not start download service", error)
            }
        }
    }
}
