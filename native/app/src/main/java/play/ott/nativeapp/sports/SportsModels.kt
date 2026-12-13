package play.ott.nativeapp.sports

import play.ott.nativeapp.core.MediaEntry
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private val SAO_PAULO_ZONE: ZoneId = ZoneId.of("America/Sao_Paulo")

enum class SportCategory(val labelPt: String) {
    SOCCER("Futebol"),
    OTHER("Outros"),
    ALL("Todos"),
    BASKETBALL("Basquete"),
    NFL("NFL"),
    MMA("UFC / Lutas"),
    MOTORSPORT("Automobilismo"),
}

enum class SportsDayFilter(val labelPt: String) {
    YESTERDAY("Ontem"),
    TODAY("Hoje"),
    TOMORROW("Amanhã"),
    UPCOMING("Próximos"),
}

data class SportsLeagueConfig(
    val sport: SportCategory,
    val path: String,
    val displayName: String,
)

data class SportsEvent(
    val id: String,
    val sport: SportCategory,
    val leagueName: String,
    val title: String,
    val homeTeam: String,
    val awayTeam: String,
    val homeLogo: String? = null,
    val awayLogo: String? = null,
    val homeScore: String? = null,
    val awayScore: String? = null,
    val homeRecord: String? = null,
    val awayRecord: String? = null,
    val statusText: String = "",
    val isLive: Boolean = false,
    val isCompleted: Boolean = false,
    val startTimeIso: String? = null,
    val broadcasts: List<String> = emptyList(),
    val matchedChannels: List<MediaEntry> = emptyList(),
    val homeTeamId: String? = null,
    val awayTeamId: String? = null,
    val homeFullName: String? = null,
    val awayFullName: String? = null,
    val homeColorHex: String? = null,
    val awayColorHex: String? = null,
    val homePlayerImageUrl: String? = null,
    val awayPlayerImageUrl: String? = null,
    val homePlayerName: String? = null,
    val awayPlayerName: String? = null,
    val venueFanartUrl: String? = null,
) {
    private val cachedLocalDateBr: LocalDate? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        startTimeIso?.takeIf { it.isNotBlank() }?.let { iso ->
            runCatching {
                Instant.parse(iso).atZone(SAO_PAULO_ZONE).toLocalDate()
            }.getOrNull()
        }
    }

    fun leaguePath(): String = id.substringBefore(':', "")

    fun localDateBr(): LocalDate? = cachedLocalDateBr
}

enum class MatchDetailTab(val labelPt: String) {
    OVERVIEW("Visão geral"),
    LINEUPS("Escalações"),
    STANDINGS("Classificação"),
    CHANNELS("Canais"),
}

data class MatchStatComparison(
    val label: String,
    val homeValue: String,
    val awayValue: String,
    val homeNumeric: Float? = null,
    val awayNumeric: Float? = null,
)

data class MatchLineupPlayer(
    val jersey: String,
    val name: String,
    val position: String,
    val isStarter: Boolean = true,
)

data class MatchTeamLineup(
    val teamName: String,
    val formation: String? = null,
    val players: List<MatchLineupPlayer> = emptyList(),
)

data class MatchStandingRow(
    val rank: Int,
    val teamName: String,
    val teamLogo: String? = null,
    val gamesPlayed: String = "-",
    val wins: String = "-",
    val draws: String = "-",
    val losses: String = "-",
    val diff: String = "-",
    val points: String = "-",
    val isHighlighted: Boolean = false,
)

data class MatchStandingGroup(
    val title: String,
    val rows: List<MatchStandingRow> = emptyList(),
)

data class MatchVideoClip(
    val id: String,
    val headline: String,
    val thumbnailUrl: String? = null,
    val durationSeconds: Int = 0,
    val videoUrl: String? = null,
) {
    fun formattedDuration(): String {
        if (durationSeconds <= 0) return ""
        val mins = durationSeconds / 60
        val secs = durationSeconds % 60
        return "%d:%02d".format(mins, secs)
    }
}

data class SportsMatchDetail(
    val eventId: String,
    val venueName: String? = null,
    val venueImageUrl: String? = null,
    val oddsText: String? = null,
    val homeAbbr: String = "",
    val awayAbbr: String = "",
    val stats: List<MatchStatComparison> = emptyList(),
    val lineups: List<MatchTeamLineup> = emptyList(),
    val standings: List<MatchStandingGroup> = emptyList(),
    val videos: List<MatchVideoClip> = emptyList(),
)

data class SportsUiState(
    val isLoading: Boolean = false,
    val selectedCategory: SportCategory = SportCategory.SOCCER,
    val selectedDay: SportsDayFilter = SportsDayFilter.TODAY,
    val events: List<SportsEvent> = emptyList(),
    val sportsChannels: List<MediaEntry> = emptyList(),
    val errorMessage: String? = null,
    val selectedEvent: SportsEvent? = null,
    val matchDetail: SportsMatchDetail? = null,
    val isLoadingDetail: Boolean = false,
    val followedTeams: Set<String> = emptySet(),
    val remindedEventIds: Set<String> = emptySet(),
) {
    val categoryEvents: List<SportsEvent>
        get() = when (selectedCategory) {
            SportCategory.ALL -> events
            SportCategory.OTHER -> events.filter { it.sport != SportCategory.SOCCER }
            else -> events.filter { it.sport == selectedCategory }
        }

    val filteredEvents: List<SportsEvent>
        get() {
            // Usa a data de referência real dos eventos da categoria ativa (ou de todos os eventos / relógio local como fallback)
            // para evitar esvaziar "Hoje" caso o relógio do aparelho divirja do servidor.
            val anchorDate = categoryEvents.firstOrNull { it.isLive }?.localDateBr()
                ?: categoryEvents.mapNotNull { it.localDateBr() }.minOrNull()
                ?: events.firstOrNull { it.isLive }?.localDateBr()
                ?: events.mapNotNull { it.localDateBr() }.minOrNull()
                ?: LocalDate.now(SAO_PAULO_ZONE)
            return when (selectedDay) {
                SportsDayFilter.YESTERDAY -> categoryEvents.filter {
                    it.isCompleted || it.localDateBr()?.isBefore(anchorDate) == true
                }
                SportsDayFilter.TODAY -> categoryEvents.filter {
                    it.isLive || it.localDateBr() == anchorDate || (!it.isCompleted && it.localDateBr() == null)
                }
                SportsDayFilter.TOMORROW -> categoryEvents.filter {
                    it.localDateBr() == anchorDate.plusDays(1)
                }
                SportsDayFilter.UPCOMING -> categoryEvents.filter {
                    !it.isCompleted
                }
            }
        }

    val liveEvents: List<SportsEvent>
        get() = filteredEvents.filter { it.isLive }

    val upcomingEvents: List<SportsEvent>
        get() = filteredEvents.filter { !it.isLive && !it.isCompleted }

    val recentEvents: List<SportsEvent>
        get() = filteredEvents.filter { it.isCompleted }
}
