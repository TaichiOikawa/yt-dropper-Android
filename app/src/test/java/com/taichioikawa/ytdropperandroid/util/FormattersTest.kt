package com.taichioikawa.ytdropperandroid.util

import org.junit.Assert.assertEquals
import org.junit.Test

class FormattersTest {

    @Test
    fun `formatDuration returns mm ss for short videos`() {
        assertEquals("3:07", formatDuration(187))
    }

    @Test
    fun `formatDuration returns h mm ss for long videos`() {
        assertEquals("1:02:03", formatDuration(3723))
    }

    @Test
    fun `formatDuration handles unknown duration`() {
        assertEquals("--:--", formatDuration(0))
    }

    @Test
    fun `formatFileSizeKb switches units`() {
        assertEquals("512.00 KB", formatFileSizeKb(512.0))
        assertEquals("1.00 MB", formatFileSizeKb(1024.0))
        assertEquals("1.00 GB", formatFileSizeKb(1024.0 * 1024.0))
        assertEquals("N/A", formatFileSizeKb(null))
    }
}
