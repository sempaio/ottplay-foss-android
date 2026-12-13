package play.ott.nativeapp.sports

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SportsMatchDetailParserTest {

    private val repo = SportsRepository()

    @Test
    fun parsesOddsStatsLineupsStandingsAndHighlightVideosFromEspnSummaryJson() {
        val sampleJson = """
            {
              "gameInfo": {
                "venue": {
                  "fullName": "Moda Center",
                  "images": [{"href": "https://img.example/moda.jpg"}]
                }
              },
              "pickcenter": [
                {"details": "POR -3.5", "overUnder": 223.5}
              ],
              "boxscore": {
                "teams": [
                  {
                    "homeAway": "home",
                    "team": {"abbreviation": "POR"},
                    "statistics": [
                      {"name": "pointsPerGame", "label": "Points Per Game", "displayValue": "116.0"},
                      {"name": "fieldGoalPct", "label": "Field Goal %", "displayValue": "45"}
                    ]
                  },
                  {
                    "homeAway": "away",
                    "team": {"abbreviation": "MEM"},
                    "statistics": [
                      {"name": "pointsPerGame", "label": "Points Per Game", "displayValue": "116.3"},
                      {"name": "fieldGoalPct", "label": "Field Goal %", "displayValue": "47"}
                    ]
                  }
                ]
              },
              "rosters": [
                {
                  "team": {"displayName": "Brentford"},
                  "formation": "4-2-3-1",
                  "roster": [
                    {"jersey": "1", "starter": true, "athlete": {"displayName": "C. Kelleher"}, "position": {"displayName": "Goalkeeper"}},
                    {"jersey": "9", "starter": false, "athlete": {"displayName": "I. Thiago"}, "position": {"displayName": "Forward"}}
                  ]
                }
              ],
              "standings": {
                "groups": [
                  {
                    "header": "Premier League Standings",
                    "standings": {
                      "entries": [
                        {
                          "team": "Arsenal",
                          "logo": [{"href": "https://img.example/ars.png"}],
                          "stats": [
                            {"name": "gamesPlayed", "displayValue": "13"},
                            {"name": "wins", "displayValue": "9"},
                            {"name": "losses", "displayValue": "1"},
                            {"name": "points", "displayValue": "30"}
                          ]
                        }
                      ]
                    }
                  }
                ]
              },
              "videos": [
                {
                  "id": "v1",
                  "headline": "Melhores momentos",
                  "thumbnail": "https://img.example/v1.jpg",
                  "duration": 40,
                  "links": {
                    "source": {
                      "HLS": {"href": "https://video.example/v1.m3u8"}
                    }
                  }
                }
              ]
            }
        """.trimIndent()

        val event = SportsEvent(
            id = "basketball/nba:401",
            sport = SportCategory.BASKETBALL,
            leagueName = "NBA",
            title = "Memphis Grizzlies at Portland Trail Blazers",
            homeTeam = "Portland Trail Blazers",
            awayTeam = "Memphis Grizzlies",
        )

        val detail = repo.parseEspnMatchDetail(sampleJson, event)

        assertEquals("Moda Center", detail.venueName)
        assertEquals("https://img.example/moda.jpg", detail.venueImageUrl)
        assertEquals("POR -3.5 · O/U 223.5", detail.oddsText)
        assertEquals("POR", detail.homeAbbr)
        assertEquals("MEM", detail.awayAbbr)

        assertEquals(2, detail.stats.size)
        assertEquals("Pontos por jogo", detail.stats[0].label)
        assertEquals("116.0", detail.stats[0].homeValue)
        assertEquals("116.3", detail.stats[0].awayValue)
        assertNotNull(detail.stats[0].homeNumeric)

        assertEquals(1, detail.lineups.size)
        assertEquals("4-2-3-1", detail.lineups[0].formation)
        assertEquals("C. Kelleher", detail.lineups[0].players[0].name)
        assertEquals("Goleiro", detail.lineups[0].players[0].position)
        assertTrue(detail.lineups[0].players[0].isStarter)
        assertEquals("I. Thiago", detail.lineups[0].players[1].name)
        assertEquals("Atacante (Reserva)", detail.lineups[0].players[1].position)

        assertEquals(1, detail.standings.size)
        assertEquals("Arsenal", detail.standings[0].rows[0].teamName)
        assertEquals("30", detail.standings[0].rows[0].points)

        assertEquals(1, detail.videos.size)
        assertEquals("0:40", detail.videos[0].formattedDuration())
        assertEquals("https://video.example/v1.m3u8", detail.videos[0].videoUrl)
    }
}
