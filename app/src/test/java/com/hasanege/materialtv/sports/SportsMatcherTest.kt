package com.hasanege.materialtv.sports

import com.hasanege.materialtv.model.LiveStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SportsMatcherTest {

    private fun channel(id: Int, name: String, categoryId: String = "1") = LiveStream(
        streamId = id,
        name = name,
        streamIcon = null,
        epgChannelId = null,
        categoryId = categoryId
    )

    @Test
    fun filterSportsChannels_selectsOnlyRealSportsChannels() {
        val streams = listOf(
            channel(1, "Premiere Clubes FHD", "cat_sport"),
            channel(2, "ESPN Brasil HD", "cat_sport"),
            channel(3, "Globo News HD", "cat_news"),
            channel(4, "Telecine Action", "cat_movies"),
            channel(5, "SporTV 2 HD", "cat_other"),
            channel(6, "Combate UFC", "cat_other")
        )
        val categories = mapOf(
            "cat_sport" to "Esportes",
            "cat_news" to "Notícias",
            "cat_movies" to "Filmes",
            "cat_other" to "Variedades"
        )

        val filtered = SportsMatcher.filterSportsChannels(streams, categories)

        assertEquals(listOf(1, 2, 5, 6), filtered.map { it.streamId })
    }

    @Test
    fun matchChannelsForEvent_prioritizesBroadcastNetworkAndLeagueAffinity() {
        val channels = listOf(
            channel(10, "Premiere 1 HD"),
            channel(11, "ESPN 2 HD"),
            channel(12, "TNT Sports HD"),
            channel(13, "Combate HD")
        )
        val event = SportsEvent(
            id = "soccer/bra.1:1",
            sport = SportCategory.SOCCER,
            leagueName = "Brasileirão Série A",
            title = "Flamengo x Palmeiras",
            homeTeam = "Flamengo",
            awayTeam = "Palmeiras",
            isLive = true,
            broadcasts = listOf("Premiere")
        )

        val matched = SportsMatcher.matchChannelsForEvent(event, channels)

        assertTrue(matched.isNotEmpty())
        assertEquals(10, matched.first().streamId)
    }

    @Test
    fun parseEspnScoreboard_parsesLiveMatchWithoutInventingFakeData() {
        val sampleJson = """
            {
              "events": [
                {
                  "id": "700123",
                  "name": "Flamengo vs Palmeiras",
                  "date": "2026-12-05T19:00:00Z",
                  "status": {
                    "type": {
                      "state": "in",
                      "shortDetail": "68'"
                    }
                  },
                  "competitions": [
                    {
                      "competitors": [
                        {
                          "homeAway": "home",
                          "score": "2",
                          "team": { "shortDisplayName": "Flamengo", "logo": "https://a.espncdn.com/fla.png" }
                        },
                        {
                          "homeAway": "away",
                          "score": "1",
                          "team": { "shortDisplayName": "Palmeiras", "logo": "https://a.espncdn.com/pal.png" }
                        }
                      ],
                      "broadcasts": [
                        { "names": ["Premiere", "SporTV"] }
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val repo = SportsRepository()
        val parsed = repo.parseEspnScoreboard(
            sampleJson,
            SportsLeagueConfig(SportCategory.SOCCER, "soccer/bra.1", "Brasileirão Série A")
        )

        assertEquals(1, parsed.size)
        val match = parsed.first()
        assertTrue(match.isLive)
        assertFalse(match.isCompleted)
        assertEquals("Flamengo", match.homeTeam)
        assertEquals("Palmeiras", match.awayTeam)
        assertEquals("2", match.homeScore)
        assertEquals("1", match.awayScore)
        assertEquals("68'", match.statusText)
        assertEquals(listOf("Premiere", "SporTV"), match.broadcasts)
    }
}
