package play.ott.nativeapp.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import play.ott.nativeapp.core.MediaEntry
import play.ott.nativeapp.core.MediaKind
import play.ott.nativeapp.ui.StableStreamBadge

class LightModeAndStableBadgeTest {
    @Test
    fun lightModeAutoDetectsLowRamAndTvBox() {
        assertTrue(LightModePolicy.detectLowMemoryOrTvBox(isLowRamDevice = true, totalMemoryBytes = 8_000_000_000L, isTvDevice = false))
        assertTrue(LightModePolicy.detectLowMemoryOrTvBox(isLowRamDevice = false, totalMemoryBytes = 2_000_000_000L, isTvDevice = false))
        assertTrue(LightModePolicy.detectLowMemoryOrTvBox(isLowRamDevice = false, totalMemoryBytes = 3_000_000_000L, isTvDevice = true))
        assertFalse(LightModePolicy.detectLowMemoryOrTvBox(isLowRamDevice = false, totalMemoryBytes = 6_000_000_000L, isTvDevice = false))
        assertFalse(LightModePolicy.detectLowMemoryOrTvBox(isLowRamDevice = false, totalMemoryBytes = 4_000_000_000L, isTvDevice = true))
    }

    @Test
    fun lightModeRespectsExplicitOverridesAndBudgets() {
        assertTrue(LightModePolicy.isLightModeActive("on", isLowMemoryOrTvBox = false))
        assertFalse(LightModePolicy.isLightModeActive("off", isLowMemoryOrTvBox = true))
        assertTrue(LightModePolicy.isLightModeActive("auto", isLowMemoryOrTvBox = true))
        assertFalse(LightModePolicy.isLightModeActive("auto", isLowMemoryOrTvBox = false))
        assertEquals(LightModePolicy.MODE_AUTO, LightModePolicy.sanitizeMode("invalid"))
        assertTrue(LightModePolicy.maxVisitedEntries(true) < LightModePolicy.maxVisitedEntries(false))
        assertTrue(LightModePolicy.maxVisitedGroups(true) < LightModePolicy.maxVisitedGroups(false))
    }

    @Test
    fun stableStreamBadgeIdentifiesPlutoAndFastDirectChannelsOnly() {
        val plutoDirect = MediaEntry(id = "1", sourceId = "s", kind = MediaKind.LIVE, name = "Pluto Cine", group = "Pluto TV", url = "https://api.starlink.com/iptv/pluto/1.m3u8")
        val plutoViaXtream = MediaEntry(
            id = "1b",
            sourceId = "s",
            kind = MediaKind.LIVE,
            name = "Super Onze",
            group = "Variedades",
            logo = "https://images.pluto.tv/channels/63988c2750108d00072e2686/colorLogoPNG.png",
            url = "https://panel.taila5c5c2.ts.net/live/u/p/13742.m3u8",
        )
        val fastBr = MediaEntry(id = "2", sourceId = "s", kind = MediaKind.LIVE, name = "SBT", group = "TV Aberta & FAST BR", url = "https://cdn.sbt.com.br/live.m3u8")
        val japanHttps = MediaEntry(id = "2b", sourceId = "s", kind = MediaKind.LIVE, name = "Tokyo Live", group = "XXX Japan video", url = "https://panel.taila5c5c2.ts.net/live/u/p/999.m3u8")
        val openTv = MediaEntry(id = "2c", sourceId = "s", kind = MediaKind.LIVE, name = "TV Cultura", group = "Canais abertos", url = "https://panel.taila5c5c2.ts.net/live/u/p/888.m3u8")
        val xtreamHttp = MediaEntry(id = "3", sourceId = "s", kind = MediaKind.LIVE, name = "Canal Pago", group = "Esportes", url = "http://panel.example.org:80/live/u/p/123.m3u8")
        val vodMovie = MediaEntry(id = "4", sourceId = "s", kind = MediaKind.MOVIE, name = "Filme", group = "Pluto TV", url = "https://pluto.tv/vod/movie.mp4")

        assertTrue(StableStreamBadge.isStableDirectChannel(plutoDirect))
        assertTrue(StableStreamBadge.isStableDirectChannel(plutoViaXtream))
        assertTrue(StableStreamBadge.isStableDirectChannel(fastBr))
        assertTrue(StableStreamBadge.isStableDirectChannel(japanHttps))
        assertTrue(StableStreamBadge.isStableDirectChannel(openTv))
        assertFalse(StableStreamBadge.isStableDirectChannel(xtreamHttp))
        assertFalse(StableStreamBadge.isStableDirectChannel(vodMovie))
    }
}
