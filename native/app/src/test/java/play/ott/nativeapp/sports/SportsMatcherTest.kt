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

    @Test
    fun matchChannelsByEventId_matchesSameAsSingleEventAndScalesFastOnLargeCatalog() {
        val largeCatalog = (1..5_000).map { i ->
            when {
                i % 250 == 0 -> channel("ch-$i", "Premiere Clubes $i FHD", "Esportes | Brasileirão")
                i % 190 == 0 -> channel("ch-$i", "ESPN Brasil $i HD", "Esportes")
                i % 170 == 0 -> channel("ch-$i", "TNT Sports $i HD", "Esportes")
                else -> channel("ch-$i", "Canal Variedades $i HD", "Entretenimento")
            }
        }
        val sampleEvents = (1..60).map { idx ->
            SportsEvent(
                id = "soccer/bra.1:$idx",
                sport = if (idx % 3 == 0) SportCategory.BASKETBALL else SportCategory.SOCCER,
                leagueName = if (idx % 3 == 0) "NBA" else "Brasileirão Série A",
                title = "Time A $idx x Time B $idx",
                homeTeam = "Flamengo",
                awayTeam = "Palmeiras",
                isLive = idx <= 5,
                broadcasts = listOf(if (idx % 2 == 0) "Premiere" else "ESPN"),
            )
        }

        val startNs = System.nanoTime()
        val filteredChannels = SportsMatcher.filterSportsChannels(largeCatalog)
        val batchMatched = SportsMatcher.matchChannelsByEventId(sampleEvents, filteredChannels)
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

        assertTrue(filteredChannels.isNotEmpty(), "Expected sports channels to be filtered")
        assertEquals(sampleEvents.size, batchMatched.size)
        for (ev in sampleEvents.take(10)) {
            val expectedIds = SportsMatcher.matchChannelsForEvent(ev, filteredChannels).map { it.id }
            val actualIds = batchMatched[ev.id].orEmpty().map { it.id }
            assertEquals(expectedIds, actualIds, "Batch match mismatch for ${ev.id}")
        }
        assertTrue(elapsedMs < 5_000L, "Filtering + batch matching took too long: ${elapsedMs}ms")
    }
}
