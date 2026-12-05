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
    private val sportsRepository: SportsRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(SportsUiState())
    val uiState: StateFlow<SportsUiState> = _uiState.asStateFlow()

    private var rawEvents: List<SportsEvent> = emptyList()
    private var latestSportsChannels: List<LiveStream> = emptyList()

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
