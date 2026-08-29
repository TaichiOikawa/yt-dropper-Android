package com.taichioikawa.ytdropperandroid.core

import android.content.Context
import android.util.Log
import com.taichioikawa.ytdropperandroid.core.model.VideoFormatOption
import com.taichioikawa.ytdropperandroid.core.model.VideoItem
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.YoutubeDLResponse
import com.yausername.youtubedl_android.mapper.VideoFormat
import com.yausername.youtubedl_android.mapper.VideoInfo
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * 端末上の yt-dlp (youtubedl-android) を扱う唯一の入り口。
 *
 * yt-dropper のサーバー側 `download_routes.py` が担っていた
 * 「動画情報の取得」「プレイリスト展開」「yt-dlp の実行」を Android 上で行う。
 */
object YoutubeDlEngine {

    private const val TAG = "YoutubeDlEngine"

    sealed interface InitState {
        data object NotInitialized : InitState
        data object Initializing : InitState
        data class Ready(val version: String?) : InitState
        data class Failed(val message: String) : InitState
    }

    private val initMutex = Mutex()
    private val _initState = MutableStateFlow<InitState>(InitState.NotInitialized)
    val initState: StateFlow<InitState> = _initState.asStateFlow()

    private var ioDispatcher: CoroutineDispatcher = Dispatchers.IO

    val isReady: Boolean get() = _initState.value is InitState.Ready

    /**
     * Python ランタイム / yt-dlp / ffmpeg / aria2c を展開する。
     * 初回起動時は数秒かかるため、必ずバックグラウンドで呼ぶこと。
     */
    suspend fun initialize(context: Context): Result<Unit> = initMutex.withLock {
        if (_initState.value is InitState.Ready) return@withLock Result.success(Unit)

        val appContext = context.applicationContext
        _initState.value = InitState.Initializing

        val result = withContext(ioDispatcher) {
            runCatching {
                YoutubeDL.init(appContext)
                FFmpeg.init(appContext)
                Aria2c.init(appContext)
                // 16 KB ページの端末では ffmpeg が読み込めないライブラリを差し替える
                FFmpegPageAlignment.alignExtractedLibraries(appContext)
            }
        }

        result.fold(
            onSuccess = {
                val version = runCatching { YoutubeDL.version(appContext) }.getOrNull()
                _initState.value = InitState.Ready(version)
                Log.i(TAG, "yt-dlp initialized (version=$version)")
                Result.success(Unit)
            },
            onFailure = { error ->
                val message = error.message ?: error.javaClass.simpleName
                _initState.value = InitState.Failed(message)
                Log.e(TAG, "failed to initialize yt-dlp", error)
                Result.failure(error)
            },
        )
    }

    /** インストールされている yt-dlp のバージョン (例: 2025.01.15) */
    fun version(context: Context): String? =
        runCatching { YoutubeDL.version(context.applicationContext) }.getOrNull()

    /** 更新チャンネル上のリリース名 */
    fun versionName(context: Context): String? =
        runCatching { YoutubeDL.versionName(context.applicationContext) }.getOrNull()

    /** 動画 1 本のメタデータを取得する */
    suspend fun fetchVideoInfo(
        url: String,
        cookiesFile: File? = null,
        extraArgs: List<String> = emptyList(),
    ): VideoItem = withContext(ioDispatcher) {
        val request = YoutubeDLRequest(url)
            .addOption("--no-playlist")
            .applyCommonOptions(cookiesFile, extraArgs)

        val info = try {
            YoutubeDL.getInfo(request)
        } catch (error: Throwable) {
            throw YtDlpFailure(readableError(error), error)
        }
        info.toVideoItem(url)
    }

    /**
     * プレイリスト URL を含まれる動画 URL の一覧に展開する。
     * yt-dropper の `/api/youtube-playlist` と同じく `--flat-playlist -J` を使う。
     */
    suspend fun expandPlaylist(
        url: String,
        cookiesFile: File? = null,
        extraArgs: List<String> = emptyList(),
    ): List<String> = withContext(ioDispatcher) {
        val request = YoutubeDLRequest(url)
            .addOption("--flat-playlist")
            .addOption("-J")
            .applyCommonOptions(cookiesFile, extraArgs)

        val response: YoutubeDLResponse = try {
            YoutubeDL.execute(request)
        } catch (error: Throwable) {
            throw YtDlpFailure(readableError(error), error)
        }

        val root = runCatching { JSONObject(response.out) }.getOrElse {
            throw YtDlpFailure("プレイリスト情報を解析できませんでした")
        }
        val entries = root.optJSONArray("entries") ?: return@withContext emptyList()
        buildList {
            for (index in 0 until entries.length()) {
                val entry = entries.optJSONObject(index) ?: continue
                val entryUrl = entry.optString("url").takeIf { it.isNotBlank() }
                    ?: entry.optString("webpage_url").takeIf { it.isNotBlank() }
                    ?: entry.optString("id").takeIf { it.isNotBlank() }
                        ?.let { "https://www.youtube.com/watch?v=$it" }
                if (entryUrl != null) add(entryUrl)
            }
        }
    }

    /** 実行中のダウンロードを ID 指定で停止する */
    fun cancel(processId: String): Boolean =
        runCatching { YoutubeDL.destroyProcessById(processId) }.getOrDefault(false)

    internal fun YoutubeDLRequest.applyCommonOptions(
        cookiesFile: File?,
        extraArgs: List<String>,
    ): YoutubeDLRequest = apply {
        addOption("--no-warnings")
        addOption("--ignore-config")
        if (cookiesFile != null && cookiesFile.isFile) {
            addOption("--cookies", cookiesFile.absolutePath)
        }
        if (extraArgs.isNotEmpty()) {
            addCommands(extraArgs)
        }
    }

    /** yt-dlp の stderr から表示に耐えるメッセージを取り出す */
    internal fun readableError(error: Throwable): String {
        val raw = error.message?.trim().orEmpty()
        if (raw.isEmpty()) return error.javaClass.simpleName
        val meaningful = raw.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .lastOrNull { it.startsWith("ERROR:") }
            ?: raw.lines().map { it.trim() }.lastOrNull { it.isNotEmpty() }
            ?: raw
        return meaningful.removePrefix("ERROR:").trim().take(500)
    }
}

/** yt-dlp 実行時のエラー。メッセージはそのまま UI に出せる。 */
class YtDlpFailure(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * yt-dropper の `get_video_info()` と同じ整形を行う。
 * 画質 (height) ごとに最良の映像フォーマットを 1 つ選び、
 * 最良の音声フォーマットのサイズを足して合計サイズの目安とする。
 */
internal fun VideoInfo.toVideoItem(requestedUrl: String): VideoItem {
    val allFormats = formats.orEmpty()

    val bestByHeight = LinkedHashMap<Int, VideoFormat>()
    var bestAudio: VideoFormat? = null

    for (format in allFormats) {
        val hasVideo = format.vcodec != null && format.vcodec != "none"
        if (format.height > 0 && hasVideo) {
            val current = bestByHeight[format.height]
            if (current == null || format.isBetterVideoThan(current)) {
                bestByHeight[format.height] = format
            }
        }
        val hasAudio = format.acodec != null && format.acodec != "none"
        if (hasAudio) {
            val current = bestAudio
            if (current == null || format.abr > current.abr) {
                bestAudio = format
            }
        }
    }

    val audioSizeKb = bestAudio?.sizeKb(duration)

    val options = bestByHeight.values
        .map { format ->
            val videoSizeKb = format.sizeKb(duration)
            VideoFormatOption(
                id = format.formatId.orEmpty(),
                label = "${format.height}p",
                height = format.height,
                sizeKb = if (videoSizeKb == null) null else videoSizeKb + (audioSizeKb ?: 0.0),
            )
        }
        .filter { it.id.isNotEmpty() }
        .sortedByDescending { it.height }

    return VideoItem(
        id = id ?: webpageUrl ?: requestedUrl,
        url = webpageUrl ?: requestedUrl,
        title = (title ?: fulltitle)?.takeIf { it.isNotBlank() } ?: requestedUrl,
        thumbnail = thumbnail.orEmpty(),
        durationSeconds = duration,
        uploader = uploader.orEmpty(),
        formats = options,
        audioSizeKb = audioSizeKb,
    )
}

/** 映像のみのフォーマットか (yt-dlp は音声が無いとき acodec を "none" にする) */
private val VideoFormat.isVideoOnly: Boolean get() = acodec == null || acodec == "none"

/**
 * 同じ画質で候補が複数あるときにどちらを残すか。
 *
 * ダウンロード時は yt-dropper と同じく `{format_id}+bestaudio/best` で音声を足すため、
 * 音声入りの progressive フォーマット (YouTube の 18 など) を選ぶと音声トラックが二重になる。
 * まず映像のみを優先し、条件が同じなら合計ビットレートが高い方を採る。
 */
private fun VideoFormat.isBetterVideoThan(other: VideoFormat): Boolean =
    if (isVideoOnly != other.isVideoOnly) isVideoOnly else tbr > other.tbr

private fun VideoFormat.sizeKb(durationSeconds: Int): Double? {
    val bytes = when {
        fileSize > 0 -> fileSize
        fileSizeApproximate > 0 -> fileSizeApproximate
        // どちらも無いフォーマットがある (YouTube の映像のみ DASH など)。
        // yt-dlp が `~ 12.34MiB` と出すときと同じくビットレートから見積もる。
        // tbr / abr の単位は kbit/s (K = 1000) なので 1 秒あたり 125 バイト。
        else -> {
            val bitrateKbps = if (tbr > 0) tbr else abr
            if (bitrateKbps <= 0 || durationSeconds <= 0) return null
            bitrateKbps.toLong() * durationSeconds * 125L
        }
    }
    return bytes / 1024.0
}
