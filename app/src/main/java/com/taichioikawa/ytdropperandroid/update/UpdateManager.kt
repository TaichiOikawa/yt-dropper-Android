package com.taichioikawa.ytdropperandroid.update

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.taichioikawa.ytdropperandroid.BuildConfig
import com.taichioikawa.ytdropperandroid.core.YoutubeDlEngine
import com.taichioikawa.ytdropperandroid.data.SettingsRepository
import com.taichioikawa.ytdropperandroid.data.YtDlpUpdateChannel
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/** yt-dlp 本体とアプリ本体、2 種類の更新をまとめて扱う */
class UpdateManager(
    private val context: Context,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
) {

    sealed interface YtDlpUpdateState {
        data object Idle : YtDlpUpdateState
        data object Updating : YtDlpUpdateState
        data class UpToDate(val version: String?) : YtDlpUpdateState
        data class Updated(val version: String?) : YtDlpUpdateState
        data class Failed(val message: String) : YtDlpUpdateState
    }

    sealed interface AppUpdateState {
        data object Idle : AppUpdateState
        data object Checking : AppUpdateState
        data class Downloading(val progress: Float) : AppUpdateState
        data class ReadyToInstall(val apk: File) : AppUpdateState
        data class Failed(val message: String) : AppUpdateState
    }

    private val releaseClient = GitHubReleaseClient(BuildConfig.GITHUB_REPOSITORY)
    private val apkInstaller = ApkInstaller(context)
    private val ytDlpMutex = Mutex()

    private val _ytDlpState = MutableStateFlow<YtDlpUpdateState>(YtDlpUpdateState.Idle)
    val ytDlpState: StateFlow<YtDlpUpdateState> = _ytDlpState.asStateFlow()

    private val _appUpdateState = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val appUpdateState: StateFlow<AppUpdateState> = _appUpdateState.asStateFlow()

    /** ユーザーに提示すべき新しいリリース。無ければ null。 */
    private val _availableRelease = MutableStateFlow<AppRelease?>(null)
    val availableRelease: StateFlow<AppRelease?> = _availableRelease.asStateFlow()

    /**
     * yt-dlp を更新する。
     * @param force 手動更新。false の場合は前回更新から一定時間空いていないと何もしない。
     */
    suspend fun updateYtDlp(force: Boolean): Result<YtDlpUpdateState> = ytDlpMutex.withLock {
        val current = settings.current()
        val now = System.currentTimeMillis()

        if (!force) {
            if (!current.autoUpdateYtDlp) return@withLock Result.success(YtDlpUpdateState.Idle)
            if (now - current.lastYtDlpUpdateAt < MIN_UPDATE_INTERVAL_MS) {
                return@withLock Result.success(YtDlpUpdateState.Idle)
            }
        }

        _ytDlpState.value = YtDlpUpdateState.Updating

        val initResult = YoutubeDlEngine.initialize(context)
        if (initResult.isFailure) {
            val message = initResult.exceptionOrNull()?.message ?: "初期化に失敗しました"
            _ytDlpState.value = YtDlpUpdateState.Failed(message)
            return@withLock Result.failure(initResult.exceptionOrNull() ?: IllegalStateException(message))
        }

        return@withLock withContext(Dispatchers.IO) {
            runCatching {
                val status = YoutubeDL.updateYoutubeDL(context, current.ytDlpUpdateChannel.toLibraryChannel())
                val version = YoutubeDlEngine.version(context)
                settings.setLastYtDlpUpdateAt(System.currentTimeMillis())
                when (status) {
                    YoutubeDL.UpdateStatus.DONE -> YtDlpUpdateState.Updated(version)
                    else -> YtDlpUpdateState.UpToDate(version)
                }
            }.fold(
                onSuccess = { state ->
                    _ytDlpState.value = state
                    Result.success(state)
                },
                onFailure = { error ->
                    Log.w(TAG, "yt-dlp update failed", error)
                    val message = YoutubeDlEngine.readableError(error)
                    _ytDlpState.value = YtDlpUpdateState.Failed(message)
                    Result.failure(error)
                },
            )
        }
    }

    /**
     * アプリ本体の新しいリリースがあるか確認する。
     * @param manual 手動確認。false の場合は自動確認の設定とスキップ指定を尊重する。
     */
    suspend fun checkAppUpdate(manual: Boolean): Result<AppRelease?> {
        val current = settings.current()
        if (!manual) {
            if (!current.autoCheckAppUpdate) return Result.success(null)
            val elapsed = System.currentTimeMillis() - current.lastAppUpdateCheckAt
            if (elapsed < MIN_UPDATE_INTERVAL_MS) return Result.success(null)
        }

        _appUpdateState.value = AppUpdateState.Checking
        val result = releaseClient.fetchLatestRelease()
        settings.setLastAppUpdateCheckAt(System.currentTimeMillis())

        return result.fold(
            onSuccess = { release ->
                _appUpdateState.value = AppUpdateState.Idle
                val isNew = release != null && release.isNewerThan(BuildConfig.VERSION_NAME)
                val isSkipped = !manual && release?.tagName == current.skippedAppVersion
                val target = release?.takeIf { isNew && !isSkipped }
                _availableRelease.value = target
                Result.success(target)
            },
            onFailure = { error ->
                _appUpdateState.value = AppUpdateState.Failed(
                    error.message ?: "更新の確認に失敗しました",
                )
                Result.failure(error)
            },
        )
    }

    /** APK をダウンロードしてインストーラーを起動する */
    suspend fun downloadAndInstall(release: AppRelease): Result<Unit> {
        if (!apkInstaller.canInstallPackages()) {
            apkInstaller.requestInstallPermission()
            _appUpdateState.value = AppUpdateState.Failed(
                "「提供元不明のアプリ」のインストールを許可してから、もう一度お試しください",
            )
            return Result.failure(IllegalStateException("install permission not granted"))
        }

        _appUpdateState.value = AppUpdateState.Downloading(0f)
        val downloadResult = apkInstaller.download(release) { progress ->
            _appUpdateState.value = AppUpdateState.Downloading(progress)
        }

        return downloadResult.fold(
            onSuccess = { apk ->
                _appUpdateState.value = AppUpdateState.ReadyToInstall(apk)
                if (apkInstaller.install(apk)) {
                    Result.success(Unit)
                } else {
                    _appUpdateState.value = AppUpdateState.Failed("インストーラーを起動できませんでした")
                    Result.failure(IllegalStateException("failed to launch installer"))
                }
            },
            onFailure = { error ->
                _appUpdateState.value = AppUpdateState.Failed(
                    error.message ?: "APK のダウンロードに失敗しました",
                )
                Result.failure(error)
            },
        )
    }

    /** このバージョンの通知を今後出さない */
    fun skipRelease(release: AppRelease) {
        scope.launch {
            settings.setSkippedAppVersion(release.tagName)
            _availableRelease.value = null
        }
    }

    fun dismissRelease() {
        _availableRelease.value = null
    }

    fun resetAppUpdateState() {
        _appUpdateState.value = AppUpdateState.Idle
    }

    /** 起動時に、間隔を空けて自動更新・更新確認を走らせる */
    fun runStartupChecks() {
        scope.launch {
            runCatching { updateYtDlp(force = false) }
            runCatching { checkAppUpdate(manual = false) }
        }
    }

    /** 設定に応じて WorkManager の定期実行を登録・解除する */
    fun syncPeriodicWork(enabled: Boolean) {
        val workManager = WorkManager.getInstance(context)
        if (!enabled) {
            workManager.cancelUniqueWork(UpdateWorker.UNIQUE_WORK_NAME)
            return
        }

        val request = PeriodicWorkRequestBuilder<UpdateWorker>(1, TimeUnit.DAYS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .setInitialDelay(1, TimeUnit.HOURS)
            .build()

        workManager.enqueueUniquePeriodicWork(
            UpdateWorker.UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    companion object {
        private const val TAG = "UpdateManager"

        /** 自動更新の最短間隔 (24 時間) */
        private const val MIN_UPDATE_INTERVAL_MS = 24L * 60 * 60 * 1000
    }
}

private fun YtDlpUpdateChannel.toLibraryChannel(): YoutubeDL.UpdateChannel = when (this) {
    YtDlpUpdateChannel.STABLE -> YoutubeDL.UpdateChannel.STABLE
    YtDlpUpdateChannel.NIGHTLY -> YoutubeDL.UpdateChannel.NIGHTLY
    YtDlpUpdateChannel.MASTER -> YoutubeDL.UpdateChannel.MASTER
}
