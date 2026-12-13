package play.ott.nativeapp.sports

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class SportsVisualResolverTest {

    private val resolver = SportsVisualResolver(context = null)

    @Test
    fun pickBestTheSportsDbPlayer_skipsManagersAndPrioritizesForwardsWithCutout() {
        val sampleJson = """
            {
              "player": [
                {
                  "strPlayer": "Abel Ferreira",
                  "strPosition": "Manager",
                  "strCutout": "https://r2.thesportsdb.com/manager.png"
                },
                {
                  "strPlayer": "Weverton",
                  "strPosition": "Goalkeeper",
                  "strCutout": "https://r2.thesportsdb.com/gk.png"
                },
                {
                  "strPlayer": "Bruno Henrique",
                  "strPosition": "Attacker",
                  "strCutout": "https://r2.thesportsdb.com/bh_cutout.png",
                  "strRender": "https://r2.thesportsdb.com/bh_render.png"
                },
                {
                  "strPlayer": "Gerson",
                  "strPosition": "Central Midfield",
                  "strRender": "https://r2.thesportsdb.com/gerson_render.png"
                }
              ]
            }
        """.trimIndent()

        val best = resolver.pickBestTheSportsDbPlayer(sampleJson)
        assertNotNull(best)
        assertEquals("Bruno Henrique", best.first)
        assertEquals("https://r2.thesportsdb.com/bh_cutout.png", best.second)
    }

    @Test
    fun pickBestEspnRosterPlayer_selectsAttackerWithHeadshot() {
        val sampleJson = """
            {
              "athletes": [
                {
                  "displayName": "Sem Foto",
                  "position": {"abbreviation": "F"}
                },
                {
                  "displayName": "Carlos Teran",
                  "position": {"abbreviation": "D"},
                  "headshot": {"href": "https://a.espncdn.com/i/headshots/soccer/players/full/192080.png"}
                },
                {
                  "displayName": "Kerwin Vargas",
                  "position": {"abbreviation": "F"},
                  "headshot": {"href": "https://a.espncdn.com/i/headshots/soccer/players/full/999999.png"}
                }
              ]
            }
        """.trimIndent()

        val best = resolver.pickBestEspnRosterPlayer(sampleJson)
        assertNotNull(best)
        assertEquals("Kerwin Vargas", best.first)
        assertEquals("https://a.espncdn.com/i/headshots/soccer/players/full/999999.png", best.second)
    }

    @Test
    fun parseEspnScoreboard_extractsTeamIdsReadableColorsAndLeaderHeadshots() {
        val sampleJson = """
            {
              "events": [
                {
                  "id": "401841338",
                  "name": "São Paulo at Athletico Paranaense",
                  "date": "2026-12-09T23:00:00Z",
                  "status": {"type": {"state": "pre", "shortDetail": "Agendado"}},
                  "competitions": [
                    {
                      "competitors": [
                        {
                          "homeAway": "home",
                          "team": {
                            "id": "3458",
                            "shortDisplayName": "Athletico-PR",
                            "displayName": "Athletico Paranaense",
                            "color": "ffffff",
                            "alternateColor": "D80518",
                            "logo": "https://a.espncdn.com/cap.png"
                          },
                          "leaders": [
                            {
                              "leaders": [
                                {
                                  "athlete": {
                                    "shortName": "L. Vitor",
                                    "headshot": "https://a.espncdn.com/lvitor.png"
                                  }
                                }
                              ]
                            }
                          ]
                        },
                        {
                          "homeAway": "away",
                          "team": {
                            "id": "2026",
                            "shortDisplayName": "São Paulo",
                            "displayName": "São Paulo",
                            "color": "C60000",
                            "alternateColor": "000000",
                            "logo": "https://a.espncdn.com/spfc.png"
                          }
                        }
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
        val ev = parsed.first()
        assertEquals("3458", ev.homeTeamId)
        assertEquals("2026", ev.awayTeamId)
        assertEquals("Athletico Paranaense", ev.homeFullName)
        assertEquals("D80518", ev.homeColorHex)
        assertEquals("C60000", ev.awayColorHex)
        assertEquals("L. Vitor", ev.homePlayerName)
        assertEquals("https://a.espncdn.com/lvitor.png", ev.homePlayerImageUrl)
        assertEquals("Goleiro", repo.translatePositionLabel("Goalkeeper"))
        assertEquals("Lateral-direito", repo.translatePositionLabel("Right-Back"))
        assertEquals("Volante", repo.translatePositionLabel("Defensive Midfield"))
        assertEquals("Centroavante", repo.translatePositionLabel("Centre-Forward"))
    }
}
