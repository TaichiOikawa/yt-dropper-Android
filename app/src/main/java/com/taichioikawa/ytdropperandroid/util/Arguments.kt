package com.taichioikawa.ytdropperandroid.util

/**
 * 設定画面で入力された追加引数を、シェル風の引用符を尊重してトークンに分解する。
 *
 * 例: `--proxy "http://a b" --limit-rate 1M`
 *  -> ["--proxy", "http://a b", "--limit-rate", "1M"]
 */
fun parseArguments(raw: String): List<String> {
    if (raw.isBlank()) return emptyList()

    val tokens = mutableListOf<String>()
    val current = StringBuilder()
    var quote: Char? = null
    var hasToken = false

    for (char in raw) {
        when {
            quote != null -> {
                if (char == quote) {
                    quote = null
                } else {
                    current.append(char)
                }
            }

            char == '"' || char == '\'' -> {
                quote = char
                hasToken = true
            }

            char.isWhitespace() -> {
                if (hasToken) {
                    tokens.add(current.toString())
                    current.setLength(0)
                    hasToken = false
                }
            }

            else -> {
                current.append(char)
                hasToken = true
            }
        }
    }

    if (hasToken) tokens.add(current.toString())
    return tokens.filter { it.isNotEmpty() }
}
