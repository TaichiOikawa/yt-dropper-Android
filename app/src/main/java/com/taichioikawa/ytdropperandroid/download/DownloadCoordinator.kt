package com.taichioikawa.ytdropperandroid.download

import android.content.Context
import android.util.Log
import com.taichioikawa.ytdropperandroid.core.YoutubeDlEngine
import com.taichioikawa.ytdropperandroid.core.model.DownloadFormat
import com.taichioikawa.ytdropperandroid.core.model.VideoFormatOption
import com.taichioikawa.ytdropperandroid.core.model.VideoItem
import com.taichioikawa.ytdropperandroid.data.AppSettings
import com.taichioikawa.ytdropperandroid.data.DownloadRepository
import com.taichioikawa.ytdropperandroid.data.SettingsRepository
import com.taichioikawa.ytdropperandroid.data.db.DownloadJob
import com.taichioikawa.ytdropperandroid.data.db.DownloadStatus
import com.taichioikawa.ytdropperandroid.util.parseArguments
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * ダウンロードのキュー・同時実行数制御・yt-dlp の実行を担当する。
 *
 * yt-dropper のサーバー側にあった `_download_slots` / `_pending_download_jobs`
 * と同じ考え方で、同時実行数を超えた分は待機列に積む。
 */
class DownloadCoordinator(
    private val context: Context,
    private val repository: DownloadRepository,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
) {

    private val exporter = MediaStoreExporter(context)
    private val notifications = DownloadNotifications(context)

    private val mutex = Mutex()
    private val pending = ArrayDeque<String>()
    private val running = mutableMapOf<String, Job>()

    private val _hasWork = MutableStateFlow(false)

    /** キューまたは実行中のジョブが 1 件でもあるか */
    val hasWork: StateFlow<Boolean> = _hasWork.asStateFlow()

    private val _liveProgress = MutableStateFlow<Map<String, DownloadProgress>>(emptyMap())

    /**
     * ジョブ ID -> リアルタイム進捗。yt-dlp の出力 1 行ごとに更新するので、
     * UI はこちらを見れば DB の書き込み間隔に引きずられずに済む。
     */
    val liveProgress: StateFlow<Map<String, DownloadProgress>> = _liveProgress.asStateFlow()

    private fun publishProgress(jobId: String, snapshot: DownloadProgress) {
        _liveProgress.update { it + (jobId to snapshot) }
    }

    private fun clearProgress(jobId: String) {
        _liveProgress.update { it - jobId }
    }

    /** 動画 1 本をキューに積む。戻り値はジョブ ID。 */
    suspend fun enqueue(
        item: VideoItem,
        format: DownloadFormat,
        formatOption: VideoFormatOption?,
    ): String {
        val jobId = UUID.randomUUID().toString()
        val job = DownloadJob(
            id = jobId,
            url = item.url,
            title = item.title,
            thumbnail = item.thumbnail,
            uploader = item.uploader,
            durationSeconds = item.durationSeconds,
            format = format,
            formatId = formatOption?.id?.takeIf { format == DownloadFormat.MP4 },
            formatLabel = formatOption?.label?.takeIf { format == DownloadFormat.MP4 },
            status = DownloadStatus.QUEUED,
        )
        repository.insert(job)
        submit(jobId)
        return jobId
    }

    /** 失敗・中断したジョブをもう一度キューに積む */
    suspend fun retry(jobId: String) {
        val job = repository.find(jobId) ?: return
        if (job.status.isActive) return
        repository.update(
            job.copy(
                status = DownloadStatus.QUEUED,
                progress = 0f,
                etaSeconds = -1,
                error = null,
            ),
        )
        submit(jobId)
    }

    private suspend fun submit(jobId: String) {
        mutex.withLock {
            if (running.containsKey(jobId) || pending.contains(jobId)) return@withLock
            pending.addLast(jobId)
            _hasWork.value = true
        }
        DownloadService.start(context)
        pump()
    }

    /** 空きスロットがある限り待機列から取り出して実行する */
    private suspend fun pump() {
        val limit = runCatching { settings.current().maxConcurrentDownloads }
            .getOrDefault(AppSettings.DEFAULT_CONCURRENCY)

        val started = mutableListOf<Pair<String, Job>>()
        mutex.withLock {
            while (running.size < limit && pending.isNotEmpty()) {
                val jobId = pending.removeFirst()
                val coroutine = scope.launch { executeJob(jobId) }
                running[jobId] = coroutine
                started.add(jobId to coroutine)
            }
            _hasWork.value = running.isNotEmpty() || pending.isNotEmpty()
        }

        for ((jobId, coroutine) in started) {
            coroutine.invokeOnCompletion {
                scope.launch { onJobFinished(jobId) }
            }
        }
    }

    private suspend fun onJobFinished(jobId: String) {
        mutex.withLock {
            running.remove(jobId)
            _hasWork.value = running.isNotEmpty() || pending.isNotEmpty()
        }
        pump()
    }

    /** 実行中・待機中のジョブを中断する */
    fun cancel(jobId: String) {
        scope.launch {
            // 完了直後の STOP や通知からの一括中断で、保存済みのジョブを塗り潰さない
            if (repository.find(jobId)?.status?.isFinished == true) return@launch
            val isRunning = mutex.withLock {
                pending.remove(jobId)
                running.containsKey(jobId)
            }
            repository.updateStatus(jobId, DownloadStatus.CANCELED, "ユーザーによって中断されました")
            clearProgress(jobId)
            if (isRunning) {
                // yt-dlp のプロセスを落とすと execute() が CanceledException を投げて終了する
                withContext(Dispatchers.IO) { YoutubeDlEngine.cancel(jobId) }
            }
            mutex.withLock {
                _hasWork.value = running.isNotEmpty() || pending.isNotEmpty()
            }
        }
    }

    fun cancelAll() {
        scope.launch {
            val ids = mutex.withLock { pending.toList() + running.keys.toList() }
            ids.forEach { cancel(it) }
        }
    }

    private suspend fun executeJob(jobId: String) {
        val job = repository.find(jobId) ?: return
        val appSettings = runCatching { settings.current() }.getOrDefault(AppSettings())

        repository.updateStatus(jobId, DownloadStatus.DOWNLOADING, null)
        repository.updateProgress(jobId, 0f, -1)
        publishProgress(jobId, DownloadProgress(0f, -1, DownloadStage.PREPARING))

        val workDir = File(context.cacheDir, "downloads/$jobId")
        workDir.deleteRecursively()
        workDir.mkdirs()

        try {
            if (!YoutubeDlEngine.isReady) {
                YoutubeDlEngine.initialize(context).getOrThrow()
            }

            val cookies = settings.cookiesFileIfEnabled()
            val request = buildRequest(job, workDir, appSettings, cookies)

            // UI へはコールバックのたびに流し、DB へは間引いて書く。
            // Room への書き込みが進捗表示の更新間隔を決めてしまわないようにするため。
            val progressWrites = Channel<DownloadProgress>(Channel.CONFLATED)
            val progressWriter = scope.launch {
                for (snapshot in progressWrites) {
                    repository.updateProgress(jobId, snapshot.progress, snapshot.etaSeconds)
                    delay(DB_WRITE_INTERVAL_MS)
                }
            }

            try {
                // 生の割合は映像/音声ごとに 0 へ戻り、推定サイズ次第で前後もするので、
                // 単調増加へならすのは DownloadProgressTracker に任せる
                val tracker = DownloadProgressTracker()
                // 出力 1 行ごとに StateFlow を更新すると一覧全体が作り直されるので、
                // 表示が変わる (整数 % か工程が動く) ときだけ流す
                var published: DownloadProgress? = null
                withContext(Dispatchers.IO) {
                    YoutubeDL.execute(request, jobId) { progress, eta, line ->
                        val snapshot = tracker.onLine(line, progress, eta)
                        if (snapshot.isVisiblyDifferentFrom(published)) {
                            published = snapshot
                            publishProgress(jobId, snapshot)
                            progressWrites.trySend(snapshot)
                        }
                    }
                }
            } finally {
                progressWrites.close()
                withContext(NonCancellable) { progressWriter.cancelAndJoin() }
            }

            // ここから先は端末への書き出し。まだ 100% にはしない。
            var saving = DownloadProgress(MAX_ACTIVE_PROGRESS, 0, DownloadStage.SAVING, 0f)
            publishProgress(jobId, saving)
            repository.updateProgress(jobId, MAX_ACTIVE_PROGRESS, 0)

            val produced = findOutputFile(workDir, job.format)
                ?: throw IllegalStateException("ダウンロードは完了しましたがファイルが見つかりませんでした")

            val export = withContext(Dispatchers.IO) {
                exporter.export(
                    source = produced,
                    baseName = job.title,
                    format = job.format,
                    location = appSettings.saveLocation,
                    subDirectory = appSettings.saveSubDirectory,
                    onProgress = { copied, total ->
                        if (total <= 0) return@export
                        val next = saving.copy(stepProgress = copied * 100f / total)
                        if (next.isVisiblyDifferentFrom(saving)) {
                            saving = next
                            publishProgress(jobId, next)
                        }
                    },
                )
            }

            val current = repository.find(jobId)
            if (current?.status == DownloadStatus.CANCELED) return

            repository.update(
                (current ?: job).copy(
                    status = DownloadStatus.DONE,
                    progress = 100f,
                    etaSeconds = 0,
                    error = if (export.uri == null) "端末への保存に失敗しました" else null,
                    fileName = export.displayName,
                    fileSizeBytes = export.sizeBytes,
                    savedUri = export.uri?.toString(),
                ),
            )
            notifications.notifyCompleted(job.copy(fileName = export.displayName), export.uri)
        } catch (error: CancellationException) {
            withContext(NonCancellable) {
                repository.updateStatus(jobId, DownloadStatus.CANCELED, "中断されました")
            }
            throw error
        } catch (error: YoutubeDL.CanceledException) {
            repository.updateStatus(jobId, DownloadStatus.CANCELED, "中断されました")
        } catch (error: InterruptedException) {
            repository.updateStatus(jobId, DownloadStatus.CANCELED, "中断されました")
        } catch (error: Throwable) {
            val message = YoutubeDlEngine.readableError(error)
            Log.e(TAG, "download failed: $jobId", error)
            repository.updateStatus(jobId, DownloadStatus.ERROR, message)
            notifications.notifyFailed(job, message)
        } finally {
            clearProgress(jobId)
            withContext(Dispatchers.IO + NonCancellable) {
                workDir.deleteRecursively()
            }
        }
    }

    private fun buildRequest(
        job: DownloadJob,
        workDir: File,
        appSettings: AppSettings,
        cookies: File?,
    ): YoutubeDLRequest {
        val request = YoutubeDLRequest(job.url)
            .addOption("--no-playlist")
            .addOption("--newline")
            .addOption("--no-warnings")
            .addOption("--ignore-config")
            .addOption("-o", File(workDir, "$OUTPUT_BASE_NAME.%(ext)s").absolutePath)

        if (cookies != null) {
            request.addOption("--cookies", cookies.absolutePath)
        }

        when (job.format) {
            DownloadFormat.MP3 -> {
                request.addOption("-x")
                    .addOption("--audio-format", "mp3")
                    .addOption("--audio-quality", "0")
                    .addOption("-S", "acodec:aac")
            }

            DownloadFormat.MP4 -> {
                // 画質は yt-dropper の download_routes.py と同じく、画面で選んだ
                // フォーマット ID をそのまま -f に渡して指定する。
                // 音声は別ストリームなので +bestaudio で足し、ID が使えなければ best に落とす。
                val selector = job.formatId
                    ?.takeIf { it.isNotBlank() }
                    ?.let { "$it+bestaudio/best" }
                    ?: "bestvideo+bestaudio/best"
                request.addOption("-f", selector)
                    .addOption("--merge-output-format", "mp4")
                    .addOption("-S", "acodec:aac")
                if (appSettings.writeSubtitles) {
                    request.addOption("--embed-subs")
                        .addOption("--sub-langs", "ja,en")
                }
            }
        }

        if (appSettings.embedThumbnail) {
            request.addOption("--embed-thumbnail")
        }

        val extraArgs = parseArguments(appSettings.customArguments)
        if (extraArgs.isNotEmpty()) {
            request.addCommands(extraArgs)
        }
        return request
    }

    /** 出力ディレクトリから最終ファイルを 1 つ選ぶ */
    private fun findOutputFile(workDir: File, format: DownloadFormat): File? {
        val files = workDir.listFiles()?.filter { it.isFile && it.length() > 0 }.orEmpty()
        if (files.isEmpty()) return null
        // 結合に失敗すると media.f137.mp4 のような中間ファイルが残るので、
        // まず yt-dlp に指示した出力名そのものを探す
        val expected = "$OUTPUT_BASE_NAME.${format.extension}"
        return files.firstOrNull { it.name.equals(expected, ignoreCase = true) }
            ?: files.firstOrNull { it.extension.equals(format.extension, ignoreCase = true) }
            ?: files.maxByOrNull { it.length() }
    }

    companion object {
        private const val TAG = "DownloadCoordinator"

        /** yt-dlp に指示する一時出力のファイル名 (拡張子は yt-dlp が決める) */
        private const val OUTPUT_BASE_NAME = "media"

        /**
         * DB へ進捗を書き込む最短間隔。画面表示は [liveProgress] 側で即時更新するので、
         * こちらは通知とプロセス再起動時の復元用として控えめでよい。
         */
        private const val DB_WRITE_INTERVAL_MS = 1_000L
    }
}
