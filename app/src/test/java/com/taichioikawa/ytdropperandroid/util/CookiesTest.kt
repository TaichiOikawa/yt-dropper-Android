package com.taichioikawa.ytdropperandroid.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CookiesTest {

    private val validCookies = listOf(
        "# Netscape HTTP Cookie File",
        ".youtube.com\tTRUE\t/\tTRUE\t1893456000\tSID\tvalue1",
        ".youtube.com\tFALSE\t/\tFALSE\t1893456000\tHSID\tvalue2",
    ).joinToString("\n")

    @Test
    fun `accepts netscape formatted cookies`() {
        assertTrue(isNetscapeCookies(validCookies))
    }

    @Test
    fun `rejects json content`() {
        assertFalse(isNetscapeCookies("""{"cookies": []}"""))
    }

    @Test
    fun `rejects comment only file`() {
        assertFalse(isNetscapeCookies("# Netscape HTTP Cookie File\n"))
    }

    @Test
    fun `rejects rows with wrong column count`() {
        assertFalse(isNetscapeCookies(".youtube.com\tTRUE\t/\tTRUE\t1893456000\tSID"))
    }
}
