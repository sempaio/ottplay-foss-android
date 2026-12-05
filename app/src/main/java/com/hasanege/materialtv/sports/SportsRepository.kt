package com.hasanege.materialtv.sports

import com.hasanege.materialtv.network.RetrofitClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SportsRepository @Inject constructor() {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private var cachedEvents: List<SportsEvent> = emptyList()
    private var lastFetchMs: Long = 0L

    private val leagues = listOf(
        SportsLeagueConfig(SportCategory.SOCCER, "soccer/bra.1", "Brasileirão Série A"),
        SportsLeagueConfig(SportCategory.SOCCER, "soccer/bra.2", "Brasileirão Série B"),
        SportsLeagueConfig(SportCategory.SOCCER, "soccer/bra.copa_do_brazil", "Copa do Brasil"),
        SportsLeagueConfig(SportCategory.SOCCER, "soccer/conmebol.libertadores", "Libertadores"),
        SportsLeagueConfig(SportCategory.SOCCER, "soccer/conmebol.sudamericana", "Sul-Americana"),
        SportsLeagueConfig(SportCategory.SOCCER, "soccer/uefa.champions", "Champions League"),
        SportsLeagueConfig(SportCategory.SOCCER, "soccer/uefa.europa", "Europa League"),
        SportsLeagueConfig(SportCategory.SOCCER, "soccer/eng.1", "Premier League"),
        SportsLeagueConfig(SportCategory.SOCCER, "soccer/esp.1", "La Liga"),
        SportsLeagueConfig(SportCategory.SOCCER, "soccer/ita.1", "Serie A Itália"),
        SportsLeagueConfig(SportCategory.SOCCER, "soccer/ger.1", "Bundesliga"),
        SportsLeagueConfig(SportCategory.SOCCER, "soccer/fra.1", "Ligue 1"),
        SportsLeagueConfig(SportCategory.BASKETBALL, "basketball/nba", "NBA"),
        SportsLeagueConfig(SportCategory.BASKETBALL, "basketball/mens-college-basketball", "NCAA Basquete"),
        SportsLeagueConfig(SportCategory.BASKETBALL, "basketball/wnba", "WNBA"),
        SportsLeagueConfig(SportCategory.NFL, "football/nfl", "NFL"),
        SportsLeagueConfig(SportCategory.MMA, "mma/ufc", "UFC"),
        SportsLeagueConfig(SportCategory.MOTORSPORT, "racing/f1", "Fórmula 1")
    )

    suspend fun fetchScoreboards(forceRefresh: Boolean = false): List<SportsEvent> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!forceRefresh && cachedEvents.isNotEmpty() && (now - lastFetchMs) < CACHE_TTL_MS) {
            return@withContext cachedEvents
        }

        val results = coroutineScope {
            leagues.map { league ->
                async { fetchLeagueEvents(league) }
            }.awaitAll().flatten()
        }

        val sorted = results.sortedWith(
            compareByDescending<SportsEvent> { it.isLive }
                .thenBy { it.isCompleted }
                .thenBy { it.startTimeIso ?: "" }
        )

        if (sorted.isNotEmpty()) {
            cachedEvents = sorted
            lastFetchMs = now
        }
        sorted
    }

    private fun dateRangeQuery(): String {
        val zone = java.time.ZoneId.of("America/Sao_Paulo")
        val fmt = java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd")
        val today = java.time.LocalDate.now(zone)
        val start = today.minusDays(1)
        val end = today.plusDays(3)
        return "${start.format(fmt)}-${end.format(fmt)}"
    }

    private fun fetchLeagueEvents(league: SportsLeagueConfig): List<SportsEvent> {
        val url = "https://site.api.espn.com/apis/site/v2/sports/${league.path}/scoreboard?dates=${dateRangeQuery()}"
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .build()

        return runCatching {
            RetrofitClient.safeOkHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) return emptyList()
                parseEspnScoreboard(body, league)
            }
        }.getOrElse { emptyList() }
    }

    internal fun parseEspnScoreboard(rawJson: String, league: SportsLeagueConfig): List<SportsEvent> {
        val root = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return emptyList()
        val eventsArray = root["events"] as? JsonArray ?: return emptyList()

        return eventsArray.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val title = obj["name"]?.jsonPrimitive?.contentOrNull
                ?: obj["shortName"]?.jsonPrimitive?.contentOrNull
                ?: return@mapNotNull null
            val dateIso = obj["date"]?.jsonPrimitive?.contentOrNull

            val competition = (obj["competitions"] as? JsonArray)?.firstOrNull()?.jsonObject
            val competitors = competition?.get("competitors") as? JsonArray
            val homeObj = competitors?.firstOrNull {
                it.jsonObject["homeAway"]?.jsonPrimitive?.contentOrNull == "home"
            }?.jsonObject ?: competitors?.getOrNull(0)?.jsonObject
            val awayObj = competitors?.firstOrNull {
                it.jsonObject["homeAway"]?.jsonPrimitive?.contentOrNull == "away"
            }?.jsonObject ?: competitors?.getOrNull(1)?.jsonObject

            val homeTeam = homeObj?.get("team")?.jsonObject?.get("shortDisplayName")?.jsonPrimitive?.contentOrNull
                ?: homeObj?.get("team")?.jsonObject?.get("displayName")?.jsonPrimitive?.contentOrNull
                ?: homeObj?.get("athlete")?.jsonObject?.get("displayName")?.jsonPrimitive?.contentOrNull
                ?: title
            val awayTeam = awayObj?.get("team")?.jsonObject?.get("shortDisplayName")?.jsonPrimitive?.contentOrNull
                ?: awayObj?.get("team")?.jsonObject?.get("displayName")?.jsonPrimitive?.contentOrNull
                ?: awayObj?.get("athlete")?.jsonObject?.get("displayName")?.jsonPrimitive?.contentOrNull
                ?: ""

            val homeLogo = homeObj?.get("team")?.jsonObject?.get("logo")?.jsonPrimitive?.contentOrNull
            val awayLogo = awayObj?.get("team")?.jsonObject?.get("logo")?.jsonPrimitive?.contentOrNull
            val homeScore = homeObj?.get("score")?.jsonPrimitive?.contentOrNull
            val awayScore = awayObj?.get("score")?.jsonPrimitive?.contentOrNull
            val homeRecord = (homeObj?.get("records") as? JsonArray)?.firstOrNull()?.jsonObject?.get("summary")?.jsonPrimitive?.contentOrNull
            val awayRecord = (awayObj?.get("records") as? JsonArray)?.firstOrNull()?.jsonObject?.get("summary")?.jsonPrimitive?.contentOrNull

            val statusObj = obj["status"]?.jsonObject ?: competition?.get("status")?.jsonObject
            val statusType = statusObj?.get("type")?.jsonObject
            val state = statusType?.get("state")?.jsonPrimitive?.contentOrNull ?: "pre"
            val shortDetail = statusType?.get("shortDetail")?.jsonPrimitive?.contentOrNull
                ?: statusType?.get("description")?.jsonPrimitive?.contentOrNull
                ?: ""

            val broadcasts = mutableListOf<String>()
            (competition?.get("broadcasts") as? JsonArray)?.forEach { b ->
                (b.jsonObject["names"] as? JsonArray)?.forEach { nameEl ->
                    nameEl.jsonPrimitive.contentOrNull?.takeIf { it.isNotBlank() }?.let { broadcasts.add(it) }
                }
            }
            (competition?.get("geoBroadcasts") as? JsonArray)?.forEach { b ->
                b.jsonObject["media"]?.jsonObject?.get("shortName")?.jsonPrimitive?.contentOrNull
                    ?.takeIf { it.isNotBlank() }
                    ?.let { broadcasts.add(it) }
            }

            SportsEvent(
                id = "${league.path}:$id",
                sport = league.sport,
                leagueName = league.displayName,
                title = title,
                homeTeam = homeTeam,
                awayTeam = awayTeam,
                homeLogo = homeLogo,
                awayLogo = awayLogo,
                homeScore = homeScore,
                awayScore = awayScore,
                homeRecord = homeRecord,
                awayRecord = awayRecord,
                statusText = shortDetail,
                isLive = state == "in",
                isCompleted = state == "post",
                startTimeIso = dateIso,
                broadcasts = broadcasts.distinct()
            )
        }
    }

    companion object {
        private const val CACHE_TTL_MS = 2 * 60 * 1000L
    }
}
