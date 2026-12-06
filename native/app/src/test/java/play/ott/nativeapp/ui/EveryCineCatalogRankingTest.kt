package play.ott.nativeapp.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import play.ott.nativeapp.core.MediaEntry
import play.ott.nativeapp.core.MediaKind
import play.ott.nativeapp.core.XtreamGroup

class EveryCineCatalogRankingTest {

    @Test
    fun adultCategoriesAreAlwaysPushedToEndAcrossAllKinds() {
        val seriesGroups = listOf(
            XtreamGroup("1", "+18 ADULTOS", MediaKind.SERIES),
            XtreamGroup("2", "SÉRIES | AMC PLUS", MediaKind.SERIES),
            XtreamGroup("3", "SÉRIES | NETFLIX", MediaKind.SERIES),
            XtreamGroup("4", "XXX Pornô", MediaKind.SERIES),
        )
        val ranked = EveryCineCatalogRanking.rankXtreamGroups(seriesGroups, MediaKind.SERIES)
        assertEquals("SÉRIES | NETFLIX", ranked.first().name)
        assertTrue(EveryCineCatalogRanking.isAdultText(ranked[ranked.size - 2].name))
        assertTrue(EveryCineCatalogRanking.isAdultText(ranked.last().name))

        assertFalse(EveryCineCatalogRanking.isAdultText("Adult Swim"))
        assertFalse(EveryCineCatalogRanking.isAdultText("Hotel Transilvânia"))
    }

    @Test
    fun liveChannelsPrioritizeWatchedAndFamousBrazilianChannels() {
        val channels = listOf(
            MediaEntry(id = "1", sourceId = "m81", name = "CANAL DO BOI", kind = MediaKind.LIVE, group = "ABERTOS"),
            MediaEntry(id = "2", sourceId = "m81", name = "GLOBO SP FHD", kind = MediaKind.LIVE, group = "ABERTOS", logo = "https://img/globo.png"),
            MediaEntry(id = "3", sourceId = "m81", name = "SEXY HOT +18", kind = MediaKind.LIVE, group = "+18"),
            MediaEntry(id = "4", sourceId = "m81", name = "ESPN FHD", kind = MediaKind.LIVE, group = "ESPORTES", logo = "https://img/espn.png"),
        )
        val ranked = EveryCineCatalogRanking.rankEntries(channels, MediaKind.LIVE, watchedIds = setOf("4"))
        assertEquals("4", ranked[0].id)
        assertEquals("2", ranked[1].id)
        assertEquals("3", ranked.last().id)
    }
}
