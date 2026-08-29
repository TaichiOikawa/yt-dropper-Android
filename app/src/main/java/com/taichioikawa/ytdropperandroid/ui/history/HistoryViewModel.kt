package com.taichioikawa.ytdropperandroid.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.taichioikawa.ytdropperandroid.YtDropperApplication
import com.taichioikawa.ytdropperandroid.data.DownloadRepository
import com.taichioikawa.ytdropperandroid.data.db.DownloadJob
import com.taichioikawa.ytdropperandroid.data.db.DownloadStatus
import com.taichioikawa.ytdropperandroid.download.DownloadCoordinator
import com.taichioikawa.ytdropperandroid.download.withLiveProgress
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 履歴画面の絞り込み */
enum class HistoryFilter(val label: String) {
    ALL("すべて"),
    ACTIVE("進行中"),
    DONE("完了"),
    FAILED("失敗");

    fun matches(job: DownloadJob): Boolean = when (this) {
        ALL -> true
        ACTIVE -> job.status.isActive
        DONE -> job.status == DownloadStatus.DONE
        FAILED -> job.status == DownloadStatus.ERROR || job.status == DownloadStatus.CANCELED
    }
}

class HistoryViewModel(
    private val repository: DownloadRepository,
    private val coordinator: DownloadCoordinator,
) : ViewModel() {

    private val _filter = MutableStateFlow(HistoryFilter.ALL)
    val filter: StateFlow<HistoryFilter> = _filter

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    val jobs: StateFlow<List<DownloadJob>> =
        combine(
            repository.observeAll(),
            _filter,
            coordinator.liveProgress,
        ) { list, filter, live ->
            list.filter { filter.matches(it) }.map { it.withLiveProgress(live[it.id]) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** ジョブ ID -> 実行中の工程 */
    val liveProgress = coordinator.liveProgress

    fun setFilter(value: HistoryFilter) {
        _filter.value = value
    }

    fun retry(jobId: String) {
        viewModelScope.launch { coordinator.retry(jobId) }
    }

    fun cancel(jobId: String) {
        coordinator.cancel(jobId)
    }

    fun delete(jobId: String) {
        viewModelScope.launch {
            repository.delete(jobId)
            _messages.send("履歴から削除しました")
        }
    }

    fun clearFinished() {
        viewModelScope.launch {
            repository.deleteFinished()
            _messages.send("完了済みの履歴を削除しました")
        }
    }

    fun notify(message: String) {
        viewModelScope.launch { _messages.send(message) }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as YtDropperApplication
                HistoryViewModel(
                    repository = app.container.downloadRepository,
                    coordinator = app.container.downloadCoordinator,
                )
            }
        }
    }
}
