package play.ott.nativeapp.sports

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

@Serializable
data class TeamVisualAsset(
    val playerImageUrl: String? = null,
    val playerName: String? = null,
    val fanartUrl: String? = null,
    val updatedAtMs: Long = 0L,
)

class SportsVisualResolver(
    private val context: Context?,
    private val httpClient: OkHttpClient = defaultHttpClient(),
) {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val prefs by lazy {
        context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
    private val memoryCache = ConcurrentHashMap<String, TeamVisualAsset>()
    private val tsdbThrottleMutex = Mutex()
    @Volatile
    private var lastTsdbCallMs: Long = 0L
    @Volatile
    private var tsdbRateLimitedUntilMs: Long = 0L

    fun teamCacheKey(teamName: String, fullName: String? = null): String {
        val raw = fullName?.takeIf { it.isNotBlank() } ?: teamName
        return SportsMatcher.normalize(raw).ifBlank { SportsMatcher.normalize(teamName) }
    }

    fun getCached(teamName: String, fullName: String? = null): TeamVisualAsset? {
        val key = teamCacheKey(teamName, fullName)
        if (key.isBlank()) return null
        val now = System.currentTimeMillis()
        memoryCache[key]?.let { cached ->
            if ((now - cached.updatedAtMs) < CACHE_TTL_MS) return cached
        }
        val storedJson = prefs?.getString(PREF_KEY_PREFIX + key, null) ?: return null
        val decoded = runCatching { json.decodeFromString<TeamVisualAsset>(storedJson) }.getOrNull() ?: return null
        if ((now - decoded.updatedAtMs) >= CACHE_TTL_MS) return null
        memoryCache[key] = decoded
        return decoded
    }

    private fun saveCached(key: String, asset: TeamVisualAsset) {
        if (key.isBlank()) return
        memoryCache[key] = asset
        runCatching {
            prefs?.edit { putString(PREF_KEY_PREFIX + key, json.encodeToString(asset)) }
        }
    }

    suspend fun resolveTeamVisual(
        teamName: String,
        fullName: String? = null,
        leaguePath: String = "",
        espnTeamId: String? = null,
    ): TeamVisualAsset? = withContext(Dispatchers.IO) {
        val key = teamCacheKey(teamName, fullName)
        if (key.isBlank()) return@withContext null
        getCached(teamName, fullName)?.let { return@withContext it }

        var playerName: String? = null
        var playerImage: String? = null
        var fanartUrl: String? = null

        // 1. Fonte primária: TheSportsDB (recortes PNG de jogadores + fanart de estádio)
        val tsdbTeam = fetchTheSportsDbTeam(teamName, fullName)
        if (tsdbTeam != null) {
            fanartUrl = tsdbTeam.fanartUrl
            val tsdbPlayer = fetchTheSportsDbBestPlayer(tsdbTeam.teamId)
            if (tsdbPlayer != null) {
                playerName = tsdbPlayer.first
                playerImage = tsdbPlayer.second
            }
        }

        // 2. Fallback: ESPN Roster (sem limite 429)
        if (playerImage == null && leaguePath.isNotBlank() && !espnTeamId.isNullOrBlank()) {
            val espnPlayer = fetchEspnBestRosterPlayer(leaguePath, espnTeamId)
            if (espnPlayer != null) {
                playerName = espnPlayer.first
                playerImage = espnPlayer.second
            }
        }

        if (playerImage != null || fanartUrl != null) {
            val asset = TeamVisualAsset(
                playerImageUrl = playerImage,
                playerName = playerName,
                fanartUrl = fanartUrl,
                updatedAtMs = System.currentTimeMillis(),
            )
            saveCached(key, asset)
            return@withContext asset
        }

        // Cache negativo curto só em memória para não repetir falha na mesma sessão
        val emptyAsset = TeamVisualAsset(updatedAtMs = System.currentTimeMillis() - CACHE_TTL_MS + NEGATIVE_TTL_MS)
        memoryCache[key] = emptyAsset
        null
    }

    private suspend fun fetchTheSportsDbTeam(teamName: String, fullName: String?): TsdbTeamHit? {
        val queries = buildSearchQueries(teamName, fullName)
        for (query in queries) {
            if (System.currentTimeMillis() < tsdbRateLimitedUntilMs) return null
            val encoded = runCatching { URLEncoder.encode(query, "UTF-8") }.getOrNull() ?: continue
            val body = throttledTsdbGet("https://www.thesportsdb.com/api/v1/json/123/searchteams.php?t=$encoded")
                ?: continue
            val hit = parseTheSportsDbTeamSearch(body)
            if (hit != null) return hit
        }
        return null
    }

    private suspend fun fetchTheSportsDbBestPlayer(tsdbTeamId: String): Pair<String, String>? {
        if (System.currentTimeMillis() < tsdbRateLimitedUntilMs) return null
        val body = throttledTsdbGet("https://www.thesportsdb.com/api/v1/json/123/lookup_all_players.php?id=$tsdbTeamId")
            ?: return null
        return pickBestTheSportsDbPlayer(body)
    }

    private suspend fun throttledTsdbGet(url: String): String? = tsdbThrottleMutex.withLock {
        val now = System.currentTimeMillis()
        if (now < tsdbRateLimitedUntilMs) return null
        val waitMs = TSDB_MIN_INTERVAL_MS - (now - lastTsdbCallMs)
        if (waitMs > 0L) delay(waitMs)
        lastTsdbCallMs = System.currentTimeMillis()
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "StarlinkIPTV/1.0")
            .build()
        return runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (response.code == 429) {
                    tsdbRateLimitedUntilMs = System.currentTimeMillis() + TSDB_BACKOFF_MS
                    return null
                }
                if (!response.isSuccessful) return null
                response.body.string().takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }

    private fun fetchEspnBestRosterPlayer(leaguePath: String, teamId: String): Pair<String, String>? {
        val url = "https://site.api.espn.com/apis/site/v2/sports/$leaguePath/teams/$teamId/roster"
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .build()
        return runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body.string()
                if (body.isBlank()) return null
                pickBestEspnRosterPlayer(body)
            }
        }.getOrNull()
    }

    private data class TsdbTeamHit(val teamId: String, val fanartUrl: String?)

    private fun parseTheSportsDbTeamSearch(rawJson: String): TsdbTeamHit? {
        val root = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return null
        val teams = root["teams"] as? JsonArray ?: return null
        for (el in teams) {
            val obj = el as? JsonObject ?: continue
            val sport = obj["strSport"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (sport.isNotBlank() && !sport.equals("Soccer", ignoreCase = true)) continue
            val id = obj["idTeam"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: continue
            val fanart = obj["strFanart1"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("http") }
                ?: obj["strStadiumThumb"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("http") }
                ?: obj["strFanart2"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("http") }
            return TsdbTeamHit(teamId = id, fanartUrl = fanart)
        }
        return null
    }

    internal fun buildSearchQueries(teamName: String, fullName: String?): List<String> {
        val candidates = linkedSetOf<String>()
        val rawList = listOfNotNull(
            fullName?.trim()?.takeIf { it.isNotBlank() },
            teamName.trim().takeIf { it.isNotBlank() },
        )
        for (raw in rawList) {
            val norm = SportsMatcher.normalize(raw)
            TEAM_SEARCH_ALIASES[norm]?.let { candidates.add(it) }
            candidates.add(raw)
        }
        return candidates.toList()
    }

    internal fun pickBestTheSportsDbPlayer(rawJson: String): Pair<String, String>? {
        val root = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return null
        val players = root["player"] as? JsonArray ?: return null

        var bestScore = Int.MIN_VALUE
        var bestResult: Pair<String, String>? = null

        for (el in players) {
            val obj = el as? JsonObject ?: continue
            val pos = obj["strPosition"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val posLower = pos.lowercase()
            if (posLower.contains("manager") || posLower.contains("coach") || posLower.contains("trainer")) {
                continue
            }
            val cutout = obj["strCutout"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("http") }
            val render = obj["strRender"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("http") }
            val imageUrl = cutout ?: render ?: continue
            val name = obj["strPlayer"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: continue

            var score = if (cutout != null) 20 else 5
            score += when {
                posLower.contains("forward") || posLower.contains("attacker") ||
                    posLower.contains("striker") || posLower.contains("wing") -> 100
                posLower.contains("midfield") -> 75
                posLower.contains("back") || posLower.contains("defender") -> 45
                posLower.contains("goalkeeper") -> 20
                else -> 30
            }
            if (score > bestScore) {
                bestScore = score
                bestResult = name to imageUrl
            }
        }
        return bestResult
    }

    internal fun pickBestEspnRosterPlayer(rawJson: String): Pair<String, String>? {
        val root = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return null
        val athletes = root["athletes"] as? JsonArray ?: return null

        var bestScore = Int.MIN_VALUE
        var bestResult: Pair<String, String>? = null

        for (el in athletes) {
            val obj = el as? JsonObject ?: continue
            val href = obj["headshot"]?.jsonObject?.get("href")?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.startsWith("http") } ?: continue
            val name = obj["displayName"]?.jsonPrimitive?.contentOrNull
                ?: obj["shortName"]?.jsonPrimitive?.contentOrNull
                ?: continue
            val posAbbr = obj["position"]?.jsonObject?.get("abbreviation")?.jsonPrimitive?.contentOrNull
                ?.uppercase().orEmpty()
            val score = when (posAbbr) {
                "F", "FW", "ST", "LW", "RW" -> 100
                "M", "MF", "AM", "CM" -> 75
                "D", "DF", "CB", "LB", "RB" -> 45
                "G", "GK" -> 20
                else -> 30
            }
            if (score > bestScore) {
                bestScore = score
                bestResult = name to href
            }
        }
        return bestResult
    }

    companion object {
        private const val PREFS_NAME = "starlink_sports_visuals_v1"
        private const val PREF_KEY_PREFIX = "team_"
        private const val CACHE_TTL_MS = 7L * 24L * 60L * 60L * 1000L
        private const val NEGATIVE_TTL_MS = 10L * 60L * 1000L
        private const val TSDB_MIN_INTERVAL_MS = 1100L
        private const val TSDB_BACKOFF_MS = 90_000L

        private val TEAM_SEARCH_ALIASES = mapOf(
            "athletico pr" to "Athletico Paranaense",
            "athletico paranaense" to "Athletico Paranaense",
            "atletico mg" to "Atletico Mineiro",
            "atletico mineiro" to "Atletico Mineiro",
            "rb bragantino" to "Bragantino",
            "red bull bragantino" to "Bragantino",
            "psg" to "Paris SG",
            "paris saint germain" to "Paris SG",
            "man city" to "Manchester City",
            "man united" to "Manchester United",
            "spurs" to "Tottenham",
            "inter" to "Inter Milan",
            "internazionale" to "Inter Milan",
            "sporting cp" to "Sporting CP",
            "athletic club" to "Athletic Bilbao",
            "rayo" to "Rayo Vallecano",
            "betis" to "Real Betis",
            "atl madrid" to "Atletico Madrid",
            "atletico" to "Atletico Madrid",
        )

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
    }
}
