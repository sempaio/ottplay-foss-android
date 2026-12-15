package play.ott.nativeapp.ui

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.session.MediaController
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import play.ott.nativeapp.R
import play.ott.nativeapp.ScreenOrientationPolicy
import play.ott.nativeapp.cast.CastQualityVariant
import play.ott.nativeapp.cast.CastSessionHost
import play.ott.nativeapp.cast.CastingActiveOverlay
import play.ott.nativeapp.cast.UniversalCastController
import play.ott.nativeapp.cast.UniversalCastDialog
import play.ott.nativeapp.core.ArtworkUrls
import play.ott.nativeapp.core.MediaEntry
import play.ott.nativeapp.core.MediaKind
import play.ott.nativeapp.sports.SportsMatcher
import play.ott.nativeapp.sports.SportsViewModel
import play.ott.nativeapp.ui.sports.EveryCineSportsMatchDetailScreen
import play.ott.nativeapp.ui.sports.EveryCineSportsScreen

private val cinemaBlack = Color(0xFF050506)
private val cinemaPanel = Color(0xFF151519)
private val cinemaGrey = Color(0xFFA6A6AD)
private val cinemaWhite = Color(0xFFF7F7F8)
private val cinemaAccent = Color(0xFF29D8EB)

private fun openContent(entry: MediaEntry, onAction: (AppAction) -> Unit) {
    onAction(when (entry.kind) {
        MediaKind.SERIES -> AppAction.OpenSeries(entry)
        MediaKind.MOVIE -> AppAction.OpenMovie(entry)
        else -> AppAction.Play(entry)
    })
}

/**
 * Separate customer-mode visual shell, adapted from the actual Every Cine XML navigation:
 * ViewPager2 pages with kept state; banner + nested horizontal rails; live video above
 * its category/channel list; profile as the fourth destination.
 * Reuses STARLINK's models, Xtream/M81 provider, Media3 player and existing actions.
 */
@Composable
internal fun EveryCineVisualApp(
    state: AppUiState,
    onAction: (AppAction) -> Unit,
    controller: MediaController?,
    onPictureInPicture: () -> Unit,
    onFullscreenChanged: (Boolean) -> Unit,
    inPictureInPicture: Boolean,
) {
    var pageName by rememberSaveable { mutableStateOf(EveryCinePage.HOME.name) }
    val page = parseEveryCinePage(pageName)
    var selectedLiveCategory by rememberSaveable { mutableStateOf("") }
    var selectedMoviesCategory by rememberSaveable { mutableStateOf("") }
    var selectedSeriesCategory by rememberSaveable { mutableStateOf("") }
    var moviesShowcaseDepth by rememberSaveable { mutableIntStateOf(4) }
    var seriesShowcaseDepth by rememberSaveable { mutableIntStateOf(4) }
    var searchOpened by rememberSaveable { mutableStateOf(false) }
    var search by rememberSaveable { mutableStateOf("") }
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    var lastPlayingId by rememberSaveable { mutableStateOf<String?>(null) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showSource by rememberSaveable { mutableStateOf(false) }
    var showGuide by rememberSaveable { mutableStateOf(false) }
    var showForYou by rememberSaveable { mutableStateOf(false) }
    var showPrivacy by rememberSaveable { mutableStateOf(false) }
    val savedPages = rememberSaveableStateHolder()
    val pagePager = rememberPagerState(
        initialPage = EveryCinePage.entries.indexOf(page),
        pageCount = { EveryCinePage.entries.size },
    )
    val snackbar = remember { SnackbarHostState() }
    // Keep swipe navigation and bottom-nav selection synchronized without losing each page's state.
    LaunchedEffect(page) {
        val index = EveryCinePage.entries.indexOf(page)
        if (pagePager.currentPage != index) pagePager.scrollToPage(index)
    }
    LaunchedEffect(pagePager.currentPage) {
        val current = EveryCinePage.entries[pagePager.currentPage].name
        if (current != page.name) {
            pageName = current
            search = ""
        }
    }

    val isTv = LocalConfiguration.current.uiMode and Configuration.UI_MODE_TYPE_MASK ==
        Configuration.UI_MODE_TYPE_TELEVISION
    val hasRemoteCategories = state.xtreamGroups.isNotEmpty()
    val sourceIds = remember(state.sources) { state.sources.map { it.id }.toSet() }
    val recent = remember(state.recent, sourceIds) {
        state.recent.filter { it.entry.sourceId in sourceIds }.take(24)
    }
    fun browse(kind: MediaKind, category: String) {
        when (kind) {
            MediaKind.LIVE -> {
                if (SportsMatcher.isSportsCategoryName(category)) {
                    pageName = EveryCinePage.SPORTS.name
                } else {
                    pageName = EveryCinePage.LIVE.name
                    selectedLiveCategory = category
                }
            }
            MediaKind.SERIES -> {
                pageName = EveryCinePage.SERIES.name
                selectedSeriesCategory = category
            }
            else -> {
                pageName = EveryCinePage.MOVIES.name
                selectedMoviesCategory = category
            }
        }
        search = ""
        searchOpened = false
    }
    val rootContext = LocalContext.current
    val castController = remember { CastSessionHost.controller }
    val castState by castController.state.collectAsState()
    var showCastDialog by rememberSaveable { mutableStateOf(false) }
    var lastCastEntryId by rememberSaveable { mutableStateOf<String?>(null) }
    val castScope = rememberCoroutineScope()
    val sportsViewModel: SportsViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    val hasSportsDetailOpen by remember(sportsViewModel) {
        sportsViewModel.uiState.map { it.selectedEvent != null }.distinctUntilChanged()
    }.collectAsState(initial = false)

    LaunchedEffect(state.playingEntry?.id) {
        val current = state.playingEntry
        if (current == null) {
            lastPlayingId = null
            fullscreen = false
        } else if (lastPlayingId != current.id) {
            lastPlayingId = current.id
            // Sem mini-player na aba Ao Vivo: toda reprodução abre em tela cheia diretamente.
            fullscreen = true
        }
    }
    val fullscreenVideo = ScreenOrientationPolicy.shouldUseFullscreenVideo(
        fullscreen = fullscreen,
        hasPlayingEntry = state.playingEntry != null,
        isCastingToTv = castState.connectedDevice != null,
    )
    LaunchedEffect(fullscreenVideo) { onFullscreenChanged(fullscreenVideo) }
    DisposableEffect(Unit) { onDispose { onFullscreenChanged(false) } }
    LaunchedEffect(state.notice) {
        state.notice?.let { snackbar.showSnackbar(it); onAction(AppAction.DismissNotice) }
    }

    BackHandler(enabled = fullscreen && state.playingEntry != null && !inPictureInPicture) {
        fullscreen = false
        if (castState.connectedDevice == null) {
            onAction(AppAction.StopPlayback)
        }
    }
    BackHandler(enabled = searchOpened) {
        searchOpened = false
        search = ""
    }
    BackHandler(
        enabled = !fullscreen && !showSettings && !showSource && !showGuide && !showForYou &&
            !searchOpened && !inPictureInPicture && !hasSportsDetailOpen &&
            ((page == EveryCinePage.MOVIES && selectedMoviesCategory.isNotBlank()) ||
                (page == EveryCinePage.SERIES && selectedSeriesCategory.isNotBlank()) ||
                (page == EveryCinePage.LIVE && selectedLiveCategory.isNotBlank())),
    ) {
        when (page) {
            EveryCinePage.MOVIES -> selectedMoviesCategory = ""
            EveryCinePage.SERIES -> selectedSeriesCategory = ""
            EveryCinePage.LIVE -> selectedLiveCategory = ""
            else -> Unit
        }
    }
    BackHandler(enabled = !fullscreen && page != EveryCinePage.HOME && !showSettings && !showSource && !showGuide && !showForYou && !searchOpened && !inPictureInPicture && !hasSportsDetailOpen) {
        pageName = EveryCinePage.HOME.name
    }

    LaunchedEffect(showCastDialog) {
        if (showCastDialog) {
            castController.scanDevices(rootContext)
        }
    }

    // Persist TV playback progress into local resume_position/recent history during Cast, Detach, and Disconnect
    androidx.compose.runtime.DisposableEffect(castController, state.playingEntry?.id, state.episodes) {
        castController.setResumePositionListener { mediaId, posMs, durMs ->
            val targetEntry = when {
                state.playingEntry?.id == mediaId -> state.playingEntry
                else -> state.episodes.firstOrNull { it.id == mediaId }
                    ?: state.entries.firstOrNull { it.id == mediaId }
            }
            if (targetEntry != null && targetEntry.kind != MediaKind.LIVE && posMs > 0L) {
                onAction(AppAction.SaveCastResumePosition(targetEntry, posMs, durMs))
            }
        }
        onDispose {
            castController.setResumePositionListener(null)
        }
    }

    // Automatically forward channel/episode changes to an already-connected Smart TV
    LaunchedEffect(state.playingEntry?.id, castState.connectedDevice?.avTransportControlUrl) {
        val entry = state.playingEntry ?: return@LaunchedEffect
        val device = castState.connectedDevice ?: return@LaunchedEffect
        if (lastCastEntryId == entry.id) return@LaunchedEffect
        lastCastEntryId = entry.id
        var url = resolveCurrentStreamUrl(entry, controller)
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
            delay(500L)
            url = resolveCurrentStreamUrl(entry, controller)
        }
        if (url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)) {
            val variants = buildCastVariantsForEntry(entry, state.entries)
            val nextEpTitle = if (entry.kind != MediaKind.LIVE && state.episodes.isNotEmpty()) {
                val idx = state.episodes.indexOfFirst { it.id == entry.id }
                if (idx in 0 until state.episodes.lastIndex) state.episodes[idx + 1].name else null
            } else null
            // Stop local ExoPlayer completely while casting so it frees the upstream IPTV connection
            // slot (max_connections=1) and stops saturating the phone's Wi-Fi radio with 60s buffering!
            controller?.stop()
            castController.castMedia(
                context = rootContext,
                device = device,
                rawUrl = url,
                title = entry.name,
                isLive = entry.kind == MediaKind.LIVE,
                startPositionMs = 0L,
                mediaId = entry.id,
                variants = variants,
                activeVariantId = entry.id,
                nextEpisodeTitle = nextEpTitle,
            )
        }
    }

    Box(Modifier.fillMaxSize().background(cinemaBlack).testTag("everycine-visual-shell")) {
        if ((fullscreen || inPictureInPicture) && state.playingEntry != null) {
            val playing = state.playingEntry
            val isLive = playing.kind == MediaKind.LIVE
            val liveChannelsForZap = remember(state.entries, isLive) {
                if (isLive) state.entries.filter { it.kind == MediaKind.LIVE } else emptyList()
            }
            val currentLiveIndex = if (isLive) {
                liveChannelsForZap.indexOfFirst { it.id == playing.id }
            } else -1
            val currentEpisodeIndex = if (!isLive && state.episodes.isNotEmpty()) {
                state.episodes.indexOfFirst { it.id == playing.id }
            } else -1
            val drawerItems = when {
                isLive -> liveChannelsForZap
                currentEpisodeIndex >= 0 -> state.episodes
                else -> emptyList()
            }
            val onPrevItem: (() -> Unit)? = when {
                isLive && liveChannelsForZap.size > 1 -> {
                    {
                        val prevIdx = if (currentLiveIndex > 0) currentLiveIndex - 1 else liveChannelsForZap.lastIndex
                        onAction(AppAction.Play(liveChannelsForZap[prevIdx]))
                    }
                }
                !isLive && currentEpisodeIndex > 0 -> {
                    { onAction(AppAction.Play(state.episodes[currentEpisodeIndex - 1])) }
                }
                else -> null
            }
            val onNextItem: (() -> Unit)? = when {
                isLive && liveChannelsForZap.size > 1 -> {
                    {
                        val nextIdx = if (currentLiveIndex in 0 until liveChannelsForZap.lastIndex) currentLiveIndex + 1 else 0
                        onAction(AppAction.Play(liveChannelsForZap[nextIdx]))
                    }
                }
                !isLive && currentEpisodeIndex in 0 until state.episodes.lastIndex -> {
                    { onAction(AppAction.Play(state.episodes[currentEpisodeIndex + 1])) }
                }
                else -> null
            }
            val liveNowTitle = if (isLive && state.epgEntry?.id == playing.id) {
                CinemaPlayerLogic.activeProgrammeTitle(state.programmes, System.currentTimeMillis())
            } else null

            Box(Modifier.fillMaxSize()) {
                NativePlayerPane(
                    playing, controller, true,
                    onFullscreen = {
                        fullscreen = false
                        if (castState.connectedDevice == null) {
                            onAction(AppAction.StopPlayback)
                        }
                    },
                    onPictureInPicture = onPictureInPicture,
                    onStop = {
                        fullscreen = false
                        castScope.launch { castController.disconnect(rootContext) }
                        onAction(AppAction.StopPlayback)
                    },
                    onRetry = { onAction(AppAction.Play(playing)) },
                    onTrackPreference = { audio, pref -> onAction(AppAction.SetTrackPreference(audio, pref)) },
                    modifier = Modifier.fillMaxSize(), inPictureInPicture = inPictureInPicture,
                    onPrevious = onPrevItem,
                    onNext = onNextItem,
                    onCast = { showCastDialog = true },
                    isCasting = castState.connectedDevice != null,
                    onOpenEpg = if (isLive) { { onAction(AppAction.OpenEpg(playing)) } } else null,
                    liveNowPlayingTitle = liveNowTitle,
                    drawerItems = drawerItems,
                    onSelectDrawerItem = if (drawerItems.isNotEmpty()) { { onAction(AppAction.Play(it)) } } else null,
                )
                if (castState.connectedDevice != null && !inPictureInPicture) {
                    CastingActiveOverlay(
                        castState = castState,
                        onTogglePlayPause = { castScope.launch { castController.togglePlayPause(rootContext) } },
                        onSeekRelative = { delta -> castScope.launch { castController.seekRelative(delta) } },
                        onSeekTo = { pos -> castScope.launch { castController.seekTo(pos) } },
                        onAdjustVolume = { delta -> castScope.launch { castController.adjustVolume(delta) } },
                        onSwitchTv = { showCastDialog = true },
                        onReconnect = { castScope.launch { castController.reconnectCurrent(rootContext, isAuto = false) } },
                        onDisconnect = {
                            lastCastEntryId = null
                            castScope.launch {
                                castController.disconnect(rootContext)
                                onAction(AppAction.Play(playing))
                            }
                        },
                        onBack = { fullscreen = false },
                        onPollPosition = { castController.pollPosition() },
                        onDetachKeepPlaying = {
                            lastCastEntryId = null
                            fullscreen = false
                            castScope.launch {
                                if (castController.detachKeepPlaying(rootContext)) {
                                    onAction(AppAction.StopPlayback)
                                    snackbar.showSnackbar("Celular liberado! A TV continua reproduzindo sozinha.")
                                }
                            }
                        },
                        onPrevious = onPrevItem,
                        onNext = onNextItem,
                        onSelectVariant = { variant ->
                            lastCastEntryId = variant.id
                            castScope.launch {
                                castController.switchVariant(rootContext, variant)
                            }
                        },
                        onSelectAudioTrack = { trackId ->
                            castScope.launch { castController.selectAudioTrack(trackId) }
                        },
                        onSelectSubtitleTrack = { trackId ->
                            castScope.launch { castController.selectSubtitleTrack(trackId) }
                        },
                        onRetryInBridgeMode = {
                            castScope.launch { castController.retryLastInBridgeMode(rootContext) }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        } else {
            val activeDownloadsCount = remember(state.downloads) {
                state.downloads.count {
                    it.status == play.ott.nativeapp.download.OfflineDownloadStatus.DOWNLOADING ||
                        it.status == play.ott.nativeapp.download.OfflineDownloadStatus.QUEUED
                }
            }
            Box(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize()) {
                    EveryCineFloatingTopBar(
                        page = page,
                        search = search,
                        searchOpened = searchOpened,
                        onSelectCatalogTab = { target ->
                            pageName = target.name
                            search = ""
                            searchOpened = false
                            when (target) {
                                EveryCinePage.MOVIES -> selectedMoviesCategory = ""
                                EveryCinePage.SERIES -> selectedSeriesCategory = ""
                                EveryCinePage.LIVE -> selectedLiveCategory = ""
                                else -> Unit
                            }
                        },
                        onSearchToggle = {
                            searchOpened = !searchOpened
                            if (!searchOpened) {
                                search = ""
                                onAction(AppAction.SearchCatalog(""))
                            }
                        },
                        onSearchChange = { search = it },
                        onOpenCast = { showCastDialog = true },
                        onRefreshCatalog = { onAction(AppAction.Refresh) },
                        onOpenSettings = { showSettings = true },
                    )
                    val showingSearch = searchOpened && search.isNotBlank()
                    if (showingSearch) {
                        EveryCineGlobalSearchResults(
                            search = search,
                            state = state,
                            onAction = onAction,
                            onFullscreen = { fullscreen = true },
                            onSelectEntry = { entry ->
                                when (entry.kind) {
                                    MediaKind.LIVE -> onAction(AppAction.OpenEpg(entry))
                                    MediaKind.MOVIE -> onAction(AppAction.OpenMovie(entry))
                                    MediaKind.SERIES -> onAction(AppAction.OpenSeries(entry))
                                    else -> onAction(AppAction.Play(entry))
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        HorizontalPager(
                            state = pagePager,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("everycine-main-pager"),
                        ) { pageIndex ->
                            val pane = EveryCinePage.entries[pageIndex]
                            savedPages.SaveableStateProvider(pane.name) {
                                when (pane) {
                                    EveryCinePage.HOME -> EveryCineHome(
                                        state = state,
                                        recent = recent,
                                        onAction = onAction,
                                        search = "",
                                        isActivePage = page == EveryCinePage.HOME,
                                        onBrowse = ::browse,
                                        onOpenProfile = { pageName = EveryCinePage.PROFILE.name },
                                    )
                                    EveryCinePage.LIVE -> EveryCineLiveShowcase(
                                        state = state,
                                        recent = recent,
                                        onAction = onAction,
                                        search = "",
                                        selectedCategory = selectedLiveCategory,
                                        isActivePage = page == EveryCinePage.LIVE,
                                        onSelectCategory = { browse(MediaKind.LIVE, it) },
                                    )
                                    EveryCinePage.MOVIES -> EveryCineMediaShowcase(
                                        kind = MediaKind.MOVIE,
                                        state = state,
                                        recent = recent,
                                        onAction = onAction,
                                        search = "",
                                        selectedCategory = selectedMoviesCategory,
                                        showcaseDepth = moviesShowcaseDepth,
                                        isActivePage = page == EveryCinePage.MOVIES,
                                        onSelectCategory = { browse(MediaKind.MOVIE, it) },
                                        onLoadMoreCategories = { moviesShowcaseDepth += 4 },
                                        onOpenProfile = { pageName = EveryCinePage.PROFILE.name },
                                    )
                                    EveryCinePage.SERIES -> EveryCineMediaShowcase(
                                        kind = MediaKind.SERIES,
                                        state = state,
                                        recent = recent,
                                        onAction = onAction,
                                        search = "",
                                        selectedCategory = selectedSeriesCategory,
                                        showcaseDepth = seriesShowcaseDepth,
                                        isActivePage = page == EveryCinePage.SERIES,
                                        onSelectCategory = { browse(MediaKind.SERIES, it) },
                                        onLoadMoreCategories = { seriesShowcaseDepth += 4 },
                                        onOpenProfile = { pageName = EveryCinePage.PROFILE.name },
                                    )
                                    EveryCinePage.SPORTS -> EveryCineSportsScreen(
                                        state = state,
                                        sportsViewModel = sportsViewModel,
                                        isActivePage = page == EveryCinePage.SPORTS,
                                        onAction = onAction,
                                        onPlayChannel = { onAction(AppAction.Play(it)) },
                                    )
                                    EveryCinePage.FAVORITES -> EveryCineFavoritesScreen(
                                        state = state,
                                        onAction = onAction,
                                    )
                                    EveryCinePage.DOWNLOADS -> EveryCineDownloadsScreen(
                                        downloads = state.downloads,
                                        onPlayOffline = { onAction(AppAction.PlayOffline(it)) },
                                        onCancelDownload = { onAction(AppAction.CancelDownload(it)) },
                                        onDeleteDownload = { onAction(AppAction.DeleteDownload(it)) },
                                        onRetryDownload = { onAction(AppAction.RetryDownload(it)) },
                                    )
                                    EveryCinePage.PROFILE -> EveryCineProfile(
                                        state, recent, onAction,
                                        onSettings = { showSettings = true },
                                        onBrowse = ::browse,
                                    )
                                }
                            }
                        }
                    }
                    castState.connectedDevice?.let { tv ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 84.dp)
                                .background(Color(0xFF0C1A2B))
                                .border(1.dp, cinemaAccent.copy(alpha = 0.55f))
                                .clickable {
                                    if (state.playingEntry != null) fullscreen = true else showCastDialog = true
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(if (castState.castingDirectMode) "☁️" else "📡", fontSize = 15.sp)
                            Column(Modifier.weight(1f)) {
                                Text(
                                    if (castState.castingDirectMode) {
                                        "Direto em ${tv.friendlyName} (celular liberável)"
                                    } else {
                                        "Transmitindo para ${tv.friendlyName}"
                                    },
                                    color = if (castState.castingDirectMode) Color(0xFF2FE68E) else cinemaAccent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (castState.castingTitle.isNotBlank()) {
                                    Text(
                                        castState.castingTitle,
                                        color = cinemaWhite,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (castState.castingDirectMode) {
                                Box(
                                    Modifier
                                        .background(Color(0xFF143127), RoundedCornerShape(10.dp))
                                        .clickable {
                                            lastCastEntryId = null
                                            castScope.launch {
                                                if (castController.detachKeepPlaying(rootContext)) {
                                                    onAction(AppAction.StopPlayback)
                                                    snackbar.showSnackbar("Celular liberado! A TV continua reproduzindo sozinha.")
                                                }
                                            }
                                        }
                                        .padding(horizontal = 9.dp, vertical = 6.dp),
                                ) {
                                    Text("Soltar", color = Color(0xFF2FE68E), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Box(
                                Modifier
                                    .background(Color(0xFF17273D), RoundedCornerShape(10.dp))
                                    .clickable { castScope.launch { castController.togglePlayPause(rootContext) } }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text(if (castState.isPlayingOnTv) "⏸" else "▶", color = cinemaWhite, fontSize = 13.sp)
                            }
                            Box(
                                Modifier
                                    .background(Color(0xFF2B1722), RoundedCornerShape(10.dp))
                                    .clickable {
                                        lastCastEntryId = null
                                        castScope.launch {
                                            castController.disconnect(rootContext)
                                            controller?.play()
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text("✕", color = Color(0xFFFF8A9B), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                EveryCineFloatingBottomBar(
                    page = page,
                    activeDownloadsCount = activeDownloadsCount,
                    onSelect = { destination ->
                        pageName = destination.name
                        search = ""
                        searchOpened = false
                        when (destination) {
                            EveryCinePage.MOVIES -> selectedMoviesCategory = ""
                            EveryCinePage.SERIES -> selectedSeriesCategory = ""
                            EveryCinePage.LIVE -> selectedLiveCategory = ""
                            else -> Unit
                        }
                    },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
                if (hasSportsDetailOpen) {
                    EveryCineSportsDetailOverlay(
                        sportsViewModel = sportsViewModel,
                        rootContext = rootContext,
                        onAction = onAction,
                    )
                }
            }
        }
        SnackbarHost(
            snackbar,
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 64.dp),
        )
    }

    if (showCastDialog) {
        val currentPlaying = state.playingEntry
        UniversalCastDialog(
            castState = castState,
            mediaTitle = currentPlaying?.name.orEmpty(),
            onRescan = { castScope.launch { castController.scanDevices(rootContext) } },
            onSelectDevice = { device ->
                if (currentPlaying != null) {
                    val streamUrl = resolveCurrentStreamUrl(currentPlaying, controller)
                    val posMs = if (currentPlaying.kind == MediaKind.LIVE) 0L else (controller?.currentPosition ?: 0L)
                    val variants = buildCastVariantsForEntry(currentPlaying, state.entries)
                    val nextEpTitle = if (currentPlaying.kind != MediaKind.LIVE && state.episodes.isNotEmpty()) {
                        val idx = state.episodes.indexOfFirst { it.id == currentPlaying.id }
                        if (idx in 0 until state.episodes.lastIndex) state.episodes[idx + 1].name else null
                    } else null
                    lastCastEntryId = currentPlaying.id
                    // Stop local ExoPlayer completely so it releases the upstream IPTV connection & Wi-Fi radio
                    controller?.stop()
                    castScope.launch {
                        val ok = castController.castMedia(
                            context = rootContext,
                            device = device,
                            rawUrl = streamUrl,
                            title = currentPlaying.name,
                            isLive = currentPlaying.kind == MediaKind.LIVE,
                            startPositionMs = posMs,
                            mediaId = currentPlaying.id,
                            variants = variants,
                            activeVariantId = currentPlaying.id,
                            nextEpisodeTitle = nextEpTitle,
                        )
                        if (ok) {
                            showCastDialog = false
                            fullscreen = true
                        } else {
                            // Restore local playback cleanly if TV rejected the connection
                            onAction(AppAction.Play(currentPlaying))
                        }
                    }
                }
            },
            onDisconnect = {
                lastCastEntryId = null
                castScope.launch {
                    castController.disconnect(rootContext)
                    if (currentPlaying != null) onAction(AppAction.Play(currentPlaying))
                }
            },
            onDetachKeepPlaying = {
                lastCastEntryId = null
                showCastDialog = false
                fullscreen = false
                castScope.launch {
                    if (castController.detachKeepPlaying(rootContext)) {
                        onAction(AppAction.StopPlayback)
                        snackbar.showSnackbar("Celular liberado! A TV continua reproduzindo sozinha.")
                    }
                }
            },
            onExternalCastApp = {
                if (currentPlaying != null) {
                    val streamUrl = resolveCurrentStreamUrl(currentPlaying, controller)
                    showCastDialog = false
                    UniversalCastController.openExternalCastApp(
                        rootContext,
                        streamUrl,
                        currentPlaying.name,
                        currentPlaying.kind == MediaKind.LIVE,
                    )
                }
            },
            onDismiss = {
                castController.clearError()
                showCastDialog = false
            },
            onRetryInBridgeMode = {
                castScope.launch {
                    val ok = castController.retryLastInBridgeMode(rootContext)
                    if (ok) {
                        showCastDialog = false
                        fullscreen = true
                    }
                }
            },
        )
    }
    state.epgEntry?.let { epgChannel ->
        EveryCineChannelDetailDialog(
            entry = epgChannel,
            programmes = state.programmes,
            loading = state.epgLoading,
            favorite = epgChannel.id in state.favoriteIds,
            onAction = onAction,
        )
    }
    state.movieEntry?.let {
        EveryCineMovieDetail(
            entry = it,
            loading = state.isBusy,
            favorite = it.id in state.favoriteIds,
            download = state.downloads.firstOrNull { d -> d.id == it.id },
            onAction = onAction,
        )
    }
    state.seriesEntry?.let {
        SeriesDialog(
            entry = it,
            episodes = state.episodes,
            loading = state.isBusy,
            onAction = onAction,
            downloads = state.downloads,
            favorite = it.id in state.favoriteIds,
        )
    }
    state.error?.let { CustomerErrorDialog(it) { onAction(AppAction.DismissError) } }
    if (showGuide) {
        NeonGuidePicker(state.entries, {
            showGuide = false
            onAction(AppAction.OpenEpg(it))
        }, { showGuide = false })
    }
    if (showSettings) SettingsDialog(
        state, onAction, customerMode = true,
        onGuide = { showGuide = true; showSettings = false },
        onFavorites = { pageName = EveryCinePage.PROFILE.name; showSettings = false },
        onSources = { showSource = true; showSettings = false },
        onPrivacy = { showPrivacy = true },
        onForYou = { showForYou = true; showSettings = false },
        onDismiss = { showSettings = false },
    )
    if (showPrivacy) PrivacyPolicyDialog { showPrivacy = false }
    if (showForYou) ForYouDialog(
        state.forYouProfile,
        onSave = { topics, subs, dislikes, consent ->
            onAction(AppAction.SaveForYou(topics, subs, dislikes, consent)); showForYou = false
        },
        onSkip = { onAction(AppAction.SkipForYou); showForYou = false },
    )
    if (showSource) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showSource = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        ) {
            CustomerLoginScreen(
                state.sources.firstOrNull { it.kind == play.ott.nativeapp.core.SourceKind.XTREAM },
                state.isBusy, { onAction(AppAction.SaveSource(it)); showSource = false },
                { showSource = false },
            )
        }
    }
}

@Composable
private fun EveryCineHeader(
    search: String,
    searchOpened: Boolean,
    onSearchToggle: () -> Unit,
    onSearchChange: (String) -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(cinemaBlack)
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NeonEmblem(Modifier.size(38.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                "STARLINK",
                color = cinemaWhite,
                fontWeight = FontWeight.Black,
                fontSize = 20.sp,
                modifier = Modifier.weight(1f),
                letterSpacing = 1.sp
            )
            Text(
                if (searchOpened) "✕" else "⌕",
                color = cinemaWhite,
                fontSize = 26.sp,
                modifier = Modifier
                    .size(40.dp)
                    .tvClickable(onClick = onSearchToggle)
                    .testTag("everycine-search-entry")
                    .padding(4.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
        if (searchOpened) {
            OutlinedTextField(
                value = search,
                onValueChange = onSearchChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .testTag("everycine-search"),
                placeholder = { Text("Pesquisar canais, filmes e séries no catálogo...", fontSize = 13.sp) },
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = cinemaAccent,
                    unfocusedBorderColor = Color(0xFF2C2C35),
                    focusedContainerColor = Color(0xFF141418),
                    unfocusedContainerColor = Color(0xFF141418),
                    focusedTextColor = cinemaWhite,
                    unfocusedTextColor = cinemaWhite,
                ),
                trailingIcon = {
                    if (search.isNotBlank()) {
                        Text(
                            "✕",
                            color = cinemaGrey,
                            modifier = Modifier
                                .clickable { onSearchChange("") }
                                .padding(8.dp)
                        )
                    }
                }
            )
        }
    }
}

@Composable
private fun EveryCineBottomNavigation(
    page: EveryCinePage,
    onSelect: (EveryCinePage) -> Unit,
    modifier: Modifier = Modifier,
) {
    val items = listOf(
        Triple(EveryCinePage.HOME, "Início", "⌂"),
        Triple(EveryCinePage.LIVE, "Ao vivo", "▣"),
        Triple(EveryCinePage.MOVIES, "Filmes", "▶"),
        Triple(EveryCinePage.SERIES, "Séries", "▤"),
        Triple(EveryCinePage.PROFILE, "Perfil", "◉"),
    )
    Surface(
        color = Color(0xFF111115),
        modifier = modifier.fillMaxWidth().testTag("everycine-bottom-navigation"),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(56.dp),
        ) {
            items.forEach { (destination, label, symbol) ->
                val selected = page == destination
                Column(
                    Modifier.weight(1f).fillMaxHeight().clickable { onSelect(destination) }
                        .testTag("everycine-tab-" + destination.name),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(symbol, fontSize = 21.sp, color = if (selected) cinemaAccent else cinemaGrey)
                    Text(
                        label,
                        fontSize = 11.sp,
                        color = if (selected) cinemaAccent else cinemaGrey,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun EveryCineHome(
    state: AppUiState,
    recent: List<play.ott.nativeapp.data.RecentPlayback>,
    onAction: (AppAction) -> Unit,
    search: String,
    isActivePage: Boolean,
    onBrowse: (MediaKind, String) -> Unit,
    onOpenProfile: () -> Unit,
) {
    val watchedIds = remember(recent) { recent.map { it.entry.id }.toSet() }
    val computedHome by produceState(
        initialValue = Pair(emptyList<MediaEntry>(), emptyList<EveryCineSection>()),
        isActivePage, state.entries, recent, state.favoriteIds, search, watchedIds,
    ) {
        if (!isActivePage && value.second.isNotEmpty()) return@produceState
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val movies = ArrayList<MediaEntry>()
            val series = ArrayList<MediaEntry>()
            val live = ArrayList<MediaEntry>()
            val vodByCategory = LinkedHashMap<String, MutableList<MediaEntry>>()

            for (entry in state.entries) {
                if (search.isNotBlank() && !entry.name.contains(search, ignoreCase = true)) continue
                when (entry.kind) {
                    MediaKind.MOVIE -> {
                        movies.add(entry)
                        val g = entry.group.trim()
                        if (g.isNotEmpty()) vodByCategory.getOrPut(g) { ArrayList() }.add(entry)
                    }
                    MediaKind.SERIES -> {
                        series.add(entry)
                        val g = entry.group.trim()
                        if (g.isNotEmpty()) vodByCategory.getOrPut(g) { ArrayList() }.add(entry)
                    }
                    MediaKind.LIVE -> {
                        if (!SportsMatcher.isSportsChannel(entry)) live.add(entry)
                    }
                    else -> Unit
                }
            }

            val favs = state.favoriteIds
            val topPool = LinkedHashMap<Pair<String, String>, MediaEntry>(256)
            fun addAllUnique(items: List<MediaEntry>) {
                for (item in items) {
                    topPool.putIfAbsent(item.sourceId to item.id, item)
                }
            }

            addAllUnique(EveryCineCatalogRanking.rankTopEntries(movies, MediaKind.MOVIE, 20, watchedIds, favs))
            addAllUnique(EveryCineCatalogRanking.rankTopEntries(series, MediaKind.SERIES, 20, watchedIds, favs))
            addAllUnique(EveryCineCatalogRanking.rankTopEntries(live, MediaKind.LIVE, 20, watchedIds, favs))
            if (favs.isNotEmpty()) {
                val favMovies = movies.filter { it.id in favs }
                val favSeries = series.filter { it.id in favs }
                addAllUnique(EveryCineCatalogRanking.rankTopEntries(favMovies, MediaKind.MOVIE, 20, watchedIds, favs))
                addAllUnique(EveryCineCatalogRanking.rankTopEntries(favSeries, MediaKind.SERIES, 20, watchedIds, favs))
            }

            var catCount = 0
            for (catList in vodByCategory.values) {
                if (catCount >= 8) break
                val catKind = catList.firstOrNull()?.kind ?: continue
                addAllUnique(EveryCineCatalogRanking.rankTopEntries(catList, catKind, 20, watchedIds, favs))
                catCount++
            }

            val compactRanked = topPool.values.toList()
            val computedBanners = everyCineBannerEntries(compactRanked, recent)
            val computedSections = everyCineSections(compactRanked, recent, favs)
            computedBanners to computedSections
        }
    }
    val banners = computedHome.first
    val sections = computedHome.second
    // On cold start with remote Xtream categories, seed Home with the top-ranked movie categories
    // so Home shows popular/recent banners and poster rails rather than A–Z groups.
    LaunchedEffect(isActivePage, state.selectedSourceId, state.xtreamGroups) {
        if (isActivePage && state.xtreamGroups.isNotEmpty() &&
            state.entries.none { it.kind == MediaKind.MOVIE || it.kind == MediaKind.SERIES }
        ) {
            val rankedMovieGroups = EveryCineCatalogRanking.rankXtreamGroups(
                groups = state.xtreamGroups.filter { it.kind == MediaKind.MOVIE && it.name.isNotBlank() },
                kind = MediaKind.MOVIE,
            )
            val seedIds = everyCineShowcaseGroupIdsToLoad(
                remoteGroups = rankedMovieGroups,
                loadedEntries = state.entries,
                kind = MediaKind.MOVIE,
                desiredCategoryCount = 2,
            )
            if (seedIds.isNotEmpty()) onAction(AppAction.OpenXtreamGroups(MediaKind.MOVIE, seedIds))
        }
    }
    LazyColumn(
        Modifier.fillMaxSize().testTag("everycine-home"),
        contentPadding = PaddingValues(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "banner") {
            EveryCineFeatureBanner(
                entries = banners,
                eyebrow = "STARLINK  •  PARA VOCÊ",
                emptyHeadline = "Seus filmes e séries em um só lugar",
                loading = state.isBusy && banners.isEmpty(),
                loadingLabel = "Carregando catálogo...",
                autoScrollEnabled = isActivePage,
                onClick = { selected ->
                    if (selected != null) openContent(selected, onAction)
                    else onBrowse(MediaKind.MOVIE, "")
                },
            )
        }
        if (state.isBusy) item(key = "loading-bar") { LinearProgressIndicator(Modifier.fillMaxWidth(), color = Color(0xFF33D4FF)) }
        items(sections.size, key = { "rail-$it-" + sections[it].title }, contentType = { "rail" }) { sectionIndex ->
            val section = sections[sectionIndex]
            Column(Modifier.fillMaxWidth().testTag("everycine-section-" + section.title)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(section.title, Modifier.weight(1f), color = cinemaWhite,
                        fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.2).sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                    Text("Ver tudo", color = Color(0xFF33D4FF), fontSize = 15.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable {
                            when (section.title) {
                                "Continuar assistindo", "Minha lista" -> onOpenProfile()
                                "Filmes" -> onBrowse(MediaKind.MOVIE, "")
                                "Séries" -> onBrowse(MediaKind.SERIES, "")
                                "TV ao vivo" -> onBrowse(MediaKind.LIVE, "")
                                else -> {
                                    val first = section.entries.first()
                                    onBrowse(first.kind, if (section.title == first.group.trim()) first.group else "")
                                }
                            }
                        }.padding(6.dp))
                }
                Spacer(Modifier.height(14.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(section.entries, key = { it.sourceId + ":" + it.id }, contentType = { "poster" }) { entry ->
                        EveryCinePoster(
                            entry,
                            onClick = { openContent(entry, onAction) },
                            onRequestPoster = { onAction(AppAction.ResolvePoster(it)) },
                        )
                    }
                }
            }
        }
        if (sections.isEmpty() && !state.isBusy) item {
            Text("Escolha uma categoria acima para carregar o catálogo STARLINK.",
                color = cinemaGrey, modifier = Modifier.padding(20.dp))
        }
    }
}

private val posterFallbackBrushes = listOf(
    Brush.linearGradient(listOf(Color(0xFF14283D), Color(0xFF0A111C))),
    Brush.linearGradient(listOf(Color(0xFF2B1B38), Color(0xFF0E0B16))),
    Brush.linearGradient(listOf(Color(0xFF193236), Color(0xFF0B1417))),
    Brush.linearGradient(listOf(Color(0xFF332024), Color(0xFF120C0E))),
    Brush.linearGradient(listOf(Color(0xFF1D2942), Color(0xFF0B101B))),
    Brush.linearGradient(listOf(Color(0xFF2A2618), Color(0xFF100E0A))),
)

private val bannerPlaceholderGlow = Brush.radialGradient(
    listOf(cinemaAccent.copy(alpha = 0.14f), Color.Transparent),
)

private val bannerLiveGradient = Brush.verticalGradient(
    0f to Color(0xFF1A2438),
    0.55f to Color(0xFF23304A),
    1f to cinemaBlack,
)

private val bannerLiveRadialGlow = Brush.radialGradient(
    colors = listOf(
        Color(0xFF8A9BB8).copy(alpha = 0.62f),
        Color(0xFF475875).copy(alpha = 0.30f),
        Color.Transparent,
    ),
    radius = 520f,
)

private val bannerScrimLive = Brush.verticalGradient(
    0f to Color.Black.copy(alpha = .08f),
    .48f to Color.Black.copy(alpha = .03f),
    .78f to cinemaBlack.copy(alpha = .72f),
    1f to cinemaBlack,
)

private val bannerScrimVod = Brush.verticalGradient(
    0f to Color.Black.copy(alpha = .15f),
    .48f to Color.Black.copy(alpha = .03f),
    .78f to cinemaBlack.copy(alpha = .55f),
    1f to cinemaBlack,
)

private val posterCardShape = RoundedCornerShape(16.dp)
private val searchThumbShape = RoundedCornerShape(8.dp)
private val searchBadgeShape = RoundedCornerShape(12.dp)

internal fun extractArtworkInitials(title: String, kind: MediaKind): String {
    var first = '\u0000'
    var second = '\u0000'
    var inWord = false
    for (i in 0 until title.length) {
        val c = title[i]
        if (c.isWhitespace()) {
            inWord = false
        } else if (!inWord) {
            inWord = true
            if (first == '\u0000') {
                first = c.uppercaseChar()
            } else {
                second = c.uppercaseChar()
                break
            }
        }
    }
    return when {
        first != '\u0000' && second != '\u0000' -> charArrayOf(first, second).concatToString()
        first != '\u0000' -> first.toString()
        kind == MediaKind.LIVE -> "TV"
        kind == MediaKind.SERIES -> "SR"
        else -> "FL"
    }
}

@Composable
internal fun EveryCineArtwork(
    rawUrl: String,
    title: String,
    kind: MediaKind,
    contentScale: ContentScale,
    modifier: Modifier = Modifier,
    isBanner: Boolean = false,
    compactPlaceholder: Boolean = false,
    imagePadding: PaddingValues = PaddingValues(0.dp),
    targetWidthPx: Int = 0,
    targetHeightPx: Int = 0,
    onLoadFailed: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val primaryUrl = remember(rawUrl) { ArtworkUrls.normalizeUrl(rawUrl) }
    var activeUrl by remember(primaryUrl) { mutableStateOf(primaryUrl) }
    var triedHttpsFallback by remember(primaryUrl) { mutableStateOf(false) }
    var failed by remember(primaryUrl) { mutableStateOf(primaryUrl.isBlank()) }

    LaunchedEffect(primaryUrl, onLoadFailed) {
        if (primaryUrl.isBlank()) {
            onLoadFailed?.invoke()
        }
    }

    val fallbackBrush = remember(title, kind) {
        if (kind == MediaKind.LIVE) null
        else posterFallbackBrushes[Math.floorMod(title.hashCode(), posterFallbackBrushes.size)]
    }

    val boxBackgroundModifier = if (fallbackBrush != null) {
        Modifier.background(fallbackBrush)
    } else {
        Modifier
    }

    val imageRequest = remember(context, activeUrl, targetWidthPx, targetHeightPx) {
        if (activeUrl.isBlank()) null
        else ImageRequest.Builder(context)
            .data(activeUrl)
            .crossfade(false)
            .precision(Precision.INEXACT)
            .apply {
                if (targetWidthPx > 0 && targetHeightPx > 0) {
                    size(targetWidthPx, targetHeightPx)
                }
            }
            .build()
    }

    Box(modifier.then(boxBackgroundModifier), contentAlignment = Alignment.Center) {
        if (failed || activeUrl.isBlank()) {
            if (isBanner) {
                Box(Modifier.fillMaxSize().background(bannerPlaceholderGlow))
            } else {
                val initials = remember(title, kind) { extractArtworkInitials(title, kind) }
                if (compactPlaceholder) {
                    Text(
                        initials,
                        color = if (kind == MediaKind.LIVE) Color(0xFFA5B4FC) else cinemaAccent.copy(alpha = 0.85f),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            initials,
                            color = cinemaAccent.copy(alpha = 0.85f),
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Black,
                        )
                        if (title.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                title,
                                color = cinemaWhite.copy(alpha = 0.82f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                lineHeight = 14.sp,
                            )
                        }
                    }
                }
            }
        }
        if (imageRequest != null) {
            AsyncImage(
                model = imageRequest,
                contentDescription = if (isBanner) null else title,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize().padding(imagePadding),
                onError = {
                    val upgrade = if (!triedHttpsFallback) ArtworkUrls.httpsUpgradeCandidate(activeUrl) else null
                    if (upgrade != null && upgrade != activeUrl) {
                        triedHttpsFallback = true
                        activeUrl = upgrade
                    } else {
                        failed = true
                        onLoadFailed?.invoke()
                    }
                },
            )
        }
    }
}

@Composable
internal fun EveryCineFeatureBanner(
    entries: List<MediaEntry>,
    onClick: (MediaEntry?) -> Unit,
    eyebrow: String = "STARLINK  •  PARA VOCÊ",
    emptyHeadline: String = "Seus filmes e séries em um só lugar",
    loading: Boolean = false,
    loadingLabel: String = "Carregando catálogo...",
    autoScrollEnabled: Boolean = true,
) {
    val screenHeight = LocalConfiguration.current.screenHeightDp
    val heroHeight = if (screenHeight < 420) 190.dp else 420.dp
    val pager = rememberPagerState(pageCount = { maxOf(1, entries.size) })
    LaunchedEffect(entries.size, autoScrollEnabled) {
        if (autoScrollEnabled && entries.size > 1) {
            while (true) {
                delay(10_000L)
                if (!pager.isScrollInProgress) {
                    val next = (pager.currentPage + 1) % entries.size
                    pager.animateScrollToPage(
                        page = next,
                        animationSpec = androidx.compose.animation.core.tween(durationMillis = 700),
                    )
                }
            }
        }
    }
    Box(Modifier.fillMaxWidth().height(heroHeight).testTag("everycine-feature-banner")) {
        HorizontalPager(
            state = pager, modifier = Modifier.fillMaxSize().testTag("everycine-feature-pager"),
        ) { index ->
            val entry = entries.getOrNull(index)
            val isLiveBanner = entry?.kind == MediaKind.LIVE
            val bannerBgModifier = if (isLiveBanner) {
                Modifier.background(bannerLiveGradient)
            } else {
                Modifier.background(cinemaPanel)
            }
            Box(Modifier.fillMaxSize().then(bannerBgModifier).clickable { onClick(entry) }) {
                if (isLiveBanner) {
                    Box(Modifier.fillMaxSize().background(bannerLiveRadialGlow))
                }
                EveryCineArtwork(
                    rawUrl = entry?.logo.orEmpty(),
                    title = entry?.name ?: emptyHeadline,
                    kind = entry?.kind ?: MediaKind.MOVIE,
                    contentScale = if (isLiveBanner) ContentScale.Fit else ContentScale.Crop,
                    modifier = if (isLiveBanner) {
                        Modifier.fillMaxSize().padding(start = 48.dp, end = 48.dp, top = 88.dp, bottom = 112.dp)
                    } else {
                        Modifier.fillMaxSize()
                    },
                    isBanner = true,
                    targetWidthPx = 720,
                    targetHeightPx = 540,
                )
                Box(Modifier.fillMaxSize().background(if (isLiveBanner) bannerScrimLive else bannerScrimVod))
                if (loading && entry == null) {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(
                            color = cinemaAccent,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(34.dp),
                        )
                        Text(loadingLabel, color = cinemaGrey, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
                Column(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 30.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(eyebrow, fontSize = 11.sp, color = cinemaWhite,
                        letterSpacing = 1.6.sp)
                    Text(entry?.name ?: emptyHeadline,
                        fontSize = 27.sp, fontWeight = FontWeight.Black, color = cinemaWhite,
                        maxLines = 2, lineHeight = 30.sp, overflow = TextOverflow.Ellipsis)
                    Text(
                        when {
                            entry != null -> "Ver detalhes  ▶"
                            loading -> loadingLabel
                            else -> "Explorar catálogo  ›"
                        },
                        color = cinemaWhite,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                    )
                }
            }
        }
        if (entries.size > 1) Row(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 13.dp)
                .testTag("everycine-banner-indicator"),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            entries.indices.forEach { i ->
                Box(Modifier.width(if (pager.currentPage == i) 30.dp else 20.dp)
                    .height(6.dp).background(
                        if (pager.currentPage == i) Color.White else Color.White.copy(alpha = .5f),
                        RoundedCornerShape(4.dp),
                    ))
            }
        }
    }
}

@Composable
private fun EveryCinePoster(
    entry: MediaEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    fillWidth: Boolean = false,
    onRequestPoster: ((MediaEntry) -> Unit)? = null,
) {
    val sizeModifier = if (fillWidth) modifier.fillMaxWidth() else modifier.width(162.dp)
    Surface(
        color = Color(0xFF12192A),
        shape = posterCardShape,
        modifier = sizeModifier
            .border(1.dp, Color(0xFF232E45), posterCardShape)
            .tvClickable(onClick = onClick)
            .testTag("everycine-poster-" + entry.id),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .background(Color(0xFF141B2B)),
            ) {
                EveryCineArtwork(
                    rawUrl = entry.logo,
                    title = entry.name,
                    kind = entry.kind,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    targetWidthPx = 280,
                    targetHeightPx = 420,
                    onLoadFailed = if (onRequestPoster != null && (entry.kind == MediaKind.MOVIE || entry.kind == MediaKind.SERIES)) {
                        { onRequestPoster(entry) }
                    } else null,
                )
                if (entry.kind == MediaKind.SERIES) Text(
                    "SERIES", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.4.sp,
                    modifier = Modifier.align(Alignment.TopEnd)
                        .padding(8.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(Color(0xFF184A70).copy(alpha = 0.94f))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            Text(
                entry.name,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                color = Color(0xFFF6F8FC),
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.1).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun EveryCineCategoryChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        color = if (selected) cinemaWhite else Color(0xFF202024),
        shape = RoundedCornerShape(30.dp),
        modifier = Modifier.tvClickable(onClick = onClick),
    ) {
        Text(label, color = if (selected) cinemaBlack else cinemaWhite,
            fontSize = 13.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp))
    }
}

private data class SearchResultBuckets(
    val all: List<MediaEntry> = emptyList(),
    val live: List<MediaEntry> = emptyList(),
    val movies: List<MediaEntry> = emptyList(),
    val series: List<MediaEntry> = emptyList(),
)

@Composable
private fun EveryCineGlobalSearchResults(
    search: String,
    state: AppUiState,
    onAction: (AppAction) -> Unit,
    onFullscreen: () -> Unit,
    onSelectEntry: (MediaEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    val query = search.trim()

    // Execute full-catalog search across ALL live channels, movies, and series via ViewModel/CoreAPI
    LaunchedEffect(query) {
        onAction(AppAction.SearchCatalog(query))
    }

    val buckets by produceState(
        initialValue = SearchResultBuckets(),
        state.searchResults, state.searchQuery, query,
    ) {
        if (query.length < 2) {
            value = SearchResultBuckets()
            return@produceState
        }
        val matchesActiveQuery = state.searchQuery.equals(query, ignoreCase = true)
        if (!matchesActiveQuery) return@produceState
        val sourceList = state.searchResults
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val live = ArrayList<MediaEntry>()
            val movies = ArrayList<MediaEntry>()
            val series = ArrayList<MediaEntry>()
            for (item in sourceList) {
                when (item.kind) {
                    MediaKind.LIVE -> live.add(item)
                    MediaKind.MOVIE -> movies.add(item)
                    MediaKind.SERIES -> series.add(item)
                    else -> Unit
                }
            }
            SearchResultBuckets(all = sourceList, live = live, movies = movies, series = series)
        }
    }

    var selectedFilter by rememberSaveable { mutableStateOf("Todos") }
    LaunchedEffect(query) { selectedFilter = "Todos" }

    val displayedMatches = when (selectedFilter) {
        "Canais" -> buckets.live
        "Filmes" -> buckets.movies
        "Séries" -> buckets.series
        else -> buckets.all
    }
    val playingId = state.playingEntry?.id
    val favoriteIds = state.favoriteIds

    Column(modifier.fillMaxSize().background(cinemaBlack)) {
        if (state.searchBusy && displayedMatches.isEmpty()) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        // Quick filter pills
        LazyRow(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "all", contentType = "chip") {
                EveryCineCategoryChip("Todos (${buckets.all.size})", selectedFilter == "Todos") {
                    selectedFilter = "Todos"
                }
            }
            if (buckets.live.isNotEmpty()) item(key = "live", contentType = "chip") {
                EveryCineCategoryChip("Canais (${buckets.live.size})", selectedFilter == "Canais") {
                    selectedFilter = "Canais"
                }
            }
            if (buckets.movies.isNotEmpty()) item(key = "movies", contentType = "chip") {
                EveryCineCategoryChip("Filmes (${buckets.movies.size})", selectedFilter == "Filmes") {
                    selectedFilter = "Filmes"
                }
            }
            if (buckets.series.isNotEmpty()) item(key = "series", contentType = "chip") {
                EveryCineCategoryChip("Séries (${buckets.series.size})", selectedFilter == "Séries") {
                    selectedFilter = "Séries"
                }
            }
        }

        if (displayedMatches.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    when {
                        query.length < 2 -> "Digite pelo menos 2 letras para buscar em todo o catálogo."
                        state.searchBusy || !state.searchQuery.equals(query, ignoreCase = true) ->
                            "Buscando \"$search\" em canais, filmes e séries..."
                        else -> "Nenhum resultado para \"$search\" no catálogo."
                    },
                    color = cinemaGrey,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(24.dp)
                )
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 112.dp, top = 4.dp),
            ) {
                items(
                    items = displayedMatches,
                    key = { it.sourceId + ":" + it.id },
                    contentType = { it.kind },
                ) { item ->
                    SearchResultRow(
                        item = item,
                        isPlaying = playingId == item.id,
                        isFav = item.id in favoriteIds,
                        onSelectEntry = onSelectEntry,
                        onAction = onAction,
                        onFullscreen = onFullscreen,
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchResultRow(
    item: MediaEntry,
    isPlaying: Boolean,
    isFav: Boolean,
    onSelectEntry: (MediaEntry) -> Unit,
    onAction: (AppAction) -> Unit,
    onFullscreen: () -> Unit,
) {
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { onSelectEntry(item) }
                .background(if (isPlaying) Color(0xFF0C242E) else Color.Transparent)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            EveryCineArtwork(
                rawUrl = item.logo,
                title = item.name,
                kind = item.kind,
                contentScale = if (item.kind == MediaKind.LIVE) ContentScale.Fit else ContentScale.Crop,
                modifier = Modifier
                    .size(if (item.kind == MediaKind.LIVE) 50.dp else 45.dp, 50.dp)
                    .clip(searchThumbShape),
                compactPlaceholder = true,
                imagePadding = PaddingValues(if (item.kind == MediaKind.LIVE) 3.dp else 0.dp),
                targetWidthPx = 128,
                targetHeightPx = 128,
            )

            Column(Modifier.weight(1f)) {
                Text(
                    item.name,
                    color = if (isPlaying) cinemaAccent else cinemaWhite,
                    fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val typeLabel = when (item.kind) {
                    MediaKind.LIVE -> "Canal Ao Vivo"
                    MediaKind.MOVIE -> "Filme"
                    MediaKind.SERIES -> "Série"
                    else -> "Vídeo"
                }
                Text(
                    "$typeLabel • ${item.group.ifBlank { "Catálogo" }}",
                    color = cinemaGrey,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (item.kind == MediaKind.LIVE) {
                Box(
                    Modifier
                        .background(Color(0xFF22222A), searchBadgeShape)
                        .clickable { onAction(AppAction.OpenEpg(item)) }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Guia", color = cinemaWhite, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
                Text(
                    if (isPlaying) "▶" else "▷",
                    color = cinemaAccent,
                    fontSize = 20.sp,
                    modifier = Modifier.clickable {
                        if (isPlaying) onFullscreen() else onAction(AppAction.Play(item))
                    }
                )
            } else {
                Text("Abrir ›", color = cinemaAccent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }

            Text(
                if (isFav) "♥" else "♡",
                color = if (isFav) Color(0xFFEF4444) else cinemaWhite,
                fontSize = 20.sp,
                modifier = Modifier
                    .clickable { onAction(AppAction.ToggleFavorite(item)) }
                    .padding(4.dp)
            )
        }
        HorizontalDivider(color = Color(0xFF1E1E24), thickness = 0.5.dp)
    }
}

@Composable
private fun EveryCineLive(
    state: AppUiState,
    controller: MediaController?,
    onAction: (AppAction) -> Unit,
    search: String,
    selectedCategory: String,
    isActivePage: Boolean,
    onSelectCategory: (String) -> Unit,
    onFullscreen: () -> Unit,
    connectedTvName: String? = null,
    onOpenCast: () -> Unit = {},
) {
    val allLabel = "Todos"
    val selected = selectedCategory.ifBlank { allLabel }
    val remoteLiveGroups = remember(state.xtreamGroups) {
        state.xtreamGroups.filter { it.kind == MediaKind.LIVE }
    }
    val categories = remember(remoteLiveGroups, state.entries) {
        if (remoteLiveGroups.isNotEmpty()) {
            remoteLiveGroups.map { it.name }.filter { it.isNotBlank() }.distinct()
        } else {
            state.entries.filter { it.kind == MediaKind.LIVE }
                .map { it.group.trim() }.filter { it.isNotBlank() }.distinct()
        }
    }

    // Load exact remote Xtream category IDs directly from the upstream list (Pluto + IPTV 2026)
    val selectedRemoteIds = remember(remoteLiveGroups, selected) {
        if (selected == allLabel) {
            remoteLiveGroups.take(10).map { it.id }
        } else {
            remoteLiveGroups.filter { it.name.equals(selected, ignoreCase = true) }.map { it.id }
        }
    }
    LaunchedEffect(isActivePage, selected, selectedRemoteIds) {
        if (isActivePage && selectedRemoteIds.isNotEmpty()) {
            onAction(AppAction.OpenXtreamGroups(MediaKind.LIVE, selectedRemoteIds))
        }
    }

    // Channels matching the exact upstream list category (zero artificial regrouping)
    val filteredChannels = remember(state.entries, selected, search) {
        state.entries.filter { entry ->
            entry.kind == MediaKind.LIVE &&
                (selected == allLabel || entry.group.trim().equals(selected, ignoreCase = true)) &&
                (search.isBlank() || entry.name.contains(search, ignoreCase = true) || entry.group.contains(search, ignoreCase = true))
        }
    }

    @Composable fun liveChannelBrowser(modifier: Modifier) {
        Column(modifier) {
            // Exact upstream list categories (Pluto + IPTV 2026), no invented subcategories
            LazyRow(
                Modifier
                    .fillMaxWidth()
                    .testTag("everycine-live-categories")
                    .padding(top = 6.dp, bottom = 4.dp),
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    EveryCineCategoryChip(allLabel, selected == allLabel) {
                        onSelectCategory("")
                    }
                }
                items(categories, key = { it }) { name ->
                    EveryCineCategoryChip(name, selected == name) {
                        onSelectCategory(name)
                    }
                }
            }
            if (state.isBusy) LinearProgressIndicator(Modifier.fillMaxWidth())

            // Channel Rows (vertical list with logo fallback, Guia button, play & fav)
            EveryCineChannelRows(
                channels = filteredChannels,
                state = state,
                onAction = onAction,
                onFullscreen = onFullscreen,
                modifier = Modifier.weight(1f)
            )
        }
    }

    val compact = LocalConfiguration.current.screenHeightDp < 420
    if (compact) {
        Row(Modifier.fillMaxSize().testTag("everycine-live-screen")) {
            EveryCineInlinePlayer(
                state = state,
                controller = controller,
                channels = filteredChannels,
                onAction = onAction,
                onFullscreen = onFullscreen,
                connectedTvName = connectedTvName,
                onOpenCast = onOpenCast,
                modifier = Modifier.weight(1f).fillMaxHeight()
            )
            liveChannelBrowser(Modifier.weight(1f).fillMaxHeight())
        }
    } else {
        Column(Modifier.fillMaxSize().testTag("everycine-live-screen")) {
            EveryCineInlinePlayer(
                state = state,
                controller = controller,
                channels = filteredChannels,
                onAction = onAction,
                onFullscreen = onFullscreen,
                connectedTvName = connectedTvName,
                onOpenCast = onOpenCast,
                modifier = Modifier.fillMaxWidth().height(240.dp)
            )
            liveChannelBrowser(Modifier.weight(1f))
        }
    }
}

@Composable
private fun EveryCineInlinePlayer(
    state: AppUiState,
    controller: MediaController?,
    channels: List<MediaEntry>,
    onAction: (AppAction) -> Unit,
    onFullscreen: () -> Unit,
    connectedTvName: String? = null,
    onOpenCast: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val playing = state.playingEntry?.takeIf { it.kind == MediaKind.LIVE }
    var resizeMode by rememberSaveable { mutableIntStateOf(androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT) }

    Column(modifier.background(Color.Black).testTag("everycine-inline-player")) {
        // Player Video View
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (playing == null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    NeonEmblem(Modifier.size(46.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("Selecione um canal para reproduzir", color = cinemaGrey, fontSize = 13.sp)
                }
            } else {
                NativePlayerPane(
                    playing, controller, false,
                    onFullscreen = onFullscreen,
                    onPictureInPicture = {},
                    onStop = { onAction(AppAction.StopPlayback) },
                    onRetry = { onAction(AppAction.Play(playing)) },
                    onTrackPreference = { audio, pref -> onAction(AppAction.SetTrackPreference(audio, pref)) },
                    modifier = Modifier.fillMaxSize(),
                    showHeaderBar = false,
                    externalResizeMode = resizeMode,
                    onResizeModeChange = { resizeMode = it },
                )
                if (connectedTvName != null) {
                    Box(
                        Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp)
                            .background(Color(0xDD0B1626), RoundedCornerShape(16.dp))
                            .border(1.dp, cinemaAccent, RoundedCornerShape(16.dp))
                            .tvClickable(onClick = onFullscreen)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            "📡 Na TV: $connectedTvName • Toque para controlar",
                            color = cinemaAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        // Top Player Controls Bar (Horizontally scrollable so buttons NEVER get cut off or wrap!)
        Row(
            Modifier
                .fillMaxWidth()
                .background(Color(0xFF0F0F14))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val currentIndex = remember(channels, playing?.id) {
                if (playing != null) channels.indexOfFirst { it.id == playing.id } else -1
            }

            // Ant (Previous Channel)
            PlayerBarButton(
                icon = "⏮",
                label = "Ant",
                enabled = channels.isNotEmpty(),
                onClick = {
                    if (channels.isNotEmpty()) {
                        val prevIndex = if (currentIndex > 0) currentIndex - 1 else channels.size - 1
                        onAction(AppAction.Play(channels[prevIndex]))
                    }
                }
            )

            // Próx (Next Channel)
            PlayerBarButton(
                icon = "⏭",
                label = "Próx",
                enabled = channels.isNotEmpty(),
                onClick = {
                    if (channels.isNotEmpty()) {
                        val nextIndex = if (currentIndex in 0 until channels.size - 1) currentIndex + 1 else 0
                        onAction(AppAction.Play(channels[nextIndex]))
                    }
                }
            )

            // Ajustar (Aspect Ratio: Fit -> Zoom -> Fill)
            val aspectLabel = when (resizeMode) {
                androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT -> "Ajustar"
                androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "Zoom"
                else -> "Preencher"
            }
            PlayerBarButton(
                icon = "📺",
                label = aspectLabel,
                enabled = playing != null,
                onClick = {
                    resizeMode = when (resizeMode) {
                        androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL
                        else -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                    }
                }
            )

            // Universal Cast (Smart TVs via DLNA/UPnP + Native Screen Mirroring + External Cast Apps)
            PlayerBarButton(
                icon = "📡",
                label = if (connectedTvName != null) "Na TV" else "Transmitir",
                enabled = playing != null,
                onClick = {
                    if (playing != null) onOpenCast()
                }
            )

            // Fullscreen
            PlayerBarButton(
                icon = "⛶",
                label = "Tela cheia",
                enabled = playing != null,
                onClick = onFullscreen
            )
        }
    }
}

private fun resolveCurrentStreamUrl(entry: MediaEntry, controller: MediaController?): String {
    val item = controller?.currentMediaItem
    val localUri = item?.localConfiguration?.uri?.toString()
    if (!localUri.isNullOrBlank() && (localUri.startsWith("http://", ignoreCase = true) || localUri.startsWith("https://", ignoreCase = true))) {
        return localUri
    }
    val requestUri = item?.requestMetadata?.mediaUri?.toString()
    if (!requestUri.isNullOrBlank() && (requestUri.startsWith("http://", ignoreCase = true) || requestUri.startsWith("https://", ignoreCase = true))) {
        return requestUri
    }
    return entry.url
}

@Composable
private fun PlayerBarButton(
    icon: String,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .background(
                if (enabled) Color(0xFF1F1F27) else Color(0xFF141418),
                RoundedCornerShape(8.dp)
            )
            .tvClickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(icon, fontSize = 12.sp, color = if (enabled) cinemaWhite else cinemaGrey, maxLines = 1, softWrap = false)
            Text(
                label,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) cinemaWhite else cinemaGrey,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun EveryCineChannelRows(
    channels: List<MediaEntry>,
    state: AppUiState,
    onAction: (AppAction) -> Unit,
    onFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier.testTag("everycine-channel-list"),
        contentPadding = PaddingValues(bottom = 20.dp),
    ) {
        items(channels, key = { it.sourceId + ":" + it.id }) { channel ->
            val selected = state.playingEntry?.id == channel.id
            val isFavorite = channel.id in state.favoriteIds

            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable {
                        if (selected) onFullscreen() else onAction(AppAction.Play(channel))
                    }
                    .background(if (selected) Color(0xFF0C242E) else Color.Transparent)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Channel Logo with URL normalization, HTTPS retry, and initials fallback
                EveryCineArtwork(
                    rawUrl = channel.logo,
                    title = channel.name,
                    kind = MediaKind.LIVE,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(8.dp)),
                    compactPlaceholder = true,
                    imagePadding = PaddingValues(4.dp),
                )

                // Name and Subtitle
                val isDirectStable = remember(channel.id, channel.name, channel.group, channel.logo, channel.url) {
                    StableStreamBadge.isStableDirectChannel(channel)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        channel.name,
                        color = if (selected) cinemaAccent else cinemaWhite,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            channel.group.ifBlank { "Ao vivo" },
                            color = cinemaGrey,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isDirectStable) {
                            Box(
                                Modifier
                                    .background(Color(0xFF0A2E38), RoundedCornerShape(8.dp))
                                    .border(0.75.dp, cinemaAccent.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 6.dp, vertical = 1.dp)
                                    .testTag("badge-direct-stable"),
                            ) {
                                Text(
                                    "☁ Direto",
                                    color = cinemaAccent,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }

                // Guia EPG button
                Box(
                    Modifier
                        .background(Color(0xFF1F1F27), RoundedCornerShape(12.dp))
                        .clickable { onAction(AppAction.OpenEpg(channel)) }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Guia", color = cinemaWhite, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }

                // Play / Active indicator
                Text(
                    if (selected) "▶" else "▷",
                    color = cinemaAccent,
                    fontSize = 20.sp,
                    modifier = Modifier.clickable {
                        if (selected) onFullscreen() else onAction(AppAction.Play(channel))
                    }
                )

                // Favorite
                Text(
                    if (isFavorite) "♥" else "♡",
                    color = if (isFavorite) Color(0xFFEF4444) else cinemaWhite.copy(alpha = 0.8f),
                    fontSize = 20.sp,
                    modifier = Modifier
                        .clickable { onAction(AppAction.ToggleFavorite(channel)) }
                        .padding(2.dp)
                )
            }
            HorizontalDivider(color = Color(0xFF1B1B20), thickness = 0.5.dp)
        }
        if (channels.isEmpty() && !state.isBusy) item {
            Text(
                "Nenhum canal disponível nesta seleção.",
                color = cinemaGrey,
                modifier = Modifier.padding(20.dp)
            )
        }
    }
}

@Composable
private fun EveryCineMediaShowcase(
    kind: MediaKind,
    state: AppUiState,
    recent: List<play.ott.nativeapp.data.RecentPlayback>,
    onAction: (AppAction) -> Unit,
    search: String,
    selectedCategory: String,
    showcaseDepth: Int,
    isActivePage: Boolean,
    onSelectCategory: (String) -> Unit,
    onLoadMoreCategories: () -> Unit,
    onOpenProfile: () -> Unit,
) {
    val isSeries = kind == MediaKind.SERIES
    val screenTag = if (isSeries) "everycine-series-screen" else "everycine-movies-screen"
    val eyebrow = if (isSeries) "STARLINK  •  SÉRIES" else "STARLINK  •  FILMES"
    val emptyHeadline = if (isSeries) "As melhores séries no STARLINK" else "Os melhores filmes no STARLINK"
    val loadingLabel = if (isSeries) "Carregando séries..." else "Carregando filmes..."

    val watchedGroupNames = remember(recent, kind) {
        recent.map { it.entry }
            .filter { it.kind == kind || (kind == MediaKind.SERIES && it.kind == MediaKind.EPISODE) }
            .map { it.group.trim() }
            .filter { it.isNotBlank() }
            .toSet()
    }
    val watchedIds = remember(recent) { recent.map { it.entry.id }.toSet() }
    val remoteKindGroups = remember(state.xtreamGroups, kind, watchedGroupNames) {
        EveryCineCatalogRanking.rankXtreamGroups(
            groups = state.xtreamGroups.filter { it.kind == kind && it.name.isNotBlank() },
            kind = kind,
            watchedGroupNames = watchedGroupNames,
        )
    }
    val hasRemoteCategories = remoteKindGroups.isNotEmpty()
    val categories = remember(remoteKindGroups, state.entries, kind, watchedGroupNames) {
        if (remoteKindGroups.isNotEmpty()) {
            remoteKindGroups.map { it.name.trim() }.filter { it.isNotEmpty() }.distinct()
        } else {
            val rawNames = state.entries.filter { it.kind == kind }
                .map { it.group.trim() }.filter { it.isNotEmpty() }.distinct()
            EveryCineCatalogRanking.rankXtreamGroups(
                groups = rawNames.mapIndexed { idx, n -> play.ott.nativeapp.core.XtreamGroup(idx.toString(), n, kind) },
                kind = kind,
                watchedGroupNames = watchedGroupNames,
            ).map { it.name }
        }
    }

    val requestedGroupIds = remember(state.selectedSourceId, kind) { mutableSetOf<String>() }
    // Auto-load initial showcase categories (or the explicitly chosen category) on demand,
    // strictly when this tab is active so off-screen pager pages never cancel each other.
    LaunchedEffect(isActivePage, selectedCategory, showcaseDepth, state.selectedSourceId, remoteKindGroups) {
        if (!isActivePage || !hasRemoteCategories) return@LaunchedEffect
        if (selectedCategory.isBlank()) {
            val missingIds = everyCineShowcaseGroupIdsToLoad(
                remoteGroups = remoteKindGroups,
                loadedEntries = state.entries,
                kind = kind,
                desiredCategoryCount = showcaseDepth,
            ).filter { requestedGroupIds.add(it) }
            if (missingIds.isNotEmpty()) {
                onAction(AppAction.OpenXtreamGroups(kind, missingIds))
            }
        } else {
            val ids = remoteKindGroups
                .filter { it.name.trim().equals(selectedCategory.trim(), ignoreCase = true) }
                .map { it.id }
                .distinct()
                .filter { requestedGroupIds.add(it) }
            val alreadyLoaded = state.entries.any {
                it.kind == kind && it.group.trim().equals(selectedCategory.trim(), ignoreCase = true)
            }
            if (ids.isNotEmpty() && !alreadyLoaded) {
                onAction(AppAction.OpenXtreamGroups(kind, ids))
            }
        }
    }

    if (selectedCategory.isBlank()) {
        // Home-style showcase: Hero Banner Carousel + "Explore as categorias" chips + Horizontal Poster Rails
        val computedShowcase by produceState(
            initialValue = Pair(emptyList<MediaEntry>(), emptyList<EveryCineSection>()),
            isActivePage, state.entries, search, recent, state.favoriteIds, kind, categories, showcaseDepth, state.lightModeActive, watchedIds,
        ) {
            if (!isActivePage && value.second.isNotEmpty()) return@produceState
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                val filteredEntries = state.entries.filter {
                    it.kind == kind && (search.isBlank() || it.name.contains(search, ignoreCase = true))
                }
                val bannerCandidates = filteredEntries.filter {
                    it.logo.isNotBlank() && !EveryCineCatalogRanking.isAdultText(it.group)
                }
                val rankedBanners = EveryCineCatalogRanking.rankTopEntries(
                    bannerCandidates,
                    kind = kind,
                    limit = 10,
                    watchedIds = watchedIds,
                    favoriteIds = state.favoriteIds,
                )
                val computedBanners = everyCineBannerEntriesForKind(
                    rankedBanners.ifEmpty { filteredEntries.take(20) },
                    recent,
                    kind,
                )

                val raw = everyCineKindSections(
                    entries = filteredEntries,
                    recent = recent,
                    favoriteIds = state.favoriteIds,
                    kind = kind,
                    preferredCategoryOrder = categories,
                    maxCategoryRails = if (state.lightModeActive) minOf(6, maxOf(4, showcaseDepth)) else maxOf(4, showcaseDepth),
                    rankSectionEntries = { groupEntries ->
                        EveryCineCatalogRanking.rankTopEntries(groupEntries, kind, 20, watchedIds, state.favoriteIds)
                    },
                ).map { section ->
                    if (section.title == "Minha lista") {
                        section.copy(entries = EveryCineCatalogRanking.rankTopEntries(section.entries, kind, 20, watchedIds, state.favoriteIds))
                    } else {
                        section
                    }
                }
                val computedSections = if (state.lightModeActive) {
                    raw.map { section ->
                        section.copy(entries = section.entries.take(play.ott.nativeapp.data.LightModePolicy.LIGHT_MAX_SHELF_ITEMS))
                    }
                } else raw
                computedBanners to computedSections
            }
        }
        var lockedBanners by remember(state.selectedSourceId, kind) { mutableStateOf<List<MediaEntry>>(emptyList()) }
        LaunchedEffect(computedShowcase.first) {
            if (lockedBanners.size < 5 && computedShowcase.first.size > lockedBanners.size) {
                lockedBanners = computedShowcase.first
            }
        }
        val banners = lockedBanners.ifEmpty { computedShowcase.first }
        val sections = computedShowcase.second
        val canLoadMore = hasRemoteCategories && categories.size > showcaseDepth
        val listState = androidx.compose.foundation.lazy.rememberLazyListState()

        // Carrega automaticamente o próximo lote (+4) SOMENTE quando o usuário realmente rolar até o fim
        LaunchedEffect(listState, canLoadMore, state.isBusy, showcaseDepth, sections.size) {
            if (!canLoadMore || state.isBusy || sections.size < 2) return@LaunchedEffect
            androidx.compose.runtime.snapshotFlow {
                val firstVisible = listState.firstVisibleItemIndex
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                val total = listState.layoutInfo.totalItemsCount
                firstVisible > 0 && total > 3 && lastVisible >= total - 2
            }.distinctUntilChanged().collect { nearEnd ->
                if (nearEnd) {
                    delay(350L)
                    onLoadMoreCategories()
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().testTag(screenTag),
            contentPadding = PaddingValues(bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            if (state.isBusy && banners.isEmpty()) item(key = "top-loading-bar") {
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = Color(0xFF33D4FF))
            }
            item(key = "banner") {
                EveryCineFeatureBanner(
                    entries = banners,
                    eyebrow = eyebrow,
                    emptyHeadline = emptyHeadline,
                    loading = state.isBusy && banners.isEmpty(),
                    loadingLabel = loadingLabel,
                    autoScrollEnabled = isActivePage,
                    onClick = { selected ->
                        if (selected != null) openContent(selected, onAction)
                        else categories.firstOrNull()?.let(onSelectCategory)
                    },
                )
            }
            if (state.isBusy && banners.isNotEmpty()) item(key = "loading-bar") {
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = Color(0xFF33D4FF))
            }
            items(sections.size, key = { "rail-${kind.name}-$it-" + sections[it].title }, contentType = { "rail" }) { sectionIndex ->
                val section = sections[sectionIndex]
                val isProfileSection = section.title == "Continuar assistindo" || section.title == "Minha lista"
                val canOpenAll = isProfileSection ||
                    section.entries.any { it.group.trim().equals(section.title, ignoreCase = true) }
                Column(Modifier.fillMaxWidth().testTag("everycine-section-" + section.title)) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            section.title,
                            Modifier.weight(1f),
                            color = cinemaWhite,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.2).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (canOpenAll) {
                            Text(
                                "Ver tudo",
                                color = Color(0xFF33D4FF),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable {
                                    if (isProfileSection) {
                                        onOpenProfile()
                                    } else {
                                        onSelectCategory(section.title)
                                    }
                                }.padding(6.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(section.entries, key = { it.sourceId + ":" + it.id }, contentType = { "poster" }) { entry ->
                            EveryCinePoster(entry, onClick = { openContent(entry, onAction) })
                        }
                    }
                }
            }
            if (canLoadMore && state.isBusy) item(key = "auto-loading-more") {
                Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color(0xFF33D4FF), strokeWidth = 2.5.dp, modifier = Modifier.size(26.dp))
                }
            }
            if (sections.isEmpty()) item(key = "empty-state") {
                Text(
                    if (state.isBusy) loadingLabel else "Toque em uma categoria acima para explorar o catálogo.",
                    color = cinemaGrey,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp),
                )
            }
        }
    } else {
        // Category detail view: Chips + Back to Showcase header + 3-column responsive Poster Grid
        val visible by produceState(
            initialValue = emptyList<MediaEntry>(),
            isActivePage, state.entries, kind, search, selectedCategory, hasRemoteCategories, watchedIds, state.favoriteIds,
        ) {
            if (!isActivePage && value.isNotEmpty()) return@produceState
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                val rawVisible = if (hasRemoteCategories) {
                    everyCineVisibleRemote(state.entries, kind, setOf(selectedCategory), search)
                } else {
                    everyCineVisible(state.entries, kind, selectedCategory, search)
                }
                EveryCineCatalogRanking.rankEntries(rawVisible, kind, watchedIds, state.favoriteIds)
            }
        }
        Column(Modifier.fillMaxSize().testTag(screenTag)) {
            LazyRow(
                modifier = Modifier.padding(top = 6.dp, bottom = 4.dp),
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "all") { EveryCineCategoryChip("Tudo", false) { onSelectCategory("") } }
                items(categories, key = { it }) { name ->
                    EveryCineCategoryChip(name, name.equals(selectedCategory, ignoreCase = true)) {
                        onSelectCategory(name)
                    }
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "← $selectedCategory",
                    color = cinemaWhite,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).clickable { onSelectCategory("") },
                )
                if (!state.isBusy) {
                    Text("${visible.size} títulos", color = cinemaGrey, fontSize = 12.sp)
                }
            }
            if (state.isBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
            LazyVerticalGrid(
                columns = GridCells.Adaptive(108.dp),
                modifier = Modifier.fillMaxSize().testTag("everycine-catalog-posters"),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            ) {
                gridItems(visible, key = { it.sourceId + ":" + it.id }, contentType = { "poster" }) { entry ->
                    EveryCinePoster(
                        entry,
                        onClick = { openContent(entry, onAction) },
                        fillWidth = true,
                        onRequestPoster = { onAction(AppAction.ResolvePoster(it)) },
                    )
                }
                if (visible.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        if (state.isBusy) loadingLabel else "Nenhum título encontrado nesta categoria.",
                        color = cinemaGrey,
                        fontSize = 14.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun EveryCineProfile(
    state: AppUiState,
    recent: List<play.ott.nativeapp.data.RecentPlayback>,
    onAction: (AppAction) -> Unit,
    onSettings: () -> Unit,
    onBrowse: (MediaKind, String) -> Unit,
) {
    val favorites = remember(state.entries, state.favoriteIds) {
        state.entries.filter { it.id in state.favoriteIds }.take(20)
    }
    LazyColumn(
        Modifier.fillMaxSize().testTag("everycine-profile"),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            Column(
                Modifier.fillMaxWidth().background(Brush.verticalGradient(
                    listOf(Color(0xFF1B2332), cinemaBlack)
                )).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                NeonEmblem(Modifier.size(56.dp))
                Spacer(Modifier.height(8.dp))
                Text("Meu STARLINK", color = cinemaWhite, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("Seu catálogo, seu histórico e suas preferências",
                    color = cinemaGrey, fontSize = 12.sp)
            }
        }
        if (recent.isNotEmpty()) item {
            EveryCineProfileRow("Histórico", recent.map { it.entry }.distinctBy { it.id }.take(20)) {
                openContent(it, onAction)
            }
        }
        item {
            EveryCineProfileRow("Minha lista", favorites) { openContent(it, onAction) }
        }
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Configurações e conta", color = cinemaWhite, fontSize = 18.sp,
                    fontWeight = FontWeight.Bold)
                ActionButton("Minha conta e preferências", onSettings,
                    Modifier.fillMaxWidth().testTag("everycine-profile-settings"))
                ActionButton("Ver canais ao vivo", { onBrowse(MediaKind.LIVE, "") }, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun EveryCineProfileRow(title: String, entries: List<MediaEntry>, onOpen: (MediaEntry) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, color = cinemaWhite, fontSize = 18.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 12.dp))
        if (entries.isEmpty()) Text("Sua lista está vazia.", color = cinemaGrey,
            modifier = Modifier.padding(horizontal = 12.dp))
        else LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(entries, key = { it.sourceId + ":" + it.id }) { entry ->
                EveryCinePoster(entry, onClick = { onOpen(entry) })
            }
        }
    }
}

@Composable
private fun EveryCineMovieDetail(
    entry: MediaEntry,
    loading: Boolean,
    favorite: Boolean,
    download: play.ott.nativeapp.download.OfflineDownloadItem? = null,
    onAction: (AppAction) -> Unit,
) {
    val dlStatus = download?.status
    val isOfflineReady = dlStatus == play.ott.nativeapp.download.OfflineDownloadStatus.COMPLETED
    val isDownloading = dlStatus == play.ott.nativeapp.download.OfflineDownloadStatus.DOWNLOADING ||
        dlStatus == play.ott.nativeapp.download.OfflineDownloadStatus.QUEUED

    androidx.compose.ui.window.Dialog(
        onDismissRequest = { onAction(AppAction.CloseMovie) },
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = Color(0xFF0A0D14),
            modifier = Modifier
                .fillMaxSize()
                .testTag("everycine-movie-details"),
        ) {
            LazyColumn(
                Modifier.fillMaxSize().navigationBarsPadding(),
                contentPadding = PaddingValues(bottom = 28.dp),
            ) {
                item {
                    Box(Modifier.fillMaxWidth().height(360.dp)) {
                        EveryCineArtwork(
                            rawUrl = entry.logo,
                            title = entry.name,
                            kind = entry.kind,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                            isBanner = true,
                        )
                        Box(
                            Modifier.fillMaxSize().background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.Black.copy(alpha = 0.25f),
                                        Color.Transparent,
                                        Color(0xFF0A0D14),
                                    )
                                )
                            )
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .statusBarsPadding()
                                .padding(16.dp)
                                .size(44.dp)
                                .clip(androidx.compose.foundation.shape.CircleShape)
                                .background(Color(0xFF0E1420).copy(alpha = 0.82f))
                                .clickable { onAction(AppAction.CloseMovie) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("←", color = cinemaWhite, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                item {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text(
                            text = entry.name,
                            color = cinemaWhite,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 32.sp,
                        )
                        if (entry.group.isNotBlank()) {
                            Text(entry.group, color = cinemaGrey, fontSize = 13.sp)
                        }
                        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Color(0xFF33D4FF))

                        // Linha de ações estilo referência: [ ▶ Reproduzir ]  [ ♡ ]  [ ⬇ ]
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color(0xFF33D4FF))
                                    .tvClickable(enabled = !loading) {
                                        if (isOfflineReady && download != null) {
                                            onAction(AppAction.PlayOffline(download))
                                        } else {
                                            onAction(AppAction.Play(entry))
                                        }
                                        onAction(AppAction.CloseMovie)
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = if (isOfflineReady) "▶  Assistir offline" else "▶  Reproduzir",
                                    color = Color(0xFF041421),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color(0xFF172133))
                                    .clickable { onAction(AppAction.ToggleFavorite(entry)) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = if (favorite) "♥" else "♡",
                                    color = if (favorite) Color(0xFF33D4FF) else cinemaWhite,
                                    fontSize = 22.sp,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .height(52.dp)
                                    .width(92.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(if (isOfflineReady) Color(0xFF0E6A45) else Color(0xFF1A4373))
                                    .clickable {
                                        when {
                                            isOfflineReady && download != null -> {
                                                onAction(AppAction.PlayOffline(download))
                                                onAction(AppAction.CloseMovie)
                                            }
                                            isDownloading && download != null -> {
                                                onAction(AppAction.CancelDownload(download.id))
                                            }
                                            else -> onAction(AppAction.StartDownload(entry))
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                val dlText = when {
                                    isOfflineReady -> "✓"
                                    isDownloading && download != null -> "${(download.progress * 100).toInt()}%"
                                    else -> "⬇"
                                }
                                Text(dlText, color = cinemaWhite, fontSize = if (dlText.length > 1) 14.sp else 20.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        if (isDownloading && download != null) {
                            LinearProgressIndicator(
                                progress = { download.progress.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().height(5.dp).clip(androidx.compose.foundation.shape.CircleShape),
                                color = Color(0xFF33D4FF),
                                trackColor = Color(0xFF1E273B),
                            )
                        }

                        if (entry.description.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text("Descrição", color = cinemaWhite, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            Text(entry.description, color = Color(0xFFD0D5E0), fontSize = 15.sp, lineHeight = 22.sp)
                        }
                    }
                }
            }
        }
    }
}

private fun buildCastVariantsForEntry(
    entry: MediaEntry,
    allEntries: List<MediaEntry>,
): List<CastQualityVariant> {
    if (entry.kind != MediaKind.LIVE || allEntries.isEmpty()) return emptyList()
    val groupCard = liveQualityCards(allEntries).firstOrNull { card ->
        card.options.any { it.id == entry.id }
    } ?: return emptyList()
    if (groupCard.options.size <= 1) return emptyList()
    return groupCard.options
        .filter { it.url.startsWith("http://", ignoreCase = true) || it.url.startsWith("https://", ignoreCase = true) }
        .map { opt ->
            CastQualityVariant(
                id = opt.id,
                label = qualityName(opt.name) ?: opt.name,
                title = opt.name,
                streamUrl = opt.url,
            )
        }
}

@Composable
private fun EveryCineSportsDetailOverlay(
    sportsViewModel: SportsViewModel,
    rootContext: android.content.Context,
    onAction: (AppAction) -> Unit,
) {
    val sportsUiState by sportsViewModel.uiState.collectAsState()
    val activeDetailEvent = sportsUiState.selectedEvent ?: return
    EveryCineSportsMatchDetailScreen(
        event = activeDetailEvent,
        detail = sportsUiState.matchDetail,
        isLoading = sportsUiState.isLoadingDetail,
        followedTeams = sportsUiState.followedTeams,
        isReminded = sportsUiState.remindedEventIds.contains(activeDetailEvent.id),
        fallbackSportsChannels = sportsUiState.sportsChannels,
        onBack = { sportsViewModel.closeMatchDetail() },
        onToggleRemind = {
            val wasReminded = sportsUiState.remindedEventIds.contains(activeDetailEvent.id)
            sportsViewModel.toggleRemindEvent(activeDetailEvent.id)
            android.widget.Toast.makeText(
                rootContext,
                if (!wasReminded) "Lembrete ativado para ${activeDetailEvent.homeTeam}" else "Lembrete removido",
                android.widget.Toast.LENGTH_SHORT,
            ).show()
        },
        onToggleFollowTeam = { team -> sportsViewModel.toggleFollowTeam(team) },
        onPlayChannel = { ch -> onAction(AppAction.Play(ch)) },
        onPlayVideoClip = { clip ->
            val clipUrl = clip.videoUrl
            if (!clipUrl.isNullOrBlank()) {
                onAction(AppAction.PlayDirectUrl("espn-video:${clip.id}", clip.headline, clipUrl))
            } else {
                android.widget.Toast.makeText(
                    rootContext,
                    "Clipe de vídeo indisponível no momento.",
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            }
        },
    )
}
