package com.taichioikawa.ytdropperandroid.util

/** 複数行のテキストを URL のリストに分解する */
fun splitUrls(input: String): List<String> =
    input.split('\n')
        .map { it.trim() }
        .filter { it.isNotEmpty() }

/** yt-dropper と同じ判定。`list=` を含む URL はプレイリストとして展開する。 */
fun isPlaylistUrl(url: String): Boolean = url.contains("list=")

private val URL_REGEX = Regex("""^https?://\S+$""", RegexOption.IGNORE_CASE)

fun looksLikeUrl(value: String): Boolean = URL_REGEX.matches(value.trim())

/** 共有インテントなどのテキストから URL だけを抜き出す */
fun extractUrls(text: String): List<String> =
    Regex("""https?://\S+""", RegexOption.IGNORE_CASE)
        .findAll(text)
        .map { it.value.trimEnd('.', ',', ')', '】', '」') }
        .toList()
