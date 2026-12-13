package play.ott.nativeapp.sports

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
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class SportsRepository(
    private val httpClient: OkHttpClient = defaultHttpClient(),
) {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private var cachedEvents: List<SportsEvent> = emptyList()
    private var lastFetchMs: Long = 0L
    private val detailCache = ConcurrentHashMap<String, Pair<Long, SportsMatchDetail>>()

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
        SportsLeagueConfig(SportCategory.MOTORSPORT, "racing/f1", "Fórmula 1"),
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
                .thenBy { it.startTimeIso ?: "" },
        )

        if (sorted.isNotEmpty()) {
            cachedEvents = sorted
            lastFetchMs = now
        }
        sorted
    }

    private fun fetchLeagueEvents(league: SportsLeagueConfig): List<SportsEvent> {
        // Usa o scoreboard ativo oficial da liga (sem forçar ?dates= do relógio local),
        // garantindo que jogos ao vivo e da rodada atual sempre apareçam mesmo se o relógio divergir.
        val url = "https://site.api.espn.com/apis/site/v2/sports/${league.path}/scoreboard"
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .build()

        return runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val body = response.body.string()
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

            val homeTeamObj = homeObj?.get("team")?.jsonObject
            val awayTeamObj = awayObj?.get("team")?.jsonObject
            val homeTeamId = homeTeamObj?.get("id")?.jsonPrimitive?.contentOrNull
            val awayTeamId = awayTeamObj?.get("id")?.jsonPrimitive?.contentOrNull
            val homeFullName = homeTeamObj?.get("displayName")?.jsonPrimitive?.contentOrNull
            val awayFullName = awayTeamObj?.get("displayName")?.jsonPrimitive?.contentOrNull
            val homeTeam = homeTeamObj?.get("shortDisplayName")?.jsonPrimitive?.contentOrNull
                ?: homeFullName
                ?: homeObj?.get("athlete")?.jsonObject?.get("displayName")?.jsonPrimitive?.contentOrNull
                ?: title
            val awayTeam = awayTeamObj?.get("shortDisplayName")?.jsonPrimitive?.contentOrNull
                ?: awayFullName
                ?: awayObj?.get("athlete")?.jsonObject?.get("displayName")?.jsonPrimitive?.contentOrNull
                ?: ""

            val homeLogo = homeTeamObj?.get("logo")?.jsonPrimitive?.contentOrNull
            val awayLogo = awayTeamObj?.get("logo")?.jsonPrimitive?.contentOrNull
            val homeColorHex = pickReadableTeamColor(
                homeTeamObj?.get("color")?.jsonPrimitive?.contentOrNull,
                homeTeamObj?.get("alternateColor")?.jsonPrimitive?.contentOrNull,
            )
            val awayColorHex = pickReadableTeamColor(
                awayTeamObj?.get("color")?.jsonPrimitive?.contentOrNull,
                awayTeamObj?.get("alternateColor")?.jsonPrimitive?.contentOrNull,
            )
            val (homePlayerName, homePlayerImageUrl) = extractLeaderHeadshot(homeObj)
            val (awayPlayerName, awayPlayerImageUrl) = extractLeaderHeadshot(awayObj)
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
                broadcasts = broadcasts.distinct(),
                homeTeamId = homeTeamId,
                awayTeamId = awayTeamId,
                homeFullName = homeFullName ?: homeTeam,
                awayFullName = (awayFullName ?: awayTeam).takeIf { it.isNotBlank() },
                homeColorHex = homeColorHex,
                awayColorHex = awayColorHex,
                homePlayerImageUrl = homePlayerImageUrl,
                awayPlayerImageUrl = awayPlayerImageUrl,
                homePlayerName = homePlayerName,
                awayPlayerName = awayPlayerName,
            )
        }
    }

    suspend fun fetchMatchDetail(event: SportsEvent, forceRefresh: Boolean = false): SportsMatchDetail = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val cached = detailCache[event.id]
        if (!forceRefresh && cached != null && (now - cached.first) < CACHE_TTL_MS) {
            return@withContext cached.second
        }

        val parts = event.id.split(":")
        if (parts.size < 2) {
            return@withContext SportsMatchDetail(eventId = event.id)
        }
        val leaguePath = parts[0]
        val rawEventId = parts[1]
        val url = "https://site.api.espn.com/apis/site/v2/sports/$leaguePath/summary?event=$rawEventId"
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .build()

        val parsed = runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@runCatching SportsMatchDetail(eventId = event.id)
                val body = response.body.string()
                if (body.isBlank()) return@runCatching SportsMatchDetail(eventId = event.id)
                parseEspnMatchDetail(body, event)
            }
        }.getOrElse { SportsMatchDetail(eventId = event.id) }

        detailCache[event.id] = now to parsed
        parsed
    }

    internal fun parseEspnMatchDetail(rawJson: String, event: SportsEvent): SportsMatchDetail {
        val root = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull()
            ?: return SportsMatchDetail(eventId = event.id)

        // 1. Venue & Hero Image
        val venueObj = root["gameInfo"]?.jsonObject?.get("venue")?.jsonObject
        val venueName = venueObj?.get("fullName")?.jsonPrimitive?.contentOrNull
        val venueImg = (venueObj?.get("images") as? JsonArray)
            ?.firstOrNull()?.jsonObject?.get("href")?.jsonPrimitive?.contentOrNull
            ?: (root["article"]?.jsonObject?.get("images") as? JsonArray)
                ?.firstOrNull()?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
            ?: (root["videos"] as? JsonArray)
                ?.firstOrNull()?.jsonObject?.get("thumbnail")?.jsonPrimitive?.contentOrNull

        // 2. Odds (pickcenter)
        val pick0 = (root["pickcenter"] as? JsonArray)?.firstOrNull()?.jsonObject
        val details = pick0?.get("details")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        val overUnder = pick0?.get("overUnder")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        val oddsText = listOfNotNull(
            details,
            overUnder?.let { "O/U $it" },
        ).joinToString(" · ").takeIf { it.isNotBlank() }

        // 3. Boxscore team stats (Visão geral)
        val boxTeams = (root["boxscore"]?.jsonObject?.get("teams") as? JsonArray).orEmpty()
            .mapNotNull { it as? JsonObject }
        val homeBox = boxTeams.firstOrNull { it["homeAway"]?.jsonPrimitive?.contentOrNull == "home" }
            ?: boxTeams.getOrNull(0)
        val awayBox = boxTeams.firstOrNull { it["homeAway"]?.jsonPrimitive?.contentOrNull == "away" }
            ?: boxTeams.getOrNull(1)

        val homeAbbr = homeBox?.get("team")?.jsonObject?.get("abbreviation")?.jsonPrimitive?.contentOrNull
            ?: event.homeTeam.take(3).uppercase()
        val awayAbbr = awayBox?.get("team")?.jsonObject?.get("abbreviation")?.jsonPrimitive?.contentOrNull
            ?: event.awayTeam.take(3).uppercase()

        val homeStatsList = (homeBox?.get("statistics") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        val awayStatsByKey = (awayBox?.get("statistics") as? JsonArray).orEmpty()
            .mapNotNull { it as? JsonObject }
            .associateBy {
                it["name"]?.jsonPrimitive?.contentOrNull
                    ?: it["label"]?.jsonPrimitive?.contentOrNull
                    ?: ""
            }

        val stats = homeStatsList.mapNotNull { hStat ->
            val key = hStat["name"]?.jsonPrimitive?.contentOrNull
                ?: hStat["label"]?.jsonPrimitive?.contentOrNull
                ?: return@mapNotNull null
            val label = hStat["label"]?.jsonPrimitive?.contentOrNull ?: key
            val hVal = hStat["displayValue"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val aVal = awayStatsByKey[key]?.get("displayValue")?.jsonPrimitive?.contentOrNull ?: "-"
            MatchStatComparison(
                label = translateStatLabel(label),
                homeValue = hVal,
                awayValue = aVal,
                homeNumeric = parseNumericStat(hVal),
                awayNumeric = parseNumericStat(aVal),
            )
        }

        // 4. Lineups (Escalações - futebol via rosters, basquete/NFL via boxscore.players)
        val lineups = mutableListOf<MatchTeamLineup>()
        val rostersArr = root["rosters"] as? JsonArray
        if (!rostersArr.isNullOrEmpty()) {
            for (rEl in rostersArr) {
                val rObj = rEl as? JsonObject ?: continue
                val tName = rObj["team"]?.jsonObject?.get("displayName")?.jsonPrimitive?.contentOrNull
                    ?: rObj["team"]?.jsonObject?.get("shortDisplayName")?.jsonPrimitive?.contentOrNull
                    ?: continue
                val formation = rObj["formation"]?.jsonPrimitive?.contentOrNull
                val players = (rObj["roster"] as? JsonArray).orEmpty().mapNotNull { pEl ->
                    val pObj = pEl as? JsonObject ?: return@mapNotNull null
                    val athlete = pObj["athlete"]?.jsonObject ?: return@mapNotNull null
                    val pName = athlete["displayName"]?.jsonPrimitive?.contentOrNull
                        ?: athlete["shortName"]?.jsonPrimitive?.contentOrNull
                        ?: return@mapNotNull null
                    val jersey = pObj["jersey"]?.jsonPrimitive?.contentOrNull ?: "-"
                    val rawPos = pObj["position"]?.jsonObject?.get("displayName")?.jsonPrimitive?.contentOrNull
                        ?: pObj["position"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull
                        ?: ""
                    val pos = translatePositionLabel(rawPos)
                    val starter = pObj["starter"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() ?: false
                    val finalPos = when {
                        starter -> pos
                        pos.isBlank() || pos.equals("Reserva", ignoreCase = true) -> "Reserva"
                        else -> "$pos (Reserva)"
                    }
                    MatchLineupPlayer(
                        jersey = jersey,
                        name = pName,
                        position = finalPos,
                        isStarter = starter,
                    )
                }.sortedByDescending { it.isStarter }
                if (players.isNotEmpty()) {
                    lineups.add(MatchTeamLineup(teamName = tName, formation = formation, players = players))
                }
            }
        } else {
            val boxPlayers = root["boxscore"]?.jsonObject?.get("players") as? JsonArray
            boxPlayers?.forEach { teamEl ->
                val tObj = teamEl as? JsonObject ?: return@forEach
                val tName = tObj["team"]?.jsonObject?.get("displayName")?.jsonPrimitive?.contentOrNull ?: return@forEach
                val statGroup = (tObj["statistics"] as? JsonArray)?.firstOrNull()?.jsonObject ?: return@forEach
                val players = (statGroup["athletes"] as? JsonArray).orEmpty().mapNotNull { aEl ->
                    val aObj = aEl as? JsonObject ?: return@mapNotNull null
                    val ath = aObj["athlete"]?.jsonObject ?: return@mapNotNull null
                    val pName = ath["displayName"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    val jersey = ath["jersey"]?.jsonPrimitive?.contentOrNull ?: "-"
                    val pos = translatePositionLabel(
                        ath["position"]?.jsonObject?.get("displayName")?.jsonPrimitive?.contentOrNull
                            ?: ath["position"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull
                            ?: "",
                    )
                    val starter = aObj["starter"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() ?: false
                    MatchLineupPlayer(jersey = jersey, name = pName, position = pos, isStarter = starter)
                }.sortedByDescending { it.isStarter }
                if (players.isNotEmpty()) {
                    lineups.add(MatchTeamLineup(teamName = tName, formation = null, players = players))
                }
            }
        }

        // 5. Standings (Classificação)
        val standingGroups = mutableListOf<MatchStandingGroup>()
        val groupsArr = root["standings"]?.jsonObject?.get("groups") as? JsonArray
        groupsArr?.forEach { gEl ->
            val gObj = gEl as? JsonObject ?: return@forEach
            val header = gObj["header"]?.jsonPrimitive?.contentOrNull ?: event.leagueName
            val entries = (gObj["standings"]?.jsonObject?.get("entries") as? JsonArray).orEmpty()
            val rows = entries.mapIndexedNotNull { idx, eEl ->
                val eObj = eEl as? JsonObject ?: return@mapIndexedNotNull null
                val teamEl = eObj["team"]
                val teamName = when (teamEl) {
                    is JsonObject -> teamEl["shortDisplayName"]?.jsonPrimitive?.contentOrNull
                        ?: teamEl["displayName"]?.jsonPrimitive?.contentOrNull
                    else -> teamEl?.jsonPrimitive?.contentOrNull
                } ?: return@mapIndexedNotNull null
                val teamLogo = (eObj["logo"] as? JsonArray)
                    ?.firstOrNull()?.jsonObject?.get("href")?.jsonPrimitive?.contentOrNull
                val statMap = (eObj["stats"] as? JsonArray).orEmpty()
                    .mapNotNull { it as? JsonObject }
                    .associateBy { it["name"]?.jsonPrimitive?.contentOrNull ?: "" }
                fun s(vararg keys: String): String {
                    for (k in keys) {
                        val v = statMap[k]?.get("displayValue")?.jsonPrimitive?.contentOrNull
                        if (!v.isNullOrBlank()) return v
                    }
                    return "-"
                }
                val isHighlighted = teamName.contains(event.homeTeam, ignoreCase = true) ||
                    event.homeTeam.contains(teamName, ignoreCase = true) ||
                    (event.awayTeam.isNotBlank() && (
                        teamName.contains(event.awayTeam, ignoreCase = true) ||
                            event.awayTeam.contains(teamName, ignoreCase = true)
                        ))
                MatchStandingRow(
                    rank = idx + 1,
                    teamName = teamName,
                    teamLogo = teamLogo,
                    gamesPlayed = s("gamesPlayed", "GP"),
                    wins = s("wins", "W"),
                    draws = s("ties", "D"),
                    losses = s("losses", "L"),
                    diff = s("pointDifferential", "differential", "GD"),
                    points = s("points", "winPercent", "PCT"),
                    isHighlighted = isHighlighted,
                )
            }
            if (rows.isNotEmpty()) {
                standingGroups.add(MatchStandingGroup(title = header, rows = rows))
            }
        }

        // 6. Videos / Highlights (Melhores momentos e clipes em vídeo)
        val videos = (root["videos"] as? JsonArray).orEmpty().mapNotNull { vEl ->
            val vObj = vEl as? JsonObject ?: return@mapNotNull null
            val vid = vObj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val headline = vObj["headline"]?.jsonPrimitive?.contentOrNull
                ?: vObj["title"]?.jsonPrimitive?.contentOrNull
                ?: return@mapNotNull null
            val thumb = vObj["thumbnail"]?.jsonPrimitive?.contentOrNull
            val duration = vObj["duration"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
            val sourceObj = vObj["links"]?.jsonObject?.get("source")?.jsonObject
            val hlsUrl = sourceObj?.get("HLS")?.jsonObject?.get("href")?.jsonPrimitive?.contentOrNull
                ?: sourceObj?.get("HD")?.jsonObject?.get("href")?.jsonPrimitive?.contentOrNull
                ?: sourceObj?.get("mezzanine")?.jsonObject?.get("href")?.jsonPrimitive?.contentOrNull
                ?: sourceObj?.get("href")?.jsonPrimitive?.contentOrNull
            MatchVideoClip(
                id = vid,
                headline = headline,
                thumbnailUrl = thumb,
                durationSeconds = duration,
                videoUrl = hlsUrl,
            )
        }

        return SportsMatchDetail(
            eventId = event.id,
            venueName = venueName,
            venueImageUrl = venueImg,
            oddsText = oddsText,
            homeAbbr = homeAbbr,
            awayAbbr = awayAbbr,
            stats = stats,
            lineups = lineups,
            standings = standingGroups,
            videos = videos,
        )
    }

    private fun extractLeaderHeadshot(competitorObj: JsonObject?): Pair<String?, String?> {
        val leaderCats = (competitorObj?.get("leaders") as? JsonArray).orEmpty()
        for (cat in leaderCats) {
            val entries = (cat as? JsonObject)?.get("leaders") as? JsonArray ?: continue
            for (entry in entries) {
                val athlete = (entry as? JsonObject)?.get("athlete")?.jsonObject ?: continue
                val headshot = athlete["headshot"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("http") }
                if (headshot != null) {
                    val name = athlete["shortName"]?.jsonPrimitive?.contentOrNull
                        ?: athlete["displayName"]?.jsonPrimitive?.contentOrNull
                    return name to headshot
                }
            }
        }
        return null to null
    }

    internal fun pickReadableTeamColor(primaryRaw: String?, alternateRaw: String?): String? {
        fun clean(raw: String?): String? {
            val hex = raw?.trim()?.removePrefix("#")?.uppercase().orEmpty()
            return if (hex.matches(Regex("^[0-9A-F]{6}$"))) hex else null
        }
        fun isTooPlainOrExtreme(hex: String): Boolean {
            if (hex == "FFFFFF" || hex == "000000") return true
            val r = hex.substring(0, 2).toInt(16)
            val g = hex.substring(2, 4).toInt(16)
            val b = hex.substring(4, 6).toInt(16)
            val luma = 0.299 * r + 0.587 * g + 0.114 * b
            return luma > 225.0 || luma < 14.0
        }
        val primary = clean(primaryRaw)
        val alternate = clean(alternateRaw)
        if (primary != null && !isTooPlainOrExtreme(primary)) return primary
        if (alternate != null && !isTooPlainOrExtreme(alternate)) return alternate
        return primary ?: alternate
    }

    internal fun translatePositionLabel(raw: String): String {
        val cleaned = raw.trim()
        if (cleaned.isBlank()) return ""
        return when (cleaned.lowercase()) {
            "goalkeeper", "gk" -> "Goleiro"
            "defender", "def" -> "Defensor"
            "center back", "centre back", "centre-back", "center-back", "central defender", "cb" -> "Zagueiro"
            "right back", "right-back", "right defender", "right wing-back", "right wingback", "rb", "rwb" -> "Lateral-direito"
            "left back", "left-back", "left defender", "left wing-back", "left wingback", "lb", "lwb" -> "Lateral-esquerdo"
            "wing-back", "wingback", "full back", "full-back" -> "Lateral"
            "sweeper" -> "Líbero"
            "defensive midfielder", "defensive midfield", "cdm", "dm" -> "Volante"
            "attacking midfielder", "attacking midfield", "cam", "am" -> "Meia-atacante"
            "right midfielder", "right midfield", "rm" -> "Meia-direita"
            "left midfielder", "left midfield", "lm" -> "Meia-esquerda"
            "midfielder", "central midfielder", "center midfielder", "centre midfielder", "midfield", "cm", "mf" -> "Meio-campista"
            "center forward", "centre forward", "centre-forward", "center-forward", "striker", "cf", "st" -> "Centroavante"
            "right winger", "right wing", "right forward", "rw" -> "Ponta-direita"
            "left winger", "left wing", "left forward", "lw" -> "Ponta-esquerda"
            "winger", "wing" -> "Ponta"
            "second striker", "ss" -> "Segundo atacante"
            "forward", "attacker", "fw" -> "Atacante"
            "substitute", "sub" -> "Reserva"
            "point guard", "pg", "guard" -> "Armador"
            "shooting guard", "sg" -> "Ala-armador"
            "small forward", "sf" -> "Ala"
            "power forward", "pf" -> "Ala-pivô"
            "center", "c" -> "Pivô"
            else -> cleaned
        }
    }

    private fun parseNumericStat(raw: String): Float? {
        val cleaned = raw.trim().removeSuffix("%")
        return cleaned.toFloatOrNull()
    }

    private fun translateStatLabel(raw: String): String = when (raw.lowercase()) {
        "possession" -> "Posse de bola"
        "shots" -> "Finalizações"
        "shots on target" -> "Chutes no gol"
        "corners" -> "Escanteios"
        "fouls" -> "Faltas"
        "yellow cards" -> "Cartões amarelos"
        "red cards" -> "Cartões vermelhos"
        "offsides" -> "Impedimentos"
        "saves" -> "Defesas"
        "streak" -> "Sequência"
        "points against" -> "Pontos sofridos"
        "last ten games" -> "Últimos 10 jogos"
        "points per game" -> "Pontos por jogo"
        "field goal %" -> "Aproveitamento quadra %"
        "three point %" -> "Bolas de 3 pts %"
        "rebounds per game" -> "Rebotes por jogo"
        "assists per game" -> "Assistências por jogo"
        "goal difference" -> "Saldo de gols"
        "total goals" -> "Gols marcados"
        "goals against" -> "Gols sofridos"
        "assists" -> "Assistências"
        "wins" -> "Vitórias"
        "draws" -> "Empates"
        "losses" -> "Derrotas"
        else -> raw
    }

    companion object {
        private const val CACHE_TTL_MS = 2 * 60 * 1000L

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}
