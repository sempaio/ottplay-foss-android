package com.hasanege.materialtv.sports

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hasanege.materialtv.model.Category
import com.hasanege.materialtv.model.LiveStream
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SportsViewModel @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val appContext: android.content.Context,
    private val sportsRepository: SportsRepository
) : ViewModel() {

    private val prefs = appContext.getSharedPreferences("starlink_sports_prefs", android.content.Context.MODE_PRIVATE)
    private val _uiState = MutableStateFlow(
        SportsUiState(
            followedTeams = prefs.getStringSet("followed_teams", emptySet()).orEmpty().toSet(),
            remindedEventIds = prefs.getStringSet("reminded_events", emptySet()).orEmpty().toSet()
        )
    )
    val uiState: StateFlow<SportsUiState> = _uiState.asStateFlow()

    private var rawEvents: List<SportsEvent> = emptyList()
    private var latestSportsChannels: List<LiveStream> = emptyList()

    fun openMatchDetail(event: SportsEvent) {
        _uiState.update {
            it.copy(
                selectedEvent = event,
                matchDetail = null,
                isLoadingDetail = true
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

    fun updateCatalogChannels(
        allLiveStreams: List<LiveStream>,
        liveCategories: List<Category>
    ) {
        val catMap = liveCategories.associate { it.categoryId to it.categoryName }
        latestSportsChannels = SportsMatcher.filterSportsChannels(allLiveStreams, catMap)
        publishState()
    }

    fun loadSports(forceRefresh: Boolean = false) {
        if (_uiState.value.isLoading && !forceRefresh) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                rawEvents = sportsRepository.fetchScoreboards(forceRefresh = forceRefresh)
                publishState(isLoading = false, errorMessage = null)
            } catch (e: Exception) {
                publishState(
                    isLoading = false,
                    errorMessage = "Não foi possível atualizar a agenda esportiva agora."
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
        errorMessage: String? = _uiState.value.errorMessage
    ) {
        val enriched = rawEvents.map { event ->
            event.copy(
                matchedChannels = SportsMatcher.matchChannelsForEvent(event, latestSportsChannels)
            )
        }
        _uiState.update {
            it.copy(
                isLoading = isLoading,
                events = enriched,
                sportsChannels = latestSportsChannels,
                errorMessage = errorMessage
            )
        }
    }
}
