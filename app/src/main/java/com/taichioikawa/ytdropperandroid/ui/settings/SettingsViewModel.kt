package com.taichioikawa.ytdropperandroid.ui.settings

import android.app.Application
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.taichioikawa.ytdropperandroid.YtDropperApplication
import com.taichioikawa.ytdropperandroid.core.YoutubeDlEngine
import com.taichioikawa.ytdropperandroid.core.model.DownloadFormat
import com.taichioikawa.ytdropperandroid.data.AppSettings
import com.taichioikawa.ytdropperandroid.data.SaveLocation
import com.taichioikawa.ytdropperandroid.data.SettingsRepository
import com.taichioikawa.ytdropperandroid.data.YtDlpUpdateChannel
import com.taichioikawa.ytdropperandroid.update.UpdateManager
import com.taichioikawa.ytdropperandroid.util.isNetscapeCookies
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class CookiesState(
    val exists: Boolean = false,
    val sizeBytes: Long = 0,
)

class SettingsViewModel(
    private val application: Application,
    private val settingsRepository: SettingsRepository,
    private val updateManager: UpdateManager,
) : ViewModel() {

    val ytDlpUpdateState: StateFlow<UpdateManager.YtDlpUpdateState> = updateManager.ytDlpState

    val appUpdateState: StateFlow<UpdateManager.AppUpdateState> = updateManager.appUpdateState

    val settings: StateFlow<AppSettings> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    private val _cookiesState = MutableStateFlow(CookiesState())
    val cookiesState: StateFlow<CookiesState> = _cookiesState.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    val ytDlpVersion: String? get() = YoutubeDlEngine.version(application)

    init {
        refreshCookiesState()
    }

    private fun refreshCookiesState() {
        val file = settingsRepository.cookiesFile
        _cookiesState.value = CookiesState(
            exists = file.isFile && file.length() > 0,
            sizeBytes = if (file.isFile) file.length() else 0,
        )
    }

    fun setDefaultFormat(format: DownloadFormat) {
        viewModelScope.launch { settingsRepository.setDefaultFormat(format) }
    }

    fun setMaxConcurrentDownloads(value: Int) {
        viewModelScope.launch { settingsRepository.setMaxConcurrentDownloads(value) }
    }

    fun setSaveLocation(value: SaveLocation) {
        viewModelScope.launch { settingsRepository.setSaveLocation(value) }
    }

    fun setSaveSubDirectory(value: String) {
        viewModelScope.launch { settingsRepository.setSaveSubDirectory(value) }
    }

    fun setUseCookies(value: Boolean) {
        viewModelScope.launch {
            if (value && !settingsRepository.hasCookiesFile()) {
                _messages.send("先に cookies.txt を登録してください")
                return@launch
            }
            settingsRepository.setUseCookies(value)
        }
    }

    fun setEmbedThumbnail(value: Boolean) {
        viewModelScope.launch { settingsRepository.setEmbedThumbnail(value) }
    }

    fun setWriteSubtitles(value: Boolean) {
        viewModelScope.launch { settingsRepository.setWriteSubtitles(value) }
    }

    fun setCustomArguments(value: String) {
        viewModelScope.launch { settingsRepository.setCustomArguments(value) }
    }

    /** ファイル選択から cookies.txt を取り込む */
    fun importCookies(uri: Uri) {
        viewModelScope.launch {
            val content = withContext(Dispatchers.IO) {
                runCatching {
                    application.contentResolver.openInputStream(uri)?.use { stream ->
                        stream.readBytes().decodeToString()
                    }
                }.getOrNull()
            }
            saveCookies(content)
        }
    }

    /** クリップボードから貼り付けた内容を取り込む */
    fun importCookiesFromText(text: String?) {
        viewModelScope.launch { saveCookies(text) }
    }

    private suspend fun saveCookies(content: String?) {
        if (content.isNullOrBlank()) {
            _messages.send("cookies.txt の中身が空です")
            return
        }
        if (!isNetscapeCookies(content)) {
            _messages.send("Netscape 形式の cookies.txt ではありません")
            return
        }
        withContext(Dispatchers.IO) { settingsRepository.saveCookies(content) }
        settingsRepository.setUseCookies(true)
        refreshCookiesState()
        _messages.send("cookies.txt を保存しました")
    }

    fun deleteCookies() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { settingsRepository.deleteCookies() }
            settingsRepository.setUseCookies(false)
            refreshCookiesState()
            _messages.send("cookies.txt を削除しました")
        }
    }

    fun setAutoUpdateYtDlp(value: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAutoUpdateYtDlp(value)
            syncPeriodicWork()
        }
    }

    fun setYtDlpUpdateChannel(value: YtDlpUpdateChannel) {
        viewModelScope.launch { settingsRepository.setYtDlpUpdateChannel(value) }
    }

    fun setAutoCheckAppUpdate(value: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAutoCheckAppUpdate(value)
            syncPeriodicWork()
        }
    }

    private suspend fun syncPeriodicWork() {
        val current = settingsRepository.current()
        updateManager.syncPeriodicWork(current.autoUpdateYtDlp || current.autoCheckAppUpdate)
    }

    /** yt-dlp を手動で更新する */
    fun updateYtDlpNow() {
        viewModelScope.launch {
            val result = updateManager.updateYtDlp(force = true)
            val message = result.fold(
                onSuccess = { state ->
                    when (state) {
                        is UpdateManager.YtDlpUpdateState.Updated ->
                            "yt-dlp を ${state.version ?: ""} に更新しました"

                        is UpdateManager.YtDlpUpdateState.UpToDate -> "yt-dlp は最新です"
                        else -> "更新を確認しました"
                    }
                },
                onFailure = { "yt-dlp の更新に失敗しました" },
            )
            _messages.send(message)
        }
    }

    /** アプリの更新を手動で確認する */
    fun checkAppUpdateNow() {
        viewModelScope.launch {
            val result = updateManager.checkAppUpdate(manual = true)
            val message = result.fold(
                onSuccess = { release ->
                    if (release == null) "お使いのバージョンが最新です" else "新しいバージョンが見つかりました"
                },
                onFailure = { "更新の確認に失敗しました" },
            )
            _messages.send(message)
        }
    }

    fun notify(message: String) {
        viewModelScope.launch { _messages.send(message) }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as YtDropperApplication
                SettingsViewModel(
                    application = app,
                    settingsRepository = app.container.settingsRepository,
                    updateManager = app.container.updateManager,
                )
            }
        }
    }
}
