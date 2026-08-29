package com.taichioikawa.ytdropperandroid.download

import com.taichioikawa.ytdropperandroid.data.db.DownloadJob
import kotlin.math.roundToInt

/**
 * 画面に出す 3 つのステップ。宣言順がそのまま進行順。
 * ダウンロード -> 変換 (結合 / mp3 への変換) -> 端末への保存。
 */
enum class DownloadStep(val label: String) {
    DOWNLOAD("DOWNLOAD"),
    CONVERT("CONVERT"),
    SAVE("SAVE"),
}

/**
 * 実行中のジョブが今どの工程にいるか。yt-dlp の出力行から判定する。
 * 宣言順がそのまま進行順なので、比較して後戻りを防げる。
 */
enum class DownloadStage(val label: String, val step: DownloadStep) {
    PREPARING("PREPARING...", DownloadStep.DOWNLOAD),
    DOWNLOADING("DOWNLOADING...", DownloadStep.DOWNLOAD),
    PROCESSING("PROCESSING...", DownloadStep.CONVERT),
    SAVING("SAVING...", DownloadStep.SAVE),
}

/** ステップ 1 つの表示状態 */
enum class StepState { PENDING, ACTIVE, DONE }

/**
 * Room を経由しない、実行中プロセスのリアルタイム進捗。
 * yt-dlp の出力 1 行ごとに更新されるので、間引きが必要な DB 書き込みとは別に持つ。
 */
data class DownloadProgress(
    val progress: Float,
    val etaSeconds: Long,
    val stage: DownloadStage,
    /**
     * 今のステップの中での進み具合 (0..100)。
     * 割合を出せないとき (ffmpeg の変換など) は -1 で、画面では不定のバーにする。
     */
    val stepProgress: Float = -1f,
) {
    val step: DownloadStep get() = stage.step

    fun stateOf(target: DownloadStep): StepState = when {
        target.ordinal < step.ordinal -> StepState.DONE
        target == step -> StepState.ACTIVE
        else -> StepState.PENDING
    }

    /**
     * ステップ [target] のバーの満たし具合 (0..1)。
     * `null` は割合が出せないことを表し、画面では不定のバーにする。
     */
    fun fillOf(target: DownloadStep): Float? = when (stateOf(target)) {
        StepState.DONE -> 1f
        StepState.PENDING -> 0f
        StepState.ACTIVE -> stepProgress.takeIf { it >= 0f }?.div(100f)?.coerceIn(0f, 1f)
    }
}

/** ダウンロード中に表示してよい進捗の上限。100% は全工程が終わってから出す。 */
const val MAX_ACTIVE_PROGRESS = 99f

/** ダウンロードに割り当てる範囲。残りは変換と端末への保存のために空けておく。 */
const val DOWNLOAD_SHARE = 95f

/** 変換 (ffmpeg) 中に表示する進捗。ffmpeg の進み具合は割合にできないので固定値。 */
const val PROCESSING_PROGRESS = 97f

/** 表示用に、DB のジョブへリアルタイム進捗を重ねる */
fun DownloadJob.withLiveProgress(live: DownloadProgress?): DownloadJob =
    if (live == null || !status.isActive) {
        this
    } else {
        copy(progress = live.progress, etaSeconds = live.etaSeconds)
    }

/**
 * 画面上で見分けがつく変化か。yt-dlp は 1 秒に何十行も吐くので、
 * 表示が変わらない更新まで流すと一覧全体の再コンポーズを無駄に繰り返すことになる。
 */
fun DownloadProgress.isVisiblyDifferentFrom(other: DownloadProgress?): Boolean =
    other == null ||
        stage != other.stage ||
        progress.roundToInt() != other.progress.roundToInt() ||
        stepProgress.roundToInt() != other.stepProgress.roundToInt()

/**
 * yt-dlp の出力から、後戻りしない 0..[MAX_ACTIVE_PROGRESS] の進捗を組み立てる。
 *
 * yt-dlp の生の割合をそのまま出すと 2 つの理由で数字が減る。
 * - 映像と音声はそれぞれ別に 0→100% で報告される
 * - 合計サイズが推定値 (`of ~ 12.34MiB`) のときは同じストリーム内でも割合が前後する
 *
 * そこでストリームごとに区間を割り当てたうえで、直前の値を下回らないようにする。
 * yt-dlp の標準出力を読むスレッドからのみ呼ばれる前提で、同期は取っていない。
 */
class DownloadProgressTracker {

    private var streamCount = 1
    private var streamIndex = 0
    private var seenDestination = false
    /** 今ダウンロードしているのが本体か (字幕やサムネイルなら false) */
    private var inMediaStream = true
    private var overall = 0f
    private var stage = DownloadStage.PREPARING
    /** 本体の進捗行から読んだ最後の残り時間。他の行では更新しない。 */
    private var eta = -1L

    fun onLine(line: String, rawProgress: Float, etaSeconds: Long): DownloadProgress {
        val trimmed = line.trim()
        parseStreamCount(trimmed)?.let { streamCount = maxOf(it, streamIndex + 1) }
        if (isDestination(trimmed)) {
            inMediaStream = isMediaFile(trimmed)
            if (inMediaStream) {
                if (seenDestination) streamIndex++ else seenDestination = true
                // `Downloading N format(s)` を取り逃がしても区間が破綻しないようにする
                streamCount = maxOf(streamCount, streamIndex + 1)
            }
        }
        stage = detectStage(trimmed, stage)

        val isMediaProgress =
            stage == DownloadStage.DOWNLOADING && inMediaStream && isProgressLine(trimmed)
        if (isMediaProgress && etaSeconds >= 0) eta = etaSeconds

        val candidate = when {
            stage == DownloadStage.SAVING -> MAX_ACTIVE_PROGRESS
            stage == DownloadStage.PROCESSING -> PROCESSING_PROGRESS
            // 割合を含まない行では直前の値が繰り越されてくるので、そのまま使わない
            isMediaProgress -> segmentProgress(rawProgress)
            else -> overall
        }
        overall = maxOf(overall, candidate).coerceIn(0f, MAX_ACTIVE_PROGRESS)

        return DownloadProgress(
            progress = overall,
            etaSeconds = if (stage == DownloadStage.DOWNLOADING) eta else 0,
            stage = stage,
            // 変換の進み具合は ffmpeg からは割合で取れないので不定のままにする
            stepProgress = if (stage.step == DownloadStep.DOWNLOAD) {
                (overall / DOWNLOAD_SHARE * 100f).coerceIn(0f, 100f)
            } else {
                -1f
            },
        )
    }

    /** ストリーム 1 本分の割合を、そのストリームに割り当てた区間へ写す */
    private fun segmentProgress(rawProgress: Float): Float {
        if (rawProgress < 0f) return overall
        val index = streamIndex.coerceIn(0, streamCount - 1)
        val span = DOWNLOAD_SHARE / streamCount
        return index * span + span * (rawProgress.coerceIn(0f, 100f) / 100f)
    }
}

/**
 * `[info] xyz: Downloading 1 format(s): 137+140` から実際に落とすストリーム数を読む。
 * `+` で結合されたフォーマットはその数だけ順番にダウンロードされる。
 */
fun parseStreamCount(line: String): Int? {
    val ids = STREAM_COUNT_REGEX.find(line)?.groupValues?.get(1) ?: return null
    return ids.split(",")
        .sumOf { group -> group.split("+").count { it.isNotBlank() } }
        .takeIf { it > 0 }
}

private val STREAM_COUNT_REGEX = Regex("""Downloading \d+ format\(s\): (.+)""")

/** 割合を含む進捗行か (`[download]  46.3% of ...` / aria2c の `[#abc123 ... (46%) ...]`) */
private fun isProgressLine(line: String): Boolean =
    line.contains('%') && (line.startsWith("[download]") || line.startsWith("[#"))

/** ダウンロード先が決まった行か */
private fun isDestination(line: String): Boolean = line.startsWith("[download] Destination:")

/**
 * 書き出し先が本体のファイルか。字幕やサムネイルの取得も `Destination:` を出すので、
 * それらはストリームとして数えず、割合も本体の進捗には混ぜない。
 */
private fun isMediaFile(line: String): Boolean {
    val extension = line.substringAfter("Destination:").trim()
        .substringAfterLast('.', "")
        .lowercase()
    return extension !in NON_MEDIA_EXTENSIONS
}

private val NON_MEDIA_EXTENSIONS = setOf(
    "vtt", "srt", "ass", "lrc", "ttml", "srv1", "srv2", "srv3",
    "json", "jpg", "jpeg", "png", "webp", "description",
)

/**
 * yt-dlp / ffmpeg の出力 1 行から工程を判定する。
 * 判定できない行 (`[youtube] ...` など) では直前の工程を保つ。
 *
 * 工程は後戻りさせない。ffmpeg のあとにサムネイルの取得で `[download]` 行が出ることがあり、
 * そのたびに表示が「変換中」から「ダウンロード中」へ巻き戻ってしまうため。
 */
fun detectStage(line: String, current: DownloadStage): DownloadStage {
    val trimmed = line.trim()
    val detected = when {
        trimmed.isEmpty() -> return current
        trimmed.startsWith("[download]") -> DownloadStage.DOWNLOADING
        POST_PROCESS_PREFIXES.any { trimmed.startsWith(it) } -> DownloadStage.PROCESSING
        // ffmpeg 自体の進捗行
        trimmed.startsWith("size=") || trimmed.startsWith("frame=") -> DownloadStage.PROCESSING
        else -> return current
    }
    return maxOf(current, detected)
}

private val POST_PROCESS_PREFIXES = listOf(
    "[ffmpeg]",
    "[Merger]",
    "[ExtractAudio]",
    "[VideoConvertor]",
    "[VideoRemuxer]",
    "[EmbedThumbnail]",
    "[EmbedSubtitle]",
    "[SubtitlesConvertor]",
    "[ThumbnailsConvertor]",
    "[Metadata]",
    "[MoveFiles]",
    "[Fixup",
)
