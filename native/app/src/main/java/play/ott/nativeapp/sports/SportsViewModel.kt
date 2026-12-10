package play.ott.nativeapp.sports

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import play.ott.nativeapp.core.MediaEntry
import java.util.concurrent.ConcurrentHashMap

class SportsViewModel @JvmOverloads constructor(
    application: Application,
    private val sportsRepository: SportsRepository = SportsRepository(),
    private val visualResolver: SportsVisualResolver = SportsVisualResolver(application),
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
    private val resolvedVisuals = ConcurrentHashMap<String, TeamVisualAsset>()
    private var visualEnrichJob: Job? = null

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
                hydrateCachedVisuals(rawEvents)
                publishState(
                    isLoading = false,
                    errorMessage = if (rawEvents.isEmpty()) {
                        "Não foi possível carregar a agenda esportiva agora."
                    } else null,
                )
                enrichSoccerVisualsAsync(rawEvents)
            } catch (_: Exception) {
                publishState(
                    isLoading = false,
                    errorMessage = "Não foi possível atualizar a agenda esportiva agora.",
                )
            }
        }
    }

    private fun hydrateCachedVisuals(events: List<SportsEvent>) {
        events.forEach { ev ->
            visualResolver.getCached(ev.homeTeam, ev.homeFullName)?.let { asset ->
                resolvedVisuals[visualResolver.teamCacheKey(ev.homeTeam, ev.homeFullName)] = asset
            }
            if (ev.awayTeam.isNotBlank()) {
                visualResolver.getCached(ev.awayTeam, ev.awayFullName)?.let { asset ->
                    resolvedVisuals[visualResolver.teamCacheKey(ev.awayTeam, ev.awayFullName)] = asset
                }
            }
        }
    }

    private fun enrichSoccerVisualsAsync(events: List<SportsEvent>) {
        visualEnrichJob?.cancel()
        val soccerEvents = events.filter { it.sport == SportCategory.SOCCER }
        if (soccerEvents.isEmpty()) return

        visualEnrichJob = viewModelScope.launch(Dispatchers.IO) {
            val prioritized = soccerEvents.sortedWith(
                compareByDescending<SportsEvent> { it.isLive }
                    .thenBy { it.isCompleted },
            )
            data class TeamLookup(
                val key: String,
                val teamName: String,
                val fullName: String?,
                val leaguePath: String,
                val espnTeamId: String?,
            )
            val queue = LinkedHashMap<String, TeamLookup>()
            for (ev in prioritized) {
                val leaguePath = ev.leaguePath()
                if (ev.homePlayerImageUrl.isNullOrBlank()) {
                    val hk = visualResolver.teamCacheKey(ev.homeTeam, ev.homeFullName)
                    if (hk.isNotBlank() && !resolvedVisuals.containsKey(hk)) {
                        queue.putIfAbsent(hk, TeamLookup(hk, ev.homeTeam, ev.homeFullName, leaguePath, ev.homeTeamId))
                    }
                }
                if (ev.awayTeam.isNotBlank() && ev.awayPlayerImageUrl.isNullOrBlank()) {
                    val ak = visualResolver.teamCacheKey(ev.awayTeam, ev.awayFullName)
                    if (ak.isNotBlank() && !resolvedVisuals.containsKey(ak)) {
                        queue.putIfAbsent(ak, TeamLookup(ak, ev.awayTeam, ev.awayFullName, leaguePath, ev.awayTeamId))
                    }
                }
                if (queue.size >= MAX_VISUAL_LOOKUPS_PER_LOAD) break
            }

            var pendingPublish = 0
            for (item in queue.values) {
                val resolved = visualResolver.resolveTeamVisual(
                    teamName = item.teamName,
                    fullName = item.fullName,
                    leaguePath = item.leaguePath,
                    espnTeamId = item.espnTeamId,
                )
                if (resolved != null) {
                    resolvedVisuals[item.key] = resolved
                    pendingPublish++
                    if (pendingPublish >= 2) {
                        pendingPublish = 0
                        publishState()
                    }
                }
            }
            if (pendingPublish > 0) {
                publishState()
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
            val homeAsset = resolvedVisuals[visualResolver.teamCacheKey(event.homeTeam, event.homeFullName)]
            val awayAsset = if (event.awayTeam.isNotBlank()) {
                resolvedVisuals[visualResolver.teamCacheKey(event.awayTeam, event.awayFullName)]
            } else null

            event.copy(
                matchedChannels = SportsMatcher.matchChannelsForEvent(event, latestSportsChannels),
                homePlayerImageUrl = event.homePlayerImageUrl ?: homeAsset?.playerImageUrl,
                awayPlayerImageUrl = event.awayPlayerImageUrl ?: awayAsset?.playerImageUrl,
                homePlayerName = event.homePlayerName ?: homeAsset?.playerName,
                awayPlayerName = event.awayPlayerName ?: awayAsset?.playerName,
                venueFanartUrl = event.venueFanartUrl ?: homeAsset?.fanartUrl ?: awayAsset?.fanartUrl,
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

    companion object {
        private const val MAX_VISUAL_LOOKUPS_PER_LOAD = 24
    }
}
