package play.ott.nativeapp.sports

import play.ott.nativeapp.core.MediaEntry
import play.ott.nativeapp.core.MediaKind
import play.ott.nativeapp.ui.deduplicateLiveEntries
import java.text.Normalizer

object SportsMatcher {

    private val SPORTS_KEYWORDS = listOf(
        "esporte", "esportes", "sport", "sports", "premiere", "sportv", "spor tv",
        "espn", "tnt sports", "cazetv", "caze tv", "combate", "bandsports",
        "band sports", "fox sports", "dazn", "ufc", "nba", "nfl", "nosso futebol",
        "futebol", "canal goat", "f1", "formula 1", "automobilismo", "tenis", "tennis",
        "paramount", "conmebol", "libertadores", "champions", "brasileirao",
    )

    private val BROADCAST_ALIASES = mapOf(
        "espn" to listOf("espn"),
        "sportv" to listOf("sportv", "spor tv"),
        "premiere" to listOf("premiere"),
        "globo" to listOf("globo"),
        "band" to listOf("band", "bandsports", "band sports"),
        "tnt" to listOf("tnt", "tnt sports", "space", "max"),
        "caze" to listOf("caze", "cazetv"),
        "combate" to listOf("combate", "ufc"),
        "ufc" to listOf("ufc", "combate"),
        "nba" to listOf("nba", "espn", "sportv", "band"),
        "dazn" to listOf("dazn"),
        "paramount" to listOf("paramount"),
        "fox" to listOf("fox sports", "espn"),
        "record" to listOf("record"),
        "sbt" to listOf("sbt"),
    )

    internal fun normalize(text: String?): String {
        if (text.isNullOrBlank()) return ""
        val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD)
        return decomposed
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .lowercase()
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun isSportsCategoryName(categoryName: String?): Boolean {
        val norm = normalize(categoryName)
        return norm.isNotBlank() && SPORTS_KEYWORDS.any { kw -> norm.contains(kw) }
    }

    fun isSportsChannel(entry: MediaEntry): Boolean {
        if (entry.kind != MediaKind.LIVE) return false
        val haystacks = listOf(normalize(entry.name), normalize(entry.group))
        return haystacks.any { text ->
            text.isNotBlank() && SPORTS_KEYWORDS.any { kw -> text.contains(kw) }
        }
    }

    fun filterSportsChannels(entries: List<MediaEntry>): List<MediaEntry> {
        val raw = entries.filter { isSportsChannel(it) }
        return deduplicateLiveEntries(raw)
    }

    fun matchChannelsForEvent(
        event: SportsEvent,
        sportsChannels: List<MediaEntry>,
        maxResults: Int = 6,
    ): List<MediaEntry> {
        if (sportsChannels.isEmpty()) return emptyList()

        val scored = mutableListOf<Pair<MediaEntry, Int>>()
        val normalizedBroadcasts = event.broadcasts.map { normalize(it) }.filter { it.isNotBlank() }
        val homeNorm = normalize(event.homeTeam)
        val awayNorm = normalize(event.awayTeam)
        val leagueNorm = normalize(event.leagueName)

        for (channel in sportsChannels) {
            val chName = normalize(channel.name)
            if (chName.isBlank()) continue
            var score = 0

            // 1. Direct broadcast network match
            for (broadcast in normalizedBroadcasts) {
                if (chName.contains(broadcast) || broadcast.contains(chName)) {
                    score += 100
                } else {
                    for ((key, aliases) in BROADCAST_ALIASES) {
                        if (broadcast.contains(key) && aliases.any { chName.contains(it) }) {
                            score += 80
                            break
                        }
                    }
                }
            }

            // 2. Team name match (useful for PPV / event channels)
            if (homeNorm.length >= 4 && chName.contains(homeNorm)) score += 90
            if (awayNorm.length >= 4 && chName.contains(awayNorm)) score += 90

            // 3. Sport / league affinity fallback
            when (event.sport) {
                SportCategory.SOCCER -> {
                    if (leagueNorm.contains("brasileir") && (chName.contains("premiere") || chName.contains("sportv"))) score += 40
                    if (leagueNorm.contains("libertadores") && (chName.contains("espn") || chName.contains("paramount") || chName.contains("globo"))) score += 40
                    if (leagueNorm.contains("champions") && (chName.contains("tnt") || chName.contains("space"))) score += 40
                    if (leagueNorm.contains("premier") && chName.contains("espn")) score += 40
                }
                SportCategory.BASKETBALL -> {
                    if (chName.contains("nba") || chName.contains("espn")) score += 50
                }
                SportCategory.NFL -> {
                    if (chName.contains("nfl") || chName.contains("espn") || chName.contains("rede tv")) score += 50
                }
                SportCategory.MMA -> {
                    if (chName.contains("ufc") || chName.contains("combate")) score += 60
                }
                SportCategory.MOTORSPORT -> {
                    if (chName.contains("band") || chName.contains("f1")) score += 50
                }
                SportCategory.ALL -> Unit
            }

            if (score > 0) {
                scored.add(channel to score)
            }
        }

        return scored
            .sortedByDescending { it.second }
            .map { it.first }
            .distinctBy { it.id }
            .take(maxResults)
    }
}
