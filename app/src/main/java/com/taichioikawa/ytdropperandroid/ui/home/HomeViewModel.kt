package com.taichioikawa.ytdropperandroid.ui.home

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.taichioikawa.ytdropperandroid.YtDropperApplication
import com.taichioikawa.ytdropperandroid.core.YoutubeDlEngine
import com.taichioikawa.ytdropperandroid.core.model.DownloadFormat
import com.taichioikawa.ytdropperandroid.core.model.VideoItem
import com.taichioikawa.ytdropperandroid.data.DownloadRepository
import com.taichioikawa.ytdropperandroid.data.SettingsRepository
import com.taichioikawa.ytdropperandroid.data.db.DownloadJob
import com.taichioikawa.ytdropperandroid.data.db.DownloadStatus
import com.taichioikawa.ytdropperandroid.download.DownloadCoordinator
import com.taichioikawa.ytdropperandroid.download.withLiveProgress
import com.taichioikawa.ytdropperandroid.util.isPlaylistUrl
import com.taichioikawa.ytdropperandroid.util.parseArguments
import com.taichioikawa.ytdropperandroid.util.splitUrls
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

const val MAX_INPUT_LENGTH = 2000

data class HomeUiState(
    val input: String = "",
    val inputError: String? = null,
    val format: DownloadFormat = DownloadFormat.MP4,
    val isFetching: Boolean = false,
    /** 取得予定の件数。スケルトン表示に使う。 */
    val expectedCount: Int = 0,
    val videos: List<VideoItem> = emptyList(),
    /** 動画 ID -> 選択中の画質フォーマット ID */
    val selectedFormatIds: Map<String, String> = emptyMap(),
    /** 動画 ID -> ダウンロードジョブ ID */
    val jobIdByVideoId: Map<String, String> = emptyMap(),
) {
    val isInputTooLong: Boolean get() = input.length > MAX_INPUT_LENGTH
    val canFetch: Boolean get() = input.isNotBlank() && !isInputTooLong && !isFetching
}

class HomeViewModel(
    private val application: Application,
    private val coordinator: DownloadCoordinator,
    private val downloadRepository: DownloadRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    /** ジョブ ID -> ジョブ。実行中のものは DB より新しい進捗を重ねる。 */
    val jobs: StateFlow<Map<String, DownloadJob>> =
        combine(downloadRepository.observeAll(), coordinator.liveProgress) { list, live ->
            list.associate { job -> job.id to job.withLiveProgress(live[job.id]) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** ジョブ ID -> 実行中の工程。ダウンロード/変換/保存の表示に使う。 */
    val liveProgress = coordinator.liveProgress

    val initState = YoutubeDlEngine.initState

    init {
        viewModelScope.launch {
            val defaultFormat = runCatching { settingsRepository.current().defaultFormat }
                .getOrNull() ?: DownloadFormat.MP4
            _uiState.update { it.copy(format = defaultFormat) }
        }
    }

    fun onInputChange(value: String) {
        _uiState.update { it.copy(input = value, inputError = null) }
    }

    /** 共有インテントなどから URL を受け取る */
    fun appendUrls(urls: List<String>) {
        if (urls.isEmpty()) return
        _uiState.update { state ->
            val existing = splitUrls(state.input)
            val merged = (existing + urls).distinct()
            state.copy(input = merged.joinToString("\n"), inputError = null)
        }
    }

    fun onFormatChange(format: DownloadFormat) {
        _uiState.update { it.copy(format = format) }
    }

    fun onFormatOptionSelected(videoId: String, formatId: String) {
        _uiState.update { it.copy(selectedFormatIds = it.selectedFormatIds + (videoId to formatId)) }
    }

    /** 入力された URL を展開して動画情報を取得する (yt-dropper の FETCH 相当) */
    fun fetch() {
        val state = _uiState.value
        val trimmed = state.input.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(inputError = "URL を 1 件以上入力してください") }
            return
        }
        if (state.isInputTooLong) {
            _uiState.update { it.copy(inputError = "URL は $MAX_INPUT_LENGTH 文字以内で入力してください") }
            return
        }
        if (state.isFetching) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isFetching = true,
                    inputError = null,
                    videos = emptyList(),
                    selectedFormatIds = emptyMap(),
                    jobIdByVideoId = emptyMap(),
                    expectedCount = 0,
                )
            }

            // 起動時に走らせている初期化がまだ終わっていない場合はここで待つ
            val initResult = YoutubeDlEngine.initialize(application)
            if (initResult.isFailure) {
                _uiState.update { it.copy(isFetching = false) }
                _messages.send("yt-dlp の初期化に失敗しました")
                return@launch
            }

            val appSettings = runCatching { settingsRepository.current() }.getOrNull()
            val cookies = runCatching { settingsRepository.cookiesFileIfEnabled() }.getOrNull()
            val extraArgs = parseArguments(appSettings?.customArguments.orEmpty())

            var playlistFailures = 0
            var videoFailures = 0
            var successes = 0

            val expandedUrls = mutableListOf<String>()
            for (url in splitUrls(trimmed)) {
                if (isPlaylistUrl(url)) {
                    runCatching { YoutubeDlEngine.expandPlaylist(url, cookies, extraArgs) }
                        .onSuccess { expandedUrls.addAll(it) }
                        .onFailure { playlistFailures++ }
                } else {
                    expandedUrls.add(url)
                }
            }

            _uiState.update { it.copy(expectedCount = expandedUrls.size) }

            val seen = mutableSetOf<String>()
            for (url in expandedUrls) {
                runCatching { YoutubeDlEngine.fetchVideoInfo(url, cookies, extraArgs) }
                    .onSuccess { video ->
                        if (seen.add(video.id)) {
                            successes++
                            _uiState.update { current ->
                                val defaultFormatId = video.formats.firstOrNull()?.id
                                current.copy(
                                    videos = current.videos + video,
                                    selectedFormatIds = if (defaultFormatId != null) {
                                        current.selectedFormatIds + (video.id to defaultFormatId)
                                    } else {
                                        current.selectedFormatIds
                                    },
                                )
                            }
                        }
                    }
                    .onFailure { videoFailures++ }
            }

            _uiState.update { it.copy(isFetching = false, expectedCount = 0) }

            val failures = playlistFailures + videoFailures
            if (failures > 0) {
                _messages.send("一部の URL の取得に失敗しました ($failures 件)")
            }
            if (successes > 0) {
                _messages.send("動画情報を取得しました")
            } else if (failures > 0) {
                _messages.send("動画情報を取得できませんでした")
            }
        }
    }

    fun download(video: VideoItem) {
        viewModelScope.launch {
            val state = _uiState.value
            val formatOption = video.formats.firstOrNull {
                it.id == state.selectedFormatIds[video.id]
            } ?: video.formats.firstOrNull()

            val jobId = coordinator.enqueue(video, state.format, formatOption)
            _uiState.update { it.copy(jobIdByVideoId = it.jobIdByVideoId + (video.id to jobId)) }
        }
    }

    fun downloadAll() {
        viewModelScope.launch {
            val state = _uiState.value
            val currentJobs = jobs.value
            for (video in state.videos) {
                val existingJob = state.jobIdByVideoId[video.id]?.let { currentJobs[it] }
                if (existingJob != null && !existingJob.status.isFinished) continue
                if (existingJob?.status == DownloadStatus.DONE) continue
                download(video)
            }
        }
    }

    fun cancel(jobId: String) {
        coordinator.cancel(jobId)
    }

    fun retry(jobId: String) {
        viewModelScope.launch { coordinator.retry(jobId) }
    }

    fun notifyOpenFailed() {
        viewModelScope.launch { _messages.send("ファイルを開けませんでした") }
    }

    fun clearResults() {
        _uiState.update {
            it.copy(videos = emptyList(), selectedFormatIds = emptyMap(), jobIdByVideoId = emptyMap())
        }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as YtDropperApplication
                HomeViewModel(
                    application = app,
                    coordinator = app.container.downloadCoordinator,
                    downloadRepository = app.container.downloadRepository,
                    settingsRepository = app.container.settingsRepository,
                )
            }
        }
    }
}
