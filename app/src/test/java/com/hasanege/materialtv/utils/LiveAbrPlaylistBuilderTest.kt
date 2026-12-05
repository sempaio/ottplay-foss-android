package com.hasanege.materialtv.utils

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveAbrPlaylistBuilderTest {

    @Test
    fun `builds HLS multivariant master playlist from FHD HD SD variants`() {
        val variants = listOf(
            LiveChannelVariant(2001, "ESPN FHD", "FHD"),
            LiveChannelVariant(2002, "ESPN FHD H.265", "FHD H.265"),
            LiveChannelVariant(2003, "ESPN HD", "HD"),
            LiveChannelVariant(2004, "ESPN SD", "SD")
        )

        val playlist = LiveAbrPlaylistBuilder.buildMasterPlaylist(variants) { id ->
            "https://panel.example.test/live-hls/u/p/$id.m3u8"
        }

        assertNotNull(playlist)
        val text = playlist!!
        assertTrue(text.startsWith("#EXTM3U"))
        assertTrue(text.contains("BANDWIDTH=6000000,RESOLUTION=1920x1080"))
        assertTrue(text.contains("/live-hls/u/p/2001.m3u8"))
        assertTrue(text.contains("BANDWIDTH=3000000,RESOLUTION=1280x720"))
        assertTrue(text.contains("/live-hls/u/p/2003.m3u8"))
        assertTrue(text.contains("BANDWIDTH=1200000,RESOLUTION=854x480"))
        assertTrue(text.contains("/live-hls/u/p/2004.m3u8"))
        // Nao duplica a mesma faixa FHD com H.265
        assertTrue(!text.contains("/live-hls/u/p/2002.m3u8"))
    }

    @Test
    fun `returns null when only one quality tier exists or URLs are not m3u8`() {
        val singleTier = listOf(
            LiveChannelVariant(1001, "SPORTV FHD", "FHD"),
            LiveChannelVariant(1002, "SPORTV FHD H.265", "FHD H.265")
        )
        assertNull(
            LiveAbrPlaylistBuilder.buildMasterPlaylist(singleTier) { id ->
                "https://panel.example.test/live-hls/u/p/$id.m3u8"
            }
        )

        val tsVariants = listOf(
            LiveChannelVariant(1001, "ESPN FHD", "FHD"),
            LiveChannelVariant(1002, "ESPN HD", "HD")
        )
        assertNull(
            LiveAbrPlaylistBuilder.buildMasterPlaylist(tsVariants) { id ->
                "https://panel.example.test/live/u/p/$id.ts"
            }
        )
    }
}
