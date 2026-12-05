package com.hasanege.materialtv.sports

import com.hasanege.materialtv.model.LiveStream

enum class SportCategory(val labelPt: String) {
    ALL("Todos"),
    SOCCER("Futebol"),
    BASKETBALL("Basquete"),
    NFL("NFL"),
    MMA("UFC / Lutas"),
    MOTORSPORT("Automobilismo")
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
    val statusText: String = "",
    val isLive: Boolean = false,
    val isCompleted: Boolean = false,
    val startTimeIso: String? = null,
    val broadcasts: List<String> = emptyList(),
    val matchedChannels: List<LiveStream> = emptyList()
)

data class SportsUiState(
    val isLoading: Boolean = false,
    val selectedCategory: SportCategory = SportCategory.ALL,
    val events: List<SportsEvent> = emptyList(),
    val sportsChannels: List<LiveStream> = emptyList(),
    val errorMessage: String? = null
) {
    val filteredEvents: List<SportsEvent>
        get() = if (selectedCategory == SportCategory.ALL) {
            events
        } else {
            events.filter { it.sport == selectedCategory }
        }

    val liveEvents: List<SportsEvent>
        get() = filteredEvents.filter { it.isLive }

    val upcomingEvents: List<SportsEvent>
        get() = filteredEvents.filter { !it.isLive && !it.isCompleted }

    val recentEvents: List<SportsEvent>
        get() = filteredEvents.filter { it.isCompleted }
}
