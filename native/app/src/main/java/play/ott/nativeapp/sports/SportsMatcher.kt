package play.ott.nativeapp.sports

import play.ott.nativeapp.core.MediaEntry
import play.ott.nativeapp.core.MediaKind
import play.ott.nativeapp.ui.deduplicateLiveEntries
import java.text.Normalizer

object SportsMatcher {

    private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val NON_ALNUM_SPACE_REGEX = Regex("[^a-z0-9\\s]")
    private val MULTI_SPACE_REGEX = Regex("\\s+")
    private val DISNEY_NUMBERED_REGEX = Regex(".*\\bdisney\\s+\\d+\\b.*")

    private val SPORTS_KEYWORDS = listOf(
        "esporte", "esportes", "sport", "sports", "sportynet", "sporty net",
        "x sports", "xsports", "premiere", "sportv", "spor tv", "ge tv", "getv",
        "espn", "tnt sports", "cazetv", "caze tv", "canal goat", "goat",
        "prime video", "combate", "bandsports", "band sports", "fox sports",
        "dazn", "ufc", "nba", "nfl", "nosso futebol", "futebol", "serie b",
        "copa do brasil", "sul americana", "sulamericana", "jogos de hoje",
        "ppv", "league pass", "netflix lutas", "pfl mma", "sft combat",
        "racer brasil", "red bull tv", "fifa", "f1", "formula 1",
        "automobilismo", "tenis", "tennis", "paramount", "conmebol",
        "libertadores", "champions", "brasileirao",
    )

    private val BROADCAST_ALIASES = mapOf(
        "espn" to listOf("espn", "disney"),
        "disney" to listOf("disney", "espn"),
        "sportv" to listOf("sportv", "spor tv", "ge tv"),
        "premiere" to listOf("premiere"),
        "globo" to listOf("globo", "ge tv", "sportv"),
        "band" to listOf("band", "bandsports", "band sports"),
        "tnt" to listOf("tnt sports", "hbo max", "space", "tnt"),
        "max" to listOf("hbo max", "tnt sports"),
        "caze" to listOf("caze tv", "cazetv", "caze"),
        "sportynet" to listOf("sportynet", "sporty net"),
        "goat" to listOf("canal goat", "goat"),
        "prime" to listOf("prime video"),
        "amazon" to listOf("prime video"),
        "nosso futebol" to listOf("nosso futebol", "sportynet"),
        "xsports" to listOf("x sports", "xsports"),
        "combate" to listOf("combate", "ufc", "ufc fight"),
        "ufc" to listOf("ufc", "ufc fight", "combate", "paramount"),
        "nba" to listOf("nba", "league pass", "espn", "prime video", "sportv", "band"),
        "dazn" to listOf("dazn"),
        "paramount" to listOf("paramount"),
        "fox" to listOf("fox sports", "espn"),
        "record" to listOf("record", "caze tv", "cazetv"),
        "sbt" to listOf("sbt"),
    )

    private data class NormalizedChannel(
        val entry: MediaEntry,
        val nameNorm: String,
        val groupNorm: String,
        val family: String,
    )

    internal fun normalize(text: String?): String {
        if (text.isNullOrBlank()) return ""
        val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD)
        return DIACRITICS_REGEX.replace(decomposed, "")
            .lowercase()
            .let { NON_ALNUM_SPACE_REGEX.replace(it, " ") }
            .let { MULTI_SPACE_REGEX.replace(it, " ") }
            .trim()
    }

    fun isSportsCategoryName(categoryName: String?): Boolean {
        val norm = normalize(categoryName)
        return norm.isNotBlank() && SPORTS_KEYWORDS.any { kw -> norm.contains(kw) }
    }

    fun isSportsChannel(entry: MediaEntry): Boolean {
        if (entry.kind != MediaKind.LIVE) return false
        val nameNorm = normalize(entry.name)
        if (nameNorm.isNotBlank() && SPORTS_KEYWORDS.any { kw -> nameNorm.contains(kw) }) return true
        val groupNorm = normalize(entry.group)
        return groupNorm.isNotBlank() && SPORTS_KEYWORDS.any { kw -> groupNorm.contains(kw) }
    }

    fun filterSportsChannels(entries: List<MediaEntry>): List<MediaEntry> {
        val raw = entries.filter { isSportsChannel(it) }
        return deduplicateLiveEntries(raw)
    }

    fun matchChannelsForEvent(
        event: SportsEvent,
        sportsChannels: List<MediaEntry>,
        maxResults: Int = 12,
    ): List<MediaEntry> {
        if (sportsChannels.isEmpty()) return emptyList()
        val normalizedChannels = preNormalizeChannels(sportsChannels)
        return matchPreNormalized(event, normalizedChannels, maxResults)
    }

    fun matchChannelsByEventId(
        events: List<SportsEvent>,
        sportsChannels: List<MediaEntry>,
        maxResults: Int = 12,
    ): Map<String, List<MediaEntry>> {
        if (events.isEmpty() || sportsChannels.isEmpty()) return emptyMap()
        val normalizedChannels = preNormalizeChannels(sportsChannels)
        if (normalizedChannels.isEmpty()) return emptyMap()
        return buildMap(events.size) {
            for (event in events) {
                put(event.id, matchPreNormalized(event, normalizedChannels, maxResults))
            }
        }
    }

    private fun preNormalizeChannels(channels: List<MediaEntry>): List<NormalizedChannel> =
        channels.mapNotNull { ch ->
            val nameNorm = normalize(ch.name)
            if (nameNorm.isBlank()) return@mapNotNull null
            val groupNorm = normalize(ch.group)
            NormalizedChannel(
                entry = ch,
                nameNorm = nameNorm,
                groupNorm = groupNorm,
                family = detectBroadcasterFamily(nameNorm, groupNorm),
            )
        }

    private fun detectBroadcasterFamily(nameNorm: String, groupNorm: String): String = when {
        nameNorm.contains("premiere") -> "premiere"
        nameNorm.contains("sportv") || nameNorm.contains("spor tv") -> "sportv"
        nameNorm.contains("espn") -> "espn"
        nameNorm.contains("caze tv") || nameNorm.contains("cazetv") || nameNorm.contains("caze") -> "cazetv"
        nameNorm.contains("sportynet") || nameNorm.contains("sporty net") -> "sportynet"
        nameNorm.contains("prime video") -> "prime_video"
        isSportsDisney(nameNorm, groupNorm) -> "disney"
        isSportsMax(nameNorm, groupNorm) -> "hbo_max"
        nameNorm.contains("tnt sports") || nameNorm.contains("space") || nameNorm == "tnt" || nameNorm.startsWith("tnt ") -> "tnt"
        nameNorm.contains("paramount") -> "paramount"
        nameNorm.contains("goat") -> "goat"
        nameNorm.contains("x sports") || nameNorm.contains("xsports") -> "xsports"
        nameNorm.contains("ge tv") || nameNorm.contains("getv") -> "getv"
        nameNorm.contains("band sports") || nameNorm.contains("bandsports") -> "bandsports"
        nameNorm.contains("nosso futebol") -> "nosso_futebol"
        nameNorm.contains("dazn") -> "dazn"
        nameNorm.contains("combate") -> "combate"
        nameNorm.contains("ufc") -> "ufc"
        nameNorm.contains("nba") || nameNorm.contains("league pass") -> "nba"
        nameNorm.contains("nfl") -> "nfl"
        nameNorm.contains("globo") -> "globo"
        nameNorm.contains("band") -> "band"
        nameNorm.contains("sbt") -> "sbt"
        nameNorm.contains("record") -> "record"
        else -> nameNorm
    }

    private fun isSportsDisney(nameNorm: String, groupNorm: String): Boolean =
        nameNorm.contains("disney") && (
            groupNorm.contains("serie b") ||
                groupNorm.contains("esport") ||
                groupNorm.contains("futebol") ||
                groupNorm.contains("ppv") ||
                DISNEY_NUMBERED_REGEX.matches(nameNorm)
            )

    private fun isSportsMax(nameNorm: String, groupNorm: String): Boolean =
        nameNorm.contains("hbo max") || (nameNorm.contains("max") && groupNorm.contains("champions"))

    private fun matchPreNormalized(
        event: SportsEvent,
        normalizedChannels: List<NormalizedChannel>,
        maxResults: Int,
    ): List<MediaEntry> {
        if (normalizedChannels.isEmpty()) return emptyList()

        val scored = mutableListOf<Pair<NormalizedChannel, Int>>()
        val normalizedBroadcasts = event.broadcasts.map { normalize(it) }.filter { it.isNotBlank() }
        val homeCandidates = listOfNotNull(
            normalize(event.homeTeam).takeIf { it.length >= 4 },
            normalize(event.homeFullName).takeIf { it.length >= 4 },
        ).distinct()
        val awayCandidates = listOfNotNull(
            normalize(event.awayTeam).takeIf { it.length >= 4 },
            normalize(event.awayFullName).takeIf { it.length >= 4 },
        ).distinct()
        val leagueNorm = normalize(event.leagueName)
        val leaguePath = event.leaguePath().lowercase()

        for (channel in normalizedChannels) {
            val chName = channel.nameNorm
            val chGroup = channel.groupNorm
            var score = 0

            // 1. Direct team name match (highest priority for PPV / event channels)
            if (homeCandidates.any { chName.contains(it) }) score += 120
            if (awayCandidates.any { chName.contains(it) }) score += 120

            // 2. Direct broadcast network match from ESPN metadata
            for (broadcast in normalizedBroadcasts) {
                if (chName.contains(broadcast) || broadcast.contains(chName)) {
                    score += 100
                } else {
                    for ((key, aliases) in BROADCAST_ALIASES) {
                        if (broadcast.contains(key)) {
                            if (key == "max" && chName.contains("cinemax")) continue
                            if (aliases.any { chName.contains(it) }) {
                                score += 80
                                break
                            }
                        }
                    }
                }
            }

            // 3. Brazilian league-to-broadcaster affinity across all configured leagues
            val sportsDisney = isSportsDisney(chName, chGroup)
            val sportsMax = isSportsMax(chName, chGroup)
            when (event.sport) {
                SportCategory.SOCCER -> {
                    when {
                        leaguePath == "soccer/bra.1" || (leagueNorm.contains("brasileir") && !leagueNorm.contains("serie b")) -> {
                            when {
                                chName.contains("premiere") || chName.contains("sportv") || chName.contains("spor tv") ||
                                    chName.contains("caze") || chName.contains("sportynet") || chName.contains("sporty net") ||
                                    chName.contains("prime video") || chName.contains("ge tv") || chName.contains("getv") -> score += 55
                                chName.contains("globo") || chName.contains("record") || chName.contains("nosso futebol") ||
                                    chName.contains("x sports") || chName.contains("xsports") || chName.contains("goat") -> score += 40
                            }
                        }
                        leaguePath == "soccer/bra.2" || leagueNorm.contains("serie b") -> {
                            when {
                                sportsDisney || chName.contains("espn") || chName.contains("sportynet") ||
                                    chName.contains("sporty net") || chName.contains("nosso futebol") || chName.contains("goat") ||
                                    chName.contains("caze") || chName.contains("x sports") || chName.contains("xsports") -> score += 55
                                chName.contains("premiere") || chName.contains("sportv") || chName.contains("spor tv") ||
                                    chName.contains("band sports") || chName.contains("bandsports") -> score += 40
                            }
                        }
                        leaguePath == "soccer/bra.copa_do_brazil" || leagueNorm.contains("copa do brasil") -> {
                            when {
                                chName.contains("prime video") || chName.contains("sportv") || chName.contains("spor tv") ||
                                    chName.contains("premiere") || chName.contains("globo") || chName.contains("ge tv") || chName.contains("getv") -> score += 55
                                chName.contains("caze") || chName.contains("sportynet") || chName.contains("sporty net") -> score += 40
                            }
                        }
                        leaguePath == "soccer/conmebol.libertadores" || leagueNorm.contains("libertadores") -> {
                            when {
                                chName.contains("espn") || sportsDisney || chName.contains("paramount") ||
                                    chName.contains("globo") || chName.contains("ge tv") || chName.contains("getv") -> score += 55
                                chName.contains("caze") || chName.contains("sportynet") || chName.contains("sporty net") -> score += 40
                            }
                        }
                        leaguePath == "soccer/conmebol.sudamericana" || leagueNorm.contains("sul americana") || leagueNorm.contains("sudamericana") -> {
                            when {
                                chName.contains("espn") || sportsDisney || chName.contains("paramount") || chName.contains("sbt") -> score += 55
                                chName.contains("caze") || chName.contains("sportynet") || chName.contains("sporty net") || chName.contains("goat") -> score += 40
                            }
                        }
                        leaguePath == "soccer/uefa.champions" || leagueNorm.contains("champions") -> {
                            when {
                                sportsMax || chName.contains("tnt sports") || chName.contains("space") || chName.contains("sbt") -> score += 55
                                chName.contains("caze") || chName.contains("sportynet") || chName.contains("sporty net") -> score += 40
                            }
                        }
                        leaguePath == "soccer/uefa.europa" || leagueNorm.contains("europa") -> {
                            when {
                                chName.contains("caze") || chName.contains("band sports") || chName.contains("bandsports") ||
                                    chName.contains("espn") || sportsDisney -> score += 55
                                chName.contains("sportynet") || chName.contains("sporty net") || chName.contains("x sports") ||
                                    chName.contains("xsports") || chName.contains("goat") -> score += 40
                            }
                        }
                        leaguePath == "soccer/eng.1" || leagueNorm.contains("premier") -> {
                            when {
                                chName.contains("espn") || sportsDisney -> score += 55
                                chName.contains("x sports") || chName.contains("xsports") || chName.contains("sportynet") ||
                                    chName.contains("sporty net") || chName.contains("caze") -> score += 40
                            }
                        }
                        leaguePath == "soccer/esp.1" || leagueNorm.contains("la liga") -> {
                            when {
                                chName.contains("espn") || sportsDisney -> score += 55
                                chName.contains("x sports") || chName.contains("xsports") || chName.contains("sportynet") ||
                                    chName.contains("sporty net") || chName.contains("caze") -> score += 40
                            }
                        }
                        leaguePath == "soccer/ita.1" || leagueNorm.contains("italia") -> {
                            when {
                                chName.contains("espn") || sportsDisney || chName.contains("caze") ||
                                    chName.contains("sportynet") || chName.contains("sporty net") -> score += 55
                                chName.contains("x sports") || chName.contains("xsports") || chName.contains("goat") ||
                                    chName.contains("nosso futebol") -> score += 40
                            }
                        }
                        leaguePath == "soccer/ger.1" || leagueNorm.contains("bundesliga") -> {
                            when {
                                chName.contains("caze") || chName.contains("sportv") || chName.contains("spor tv") ||
                                    chName.contains("sportynet") || chName.contains("sporty net") || chName.contains("goat") ||
                                    chName.contains("x sports") || chName.contains("xsports") -> score += 55
                                chName.contains("band sports") || chName.contains("bandsports") || chName.contains("espn") ||
                                    chName.contains("nosso futebol") -> score += 40
                            }
                        }
                        leaguePath == "soccer/fra.1" || leagueNorm.contains("ligue 1") -> {
                            when {
                                chName.contains("caze") || chName.contains("sportynet") || chName.contains("sporty net") ||
                                    chName.contains("espn") || sportsDisney -> score += 55
                                chName.contains("goat") || chName.contains("x sports") || chName.contains("xsports") -> score += 40
                            }
                        }
                        else -> {
                            if (chName.contains("espn") || chName.contains("sportv") || chName.contains("spor tv") ||
                                chName.contains("premiere") || chName.contains("caze") || chName.contains("sportynet") ||
                                chName.contains("sporty net") || chName.contains("goat") || chName.contains("x sports") ||
                                chName.contains("xsports") || chName.contains("band sports") || chName.contains("bandsports") ||
                                chName.contains("dazn") || chName.contains("nosso futebol") || sportsDisney ||
                                chName.contains("paramount") || sportsMax || chName.contains("prime video")
                            ) {
                                score += 35
                            }
                        }
                    }
                }
                SportCategory.BASKETBALL -> {
                    when {
                        chName.contains("nba") || chName.contains("league pass") || chName.contains("espn") ||
                            sportsDisney || chName.contains("prime video") -> score += 55
                        chName.contains("band sports") || chName.contains("bandsports") || chName.contains("sportv") ||
                            chName.contains("spor tv") || chName.contains("caze") || chName.contains("sportynet") ||
                            chName.contains("sporty net") -> score += 40
                    }
                }
                SportCategory.NFL -> {
                    when {
                        chName.contains("nfl") || chName.contains("espn") || sportsDisney ||
                            chName.contains("sportv") || chName.contains("spor tv") || chName.contains("ge tv") ||
                            chName.contains("getv") || chName.contains("caze") -> score += 55
                        chName.contains("rede tv") || chName.contains("redetv") || chName.contains("sportynet") ||
                            chName.contains("sporty net") || chName.contains("band sports") || chName.contains("bandsports") -> score += 40
                    }
                }
                SportCategory.MMA -> {
                    when {
                        chName.contains("ufc") || chName.contains("combate") || chName.contains("paramount") ||
                            chName.contains("netflix lutas") -> score += 60
                        chName.contains("dazn") || chName.contains("pfl mma") || chName.contains("sft combat") ||
                            chName.contains("band sports") || chName.contains("bandsports") || chName.contains("sportynet") ||
                            chName.contains("sporty net") -> score += 40
                    }
                }
                SportCategory.MOTORSPORT -> {
                    when {
                        chName.contains("band sports") || chName.contains("bandsports") || chName.contains("band") ||
                            chName.contains("f1") || chName.contains("sportv") || chName.contains("spor tv") ||
                            chName.contains("globo") -> score += 55
                        chName.contains("racer brasil") || chName.contains("red bull tv") || chName.contains("espn") ||
                            chName.contains("sportynet") || chName.contains("sporty net") -> score += 40
                    }
                }
                SportCategory.ALL, SportCategory.OTHER -> Unit
            }

            if (score > 0) {
                scored.add(channel to score)
            }
        }

        val sorted = scored.sortedByDescending { it.second }
        val selected = ArrayList<MediaEntry>(maxResults)
        val seenIds = HashSet<String>()
        val seenFamilies = HashSet<String>()

        fun tryAdd(ch: NormalizedChannel): Boolean {
            if (selected.size >= maxResults) return false
            if (!seenIds.add(ch.entry.id)) return false
            selected.add(ch.entry)
            return true
        }

        // 1. High-priority direct matches (team-name PPV or explicit ESPN broadcast)
        for ((ch, score) in sorted) {
            if (score >= 90 && tryAdd(ch)) {
                seenFamilies.add(ch.family)
            }
        }

        // 2. Broadcaster-family diversity pass so SportyNet / CazéTV / Prime Video / etc. aren't crowded out
        for ((ch, score) in sorted) {
            if (selected.size >= maxResults) break
            if (score < 90 && !seenFamilies.contains(ch.family) && tryAdd(ch)) {
                seenFamilies.add(ch.family)
            }
        }

        // 3. Fill remaining slots with additional channels (e.g. Premiere 2, SporTV 2, ESPN 2)
        for ((ch, _) in sorted) {
            if (selected.size >= maxResults) break
            tryAdd(ch)
        }

        return selected
    }
}
