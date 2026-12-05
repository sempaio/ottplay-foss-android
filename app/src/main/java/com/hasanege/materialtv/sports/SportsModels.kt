package com.hasanege.materialtv.sports

import com.hasanege.materialtv.model.LiveStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class SportCategory(val labelPt: String) {
    ALL("Todos"),
    SOCCER("Futebol"),
    BASKETBALL("Basquete"),
    NFL("NFL"),
    MMA("UFC / Lutas"),
    MOTORSPORT("Automobilismo")
}

enum class SportsDayFilter(val labelPt: String) {
    YESTERDAY("Ontem"),
    TODAY("Hoje"),
    TOMORROW("Amanhã"),
    UPCOMING("Próximos")
}

data class SportsLeagueConfig(
    val sport: SportCategory,
    val path: String,
    val displayName: String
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
    val matchedChannels: List<LiveStream> = emptyList()
) {
    fun localDateBr(): LocalDate? {
        if (startTimeIso.isNullOrBlank()) return null
        return runCatching {
            Instant.parse(startTimeIso).atZone(ZoneId.of("America/Sao_Paulo")).toLocalDate()
        }.getOrNull()
    }
}

data class SportsUiState(
    val isLoading: Boolean = false,
    val selectedCategory: SportCategory = SportCategory.ALL,
    val selectedDay: SportsDayFilter = SportsDayFilter.TODAY,
    val events: List<SportsEvent> = emptyList(),
    val sportsChannels: List<LiveStream> = emptyList(),
    val errorMessage: String? = null
) {
    val categoryEvents: List<SportsEvent>
        get() = if (selectedCategory == SportCategory.ALL) {
            events
        } else {
            events.filter { it.sport == selectedCategory }
        }

    val filteredEvents: List<SportsEvent>
        get() {
            // Usa a data de referência real dos eventos ativos (ou relógio local como fallback)
            // para evitar esvaziar "Hoje" caso o relógio do aparelho divirja do servidor.
            val anchorDate = events.firstOrNull { it.isLive }?.localDateBr()
                ?: events.mapNotNull { it.localDateBr() }.minOrNull()
                ?: LocalDate.now(ZoneId.of("America/Sao_Paulo"))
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
