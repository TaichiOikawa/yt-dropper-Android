package com.taichioikawa.ytdropperandroid.core

import android.content.Context
import android.system.Os
import android.system.OsConstants
import android.util.Log
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * youtubedl-android が展開する ffmpeg パッケージのうち、libwebp 系の 5 つだけが
 * 4 KB ページ前提でビルドされている (Termux の libwebp 1.6.0-rc1 をそのまま同梱しているため)。
 * ページサイズが 16 KB の端末ではリンカが
 * `program alignment (4096) cannot be smaller than system page size (16384)` で読み込みを拒み、
 * ffmpeg / ffprobe が一切起動できない。yt-dlp からは
 * `Postprocessing: ffprobe and ffmpeg not found` として見える。
 *
 * `android:pageSizeCompat` は自プロセスにしか効かず、ProcessBuilder で起動する
 * ffmpeg の子プロセスには引き継がれないので使えない。
 * 代わりに同じバージョンを 16 KB 境界でビルドし直したものを jniLibs に同梱し
 * (`app/src/main/jniLibs/<abi>/`、エクスポートするシンボルは元と同一)、
 * 展開済みのライブラリが 4 KB 境界だったときだけ上書きする。
 */
internal object FFmpegPageAlignment {

    private const val TAG = "FFmpegPageAlignment"

    /** youtubedl-android が展開先に使うディレクトリ */
    private const val PACKAGES_PATH = "youtubedl-android/packages/ffmpeg/usr/lib"

    /** jniLibs に 16 KB 境界のビルドを同梱してあるライブラリ */
    private val REPLACEABLE = listOf(
        "libsharpyuv.so",
        "libwebp.so",
        "libwebpdecoder.so",
        "libwebpdemux.so",
        "libwebpmux.so",
    )

    /**
     * `FFmpeg.init()` の直後に呼ぶこと。展開をやり直すと元のライブラリに戻るため、
     * 毎回アライメントを確認して必要なときだけ差し替える。
     */
    fun alignExtractedLibraries(context: Context) {
        val pageSize = runCatching { Os.sysconf(OsConstants._SC_PAGESIZE) }.getOrDefault(0L)
        if (pageSize <= LEGACY_PAGE_SIZE) return

        val libDir = File(context.noBackupFilesDir, PACKAGES_PATH)
        if (!libDir.isDirectory) return
        val bundledDir = File(context.applicationInfo.nativeLibraryDir)

        for (name in REPLACEABLE) {
            val target = File(libDir, name)
            val bundled = File(bundledDir, name)
            if (!target.isFile || !bundled.isFile) continue
            val alignment = minimumLoadAlignment(target) ?: continue
            if (alignment >= pageSize) continue

            runCatching { bundled.copyTo(target, overwrite = true) }
                .onSuccess { Log.i(TAG, "replaced $name (align=$alignment, pageSize=$pageSize)") }
                .onFailure { Log.w(TAG, "failed to replace $name", it) }
        }
    }

    /**
     * PT_LOAD セグメントの p_align の最小値。ELF として読めなければ null。
     * リンカはこの値がページサイズ未満のライブラリを読み込まない。
     */
    private fun minimumLoadAlignment(file: File): Long? = runCatching {
        RandomAccessFile(file, "r").use { elf ->
            val header = ByteArray(ELF_HEADER_SIZE)
            if (elf.read(header) < ELF_HEADER_SIZE) return null
            if (header[0] != 0x7F.toByte() ||
                header[1] != 'E'.code.toByte() ||
                header[2] != 'L'.code.toByte() ||
                header[3] != 'F'.code.toByte()
            ) {
                return null
            }
            // Android は必ずリトルエンディアン。想定外なら触らない
            if (header[5].toInt() != 1) return null

            val is64Bit = header[4].toInt() == 2
            val buffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
            val entryCount: Int
            val entrySize: Int
            val tableOffset: Long
            if (is64Bit) {
                tableOffset = buffer.getLong(0x20)
                entrySize = buffer.getShort(0x36).toInt()
                entryCount = buffer.getShort(0x38).toInt()
            } else {
                tableOffset = buffer.getInt(0x1C).toLong()
                entrySize = buffer.getShort(0x2A).toInt()
                entryCount = buffer.getShort(0x2C).toInt()
            }
            val alignOffset = if (is64Bit) 0x30 else 0x1C
            if (entrySize < alignOffset + (if (is64Bit) 8 else 4)) return null

            val entry = ByteArray(entrySize)
            val entryBuffer = ByteBuffer.wrap(entry).order(ByteOrder.LITTLE_ENDIAN)
            var minimum = Long.MAX_VALUE
            for (index in 0 until entryCount) {
                elf.seek(tableOffset + index.toLong() * entrySize)
                if (elf.read(entry) < entrySize) break
                if (entryBuffer.getInt(0) != PT_LOAD) continue
                val align =
                    if (is64Bit) entryBuffer.getLong(alignOffset)
                    else entryBuffer.getInt(alignOffset).toLong()
                // 0 と 1 はページ境界を要求しない指定なので比較に混ぜない
                if (align > 1L) minimum = minOf(minimum, align)
            }
            minimum.takeIf { it != Long.MAX_VALUE }
        }
    }.getOrNull()

    private const val ELF_HEADER_SIZE = 64
    private const val LEGACY_PAGE_SIZE = 4096L
    private const val PT_LOAD = 1
}
