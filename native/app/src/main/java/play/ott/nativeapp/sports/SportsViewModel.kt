package play.ott.nativeapp.sports

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import play.ott.nativeapp.core.MediaEntry

class SportsViewModel @JvmOverloads constructor(
    application: Application,
    private val sportsRepository: SportsRepository = SportsRepository(),
) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("starlink_sports_prefs", Context.MODE_PRIVATE)
    private val _uiState = MutableStateFlow(
        SportsUiState(
            followedTeams = prefs.getStringSet("followed_teams", emptySet()).orEmpty().toSet(),
            remindedEventIds = prefs.getStringSet("reminded_events", emptySet()).orEmpty().toSet(),
        ),
    )
    val uiState: StateFlow<SportsUiState> = _uiState.asStateFlow()

    private var rawEvents: List<SportsEvent> = emptyList()
    private var latestSportsChannels: List<MediaEntry> = emptyList()

    fun openMatchDetail(event: SportsEvent) {
        _uiState.update {
            it.copy(
                selectedEvent = event,
                matchDetail = null,
                isLoadingDetail = true,
            )
        }
        viewModelScope.launch {
            val detail = runCatching { sportsRepository.fetchMatchDetail(event) }
                .getOrElse { SportsMatchDetail(eventId = event.id) }
            _uiState.update { state ->
                if (state.selectedEvent?.id == event.id) {
                    state.copy(matchDetail = detail, isLoadingDetail = false)
                } else {
                    state
                }
            }
        }
    }

    fun closeMatchDetail() {
        _uiState.update {
            it.copy(selectedEvent = null, matchDetail = null, isLoadingDetail = false)
        }
    }

    fun toggleFollowTeam(teamName: String) {
        if (teamName.isBlank()) return
        val updated = _uiState.value.followedTeams.toMutableSet().apply {
            if (!add(teamName)) remove(teamName)
        }
        prefs.edit().putStringSet("followed_teams", updated).apply()
        _uiState.update { it.copy(followedTeams = updated) }
    }

    fun toggleRemindEvent(eventId: String) {
        if (eventId.isBlank()) return
        val updated = _uiState.value.remindedEventIds.toMutableSet().apply {
            if (!add(eventId)) remove(eventId)
        }
        prefs.edit().putStringSet("reminded_events", updated).apply()
        _uiState.update { it.copy(remindedEventIds = updated) }
    }

    fun updateCatalogChannels(entries: List<MediaEntry>) {
        latestSportsChannels = SportsMatcher.filterSportsChannels(entries)
        publishState()
    }

    fun loadSports(forceRefresh: Boolean = false) {
        if (_uiState.value.isLoading && !forceRefresh) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                rawEvents = sportsRepository.fetchScoreboards(forceRefresh = forceRefresh)
                publishState(
                    isLoading = false,
                    errorMessage = if (rawEvents.isEmpty()) {
                        "Não foi possível carregar a agenda esportiva agora."
                    } else null,
                )
            } catch (_: Exception) {
                publishState(
                    isLoading = false,
                    errorMessage = "Não foi possível atualizar a agenda esportiva agora.",
                )
            }
        }
    }

    fun selectCategory(category: SportCategory) {
        _uiState.update { it.copy(selectedCategory = category) }
    }

    fun selectDay(day: SportsDayFilter) {
        _uiState.update { it.copy(selectedDay = day) }
    }

    private fun publishState(
        isLoading: Boolean = _uiState.value.isLoading,
        errorMessage: String? = _uiState.value.errorMessage,
    ) {
        val enriched = rawEvents.map { event ->
            event.copy(
                matchedChannels = SportsMatcher.matchChannelsForEvent(event, latestSportsChannels),
            )
        }
        _uiState.update { state ->
            val updatedSelected = state.selectedEvent?.let { sel ->
                enriched.firstOrNull { it.id == sel.id } ?: sel
            }
            state.copy(
                isLoading = isLoading,
                events = enriched,
                sportsChannels = latestSportsChannels,
                errorMessage = errorMessage,
                selectedEvent = updatedSelected,
            )
        }
    }
}
