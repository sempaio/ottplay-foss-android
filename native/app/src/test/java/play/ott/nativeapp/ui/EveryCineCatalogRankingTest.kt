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

    @Test
    fun kindSectionsRankAllEntriesBeforeTake20AndNeverFallBackToAlphabetical() {
        val alphaMovies = ('A'..'Z').flatMap { ch ->
            listOf(
                MediaEntry(id = "id-$ch-1", sourceId = "m81", name = "$ch Título Comum", kind = MediaKind.MOVIE, group = "Filmes", logo = "https://img/$ch-1.jpg"),
                MediaEntry(id = "id-$ch-2", sourceId = "m81", name = "$ch Segundo Filme", kind = MediaKind.MOVIE, group = "Filmes", logo = "https://img/$ch-2.jpg"),
            )
        } + listOf(
            MediaEntry(id = "id-z-4k", sourceId = "m81", name = "Zootopia 4K", kind = MediaKind.MOVIE, group = "Filmes", logo = "https://image.tmdb.org/t/p/w500/z.jpg"),
            MediaEntry(id = "id-m-cin", sourceId = "m81", name = "Michael [Cinema]", kind = MediaKind.MOVIE, group = "Filmes", logo = "https://image.tmdb.org/t/p/w500/m.jpg"),
            MediaEntry(id = "id-w-2026", sourceId = "m81", name = "Wolf 2026 Dublado", kind = MediaKind.MOVIE, group = "Filmes", logo = "https://image.tmdb.org/t/p/w500/w.jpg"),
        )

        val sections = everyCineKindSections(
            entries = alphaMovies,
            recent = emptyList(),
            favoriteIds = emptySet(),
            kind = MediaKind.MOVIE,
            preferredCategoryOrder = listOf("Filmes"),
            rankSectionEntries = { groupEntries -> EveryCineCatalogRanking.rankEntries(groupEntries, MediaKind.MOVIE) },
        )

        val filmesSection = sections.first { it.title == "Filmes" }
        assertEquals(20, filmesSection.entries.size)
        val topNames = filmesSection.entries.map { it.name }.toSet()
        assertTrue("Wolf 2026 Dublado" in topNames)
        assertTrue("Michael [Cinema]" in topNames)
        assertTrue("Zootopia 4K" in topNames)

        val firstTenNames = filmesSection.entries.take(10).map { it.name }
        assertFalse(firstTenNames == firstTenNames.sorted(), "Top items must not remain strictly A-Z: $firstTenNames")
    }

    @Test
    fun rankTopEntries_matchesFullSortOn20kMoviesAndRunsFast() {
        val catalog20k = (1..20_000).map { i ->
            val group = if (i <= 15_000) "Variedades" else "FILMES | Ação"
            val name = when {
                i == 19_999 -> "Michael [Cinema] 2026 4K"
                i == 14_500 -> "Zootopia 4K Hybrid"
                i % 500 == 0 -> "Filme Adulto +18 $i"
                i % 100 == 0 -> "Lançamento $i 2025 Dublado"
                else -> "Filme Comum $i"
            }
            MediaEntry(
                id = "vod-$i",
                sourceId = "m81",
                name = name,
                kind = MediaKind.MOVIE,
                group = group,
                logo = if (i % 2 == 0) "https://image.tmdb.org/t/p/w500/$i.jpg" else "",
            )
        }
        val action5k = catalog20k.subList(15_000, 20_000)

        val tTopStart = System.nanoTime()
        val top20 = EveryCineCatalogRanking.rankTopEntries(catalog20k, MediaKind.MOVIE, limit = 20)
        val top20Ms = (System.nanoTime() - tTopStart) / 1_000_000L

        val tFullStart = System.nanoTime()
        val fullSorted = EveryCineCatalogRanking.rankEntries(catalog20k, MediaKind.MOVIE)
        val full20kMs = (System.nanoTime() - tFullStart) / 1_000_000L

        val t5kStart = System.nanoTime()
        EveryCineCatalogRanking.rankEntries(action5k, MediaKind.MOVIE)
        val action5kMs = (System.nanoTime() - t5kStart) / 1_000_000L

        println("RANK_BENCH: rankTopEntries(20k,20)=${top20Ms}ms | rankEntries(20k)=${full20kMs}ms | rankEntries(5k)=${action5kMs}ms")

        assertEquals(20, top20.size)
        assertEquals(fullSorted.take(20).map { it.id }, top20.map { it.id })
        assertEquals("vod-19999", top20.first().id)
        assertTrue(top20Ms < 1_000L, "rankTopEntries(20k) took ${top20Ms}ms")
        assertTrue(full20kMs < 2_000L, "rankEntries(20k) took ${full20kMs}ms")
    }
}
