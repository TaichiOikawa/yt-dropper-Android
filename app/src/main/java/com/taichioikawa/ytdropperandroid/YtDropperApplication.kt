package com.taichioikawa.ytdropperandroid

import android.app.Application
import com.taichioikawa.ytdropperandroid.core.YoutubeDlEngine
import com.taichioikawa.ytdropperandroid.di.AppContainer
import com.taichioikawa.ytdropperandroid.download.DownloadNotifications
import com.taichioikawa.ytdropperandroid.update.UpdateNotifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class YtDropperApplication : Application() {

    /** アプリの生存期間と同じスコープ。初期化やダウンロード処理に使う。 */
    val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        container = AppContainer(this, applicationScope)

        DownloadNotifications(this).createChannels()
        UpdateNotifications(this).createChannel()

        applicationScope.launch {
            // プロセスが落ちた状態で残っているジョブを片付ける
            container.downloadRepository.failStaleJobs("アプリが終了したため中断されました")
            // Python ランタイムの展開は初回のみ数秒かかるので起動と同時に走らせる
            YoutubeDlEngine.initialize(this@YtDropperApplication)

            // 自動更新の定期実行を設定に合わせて登録し、起動時のチェックも行う
            val settings = container.settingsRepository.current()
            container.updateManager.syncPeriodicWork(
                enabled = settings.autoUpdateYtDlp || settings.autoCheckAppUpdate,
            )
            container.updateManager.runStartupChecks()
        }
    }

    companion object {
        lateinit var instance: YtDropperApplication
            private set
    }
}
