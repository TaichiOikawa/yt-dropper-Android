package com.taichioikawa.ytdropperandroid.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppReleaseTest {

    private fun release(tag: String) = AppRelease(
        tagName = tag,
        versionName = tag.removePrefix("v"),
        releaseNotes = "",
        apkUrl = "https://example.com/app.apk",
        apkSizeBytes = 0,
        htmlUrl = "https://example.com",
    )

    @Test
    fun `compares versions numerically`() {
        assertTrue(compareVersions("1.2.10", "1.2.9") > 0)
        assertTrue(compareVersions("1.10.0", "1.9.9") > 0)
        assertTrue(compareVersions("2.0.0", "10.0.0") < 0)
        assertEquals(0, compareVersions("v1.0.0", "1.0.0"))
    }

    @Test
    fun `treats missing components as zero`() {
        assertEquals(0, compareVersions("1.0", "1.0.0"))
        assertTrue(compareVersions("1.0.1", "1.0") > 0)
    }

    @Test
    fun `ignores pre-release suffix`() {
        assertEquals(0, compareVersions("1.2.3-debug", "1.2.3"))
    }

    @Test
    fun `detects newer release`() {
        assertTrue(release("v1.1.0").isNewerThan("1.0.0"))
        assertFalse(release("v1.0.0").isNewerThan("1.0.0"))
        assertFalse(release("v0.9.0").isNewerThan("1.0.0"))
    }
}
