package com.hasanege.materialtv.utils

import com.hasanege.materialtv.model.Category
import com.hasanege.materialtv.model.LiveStream
import com.hasanege.materialtv.model.SeriesItem
import com.hasanege.materialtv.model.VodItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogRankingUtilsTest {

    @Test
    fun `detecta categorias e titulos adultos sem falsos positivos`() {
        assertTrue(CatalogRankingUtils.isAdultText("+18 ADULTOS"))
        assertTrue(CatalogRankingUtils.isAdultText("Canais XXX"))
        assertTrue(CatalogRankingUtils.isAdultText("Filmes Pornô"))
        assertTrue(CatalogRankingUtils.isAdultText("Sexy Hot HD"))
        assertTrue(CatalogRankingUtils.isAdultText("Playboy TV"))
        assertTrue(CatalogRankingUtils.isAdultText("Eróticos 18+"))

        assertFalse(CatalogRankingUtils.isAdultText("Adult Swim"))
        assertFalse(CatalogRankingUtils.isAdultText("Hotel Transilvânia"))
        assertFalse(CatalogRankingUtils.isAdultText("Hot Wheels"))
        assertFalse(CatalogRankingUtils.isAdultText("Lançamentos 2026"))
    }

    @Test
    fun `categorias adultas ficam sempre por ultimo em filmes series e ao vivo`() {
        val movieCats = listOf(
            Category("1", "+18 ADULTOS"),
            Category("2", "Ação e Aventura"),
            Category("3", "Lançamentos 2026"),
            Category("4", "XXX Pornô"),
            Category("5", "Diversos")
        )
        val sortedMovies = CatalogRankingUtils.sortCategories(movieCats, tab = 0)
        assertEquals("Lançamentos 2026", sortedMovies.first().categoryName)
        assertTrue(CatalogRankingUtils.isAdultCategory(sortedMovies[sortedMovies.size - 2]))
        assertTrue(CatalogRankingUtils.isAdultCategory(sortedMovies.last()))

        val liveCats = listOf(
            Category("10", "ADULTOS +18"),
            Category("11", "Rádios"),
            Category("12", "Esportes e Futebol"),
            Category("13", "Canais Abertos")
        )
        val sortedLive = CatalogRankingUtils.sortCategories(liveCats, tab = 2)
        assertEquals("ADULTOS +18", sortedLive.last().categoryName)
        assertTrue(sortedLive.first().categoryName in listOf("Canais Abertos", "Esportes e Futebol"))
    }

    @Test
    fun `filmes sao ordenados por popularidade e historico e nao por ordem alfabetica`() {
        val movies = listOf(
            VodItem(streamId = 1, name = "A Abacaxi Desconhecido", rating5Based = 1.0, year = "2008"),
            VodItem(streamId = 2, name = "Z Super Sucesso (2026)", rating5Based = 4.8, streamIcon = "https://img/z.jpg", year = "2026"),
            VodItem(streamId = 3, name = "M Filme Assistido", rating5Based = 3.5, streamIcon = "https://img/m.jpg", year = "2024"),
            VodItem(streamId = 4, name = "A Filme Pornô +18", rating5Based = 5.0, year = "2026")
        )
        val ranked = CatalogRankingUtils.rankMovies(movies, watchedIds = setOf(3))
        assertEquals(3, ranked[0].streamId) // assistido no topo
        assertEquals(2, ranked[1].streamId) // nota alta + recente (mesmo começando com Z)
        assertEquals(4, ranked.last().streamId) // adulto sempre por último
    }

    @Test
    fun `series sao ordenadas por nota e relevancia com adultas por ultimo`() {
        val series = listOf(
            SeriesItem(seriesId = 10, name = "A Série Obscura", rating5Based = 1.2),
            SeriesItem(seriesId = 20, name = "The Last of Us (2025)", rating5Based = 4.9, cover = "https://img/tlou.jpg", lastModified = "1740000000"),
            SeriesItem(seriesId = 30, name = "Adulto XXX Série", rating5Based = 5.0)
        )
        val ranked = CatalogRankingUtils.rankSeries(series)
        assertEquals(20, ranked.first().seriesId)
        assertEquals(30, ranked.last().seriesId)
    }

    @Test
    fun `canais ao vivo priorizam assistidos e canais famosos no Brasil`() {
        val streams = listOf(
            LiveStream(streamId = 100, name = "A Canal Local Desconhecido"),
            LiveStream(streamId = 101, name = "Globo SP FHD", streamIcon = "https://img/globo.png", epgChannelId = "globo"),
            LiveStream(streamId = 102, name = "ESPN FHD", streamIcon = "https://img/espn.png", epgChannelId = "espn"),
            LiveStream(streamId = 103, name = "Sexy Hot +18")
        )
        val ranked = CatalogRankingUtils.rankLiveStreams(streams, watchedIds = setOf(102))
        assertEquals(102, ranked[0].streamId) // assistido
        assertEquals(101, ranked[1].streamId) // Globo famosa
        assertEquals(103, ranked.last().streamId) // adulto por último
    }
}
