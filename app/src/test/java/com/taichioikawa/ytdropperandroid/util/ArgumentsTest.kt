package com.taichioikawa.ytdropperandroid.util

import org.junit.Assert.assertEquals
import org.junit.Test

class ArgumentsTest {

    @Test
    fun `parseArguments splits on whitespace`() {
        assertEquals(
            listOf("--limit-rate", "1M", "--retries", "3"),
            parseArguments("--limit-rate 1M   --retries 3"),
        )
    }

    @Test
    fun `parseArguments keeps quoted values together`() {
        assertEquals(
            listOf("--proxy", "http://user:pass@host 1", "--quiet"),
            parseArguments("""--proxy "http://user:pass@host 1" --quiet"""),
        )
    }

    @Test
    fun `parseArguments returns empty list for blank input`() {
        assertEquals(emptyList<String>(), parseArguments("   "))
    }
}
