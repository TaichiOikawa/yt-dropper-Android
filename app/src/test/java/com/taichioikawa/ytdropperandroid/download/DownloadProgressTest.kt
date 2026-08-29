package com.taichioikawa.ytdropperandroid.download

import com.taichioikawa.ytdropperandroid.data.db.DownloadJob
import com.taichioikawa.ytdropperandroid.data.db.DownloadStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadProgressTest {

    @Test
    fun `download lines switch to downloading`() {
        assertEquals(
            DownloadStage.DOWNLOADING,
            detectStage("[download] Destination: /cache/media.f137.mp4", DownloadStage.PREPARING),
        )
        assertEquals(
            DownloadStage.DOWNLOADING,
            detectStage("[download]  12.3% of 10.00MiB at 1.00MiB/s ETA 00:09", DownloadStage.DOWNLOADING),
        )
    }

    @Test
    fun `the stage never goes back once post processing started`() {
        // 変換のあとにサムネイルの取得で [download] 行が出ても巻き戻さない
        assertEquals(
            DownloadStage.PROCESSING,
            detectStage("[download] Destination: /cache/media.webp", DownloadStage.PROCESSING),
        )
        assertEquals(
            DownloadStage.SAVING,
            detectStage("[ffmpeg] Merging", DownloadStage.SAVING),
        )
    }

    @Test
    fun `post processing lines switch to processing`() {
        val lines = listOf(
            "[Merger] Merging formats into \"/cache/media.mp4\"",
            "[ExtractAudio] Destination: /cache/media.mp3",
            "[EmbedThumbnail] mp3 file is now embedded",
            "[FixupM4a] Correcting container",
            "size=    1024kB time=00:00:10.00 bitrate=838.9kbits/s",
        )
        for (line in lines) {
            assertEquals(line, DownloadStage.PROCESSING, detectStage(line, DownloadStage.DOWNLOADING))
        }
    }

    @Test
    fun `unrelated lines keep the current stage`() {
        assertEquals(
            DownloadStage.DOWNLOADING,
            detectStage("[youtube] abc123: Downloading webpage", DownloadStage.DOWNLOADING),
        )
        assertEquals(DownloadStage.PROCESSING, detectStage("", DownloadStage.PROCESSING))
    }

    @Test
    fun `live progress only overrides active jobs`() {
        val live = DownloadProgress(42f, 30, DownloadStage.DOWNLOADING)
        val active = job(DownloadStatus.DOWNLOADING, progress = 10f)
        assertEquals(42f, active.withLiveProgress(live).progress, 0.001f)
        assertEquals(30L, active.withLiveProgress(live).etaSeconds)

        val done = job(DownloadStatus.DONE, progress = 100f)
        assertEquals(100f, done.withLiveProgress(live).progress, 0.001f)
        assertEquals(10f, active.withLiveProgress(null).progress, 0.001f)
    }

    @Test
    fun `parseStreamCount counts merged formats`() {
        assertEquals(
            2,
            parseStreamCount("[info] abc123: Downloading 1 format(s): 137+140"),
        )
        assertEquals(1, parseStreamCount("[info] abc123: Downloading 1 format(s): 22"))
        assertEquals(null, parseStreamCount("[download] Destination: /cache/media.f137.mp4"))
    }

    @Test
    fun `progress never decreases when the estimate fluctuates`() {
        val tracker = DownloadProgressTracker()
        tracker.onLine("[info] abc123: Downloading 1 format(s): 22", -1f, -1)
        tracker.onLine("[download] Destination: /cache/media.mp4", -1f, -1)

        val first = tracker.onLine("[download]  50.0% of ~ 12.00MiB at 1.00MiB/s ETA 00:06", 50f, 6)
        val dip = tracker.onLine("[download]  46.0% of ~ 13.00MiB at 1.00MiB/s ETA 00:07", 46f, 7)
        val recovered = tracker.onLine("[download]  52.0% of ~ 13.00MiB at 1.00MiB/s ETA 00:06", 52f, 6)

        assertEquals(47.5f, first.progress, 0.01f)
        assertEquals(47.5f, dip.progress, 0.01f)
        assertEquals(49.4f, recovered.progress, 0.01f)
    }

    @Test
    fun `each stream gets its own range`() {
        val tracker = DownloadProgressTracker()
        tracker.onLine("[info] abc123: Downloading 1 format(s): 137+140", -1f, -1)

        tracker.onLine("[download] Destination: /cache/media.f137.mp4", -1f, -1)
        val video = tracker.onLine("[download] 100.0% of 12.00MiB at 1.00MiB/s ETA 00:00", 100f, 0)
        assertEquals(47.5f, video.progress, 0.01f)

        // 新しいストリームの開始行では直前の 100% が繰り越されてくる
        val destination = tracker.onLine("[download] Destination: /cache/media.f140.m4a", 100f, 0)
        assertEquals(47.5f, destination.progress, 0.01f)

        val audio = tracker.onLine("[download]  50.0% of 1.00MiB at 1.00MiB/s ETA 00:01", 50f, 1)
        assertEquals(71.25f, audio.progress, 0.01f)
    }

    @Test
    fun `subtitle destinations do not start a new stream`() {
        val tracker = DownloadProgressTracker()
        tracker.onLine("[info] abc123: Downloading 1 format(s): 22", -1f, -1)
        tracker.onLine("[download] Destination: /cache/media.ja.vtt", -1f, -1)
        tracker.onLine("[download] 100.0% of 12.00KiB at 1.00MiB/s ETA 00:00", 100f, 0)
        tracker.onLine("[download] Destination: /cache/media.mp4", 100f, 0)

        val media = tracker.onLine("[download]  10.0% of 12.00MiB at 1.00MiB/s ETA 00:10", 10f, 10)
        assertEquals(9.5f, media.progress, 0.01f)
    }

    @Test
    fun `an unexpected extra stream does not push the bar backwards`() {
        // `Downloading N format(s)` を取り逃がすと 1 本目で区間を使い切ってしまうが、
        // そのあと 2 本目に入っても表示が戻らないことは守る
        val tracker = DownloadProgressTracker()
        tracker.onLine("[download] Destination: /cache/media.f137.mp4", -1f, -1)
        val video = tracker.onLine("[download] 100.0% of 12.00MiB at 1.00MiB/s ETA 00:00", 100f, 0)
        tracker.onLine("[download] Destination: /cache/media.f140.m4a", 100f, 0)

        val audio = tracker.onLine("[download]  50.0% of 1.00MiB at 1.00MiB/s ETA 00:01", 50f, 1)
        assertEquals(DOWNLOAD_SHARE, video.progress, 0.01f)
        assertEquals(video.progress, audio.progress, 0.01f)
    }

    @Test
    fun `the download step fills over its own range`() {
        val tracker = DownloadProgressTracker()
        tracker.onLine("[info] abc123: Downloading 1 format(s): 22", -1f, -1)
        tracker.onLine("[download] Destination: /cache/media.mp4", -1f, -1)

        val half = tracker.onLine("[download]  50.0% of 12.00MiB at 1.00MiB/s ETA 00:06", 50f, 6)
        assertEquals(DownloadStep.DOWNLOAD, half.step)
        assertEquals(0.5f, half.fillOf(DownloadStep.DOWNLOAD)!!, 0.01f)
        assertEquals(0f, half.fillOf(DownloadStep.CONVERT)!!, 0.01f)
        assertEquals(0f, half.fillOf(DownloadStep.SAVE)!!, 0.01f)

        val done = tracker.onLine("[download] 100.0% of 12.00MiB at 1.00MiB/s ETA 00:00", 100f, 0)
        assertEquals(1f, done.fillOf(DownloadStep.DOWNLOAD)!!, 0.01f)
    }

    @Test
    fun `converting marks the download step done and runs undetermined`() {
        val tracker = DownloadProgressTracker()
        tracker.onLine("[info] abc123: Downloading 1 format(s): 137+140", -1f, -1)
        tracker.onLine("[download] Destination: /cache/media.f137.mp4", -1f, -1)
        tracker.onLine("[download]  30.0% of 12.00MiB at 1.00MiB/s ETA 00:10", 30f, 10)

        val merging = tracker.onLine("[Merger] Merging formats", 30f, 10)
        assertEquals(DownloadStep.CONVERT, merging.step)
        assertEquals(StepState.DONE, merging.stateOf(DownloadStep.DOWNLOAD))
        assertEquals(StepState.PENDING, merging.stateOf(DownloadStep.SAVE))
        assertEquals(1f, merging.fillOf(DownloadStep.DOWNLOAD)!!, 0.01f)
        // ffmpeg の進み具合は割合にできないので不定のバーになる
        assertEquals(null, merging.fillOf(DownloadStep.CONVERT))
    }

    @Test
    fun `saving fills only the last step`() {
        val saving = DownloadProgress(
            progress = MAX_ACTIVE_PROGRESS,
            etaSeconds = 0,
            stage = DownloadStage.SAVING,
            stepProgress = 40f,
        )
        assertEquals(1f, saving.fillOf(DownloadStep.DOWNLOAD)!!, 0.01f)
        assertEquals(1f, saving.fillOf(DownloadStep.CONVERT)!!, 0.01f)
        assertEquals(0.4f, saving.fillOf(DownloadStep.SAVE)!!, 0.01f)
        assertEquals(StepState.ACTIVE, saving.stateOf(DownloadStep.SAVE))
    }

    @Test
    fun `only visible changes are worth publishing`() {
        val base = DownloadProgress(40.2f, 10, DownloadStage.DOWNLOADING)
        assertTrue(base.isVisiblyDifferentFrom(null))
        assertFalse(base.isVisiblyDifferentFrom(base.copy(progress = 40.4f, etaSeconds = 9)))
        assertTrue(base.isVisiblyDifferentFrom(base.copy(progress = 41.2f)))
        assertTrue(base.isVisiblyDifferentFrom(base.copy(stage = DownloadStage.PROCESSING)))
        assertTrue(base.isVisiblyDifferentFrom(base.copy(stepProgress = 12f)))
    }

    @Test
    fun `post processing pins the bar just below the end`() {
        val tracker = DownloadProgressTracker()
        tracker.onLine("[info] abc123: Downloading 1 format(s): 137+140", -1f, -1)
        tracker.onLine("[download] Destination: /cache/media.f137.mp4", -1f, -1)
        tracker.onLine("[download]  30.0% of 12.00MiB at 1.00MiB/s ETA 00:10", 30f, 10)

        val merging = tracker.onLine("[Merger] Merging formats into \"/cache/media.mp4\"", 30f, 10)
        assertEquals(PROCESSING_PROGRESS, merging.progress, 0.01f)
        assertEquals(DownloadStage.PROCESSING, merging.stage)
        assertEquals(0L, merging.etaSeconds)
    }

    private fun job(status: DownloadStatus, progress: Float) = DownloadJob(
        id = "id",
        url = "https://youtu.be/a",
        title = "title",
        status = status,
        progress = progress,
    )
}
