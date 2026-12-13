package play.ott.nativeapp.sports

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import play.ott.nativeapp.core.MediaEntry
import java.util.concurrent.ConcurrentHashMap

class SportsViewModel @JvmOverloads constructor(
    application: Application,
    sportsRepository: SportsRepository? = null,
    visualResolver: SportsVisualResolver? = null,
) : AndroidViewModel(application) {

    private val sharedHttpClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        SportsRepository.defaultHttpClient()
    }
    private val sportsRepository: SportsRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        sportsRepository ?: SportsRepository(sharedHttpClient)
    }
    private val visualResolver: SportsVisualResolver by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        visualResolver ?: SportsVisualResolver(application, sharedHttpClient)
    }
    private val prefs by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        application.getSharedPreferences("starlink_sports_prefs", Context.MODE_PRIVATE)
    }

    private val _uiState = MutableStateFlow(SportsUiState())
    val uiState: StateFlow<SportsUiState> = _uiState.asStateFlow()

    @Volatile
    private var prefsLoaded = false
    private val prefsMutex = Mutex()
    private val publishMutex = Mutex()

    @Volatile
    private var rawEvents: List<SportsEvent> = emptyList()
    @Volatile
    private var latestSportsChannels: List<MediaEntry> = emptyList()
    private val resolvedVisuals = ConcurrentHashMap<String, TeamVisualAsset>()
    private var visualEnrichJob: Job? = null
    private var catalogFilterJob: Job? = null
    private var lastCatalogSignature: Triple<Int, String?, String?>? = null
    private var cachedMatchedEventsRef: List<SportsEvent>? = null
    private var cachedMatchedChannelsRef: List<MediaEntry>? = null
    private var cachedMatchedById: Map<String, List<MediaEntry>> = emptyMap()

    private suspend fun ensurePrefsLoaded() {
        if (prefsLoaded) return
        prefsMutex.withLock {
            if (prefsLoaded) return
            val (followed, reminded) = withContext(Dispatchers.IO) {
                val f = prefs.getStringSet("followed_teams", emptySet()).orEmpty().toSet()
                val r = prefs.getStringSet("reminded_events", emptySet()).orEmpty().toSet()
                f to r
            }
            prefsLoaded = true
            if (followed.isNotEmpty() || reminded.isNotEmpty()) {
                _uiState.update { state ->
                    state.copy(
                        followedTeams = state.followedTeams + followed,
                        remindedEventIds = state.remindedEventIds + reminded,
                    )
                }
            }
        }
    }

    fun openMatchDetail(event: SportsEvent) {
        _uiState.update {
            it.copy(
                selectedEvent = event,
                matchDetail = null,
                isLoadingDetail = true,
            )
        }
        viewModelScope.launch {
            ensurePrefsLoaded()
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
        _uiState.update { it.copy(followedTeams = updated) }
        viewModelScope.launch(Dispatchers.IO) {
            ensurePrefsLoaded()
            prefs.edit { putStringSet("followed_teams", _uiState.value.followedTeams) }
        }
    }

    fun toggleRemindEvent(eventId: String) {
        if (eventId.isBlank()) return
        val updated = _uiState.value.remindedEventIds.toMutableSet().apply {
            if (!add(eventId)) remove(eventId)
        }
        _uiState.update { it.copy(remindedEventIds = updated) }
        viewModelScope.launch(Dispatchers.IO) {
            ensurePrefsLoaded()
            prefs.edit { putStringSet("reminded_events", _uiState.value.remindedEventIds) }
        }
    }

    fun updateCatalogChannels(entries: List<MediaEntry>) {
        val signature = Triple(entries.size, entries.firstOrNull()?.id, entries.lastOrNull()?.id)
        if (signature == lastCatalogSignature) return
        lastCatalogSignature = signature
        val snapshot = entries.toList()
        catalogFilterJob?.cancel()
        catalogFilterJob = viewModelScope.launch(Dispatchers.Default) {
            latestSportsChannels = SportsMatcher.filterSportsChannels(snapshot)
            publishStateOnDefault()
        }
    }

    fun loadSports(forceRefresh: Boolean = false) {
        if (_uiState.value.isLoading && !forceRefresh) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val fetchedEvents = withContext(Dispatchers.IO) {
                    ensurePrefsLoaded()
                    val loaded = sportsRepository.fetchScoreboards(forceRefresh = forceRefresh)
                    hydrateCachedVisuals(loaded)
                    loaded
                }
                rawEvents = fetchedEvents
                publishStateOnDefault(
                    isLoading = false,
                    errorMessage = if (fetchedEvents.isEmpty()) {
                        "Não foi possível carregar a agenda esportiva agora."
                    } else null,
                )
                enrichSoccerVisualsAsync(fetchedEvents)
            } catch (_: Exception) {
                publishStateOnDefault(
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
            var publishedBatches = 0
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
                    val threshold = if (publishedBatches == 0) 4 else 8
                    if (pendingPublish >= threshold) {
                        pendingPublish = 0
                        publishedBatches++
                        publishStateOnDefault()
                    }
                }
            }
            if (pendingPublish > 0) {
                publishStateOnDefault()
            }
        }
    }

    fun selectCategory(category: SportCategory) {
        _uiState.update { it.copy(selectedCategory = category) }
    }

    fun selectDay(day: SportsDayFilter) {
        _uiState.update { it.copy(selectedDay = day) }
    }

    private suspend fun publishStateOnDefault(
        isLoading: Boolean = _uiState.value.isLoading,
        errorMessage: String? = _uiState.value.errorMessage,
    ) {
        publishMutex.withLock {
            val eventsSnapshot = rawEvents
            val channelsSnapshot = latestSportsChannels
            val enriched = withContext(Dispatchers.Default) {
                val matchedById = if (cachedMatchedEventsRef === eventsSnapshot && cachedMatchedChannelsRef === channelsSnapshot) {
                    cachedMatchedById
                } else {
                    SportsMatcher.matchChannelsByEventId(eventsSnapshot, channelsSnapshot).also {
                        cachedMatchedEventsRef = eventsSnapshot
                        cachedMatchedChannelsRef = channelsSnapshot
                        cachedMatchedById = it
                    }
                }
                eventsSnapshot.map { event ->
                    val homeAsset = resolvedVisuals[visualResolver.teamCacheKey(event.homeTeam, event.homeFullName)]
                    val awayAsset = if (event.awayTeam.isNotBlank()) {
                        resolvedVisuals[visualResolver.teamCacheKey(event.awayTeam, event.awayFullName)]
                    } else null

                    event.copy(
                        matchedChannels = matchedById[event.id].orEmpty(),
                        homePlayerImageUrl = event.homePlayerImageUrl ?: homeAsset?.playerImageUrl,
                        awayPlayerImageUrl = event.awayPlayerImageUrl ?: awayAsset?.playerImageUrl,
                        homePlayerName = event.homePlayerName ?: homeAsset?.playerName,
                        awayPlayerName = event.awayPlayerName ?: awayAsset?.playerName,
                        venueFanartUrl = event.venueFanartUrl ?: homeAsset?.fanartUrl ?: awayAsset?.fanartUrl,
                    )
                }
            }
            _uiState.update { state ->
                val updatedSelected = state.selectedEvent?.let { sel ->
                    enriched.firstOrNull { it.id == sel.id } ?: sel
                }
                state.copy(
                    isLoading = isLoading,
                    events = enriched,
                    sportsChannels = channelsSnapshot,
                    errorMessage = errorMessage,
                    selectedEvent = updatedSelected,
                )
            }
        }
    }

    companion object {
        private const val MAX_VISUAL_LOOKUPS_PER_LOAD = 24
    }
}
