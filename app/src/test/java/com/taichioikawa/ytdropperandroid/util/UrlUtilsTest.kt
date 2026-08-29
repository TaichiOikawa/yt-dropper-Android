package com.taichioikawa.ytdropperandroid.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlUtilsTest {

    @Test
    fun `splitUrls trims and drops blank lines`() {
        val input = "  https://youtu.be/a \n\n https://youtu.be/b\n"
        assertEquals(listOf("https://youtu.be/a", "https://youtu.be/b"), splitUrls(input))
    }

    @Test
    fun `isPlaylistUrl detects list parameter`() {
        assertTrue(isPlaylistUrl("https://www.youtube.com/watch?v=x&list=PL123"))
        assertFalse(isPlaylistUrl("https://www.youtube.com/watch?v=x"))
    }

    @Test
    fun `extractUrls picks urls out of shared text`() {
        val text = "この動画いいよ https://youtu.be/abcdef123 見てね"
        assertEquals(listOf("https://youtu.be/abcdef123"), extractUrls(text))
    }
}
