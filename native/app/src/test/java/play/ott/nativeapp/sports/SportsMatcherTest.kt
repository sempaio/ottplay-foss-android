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

    @Test
    fun realM81CategoriesAndChannels_includeSportyNetCazePrimeDisneyMaxWithoutNonSports() {
        assertTrue(SportsMatcher.isSportsCategoryName("CANAIS: DISNEY + SÉRIE B ⚽"))
        assertTrue(SportsMatcher.isSportsCategoryName("CANAIS: PRIME VIDEO ⚽"))
        assertTrue(SportsMatcher.isSportsCategoryName("CANAIS: PPV / ESPORTES ⚽"))
        assertTrue(SportsMatcher.isSportsCategoryName("JOGOS DE HOJE ⚽"))
        assertTrue(SportsMatcher.isSportsCategoryName("CANAIS: MAX - CHAMPIONS LEAGUE ⚽"))

        assertFalse(SportsMatcher.isSportsCategoryName("CANAIS: INFANTIS ✨"))
        assertFalse(SportsMatcher.isSportsCategoryName("CANAIS: HBO ✨"))
        assertFalse(SportsMatcher.isSportsCategoryName("CANAIS: FILMES E SÉRIES ✨"))

        val m81Catalog = listOf(
            channel("sportynet", "SPORTYNET", "CANAIS: PPV / ESPORTES ⚽"),
            channel("caze", "CAZÉ TV HD", "CANAIS: PPV / ESPORTES ⚽"),
            channel("caze-fhd", "CAZE TV FHD", "CANAIS: PPV / ESPORTES ⚽"),
            channel("disney-1", "DISNEY + 01 HD", "CANAIS: DISNEY + SÉRIE B ⚽"),
            channel("prime-1", "PRIME VIDEO 01", "CANAIS: PRIME VIDEO ⚽"),
            channel("max-1", "HBO MAX 01", "CANAIS: MAX - CHAMPIONS LEAGUE ⚽"),
            channel("xsports", "X SPORTS FHD", "CANAIS: ESPORTES ⚽"),
            channel("goat", "CANAL GOAT 01", "CANAIS: PPV / ESPORTES ⚽"),
            channel("getv", "GE TV FHD", "CANAIS: PPV / ESPORTES ⚽"),
            channel("cinemax", "CINEMAX", "CANAIS: FILMES E SÉRIES ✨"),
            channel("disney-kids", "Disney Channel", "CANAIS: INFANTIS ✨"),
        )

        val filtered = SportsMatcher.filterSportsChannels(m81Catalog)
        val filteredNames = filtered.map { it.name }.toSet()

        assertTrue("SPORTYNET" in filteredNames)
        assertTrue("CAZÉ TV HD" in filteredNames || "CAZE TV FHD" in filteredNames)
        assertTrue("DISNEY + 01 HD" in filteredNames)
        assertTrue("PRIME VIDEO 01" in filteredNames)
        assertTrue("HBO MAX 01" in filteredNames)
        assertTrue("X SPORTS FHD" in filteredNames)
        assertTrue("CANAL GOAT 01" in filteredNames)
        assertTrue("GE TV FHD" in filteredNames)
        assertFalse("CINEMAX" in filteredNames)
        assertFalse("Disney Channel" in filteredNames)
    }

    @Test
    fun brasileiraoWithoutBroadcasts_diversifiesBroadcastersAndPrioritizesPpvMatch() {
        val m81Channels = buildList {
            for (i in 2..8) {
                add(channel("prem-$i", "PREMIERE $i HD", "CANAIS: PREMIERE ⚽"))
            }
            add(channel("prem-clubes", "PREMIERE CLUBES", "CANAIS: PREMIERE ⚽"))
            add(channel("sportv-1", "SPORTV HD", "CANAIS: SPORTV ⚽"))
            add(channel("caze-1", "CAZÉ TV HD", "CANAIS: PPV / ESPORTES ⚽"))
            add(channel("sportynet-1", "SPORTYNET", "CANAIS: PPV / ESPORTES ⚽"))
            add(channel("prime-1", "PRIME VIDEO 01", "CANAIS: PRIME VIDEO ⚽"))
            add(channel("disney-1", "DISNEY + 01 HD", "CANAIS: DISNEY + SÉRIE B ⚽"))
            add(channel("espn-1", "ESPN HD", "CANAIS: ESPN ⚽"))
            add(channel("max-1", "HBO MAX 01", "CANAIS: MAX - CHAMPIONS LEAGUE ⚽"))
            add(channel("ppv-fla-cor", "FLAMENGO X CORITIBA 01 ÁS: 16:00", "BRASILEIRÃO 29/11 ⚽"))
        }

        val serieAMatch = SportsEvent(
            id = "soccer/bra.1:900",
            sport = SportCategory.SOCCER,
            leagueName = "Brasileirão Série A",
            title = "Bahia x Vasco",
            homeTeam = "Bahia",
            awayTeam = "Vasco",
            broadcasts = emptyList(),
        )
        val matchedSerieA = SportsMatcher.matchChannelsForEvent(serieAMatch, m81Channels).map { it.name }.toSet()
        assertTrue("PREMIERE CLUBES" in matchedSerieA || matchedSerieA.any { it.startsWith("PREMIERE") })
        assertTrue("SPORTV HD" in matchedSerieA)
        assertTrue("CAZÉ TV HD" in matchedSerieA)
        assertTrue("SPORTYNET" in matchedSerieA)
        assertTrue("PRIME VIDEO 01" in matchedSerieA)

        val ppvEvent = SportsEvent(
            id = "soccer/bra.1:901",
            sport = SportCategory.SOCCER,
            leagueName = "Brasileirão Série A",
            title = "Flamengo x Coritiba",
            homeTeam = "Flamengo",
            awayTeam = "Coritiba",
            broadcasts = emptyList(),
        )
        val matchedPpv = SportsMatcher.matchChannelsForEvent(ppvEvent, m81Channels)
        assertEquals("FLAMENGO X CORITIBA 01 ÁS: 16:00", matchedPpv.first().name)

        val serieBMatch = SportsEvent(
            id = "soccer/bra.2:902",
            sport = SportCategory.SOCCER,
            leagueName = "Brasileirão Série B",
            title = "Santos x Ceará",
            homeTeam = "Santos",
            awayTeam = "Ceará",
            broadcasts = emptyList(),
        )
        val matchedSerieB = SportsMatcher.matchChannelsForEvent(serieBMatch, m81Channels).map { it.name }.toSet()
        assertTrue("DISNEY + 01 HD" in matchedSerieB)
        assertTrue("SPORTYNET" in matchedSerieB)
        assertTrue("CAZÉ TV HD" in matchedSerieB)
        assertTrue("ESPN HD" in matchedSerieB)

        val championsMatch = SportsEvent(
            id = "soccer/uefa.champions:903",
            sport = SportCategory.SOCCER,
            leagueName = "Champions League",
            title = "Real Madrid x Bayern",
            homeTeam = "Real Madrid",
            awayTeam = "Bayern",
            broadcasts = emptyList(),
        )
        val matchedChampions = SportsMatcher.matchChannelsForEvent(championsMatch, m81Channels).map { it.name }.toSet()
        assertTrue("HBO MAX 01" in matchedChampions)

        val bundesligaMatch = SportsEvent(
            id = "soccer/ger.1:904",
            sport = SportCategory.SOCCER,
            leagueName = "Bundesliga",
            title = "Dortmund x Leipzig",
            homeTeam = "Dortmund",
            awayTeam = "Leipzig",
            broadcasts = emptyList(),
        )
        val matchedBundesliga = SportsMatcher.matchChannelsForEvent(bundesligaMatch, m81Channels).map { it.name }.toSet()
        assertTrue("CAZÉ TV HD" in matchedBundesliga)
        assertTrue("SPORTYNET" in matchedBundesliga)

        val europaMatch = SportsEvent(
            id = "soccer/uefa.europa:905",
            sport = SportCategory.SOCCER,
            leagueName = "Europa League",
            title = "Roma x Porto",
            homeTeam = "Roma",
            awayTeam = "Porto",
            broadcasts = emptyList(),
        )
        val matchedEuropa = SportsMatcher.matchChannelsForEvent(europaMatch, m81Channels).map { it.name }.toSet()
        assertTrue("CAZÉ TV HD" in matchedEuropa)
        assertTrue("SPORTYNET" in matchedEuropa)
    }

    @Test
    fun uiStateDefaultsToFutebolAndGroupsOtherSportsWithoutOverlapInLiveTv() {
        val mixedEvents = listOf(
            SportsEvent(id = "f1", sport = SportCategory.SOCCER, leagueName = "Brasileirão Série A", title = "Flamengo x Vasco", homeTeam = "Flamengo", awayTeam = "Vasco"),
            SportsEvent(id = "b1", sport = SportCategory.BASKETBALL, leagueName = "NBA", title = "Lakers vs Celtics", homeTeam = "Lakers", awayTeam = "Celtics"),
            SportsEvent(id = "n1", sport = SportCategory.NFL, leagueName = "NFL", title = "Chiefs vs Bills", homeTeam = "Chiefs", awayTeam = "Bills"),
            SportsEvent(id = "m1", sport = SportCategory.MMA, leagueName = "UFC", title = "UFC Fight Night", homeTeam = "Fighter A", awayTeam = "Fighter B"),
            SportsEvent(id = "r1", sport = SportCategory.MOTORSPORT, leagueName = "Fórmula 1", title = "GP Interlagos", homeTeam = "GP Interlagos", awayTeam = ""),
        )

        val defaultState = SportsUiState(events = mixedEvents)
        assertEquals(SportCategory.SOCCER, defaultState.selectedCategory)
        assertEquals(listOf("f1"), defaultState.categoryEvents.map { it.id })

        val otherState = defaultState.copy(selectedCategory = SportCategory.OTHER)
        assertEquals(listOf("b1", "n1", "m1", "r1"), otherState.categoryEvents.map { it.id })

        val mixedLive = listOf(
            channel("globo", "GLOBO 4K", "CANAIS: 4K ⭐"),
            channel("sbt", "SBT HD", "CANAIS: SBT ✨"),
            channel("espn", "ESPN 4K", "CANAIS: 4K ⭐"),
            channel("prem", "PREMIERE CLUBES 4K", "CANAIS: 4K ⭐"),
            channel("sportynet", "SPORTYNET", "CANAIS: PPV / ESPORTES ⚽"),
            channel("caze", "CAZÉ TV HD", "CANAIS: PPV / ESPORTES ⚽"),
            channel("disney-b", "DISNEY + 01 HD", "CANAIS: DISNEY + SÉRIE B ⚽"),
        )
        val futebolChannels = mixedLive.filter { SportsMatcher.isSportsChannel(it) }
        val tvAoVivoChannels = mixedLive.filter { !SportsMatcher.isSportsChannel(it) }

        assertEquals(listOf("espn", "prem", "sportynet", "caze", "disney-b"), futebolChannels.map { it.id })
        assertEquals(listOf("globo", "sbt"), tvAoVivoChannels.map { it.id })
        assertTrue(futebolChannels.map { it.id }.intersect(tvAoVivoChannels.map { it.id }.toSet()).isEmpty())
    }
}
