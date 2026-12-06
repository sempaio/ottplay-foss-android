package com.hasanege.materialtv.updater

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateManagerTest {

    @Test
    fun `selects matching ABI apk from sempaio ottplay-foss-android release`() {
        val sampleJson = """
            {
              "tag_name": "v0.1.1",
              "body": "Melhorias no player HLS ABR e Cast direto para TV.",
              "assets": [
                {
                  "name": "STARLINK-IPTV-0.1.1-armeabi-v7a.apk",
                  "browser_download_url": "https://github.com/sempaio/ottplay-foss-android/releases/download/v0.1.1/STARLINK-IPTV-0.1.1-armeabi-v7a.apk"
                },
                {
                  "name": "STARLINK-IPTV-0.1.1-arm64-v8a.apk",
                  "browser_download_url": "https://github.com/sempaio/ottplay-foss-android/releases/download/v0.1.1/STARLINK-IPTV-0.1.1-arm64-v8a.apk"
                },
                {
                  "name": "STARLINK-IPTV-0.1.1-universal.apk",
                  "browser_download_url": "https://github.com/sempaio/ottplay-foss-android/releases/download/v0.1.1/STARLINK-IPTV-0.1.1-universal.apk"
                }
              ]
            }
        """.trimIndent()

        val info = UpdateManager.parseReleaseJson(
            responseBody = sampleJson,
            currentVersion = "0.1.0",
            supportedAbis = listOf("arm64-v8a", "armeabi-v7a")
        )

        assertTrue(info.hasUpdate)
        assertEquals("v0.1.1", info.latestVersion)
        assertEquals(
            "https://github.com/sempaio/ottplay-foss-android/releases/download/v0.1.1/STARLINK-IPTV-0.1.1-arm64-v8a.apk",
            info.downloadUrl
        )
    }

    @Test
    fun `isVersionNewer compares semantic versions accurately`() {
        assertTrue(UpdateManager.isVersionNewer("v0.1.1", "0.1.0"))
        assertTrue(UpdateManager.isVersionNewer("v0.2.0", "0.1.9"))
        assertFalse(UpdateManager.isVersionNewer("v0.1.0", "0.1.0"))
        assertFalse(UpdateManager.isVersionNewer("v0.0.9", "0.1.0"))
    }

    @Test
    fun `fallbackApkUrl points to sempaio ottplay-foss-android repository`() {
        val url = UpdateManager.fallbackApkUrl("v0.2.0", listOf("arm64-v8a"))
        assertEquals(
            "https://github.com/sempaio/ottplay-foss-android/releases/download/v0.2.0/STARLINK-IPTV-0.2.0-arm64-v8a.apk",
            url
        )
    }
}
