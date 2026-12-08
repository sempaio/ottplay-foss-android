package play.ott.nativeapp.sports

import play.ott.nativeapp.core.MediaEntry
import play.ott.nativeapp.core.MediaKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SportsMatcherTest {

    private fun channel(id: String, name: String, group: String = "Variedades") = MediaEntry(
        id = id,
        sourceId = "m81",
        name = name,
        kind = MediaKind.LIVE,
        group = group,
    )

    @Test
    fun filterSportsChannels_selectsOnlyRealSportsChannels() {
        val streams = listOf(
            channel("1", "Premiere Clubes FHD", "Esportes"),
            channel("2", "ESPN Brasil HD", "Esportes"),
            channel("3", "Globo News HD", "Notícias"),
            channel("4", "Telecine Action", "Filmes"),
            channel("5", "SporTV 2 HD", "Variedades"),
            channel("6", "Combate UFC", "Variedades"),
        )

        val filtered = SportsMatcher.filterSportsChannels(streams)

        assertEquals(listOf("1", "2", "5", "6"), filtered.map { it.id })
    }

    @Test
    fun matchChannelsForEvent_prioritizesBroadcastNetworkAndLeagueAffinity() {
        val channels = listOf(
            channel("10", "Premiere 1 HD", "Esportes"),
            channel("11", "ESPN 2 HD", "Esportes"),
            channel("12", "TNT Sports HD", "Esportes"),
            channel("13", "Combate HD", "Esportes"),
        )
        val event = SportsEvent(
            id = "soccer/bra.1:1",
            sport = SportCategory.SOCCER,
            leagueName = "Brasileirão Série A",
            title = "Flamengo x Palmeiras",
            homeTeam = "Flamengo",
            awayTeam = "Palmeiras",
            isLive = true,
            broadcasts = listOf("Premiere"),
        )

        val matched = SportsMatcher.matchChannelsForEvent(event, channels)

        assertTrue(matched.isNotEmpty())
        assertEquals("10", matched.first().id)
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
            SportsLeagueConfig(SportCategory.SOCCER, "soccer/bra.1", "Brasileirão Série A"),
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
