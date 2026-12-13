package play.ott.nativeapp

import play.ott.nativeapp.i18n.AppLanguages
import android.app.Application
import android.net.Uri
import android.os.Bundle
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import play.ott.nativeapp.core.*
import play.ott.nativeapp.data.NativeRepository
import play.ott.nativeapp.data.ForYouProfile
import play.ott.nativeapp.data.ForYouEngine
import play.ott.nativeapp.data.SeriesRecovery
import play.ott.nativeapp.playback.PlaybackItems
import play.ott.nativeapp.data.RecentPlayback
import play.ott.nativeapp.ui.AppAction
import play.ott.nativeapp.ui.AppUiState

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlayerViewModel(application: Application) : AndroidViewModel(application) {
    private val updates by lazy { play.ott.nativeapp.data.UpdateClient(application) }
    private val announcements by lazy { play.ott.nativeapp.data.AnnouncementClient() }
    private var latestUpdate: play.ott.nativeapp.data.AppUpdate? = null
    private var updateJob: Job? = null
    private var lastUpdateCheckElapsedMs = 0L
    private val repository = (application as OttplayApplication).repository
    private suspend fun availableSources() = StarlinkConfig.visibleSources(repository.sources())
    private fun message(id: Int, vararg args: Any) = AppLanguages.localizedContext(getApplication()).getString(id, *args)
    private fun currentLocaleSignature(): String =
        AppLanguages.currentTag() + "|" + androidx.core.os.ConfigurationCompat.getLocales(
            getApplication<Application>().resources.configuration
        ).toLanguageTags()
    private var appliedLocaleSignature = currentLocaleSignature()
    private var loadingResource = R.string.message_loading_library
    private var errorText: (() -> String)? = null
    private var noticeText: (() -> String)? = null
    private val mutableState = MutableStateFlow(AppUiState(isBusy = true, loadingMessage = message(loadingResource)))
    val state: StateFlow<AppUiState> = mutableState.asStateFlow()
    private fun localizeEntriesFast(list: List<MediaEntry>): List<MediaEntry> {
        for (entry in list) {
            if (entry.nameMessage != null || entry.groupMessage != null ||
                (entry.kind == MediaKind.MOVIE && entry.id.endsWith(":pattern"))
            ) {
                return list.map(repository::displayEntry)
            }
        }
        return list
    }
    private fun updateState(forceLocalization: Boolean = false, transform: (AppUiState) -> AppUiState) {
        mutableState.update { old ->
            val next = transform(old)
            next.copy(sources = if (forceLocalization || next.sources !== old.sources) next.sources.map(repository::displaySource) else old.sources,
                entries = if (forceLocalization || next.entries !== old.entries) localizeEntriesFast(next.entries) else old.entries,
                episodes = if (forceLocalization || next.episodes !== old.episodes) localizeEntriesFast(next.episodes) else old.episodes,
                playingEntry = if (forceLocalization || next.playingEntry !== old.playingEntry) next.playingEntry?.let(repository::displayEntry) else old.playingEntry,
                epgEntry = if (forceLocalization || next.epgEntry !== old.epgEntry) next.epgEntry?.let(repository::displayEntry) else old.epgEntry,
                seriesEntry = if (forceLocalization || next.seriesEntry !== old.seriesEntry) next.seriesEntry?.let(repository::displayEntry) else old.seriesEntry)
        }
    }

    /** Activity recreation can retain this VM. Refresh labels without networking or touching playback. */
    fun onLocaleChanged() {
        val signature = currentLocaleSignature()
        if (signature == appliedLocaleSignature) return
        appliedLocaleSignature = signature
        updateState(forceLocalization = true) { it.copy(loadingMessage = message(loadingResource),
            error = errorText?.invoke(), notice = noticeText?.invoke()) }
        viewModelScope.launch {
            try {
                val sources = availableSources()
                updateState { it.copy(sources = sources) }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* Keep the already displayed catalogue if storage is temporarily unavailable. */ }
        }
    }

    private fun setErrorText(text: () -> String) {
        errorText = text
        updateState { it.copy(error = text()) }
    }

    private fun setNoticeText(text: () -> String) {
        noticeText = text
        updateState { it.copy(notice = text()) }
    }

    private fun rememberCatalogNotes(catalog: Catalog) {
        if (BuildConfig.CUSTOMER_MODE) {
            if (catalog.notes.isNotEmpty() || catalog.messages.isNotEmpty()) noticeText = { message(R.string.customer_service_error) }
            return
        }
        if (catalog.notes.isNotEmpty() || catalog.messages.isNotEmpty()) noticeText = {
            repository.catalogNotes(catalog).joinToString("\n")
        }
    }

    private var controller: MediaController? = null
    private var saveInFlight = false
    private var loadJob: Job? = null
    private var groupJob: Job? = null
    private var searchJob: Job? = null
    private var searchSequence = 0L
    private var groupSequence = 0L
    // Only visited categories are kept, bounded in memory; never prefetch all.
    private val visitedGroups = LinkedHashMap<String, List<MediaEntry>>()
    private var detailJob: Job? = null
    private var playJob: Job? = null
    private var recoveryJob: Job? = null
    private var playGeneration = 0L
    private var resolvingSourceId: String? = null
    private var loadGeneration = 0L
    private var pending: PendingPlay? = null
    private data class PendingPlay(val entry: MediaEntry, val stream: PlaybackStream, val positionMs: Long, val preserveNotice: Boolean = false)
    private val telemetryClient by lazy { play.ott.nativeapp.data.PlaybackTelemetryClient() }
    private val liveFailoverSession = play.ott.nativeapp.playback.LiveFailoverSession()
    private var liveWatchdogJob: Job? = null
    private val resolvedPosterKeys = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val posterSemaphore = kotlinx.coroutines.sync.Semaphore(2)
    private val movieDetailCache = java.util.concurrent.ConcurrentHashMap<String, MediaEntry>()
    private val seriesDetailCache = java.util.concurrent.ConcurrentHashMap<String, Pair<MediaEntry, List<MediaEntry>>>()
    private val epgCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<Programme>>>()
    private val downloadManager = play.ott.nativeapp.download.OfflineDownloadManager.getInstance(application)
    private val deviceIsLowMemoryOrTvBox: Boolean = detectDeviceLowMemoryOrTvBox(application)

    private fun detectDeviceLowMemoryOrTvBox(app: Application): Boolean = runCatching {
        val am = app.getSystemService(android.content.Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
        val isLowRam = am?.isLowRamDevice == true
        val memInfo = android.app.ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val isTv = (app.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_TYPE_MASK) ==
            android.content.res.Configuration.UI_MODE_TYPE_TELEVISION
        play.ott.nativeapp.data.LightModePolicy.detectLowMemoryOrTvBox(
            isLowRamDevice = isLowRam,
            totalMemoryBytes = memInfo.totalMem,
            isTvDevice = isTv,
        )
    }.getOrDefault(false)

    private fun isLiveFailoverEligible(error: PlaybackException): Boolean = when (error.errorCode) {
        PlaybackException.ERROR_CODE_DRM_PROVISIONING_FAILED,
        PlaybackException.ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED,
        PlaybackException.ERROR_CODE_DRM_DISALLOWED_OPERATION,
        PlaybackException.ERROR_CODE_DRM_SCHEME_UNSUPPORTED -> false
        else -> true
    }

    private fun triggerLiveFailover(entry: MediaEntry, noticePrefix: String): Boolean {
        if (entry.kind != MediaKind.LIVE) return false
        val candidates = state.value.entries + state.value.searchResults
        val backup = liveFailoverSession.nextBackupForFailure(entry, candidates) ?: return false
        val backupLabel = repository.displayEntry(backup).name
        errorText = null
        updateState { it.copy(error = null) }
        setNoticeText { "$noticePrefix — alternando para: $backupLabel" }
        play(backup, isAutomaticFailover = true)
        return true
    }

    private fun startLiveHealthWatchdog(entry: MediaEntry) {
        liveWatchdogJob?.cancel()
        if (entry.kind != MediaKind.LIVE) return
        val generation = playGeneration
        liveWatchdogJob = viewModelScope.launch {
            var stalledSinceMs = -1L
            var lastPositionMs = Long.MIN_VALUE
            var lastMoveMs = -1L
            while (isActive && generation == playGeneration && state.value.playingEntry?.id == entry.id) {
                delay(1_500L)
                val player = controller ?: continue
                if (!player.playWhenReady) {
                    stalledSinceMs = -1L
                    lastMoveMs = -1L
                    continue
                }
                val now = android.os.SystemClock.elapsedRealtime()
                val pbState = player.playbackState
                val pos = player.currentPosition
                val isUnhealthy = when {
                    pbState == Player.STATE_BUFFERING -> true
                    pbState == Player.STATE_READY && player.isPlaying -> {
                        if (pos != lastPositionMs) {
                            lastPositionMs = pos
                            lastMoveMs = now
                            stalledSinceMs = -1L
                            false
                        } else {
                            if (lastMoveMs < 0L) lastMoveMs = now
                            now - lastMoveMs >= 8_000L
                        }
                    }
                    pbState == Player.STATE_ENDED || pbState == Player.STATE_IDLE -> true
                    else -> false
                }
                if (!isUnhealthy) {
                    stalledSinceMs = -1L
                } else {
                    if (stalledSinceMs < 0L) stalledSinceMs = now
                    val thresholdMs = if (pbState == Player.STATE_READY) 0L else 8_000L
                    if (now - stalledSinceMs >= thresholdMs) {
                        if (triggerLiveFailover(entry, "Canal lento ou instável")) {
                            return@launch
                        }
                        // No backup left for this channel; stop polling to avoid churn.
                        return@launch
                    }
                }
            }
        }
    }

    private val listener = object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            val entry = state.value.playingEntry
            if (entry != null) {
                viewModelScope.launch {
                    val source = availableSources().firstOrNull { it.id == entry.sourceId } ?: return@launch
                    telemetryClient.reportFailure(getApplication(), source, entry, error)
                }
            }
            if (entry != null && entry.kind == MediaKind.LIVE && isLiveFailoverEligible(error)) {
                if (triggerLiveFailover(entry, "Sinal instável")) {
                    return
                }
            }
            setErrorText { play.ott.nativeapp.playback.PlaybackErrors.message(getApplication(), error) }
        }
        override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
            controller?.let { restorePlaybackEntry(it, item) }
        }
    }
    init {
        lastUpdateCheckElapsedMs = android.os.SystemClock.elapsedRealtime()
        viewModelScope.launch {
            delay(1_800L)
            checkUpdate(false)
            loadAnnouncement()
        }
        viewModelScope.launch {
            downloadManager.downloads.collect { items ->
                updateState { it.copy(downloads = items) }
            }
        }
        viewModelScope.launch {
            repository.recentByProfile.collect { byProfile ->
                updateState {
                    val recent = byProfile[it.activeForYouProfileId].orEmpty()
                    it.copy(recent = recent,
                        forYouRecentlyViewedKeys = recent.map { item -> ForYouEngine.key(item.entry) }.toSet())
                }
            }
        }
        viewModelScope.launch { runCatching { repository.loadRecent() } }
        viewModelScope.launch {
            repository.preferences.data.collect { preferences ->
                val profileId = preferences.activeForYouProfileId.takeIf { it in setOf("default", "secondary") } ?: "default"
                val profile = preferences.forYouProfiles[profileId] ?: ForYouProfile(
                    id = profileId, name = if (profileId == "default") "Principal" else "Perfil 2")
                val recent = repository.recentByProfile.value[profileId].orEmpty()
                val lightSetting = play.ott.nativeapp.data.LightModePolicy.sanitizeMode(preferences.lightMode)
                val lightActive = play.ott.nativeapp.data.LightModePolicy.isLightModeActive(lightSetting, deviceIsLowMemoryOrTvBox)
                updateState { it.copy(
                    favoriteIds = if (profileId == "default") preferences.favorites else preferences.favoritesByProfile[profileId].orEmpty(),
                    backgroundPlayback = preferences.backgroundPlayback,
                    lightModeSetting = lightSetting,
                    lightModeActive = lightActive,
                    forYouProfile = profile, activeForYouProfileId = profileId,
                    recent = recent, forYouRecentlyViewedKeys = recent.map { item -> ForYouEngine.key(item.entry) }.toSet()
                ) }
            }
        }
        viewModelScope.launch {
            try {
                val sources = availableSources()
                val selected = repository.preferences.data.first().selectedSourceId
                    ?.takeIf { id -> sources.any { it.id == id } } ?: sources.firstOrNull()?.id
                updateState { it.copy(sources = sources, selectedSourceId = selected, isBusy = false) }
                if (selected != null) load(selected, refresh = false)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                updateState { it.copy(isBusy = false) }; setErrorText { message(R.string.message_saved_sources_unreadable) }
            }
        }
    }

    private fun loadAnnouncement() {
        if (!BuildConfig.CUSTOMER_MODE) return
        viewModelScope.launch {
            try {
                val welcome = announcements.active()
                updateState { current -> current.copy(
                    welcomeId = welcome?.id,
                    welcomeTitle = welcome?.title.orEmpty(),
                    welcomeMessage = welcome?.message.orEmpty(),
                ) }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* Offline access and playback remain available. */ }
        }
    }

    fun checkUpdateOnResume() {
        val now = android.os.SystemClock.elapsedRealtime()
        if (latestUpdate != null) return
        if (lastUpdateCheckElapsedMs > 0L && now - lastUpdateCheckElapsedMs < 30_000L) return
        checkUpdate(false)
    }

    private fun checkUpdate(manual: Boolean) {
        if (updateJob?.isActive == true) return
        lastUpdateCheckElapsedMs = android.os.SystemClock.elapsedRealtime()
        updateJob = viewModelScope.launch {
            updateState { it.copy(checkingUpdate = true, updateError = null) }
            try {
                latestUpdate = updates.latest()
                updateState { it.copy(
                    updateAvailable = latestUpdate != null,
                    updateVersionCode = latestUpdate?.version,
                    updateVersionName = latestUpdate?.name.orEmpty(),
                    updateMessage = latestUpdate?.text.orEmpty(),
                    updateUrl = latestUpdate?.url.orEmpty(),
                    updateError = null,
                    updateMandatory = play.ott.nativeapp.data.effectiveMandatoryUpdate(
                        latestUpdate?.mandatory == true, BuildConfig.APPLICATION_ID
                    ),
                ) }
                if (manual && latestUpdate == null) setNoticeText { message(R.string.neon_no_update) }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { if (manual) setNoticeText { message(R.string.neon_update_failed) } }
            finally { updateState { it.copy(checkingUpdate = false) } }
        }
    }

    fun attachController(value: MediaController) {
        controller?.removeListener(listener)
        controller = value
        value.addListener(listener)
        pending?.let {
            pending = null
            try { begin(it) } catch (error: Exception) { showError(error) }
        }
        restorePlaybackEntry(value, value.currentMediaItem)
    }

    fun detachController(value: MediaController?) {
        if (controller === value) { recoveryJob?.cancel(); value?.removeListener(listener); controller = null }
    }

    /** The player may belong to a different source than the catalogue currently being browsed. */
    private fun restorePlaybackEntry(value: MediaController, item: MediaItem?) {
        recoveryJob?.cancel()
        if (item == null) {
            updateState { it.copy(playingEntry = null) }
            return
        }
        if (state.value.playingEntry?.id == item.mediaId) return
        val generation = playGeneration
        recoveryJob = viewModelScope.launch {
            try {
                val sources = availableSources()
                val sourceIds = sources.mapTo(hashSetOf()) { it.id }
                var entry = state.value.entries.firstOrNull { it.id == item.mediaId && it.sourceId in sourceIds }
                if (entry == null) {
                    // Episodes and archive items are not in the top-level cached catalogue. Keep
                    // their descriptor in private request metadata, alongside the existing URL.
                    entry = item.requestMetadata.extras?.getString(EXTRA_ENTRY)?.let { encoded ->
                        runCatching { entryJson.decodeFromString<MediaEntry>(encoded) }.getOrNull()
                    }?.takeIf { it.id == item.mediaId && it.sourceId in sourceIds }
                }
                if (entry == null) {
                    for (source in sources) {
                        val cached = try { repository.cached(source.id).entries }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { continue } // An unrelated broken cache cannot hide an active player.
                        ensureActive()
                        entry = cached.firstOrNull { it.id == item.mediaId && it.sourceId == source.id }
                        if (entry != null) break
                    }
                }
                val recoveredSourceId = entry?.sourceId
                if (recoveredSourceId != null && availableSources().none { it.id == recoveredSourceId }) entry = null
                ensureActive()
                if (controller !== value || value.currentMediaItem?.mediaId != item.mediaId || generation != playGeneration) return@launch
                updateState { it.copy(playingEntry = entry) }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                if (controller === value && value.currentMediaItem?.mediaId == item.mediaId) {
                    setNoticeText { message(R.string.message_playback_description_unavailable) }
                }
            }
        }
    }

    fun onPlaybackSessionError() { setErrorText { message(R.string.message_channel_switch_failed) } }

    fun onControllerFailure() { updateState { it.copy(isBusy = false) }; setErrorText { message(R.string.message_controller_unavailable) } }

    fun dispatch(action: AppAction) {
        if (BuildConfig.CUSTOMER_MODE && (action is AppAction.DeleteSource || action == AppAction.AddDemo ||
            action == AppAction.ImportPlaylist || action == AppAction.ImportSettings || action == AppAction.ExportSettings ||
            (action is AppAction.SaveSource && !StarlinkConfig.isManagedSource(action.source)))) {
            setErrorText { message(R.string.customer_generic_error) }; return
        }
        when (action) {
            AppAction.Logout -> operation {
                if (saveInFlight) return@operation
                loadJob?.cancelAndJoin(); detailJob?.cancel(); stop()
                availableSources().forEach { repository.remove(it.id) }
                repository.preferences.update { it.copy(selectedSourceId = null) }
                updateState { AppUiState(backgroundPlayback = it.backgroundPlayback, favoriteIds = it.favoriteIds) }
            }
            AppAction.CheckUpdate -> checkUpdate(true)
            AppAction.DismissUpdatePrompt -> updateState { current ->
                if (current.updateMandatory) current else current.copy(dismissedUpdateVersion = current.updateVersionCode)
            }
            AppAction.DismissWelcome -> updateState { current -> current.copy(dismissedWelcomeId = current.welcomeId) }
            AppAction.InstallUpdate -> {
                if (updateJob?.isActive != true) latestUpdate?.let { update ->
                    updateJob = viewModelScope.launch {
                        updateState {
                            it.copy(
                                checkingUpdate = true,
                                updateError = null,
                                updateProgress = null,
                                updateStatusText = "Conectando ao servidor...",
                            )
                        }
                        try {
                            val verifiedApk = updates.downloadAndVerify(update) { downloaded, total, phase ->
                                val progress = if (downloaded >= 0L && total > 0L) {
                                    (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                                } else null
                                val label = if (downloaded > 0L && total > 0L) {
                                    val mbDone = String.format(java.util.Locale.US, "%.1f", downloaded / (1024f * 1024f))
                                    val mbTotal = String.format(java.util.Locale.US, "%.1f", total / (1024f * 1024f))
                                    val pct = ((downloaded * 100L) / total).coerceIn(0L, 100L)
                                    "Baixando $mbDone MB / $mbTotal MB ($pct%)"
                                } else if (downloaded > 0L) {
                                    val mbDone = String.format(java.util.Locale.US, "%.1f", downloaded / (1024f * 1024f))
                                    "Baixando $mbDone MB..."
                                } else phase
                                updateState { it.copy(updateProgress = progress, updateStatusText = label) }
                            }
                            val launched = updates.requestInstall(verifiedApk)
                            if (!launched) {
                                updateState {
                                    it.copy(updateError = "Permita \"Instalar apps desconhecidos\" para o STARLINK IPTV e toque em Atualizar novamente.")
                                }
                            }
                        } catch (e: CancellationException) { throw e }
                        catch (e: Exception) {
                            val detail = e.message?.take(140)?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
                            updateState {
                                it.copy(updateError = "Não foi possível instalar automaticamente ($detail). Tente novamente ou use \"Baixar no navegador\".")
                            }
                            setNoticeText { message(R.string.neon_update_failed) }
                        } finally {
                            updateState { it.copy(checkingUpdate = false, updateProgress = null, updateStatusText = "") }
                        }
                    }
                }
            }
            AppAction.OpenUpdateInBrowser -> {
                latestUpdate?.url?.let { url ->
                    runCatching { updates.openInBrowser(url) }.onFailure {
                        updateState { it.copy(updateError = "Não foi possível abrir o navegador. Acesse o link oficial do painel.") }
                    }
                }
            }
            is AppAction.SelectSource -> if (!BuildConfig.CUSTOMER_MODE || state.value.sources.any { it.id == action.sourceId }) load(action.sourceId, false)
            is AppAction.SaveSource -> {
                if (saveInFlight) return
                saveInFlight = true
                loadingResource = if (action.source.kind == SourceKind.XTREAM) R.string.starlink_authenticating else R.string.message_loading_catalog
                updateState { it.copy(isBusy = true, error = null, loadingMessage = message(loadingResource)) }
                operation { try {
                retirePendingSource(action.source.id)
                loadJob?.cancelAndJoin()
                if (action.source.kind == SourceKind.XTREAM) repository.providers.authenticate(action.source)
                repository.save(action.source)
                // Do not add a redundant full M3U source for our Xtream account.
                // Existing installed sources are not deleted during this transition.
                val sources = availableSources()
                updateState { it.copy(sources = sources, sourceSaveRevision = it.sourceSaveRevision + 1) }
                load(action.source.id, true)
                } finally { saveInFlight = false } }
            }
            is AppAction.DeleteSource -> operation {
                retirePendingSource(action.sourceId)
                if (state.value.playingEntry?.sourceId == action.sourceId) stop()
                loadJob?.cancel()
                repository.remove(action.sourceId)
                val sources = availableSources()
                val id = state.value.selectedSourceId?.takeUnless { it == action.sourceId } ?: sources.firstOrNull()?.id
                updateState { it.copy(sources = sources, selectedSourceId = id, entries = emptyList(), isBusy = false) }
                if (id != null) load(id, false)
            }
            AppAction.Refresh -> state.value.selectedSourceId?.let { load(it, true) }
            is AppAction.OpenXtreamGroup -> openXtreamGroups(action.kind, listOf(action.categoryId))
            is AppAction.OpenXtreamGroups -> openXtreamGroups(action.kind, action.categoryIds)
            is AppAction.SearchCatalog -> searchCatalog(action.query)
            is AppAction.ToggleFavorite -> operation {
                repository.preferences.update { previous ->
                    val id = previous.activeForYouProfileId
                    if (id == "default") previous.copy(favorites = play.ott.core.DurableSelections.toggle(previous.favorites, action.entry.id))
                    else previous.copy(favoritesByProfile = previous.favoritesByProfile +
                        (id to play.ott.core.DurableSelections.toggle(previous.favoritesByProfile[id].orEmpty(), action.entry.id)))
                }
            }
            is AppAction.SaveForYou -> operation {
                repository.preferences.update { previous ->
                    val id = previous.activeForYouProfileId
                    val before = previous.forYouProfiles[id] ?: ForYouProfile(id = id)
                    previous.copy(forYouProfiles = previous.forYouProfiles + (id to before.copy(
                        onboardingDone = true,
                        interests = action.interests.intersect(ForYouEngine.topics.toSet()),
                        subInterests = action.subInterests.intersect(ForYouEngine.validSubInterests).filter {
                            it.substringBefore(":") in action.interests
                        }.toSet(),
                        dislikedInterests = action.dislikedInterests.intersect(ForYouEngine.topics.toSet()),
                        allowViewingSignals = action.allowViewingSignals
                    )))
                }
            }
            AppAction.SkipForYou -> operation {
                repository.preferences.update { previous ->
                    val id = previous.activeForYouProfileId
                    val before = previous.forYouProfiles[id] ?: ForYouProfile(id = id)
                    previous.copy(forYouProfiles = previous.forYouProfiles + (id to before.copy(onboardingDone = true)))
                }
            }
            is AppAction.VoteForYou -> operation {
                repository.preferences.update { previous ->
                    val id = previous.activeForYouProfileId
                    val before = previous.forYouProfiles[id] ?: ForYouProfile(id = id)
                    val key = ForYouEngine.key(action.entry)
                    val likes = (before.likedEntries - key) + if (action.interested) setOf(key) else emptySet()
                    val dislikes = (before.dislikedEntries - key) + if (!action.interested) setOf(key) else emptySet()
                    previous.copy(forYouProfiles = previous.forYouProfiles + (id to before.copy(
                        likedEntries = likes.take(500).toSet(), dislikedEntries = dislikes.take(500).toSet()
                    )))
                }
            }
            AppAction.ResetForYou -> operation {
                repository.preferences.update { previous ->
                    val id = previous.activeForYouProfileId
                    previous.copy(forYouProfiles = previous.forYouProfiles + (id to ForYouProfile(
                        id = id, name = if (id == "default") "Principal" else "Perfil 2")))
                }
            }
            is AppAction.SwitchForYouProfile -> if (action.id in setOf("default", "secondary")) operation {
                // Prevent a playing session from sending new playback checkpoints to a different profile.
                stop()
                repository.progressWriter.awaitIdle()
                repository.preferences.update { it.copy(activeForYouProfileId = action.id) }
            }
            is AppAction.Play -> play(action.entry)
            is AppAction.PlayDirectUrl -> {
                val cleanUrl = action.url.trim()
                if (cleanUrl.startsWith("http://", ignoreCase = true) || cleanUrl.startsWith("https://", ignoreCase = true)) {
                    play(
                        requestedEntry = MediaEntry(
                            id = action.id,
                            sourceId = "__direct_url__",
                            name = action.title,
                            url = cleanUrl,
                            kind = MediaKind.MOVIE,
                        ),
                        resolved = PlaybackStream(url = cleanUrl),
                    )
                }
            }
            is AppAction.OpenEpg -> {
                detailJob?.cancel()
                val cacheKey = "${action.entry.sourceId}:${action.entry.id}"
                val now = android.os.SystemClock.elapsedRealtime()
                val cachedEpg = epgCache[cacheKey]?.takeIf { now - it.first < 5 * 60_000L }?.second
                if (cachedEpg != null) {
                    updateState { it.copy(epgEntry = action.entry, epgLoading = false, programmes = cachedEpg) }
                } else {
                    updateState { it.copy(epgEntry = action.entry, epgLoading = true, programmes = emptyList()) }
                    detailJob = operation {
                        try {
                            val programmes = withTimeoutOrNull(4_500L) {
                                repository.programmes(action.entry)
                            }.orEmpty()
                            if (programmes.isNotEmpty()) {
                                epgCache[cacheKey] = android.os.SystemClock.elapsedRealtime() to programmes
                            }
                            updateState {
                                if (it.epgEntry?.id == action.entry.id)
                                    it.copy(programmes = programmes, epgLoading = false)
                                else it
                            }
                        } finally {
                            updateState {
                                if (it.epgEntry?.id == action.entry.id) it.copy(epgLoading = false) else it
                            }
                        }
                    }
                }
            }
            is AppAction.PlayProgramme -> {
                val stream = CatchupResolver.resolve(action.entry, action.programme)
                if (stream == null) setErrorText { message(R.string.message_archive_unavailable) }
                else play(action.entry.copy(id = action.entry.id + ":archive:" + action.programme.startMillis,
                    name = action.programme.title, nameMessage = null, kind = MediaKind.MOVIE), stream)
            }
            is AppAction.OpenMovie -> {
                detailJob?.cancel()
                val cacheKey = "${action.entry.sourceId}:${action.entry.id}"
                val cachedMovie = movieDetailCache[cacheKey]
                if (cachedMovie != null) {
                    updateState { it.copy(movieEntry = cachedMovie, isBusy = false) }
                } else {
                    updateState { it.copy(movieEntry = action.entry, isBusy = true) }
                    detailJob = operation {
                        try {
                            val source = availableSources().first { it.id == action.entry.sourceId }
                            val movie = withTimeoutOrNull(6_000L) {
                                repository.providers.loadMovieInfo(source, action.entry)
                            } ?: action.entry
                            if (movie.description.isNotBlank() || movie.logo != action.entry.logo) {
                                movieDetailCache[cacheKey] = movie
                            }
                            propagateResolvedLogo(movie)
                            updateState { if (it.movieEntry?.id == action.entry.id) it.copy(movieEntry = movie, isBusy = false) else it }
                        } finally {
                            updateState { if (it.movieEntry?.id == action.entry.id) it.copy(isBusy = false) else it }
                        }
                    }
                }
            }
            is AppAction.ResolvePoster -> resolvePosterInBackground(action.entry)
            AppAction.CloseMovie -> { detailJob?.cancel(); updateState { it.copy(movieEntry = null, isBusy = false) } }
            is AppAction.OpenSeries -> {
                detailJob?.cancel()
                val cacheKey = "${action.entry.sourceId}:${action.entry.id}"
                val cachedSeries = seriesDetailCache[cacheKey]
                if (cachedSeries != null) {
                    updateState { it.copy(seriesEntry = cachedSeries.first, episodes = cachedSeries.second, isBusy = false) }
                } else {
                    updateState { it.copy(seriesEntry = action.entry, episodes = emptyList(), isBusy = true) }
                    detailJob = operation {
                        try {
                            val source = availableSources().first { it.id == action.entry.sourceId }
                            val (episodes, series) = withTimeoutOrNull(8_000L) {
                                coroutineScope {
                                    val episodesDeferred = async {
                                        if (SeriesRecovery.needsEpisodeLookup(source.kind, action.entry))
                                            repository.providers.loadEpisodes(source, action.entry)
                                        else emptyList()
                                    }
                                    val seriesDeferred = async {
                                        if (source.kind == SourceKind.XTREAM)
                                            repository.providers.loadSeriesInfo(source, action.entry)
                                        else action.entry
                                    }
                                    episodesDeferred.await() to seriesDeferred.await()
                                }
                            } ?: (emptyList<MediaEntry>() to action.entry)
                            if (episodes.isNotEmpty() || series.description.isNotBlank()) {
                                seriesDetailCache[cacheKey] = series to episodes
                            }
                            propagateResolvedLogo(series)
                            updateState { if (it.seriesEntry?.id == action.entry.id) it.copy(seriesEntry = series, episodes = episodes, isBusy = false) else it }
                        } finally {
                            updateState { if (it.seriesEntry?.id == action.entry.id) it.copy(isBusy = false) else it }
                        }
                    }
                }
            }
            AppAction.CloseEpg -> { detailJob?.cancel(); updateState { it.copy(epgEntry = null, epgLoading = false, programmes = emptyList()) } }
            AppAction.CloseSeries -> { detailJob?.cancel(); updateState { it.copy(seriesEntry = null, episodes = emptyList(), isBusy = false) } }
            AppAction.DismissError -> { errorText = null; updateState { it.copy(error = null) } }
            AppAction.DismissNotice -> { noticeText = null; updateState { it.copy(notice = null) } }
            AppAction.StopPlayback -> stop()
            is AppAction.SetBackgroundPlayback -> operation { repository.preferences.update { it.copy(backgroundPlayback = action.enabled) } }
            is AppAction.SetLightMode -> operation {
                val sanitized = play.ott.nativeapp.data.LightModePolicy.sanitizeMode(action.mode)
                repository.preferences.update { it.copy(lightMode = sanitized) }
            }
            is AppAction.SaveCastResumePosition -> {
                if (action.positionMs > 0L) {
                    repository.progressWriter.enqueueRecent(
                        RecentPlayback(
                            entry = action.entry,
                            positionMs = action.positionMs,
                            durationMs = action.durationMs.takeIf { it > 0L },
                        ),
                    )
                }
            }
            is AppAction.SetTrackPreference -> operation {
                action.preference.validate()
                repository.preferences.update {
                    if (action.audio) it.copy(audioTrack = action.preference)
                    else it.copy(subtitleTrack = action.preference)
                }
            }
            AppAction.AddDemo -> operation {
                val source = NativeRepository.demoSource()
                repository.save(source)
                val sources = availableSources()
                updateState { it.copy(sources = sources) }
                load(source.id, true)
            }
            AppAction.ImportPlaylist, AppAction.ImportSettings, AppAction.ExportSettings -> Unit // System document launchers in Activity.
            is AppAction.StartDownload -> operation {
                if (action.entry.kind == MediaKind.LIVE) {
                    setNoticeText { "Canais ao vivo não podem ser baixados offline." }
                    return@operation
                }
                val existing = downloadManager.findCompleted(action.entry.id)
                if (existing != null) {
                    setNoticeText { "Já disponível offline: ${action.entry.name}" }
                    return@operation
                }
                val source = availableSources().firstOrNull { it.id == action.entry.sourceId }
                    ?: availableSources().firstOrNull()
                    ?: error("Nenhuma conta conectada para baixar este conteúdo.")
                val stream = repository.stream(source, action.entry)
                downloadManager.enqueueDownload(
                    entry = action.entry,
                    resolvedUrl = stream.url,
                    headers = stream.headers,
                    seriesName = action.seriesName,
                )
                setNoticeText { "Download iniciado: ${action.entry.name}" }
            }
            is AppAction.PlayOffline -> {
                val localFile = java.io.File(action.item.localPath)
                if (!localFile.exists() || localFile.length() <= 0L) {
                    downloadManager.deleteDownload(action.item.id)
                    setErrorText { "Arquivo offline não encontrado. Baixe novamente." }
                } else {
                    play(
                        requestedEntry = action.item.toOfflineMediaEntry(),
                        resolved = PlaybackStream(url = "file://${localFile.absolutePath}"),
                    )
                }
            }
            is AppAction.CancelDownload -> {
                downloadManager.cancelDownload(action.id)
                setNoticeText { "Download cancelado." }
            }
            is AppAction.DeleteDownload -> {
                downloadManager.deleteDownload(action.id)
                setNoticeText { "Download excluído." }
            }
            is AppAction.RetryDownload -> {
                downloadManager.enqueueDownload(
                    entry = action.item.toOfflineMediaEntry(),
                    resolvedUrl = action.item.remoteUrl,
                    seriesName = action.item.seriesName,
                )
                setNoticeText { "Reiniciando download: ${action.item.title}" }
            }
        }
    }

    private fun propagateResolvedLogo(updated: MediaEntry) {
        val logo = ArtworkUrls.normalizeUrl(updated.logo)
        if (logo.isBlank()) return
        var changedVisited = false
        for (key in visitedGroups.keys.toList()) {
            val list = visitedGroups[key] ?: continue
            if (list.any { it.id == updated.id && it.sourceId == updated.sourceId && it.logo != logo }) {
                visitedGroups[key] = list.map { entry ->
                    if (entry.id == updated.id && entry.sourceId == updated.sourceId) entry.copy(logo = logo) else entry
                }
                changedVisited = true
            }
        }
        val changedSearch = state.value.searchResults.any {
            it.id == updated.id && it.sourceId == updated.sourceId && it.logo != logo
        }
        val changedEntries = !changedVisited && state.value.entries.any {
            it.id == updated.id && it.sourceId == updated.sourceId && it.logo != logo
        }
        if (changedVisited || changedEntries || changedSearch) {
            updateState { current ->
                current.copy(
                    entries = when {
                        changedVisited -> visitedXtreamEntries()
                        changedEntries -> current.entries.map { entry ->
                            if (entry.id == updated.id && entry.sourceId == updated.sourceId) entry.copy(logo = logo) else entry
                        }
                        else -> current.entries
                    },
                    searchResults = if (changedSearch) {
                        current.searchResults.map { entry ->
                            if (entry.id == updated.id && entry.sourceId == updated.sourceId) entry.copy(logo = logo) else entry
                        }
                    } else current.searchResults,
                )
            }
        }
    }

    private suspend fun buildVisitedXtreamEntries(protectedKeys: Set<String> = emptySet()): List<MediaEntry> {
        val light = state.value.lightModeActive
        trimVisitedGroups(
            visited = visitedGroups,
            protectedKeys = protectedKeys,
            maxGroups = play.ott.nativeapp.data.LightModePolicy.maxVisitedGroups(light),
            maxEntries = play.ott.nativeapp.data.LightModePolicy.maxVisitedEntries(light),
        )
        val snapshot = visitedGroups.values.toList()
        return withContext(Dispatchers.Default) {
            // The same stream may be listed under two provider categories.
            // Never emit duplicate Compose card keys or delete the original stream IDs.
            val totalHint = snapshot.sumOf { it.size }
            val result = ArrayList<MediaEntry>(totalHint)
            val seen = HashSet<Pair<String, String>>(totalHint * 2)
            for (groupList in snapshot) {
                for (entry in groupList) {
                    if (seen.add(entry.sourceId to entry.id)) {
                        result.add(entry)
                    }
                }
            }
            result
        }
    }

    private fun visitedXtreamEntries(protectedKeys: Set<String> = emptySet()): List<MediaEntry> {
        val light = state.value.lightModeActive
        trimVisitedGroups(
            visited = visitedGroups,
            protectedKeys = protectedKeys,
            maxGroups = play.ott.nativeapp.data.LightModePolicy.maxVisitedGroups(light),
            maxEntries = play.ott.nativeapp.data.LightModePolicy.maxVisitedEntries(light),
        )
        // The same stream may be listed under two provider categories.
        // Never emit duplicate Compose card keys or delete the original stream IDs.
        return visitedGroups.values.flatten().distinctBy { it.sourceId to it.id }
    }

    private fun searchCatalog(rawQuery: String) {
        val query = rawQuery.trim()
        searchJob?.cancel()
        val sequence = ++searchSequence
        if (query.length < 2) {
            updateState { it.copy(searchQuery = query, searchResults = emptyList(), searchBusy = false) }
            return
        }
        val id = state.value.selectedSourceId
        val generation = loadGeneration
        val entriesSnapshot = state.value.entries
        searchJob = viewModelScope.launch {
            try {
                // Coalesce rapid keystrokes before scanning loaded entries off the main thread.
                delay(80)
                ensureActive()
                if (sequence != searchSequence || generation != loadGeneration) return@launch
                val localImmediate = withContext(Dispatchers.Default) {
                    entriesSnapshot.filter {
                        it.name.contains(query, ignoreCase = true) || it.group.contains(query, ignoreCase = true)
                    }
                }
                ensureActive()
                if (sequence != searchSequence || generation != loadGeneration) return@launch
                updateState { it.copy(searchQuery = query, searchResults = localImmediate, searchBusy = true) }

                delay(160)
                ensureActive()
                if (sequence != searchSequence || generation != loadGeneration) return@launch
                val source = availableSources().firstOrNull { it.id == id }
                val remote = if (source != null && source.kind == SourceKind.XTREAM) {
                    try {
                        val limit = play.ott.nativeapp.data.LightModePolicy.maxSearchPerKind(state.value.lightModeActive)
                        repository.searchXtreamCatalog(source, query, limitPerKind = limit)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        emptyList()
                    }
                } else emptyList()
                ensureActive()
                if (sequence != searchSequence || generation != loadGeneration) return@launch
                val merged = withContext(Dispatchers.Default) {
                    if (remote.isEmpty()) localImmediate
                    else (remote + localImmediate).distinctBy { it.sourceId to it.id }
                }
                ensureActive()
                if (sequence != searchSequence || generation != loadGeneration) return@launch
                updateState { it.copy(searchQuery = query, searchResults = merged, searchBusy = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (sequence == searchSequence && generation == loadGeneration) {
                    updateState { it.copy(searchBusy = false) }
                }
            }
        }
    }

    private fun openXtreamGroups(kind: MediaKind, categoryIds: List<String>) {
        val id = state.value.selectedSourceId ?: return
        val groups = categoryIds.distinct().mapNotNull { categoryId ->
            state.value.xtreamGroups.firstOrNull { it.kind == kind && it.id == categoryId }
        }
        if (groups.isEmpty()) return
        val requestedKeys = groups.mapTo(LinkedHashSet()) { id + ":" + it.kind + ":" + it.id }
        if (requestedKeys.all { visitedGroups.containsKey(it) }) {
            // All requested groups are already hot in memory: refresh LRU order without
            // cancelling any in-flight job or flashing a busy bar.
            for (key in requestedKeys) {
                val existing = visitedGroups.remove(key)
                if (existing != null) visitedGroups[key] = existing
            }
            val expectedCount = visitedGroups.values.sumOf { it.size }
            if (state.value.entries.size != expectedCount) {
                viewModelScope.launch {
                    val currentEntries = buildVisitedXtreamEntries(requestedKeys)
                    if (state.value.selectedSourceId == id && state.value.entries.size != currentEntries.size) {
                        updateState { it.copy(entries = currentEntries) }
                    }
                }
            }
            return
        }
        groupJob?.cancel()
        val sequence = ++groupSequence
        val generation = loadGeneration
        errorText = null
        updateState { it.copy(isBusy = true, loadingMessage = message(R.string.message_loading_catalog), error = null) }
        groupJob = viewModelScope.launch {
            val pendingWrites = ArrayList<Pair<play.ott.nativeapp.core.XtreamGroup, Catalog>>()
            var firstFailure: Exception? = null
            var shown = false
            var dirtyVisited = false
            suspend fun flushVisitedEntries() {
                if (!dirtyVisited) return
                val mergedEntries = buildVisitedXtreamEntries(requestedKeys)
                ensureActive()
                if (sequence != groupSequence || generation != loadGeneration || state.value.selectedSourceId != id) return
                updateState { it.copy(entries = mergedEntries) }
                dirtyVisited = false
            }
            try {
                val source = availableSources().firstOrNull { it.id == id } ?: return@launch
                // Read only the original category IDs behind the visible chip.
                // Fetch sequentially to avoid flooding the server with duplicate requests.
                for (group in groups) {
                    ensureActive()
                    if (sequence != groupSequence || generation != loadGeneration || state.value.selectedSourceId != id) return@launch
                    val key = id + ":" + group.kind + ":" + group.id
                    if (visitedGroups.containsKey(key)) {
                        val existing = visitedGroups.remove(key)
                        if (existing != null) visitedGroups[key] = existing
                        shown = true
                        dirtyVisited = true
                        continue
                    }
                    val cached = try { repository.cachedXtreamCategory(source, group) }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { null }
                    if (cached != null) {
                        val (normalizedEntries, ttlMs) = withContext(Dispatchers.Default) {
                            val normalized = cached.value.entries.map { entry ->
                                val normalizedLogo = ArtworkUrls.normalizeUrl(entry.logo)
                                if (normalizedLogo == entry.logo) entry else entry.copy(logo = normalizedLogo)
                            }
                            val hasLegacyTsLive = group.kind == MediaKind.LIVE &&
                                cached.value.entries.any { it.url.endsWith(".ts", ignoreCase = true) }
                            val hasLegacyArtwork = ArtworkUrls.shouldRefreshCategoryArtwork(
                                cached.value.entries.map { it.logo },
                            )
                            val ttl = if (hasLegacyTsLive || hasLegacyArtwork) 60_000L else 30 * 60_000L
                            normalized to ttl
                        }
                        ensureActive()
                        if (sequence != groupSequence || generation != loadGeneration || state.value.selectedSourceId != id) return@launch
                        visitedGroups.remove(key)
                        visitedGroups[key] = normalizedEntries
                        shown = true
                        dirtyVisited = true
                        if (cached.ageMillis < ttlMs) continue
                    }
                    // Publish any accumulated cached categories in one batch before waiting on network I/O.
                    flushVisitedEntries()
                    val catalog = try { repository.xtreamCategory(source, group) }
                        catch (e: CancellationException) { throw e }
                        catch (e: Exception) {
                            if (firstFailure == null) firstFailure = e
                            continue
                        }
                    ensureActive()
                    if (sequence != groupSequence || generation != loadGeneration || state.value.selectedSourceId != id) return@launch
                    visitedGroups.remove(key)
                    visitedGroups[key] = catalog.entries
                    shown = true
                    dirtyVisited = true
                    flushVisitedEntries()
                    pendingWrites += group to catalog
                }
                flushVisitedEntries()
                if (!shown) firstFailure?.let { showError(it) }
                // Finish loading before saving encrypted cached blocks.
                updateState { it.copy(isBusy = false) }
                for ((group, catalog) in pendingWrites) {
                    try { repository.saveXtreamCategory(source, group, catalog) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { /* Cache is optional; streams are already visible. */ }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { showError(e) }
            finally {
                if (sequence == groupSequence && generation == loadGeneration && state.value.selectedSourceId == id)
                    updateState { it.copy(isBusy = false) }
            }
        }
    }

    private fun load(id: String, refresh: Boolean) {
        loadingResource = R.string.message_loading_catalog
        errorText = null
        loadJob?.cancel()
        groupJob?.cancel()
        searchJob?.cancel()
        searchSequence++
        groupSequence++
        visitedGroups.clear()
        val generation = ++loadGeneration
        detailJob?.cancel()
        updateState { it.copy(selectedSourceId = id, entries = emptyList(), xtreamGroups = emptyList(),
            searchQuery = "", searchResults = emptyList(), searchBusy = false, epgEntry = null,
            movieEntry = null, seriesEntry = null, isBusy = true, loadingMessage = message(loadingResource), error = null) }
        loadJob = viewModelScope.launch {
            try {
                repository.preferences.update { it.copy(selectedSourceId = id) }
                val source = availableSources().first { it.id == id }
                if (StarlinkConfig.isStarlinkAccount(source)) {
                    val cached = try { repository.cachedXtreamCategories(source) }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { null }
                    if (state.value.selectedSourceId != id || generation != loadGeneration) return@launch
                    val cachedGroups = cached?.value.orEmpty()
                    val hasCached = cachedGroups.isNotEmpty()
                    if (hasCached) {
                        updateState { it.copy(xtreamGroups = cachedGroups, entries = visitedXtreamEntries(), isBusy = false) }
                        if (!refresh && (cached?.ageMillis ?: Long.MAX_VALUE) < 60_000L) return@launch
                    }
                    val groups = try {
                        repository.xtreamCategories(source)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (hasCached) return@launch
                        throw e
                    }
                    ensureActive()
                    if (state.value.selectedSourceId != id || generation != loadGeneration) return@launch
                    val categoriesChanged = !hasCached || groups != cachedGroups
                    if (categoriesChanged) {
                        visitedGroups.clear()
                    }
                    updateState {
                        it.copy(
                            xtreamGroups = groups,
                            entries = if (categoriesChanged) emptyList() else visitedXtreamEntries(),
                            isBusy = false,
                        )
                    }
                    try { repository.saveXtreamCategories(source, groups) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { /* Do not hide categories if local persistence failed. */ }
                    return@launch
                }
                val cached = try { repository.cached(id) } catch (e: Exception) {
                    if (e is CancellationException || !refresh) throw e
                    Catalog(emptyList())
                }
                if (state.value.selectedSourceId != id) return@launch
                rememberCatalogNotes(cached)
                updateState { it.copy(entries = cached.entries, notice = noticeText?.invoke() ?: it.notice) }
                val catalog = if (refresh || cached.entries.isEmpty()) repository.refresh(source) else cached
                ensureActive()
                if (state.value.selectedSourceId != id) return@launch
                rememberCatalogNotes(catalog)
                updateState { it.copy(entries = catalog.entries, isBusy = false, notice = noticeText?.invoke() ?: it.notice) }
                if (refresh || cached.entries.isEmpty()) {
                    try {
                        repository.refreshEpg(source, catalog)
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) {
                        val previous = noticeText
                        setNoticeText { listOfNotNull(previous?.invoke(), message(R.string.message_epg_unavailable)).distinct().joinToString("\n") }
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { showError(e) }
            finally { if (generation == loadGeneration && state.value.selectedSourceId == id) updateState { it.copy(isBusy = false) } }
        }
    }

    private fun play(requestedEntry: MediaEntry, resolved: PlaybackStream? = null, isAutomaticFailover: Boolean = false) {
        if (requestedEntry.playbackUnsupportedReason != null) {
            setErrorText { message(R.string.message_unsupported_playback) }
            return
        }
        if (requestedEntry.kind == MediaKind.SERIES) { dispatch(AppAction.OpenSeries(requestedEntry)); return }
        val entry = if (
            resolved == null &&
            !isAutomaticFailover &&
            requestedEntry.kind == MediaKind.LIVE &&
            !play.ott.nativeapp.ui.StableStreamBadge.isStableDirectChannel(requestedEntry)
        ) {
            val currentPlaying = state.value.playingEntry
            val targetKey = play.ott.nativeapp.playback.LiveBackupChannelSelector.normalizeChannelKey(requestedEntry.name)
            val isManualVariantSwitchOnSameChannel = currentPlaying != null &&
                currentPlaying.kind == MediaKind.LIVE &&
                targetKey.isNotBlank() &&
                play.ott.nativeapp.playback.LiveBackupChannelSelector.normalizeChannelKey(currentPlaying.name) == targetKey
            if (isManualVariantSwitchOnSameChannel) {
                requestedEntry
            } else {
                val candidates = state.value.entries + state.value.searchResults
                play.ott.nativeapp.playback.LiveBackupChannelSelector
                    .qualityVariants(requestedEntry, candidates)
                    .firstOrNull { play.ott.nativeapp.ui.StableStreamBadge.isStableDirectChannel(it) }
                    ?: requestedEntry
            }
        } else {
            requestedEntry
        }
        if (!isAutomaticFailover) {
            liveFailoverSession.onManualPlay(entry)
        }
        // MovieDialog has already fetched Xtream get_vod_info and passes that exact entry.
        // Capture this before CloseMovie clears the dialog state on the next UI action.
        val movieDetailsLoaded = entry.kind == MediaKind.MOVIE && !state.value.isBusy &&
            state.value.movieEntry?.let { it.id == entry.id && it.sourceId == entry.sourceId } == true
        playJob?.cancel()
        pending = null
        resolvingSourceId = entry.sourceId
        val generation = ++playGeneration
        playJob = operation {
            val offlineHit = if (resolved == null && entry.kind != MediaKind.LIVE) {
                downloadManager.findCompleted(entry.id)
            } else null
            val source = availableSources().firstOrNull { it.id == entry.sourceId }
            val stream = when {
                resolved != null -> resolved
                offlineHit != null -> PlaybackStream(url = "file://${offlineHit.localPath}")
                source != null -> repository.stream(source, entry, movieDetailsLoaded = movieDetailsLoaded)
                else -> error("Fonte não encontrada para reproduzir este conteúdo.")
            }
            val pref = repository.preferences.data.first()
            val resume = if (pref.activeForYouProfileId == "default") pref.resumePositions else pref.resumeByProfile[pref.activeForYouProfileId].orEmpty()
            val position = if (entry.kind == MediaKind.LIVE) 0L else resume[entry.id] ?: 0L
            ensureActive()
            if (generation != playGeneration) return@operation
            if (source != null && availableSources().firstOrNull { it.id == source.id } != source) error("Source changed during playback request")
            val request = PendingPlay(entry, stream, position, preserveNotice = isAutomaticFailover)
            if (controller == null) {
                pending = request
                updateState { it.copy(playingEntry = entry) }; setNoticeText { message(R.string.message_connecting_playback) }
            } else begin(request)
        }
    }

    private fun begin(request: PendingPlay) {
        val player = controller ?: return
        resolvingSourceId = null
        val item = PlaybackItems.build(
            id = request.entry.id, title = repository.displayEntry(request.entry).name, url = request.stream.url,
            headers = request.stream.headers, artwork = request.entry.logo.takeIf { it.isNotBlank() },
            isLive = request.entry.kind == MediaKind.LIVE, startPositionMs = request.positionMs,
            drm = request.entry.drm, mimeType = request.entry.mimeType ?: request.stream.mimeType,
            unsupportedReason = request.entry.playbackUnsupportedReason,
        ).let { built ->
            val extras = Bundle(built.requestMetadata.extras ?: Bundle()).apply {
                putString(EXTRA_ENTRY, entryJson.encodeToString(request.entry))
            }
            built.buildUpon()
                .setRequestMetadata(built.requestMetadata.buildUpon().setExtras(extras).build())
                .build()
        }
        PlaybackItems.requireSupported(getApplication(), item)
        player.setMediaItem(item, PlaybackItems.startPositionMs(item))
        player.prepare()
        player.play()
        errorText = null
        if (!request.preserveNotice) {
            noticeText = null
        }
        updateState {
            it.copy(
                playingEntry = request.entry,
                error = null,
                notice = if (request.preserveNotice) it.notice else null,
            )
        }
        startLiveHealthWatchdog(request.entry)
    }

    private fun resolvePosterInBackground(entry: MediaEntry) {
        if (entry.kind != MediaKind.MOVIE && entry.kind != MediaKind.SERIES) return
        val key = "${entry.sourceId}:${entry.id}"
        if (!resolvedPosterKeys.add(key)) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                posterSemaphore.acquire()
                try {
                    val source = availableSources().firstOrNull { it.id == entry.sourceId } ?: return@launch
                    if (source.kind != SourceKind.XTREAM) return@launch
                    val resolved = when (entry.kind) {
                        MediaKind.MOVIE -> repository.providers.loadMovieInfo(source, entry)
                        MediaKind.SERIES -> repository.providers.loadSeriesInfo(source, entry)
                        else -> entry
                    }
                    if (resolved.logo.isNotBlank() && resolved.logo != entry.logo) {
                        withContext(Dispatchers.Main) {
                            propagateResolvedLogo(resolved)
                        }
                    }
                } finally {
                    posterSemaphore.release()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep placeholder silently if metadata endpoint is unreachable.
            }
        }
    }

    private fun retirePendingSource(sourceId: String) {
        if (resolvingSourceId == sourceId || pending?.entry?.sourceId == sourceId) {
            playJob?.cancel(); ++playGeneration; pending = null; resolvingSourceId = null
        }
    }

    private fun stop() {
        liveWatchdogJob?.cancel()
        liveWatchdogJob = null
        liveFailoverSession.reset()
        playJob?.cancel(); ++playGeneration; pending = null; resolvingSourceId = null
        controller?.stop(); controller?.clearMediaItems()
        updateState { it.copy(playingEntry = null) }
    }

    fun importPlaylist(uri: Uri, name: String) = operation {
        check(!BuildConfig.CUSTOMER_MODE)
        val source = NativeRepository.fileSource(uri.toString(), name)
        repository.save(source)
        val sources = availableSources()
        updateState { it.copy(sources = sources) }
        load(source.id, true)
    }

    fun importSettings(uri: Uri) = operation {
        check(!BuildConfig.CUSTOMER_MODE)
        val text = withContext(Dispatchers.IO) {
            getApplication<Application>().contentResolver.openInputStream(uri)?.use { play.ott.nativeapp.data.readBounded(it, 4 * 1024 * 1024).decodeToString() }
                ?: error(message(R.string.message_file_unavailable))
        }
        // Import may replace accounts. A detached controller must not later start a URL resolved
        // with the previous credentials; currently playing media remains owned by the service.
        playJob?.cancelAndJoin()
        ++playGeneration
        pending = null
        resolvingSourceId = null
        loadJob?.cancelAndJoin()
        val result = repository.importSettings(text)
        val sources = availableSources()
        updateState { it.copy(sources = sources) }
        setNoticeText { listOf(message(R.string.message_imported_sources, result.count))
            .plus(repository.importNotes(result)).joinToString(". ") }
        val selected = repository.preferences.data.first().selectedSourceId
        (sources.firstOrNull { it.id == selected } ?: sources.firstOrNull())?.let { load(it.id, false) }
    }

    fun exportSettings(uri: Uri) = operation {
        check(!BuildConfig.CUSTOMER_MODE)
        val text = repository.exportSettings()
        withContext(Dispatchers.IO) {
            getApplication<Application>().contentResolver.openOutputStream(uri, "wt")?.bufferedWriter()?.use { it.write(text) }
                ?: error(message(R.string.message_file_write_failed))
        }
        setNoticeText { message(R.string.message_export_complete) }
    }

    private fun operation(block: suspend CoroutineScope.() -> Unit): Job = viewModelScope.launch {
        try { block() }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { showError(e) }
    }

    private fun showError(error: Exception) {
        // Network/library exception messages may contain provider URLs and credentials.
        val resource = providerErrorResource(error)
        updateState { it.copy(isBusy = false) }
        setErrorText { message(resource) }
    }

    internal companion object {
        const val EXTRA_ENTRY = "play.ott.nativeapp.entry"
        val entryJson = Json { ignoreUnknownKeys = true }
        const val MAX_VISITED_GROUPS = 40
        const val MAX_VISITED_ENTRIES = 45_000

        /**
         * Bounds in-memory visited Xtream groups while never evicting keys belonging to the
         * active request batch, so a single very large category (e.g. 26k movies) cannot
         * self-evict sibling showcase rails mid-load.
         */
        fun trimVisitedGroups(
            visited: LinkedHashMap<String, List<MediaEntry>>,
            protectedKeys: Set<String> = emptySet(),
            maxGroups: Int = MAX_VISITED_GROUPS,
            maxEntries: Int = MAX_VISITED_ENTRIES,
        ) {
            var totalEntries = visited.values.sumOf { it.size }
            while (visited.size > maxGroups || (visited.size > 1 && totalEntries > maxEntries)) {
                val victim = visited.keys.firstOrNull { it !in protectedKeys } ?: break
                val removed = visited.remove(victim)
                if (removed != null) totalEntries -= removed.size
            }
        }
    }
}
