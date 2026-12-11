package play.ott.nativeapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import play.ott.nativeapp.core.MediaEntry
import play.ott.nativeapp.core.MediaKind
import play.ott.nativeapp.core.Programme
import play.ott.nativeapp.data.RecentPlayback
import play.ott.nativeapp.sports.SportsMatcher
import java.text.SimpleDateFormat
import java.util.Date

private val floatingBg = Color(0xFF0A0D14)
private val floatingPillSurface = Color(0xFF131A29)
private val floatingPillSelected = Color(0xFF1A4373)
private val floatingCyan = Color(0xFF33D4FF)
private val floatingWhite = Color(0xFFF7F7F8)
private val floatingGrey = Color(0xFFA6B0C3)

/**
 * Barra flutuante superior no estilo MaterialTV:
 * [ (⋮) ]   [ Filmes | Séries | TV ao Vivo ]   [ (⌕) ]
 */
@Composable
internal fun EveryCineFloatingTopBar(
    page: EveryCinePage,
    search: String,
    searchOpened: Boolean,
    onSelectCatalogTab: (EveryCinePage) -> Unit,
    onSearchToggle: () -> Unit,
    onSearchChange: (String) -> Unit,
    onOpenCast: () -> Unit,
    onRefreshCatalog: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        if (searchOpened) {
            Surface(
                color = floatingPillSurface,
                shape = CircleShape,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .border(1.dp, floatingCyan.copy(alpha = 0.35f), CircleShape),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onSearchToggle),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("←", color = floatingWhite, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    }
                    OutlinedTextField(
                        value = search,
                        onValueChange = onSearchChange,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("everycine-search"),
                        placeholder = { Text("Buscar filmes, séries e canais...", color = floatingGrey, fontSize = 14.sp) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedTextColor = floatingWhite,
                            unfocusedTextColor = floatingWhite,
                        ),
                    )
                    if (search.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .clickable { onSearchChange("") },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("✕", color = floatingGrey, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Botão flutuante esquerdo (⋮)
                Box {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .shadow(6.dp, CircleShape)
                            .clip(CircleShape)
                            .background(floatingPillSurface)
                            .border(1.dp, Color(0xFF232E45), CircleShape)
                            .clickable { menuExpanded = true }
                            .testTag("everycine-top-more"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("⋮", color = floatingWhite, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        containerColor = Color(0xFF141B2B),
                    ) {
                        DropdownMenuItem(
                            text = { Text("📡  Transmitir para TV", color = floatingWhite) },
                            onClick = {
                                menuExpanded = false
                                onOpenCast()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("↻  Atualizar catálogo", color = floatingWhite) },
                            onClick = {
                                menuExpanded = false
                                onRefreshCatalog()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("⚙  Configurações", color = floatingWhite) },
                            onClick = {
                                menuExpanded = false
                                onOpenSettings()
                            },
                        )
                    }
                }

                // Pílula central flutuante: Filmes | Séries | TV ao Vivo | Futebol
                val tabs = listOf(
                    Triple(EveryCinePage.MOVIES, "Filmes", 0.95f),
                    Triple(EveryCinePage.SERIES, "Séries", 0.90f),
                    Triple(EveryCinePage.LIVE, "TV ao Vivo", 1.25f),
                    Triple(EveryCinePage.SPORTS, "Futebol", 1.00f),
                )
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .shadow(6.dp, CircleShape)
                        .clip(CircleShape)
                        .background(floatingPillSurface)
                        .border(1.dp, Color(0xFF232E45), CircleShape)
                        .padding(3.dp)
                        .testTag("everycine-floating-top-tabs"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    tabs.forEach { (dest, label, weight) ->
                        val selected = page == dest
                        Box(
                            modifier = Modifier
                                .weight(weight)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(if (selected) floatingPillSelected else Color.Transparent)
                                .clickable { onSelectCatalogTab(dest) }
                                .testTag("everycine-top-tab-${dest.name}"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                color = if (selected) floatingWhite else floatingGrey,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                // Botão flutuante direito (Busca)
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .shadow(6.dp, CircleShape)
                        .clip(CircleShape)
                        .background(floatingPillSurface)
                        .border(1.dp, Color(0xFF232E45), CircleShape)
                        .clickable(onClick = onSearchToggle)
                        .testTag("everycine-search-entry"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("⌕", color = floatingWhite, fontSize = 22.sp)
                }
            }
        }
    }
}

/**
 * Barra flutuante inferior:
 * Início · Favoritos · Downloads · Perfil
 */
@Composable
internal fun EveryCineFloatingBottomBar(
    page: EveryCinePage,
    activeDownloadsCount: Int,
    onSelect: (EveryCinePage) -> Unit,
    modifier: Modifier = Modifier,
) {
    val items = listOf(
        Triple(EveryCinePage.HOME, "Início", "⌂"),
        Triple(EveryCinePage.FAVORITES, "Favoritos", "♥"),
        Triple(EveryCinePage.DOWNLOADS, "Downloads", "⬇"),
        Triple(EveryCinePage.PROFILE, "Perfil", "◉"),
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = Color(0xFF101624).copy(alpha = 0.96f),
            shape = CircleShape,
            shadowElevation = 10.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .border(
                    width = 1.dp,
                    brush = Brush.horizontalGradient(
                        listOf(
                            floatingCyan.copy(alpha = 0.45f),
                            Color(0xFF7B4DFF).copy(alpha = 0.45f),
                            floatingCyan.copy(alpha = 0.45f),
                        )
                    ),
                    shape = CircleShape,
                )
                .testTag("everycine-bottom-navigation"),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEach { (destination, label, symbol) ->
                    val selected = when (destination) {
                        EveryCinePage.HOME -> page in setOf(
                            EveryCinePage.HOME,
                            EveryCinePage.MOVIES,
                            EveryCinePage.SERIES,
                            EveryCinePage.LIVE,
                            EveryCinePage.SPORTS,
                        )
                        else -> page == destination
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .clickable { onSelect(destination) }
                            .testTag("everycine-tab-${destination.name}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (selected) floatingPillSelected else Color.Transparent)
                                .padding(horizontal = 14.dp, vertical = 3.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = symbol,
                                    fontSize = 17.sp,
                                    color = if (selected) floatingCyan else floatingGrey,
                                    fontWeight = FontWeight.Bold,
                                )
                                if (destination == EveryCinePage.DOWNLOADS && activeDownloadsCount > 0) {
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = "$activeDownloadsCount",
                                        fontSize = 10.sp,
                                        color = floatingCyan,
                                        fontWeight = FontWeight.ExtraBold,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = label,
                            fontSize = 11.sp,
                            color = if (selected) floatingCyan else floatingGrey,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Aba TV ao Vivo sem mini-player fixo no topo:
 * Fileiras horizontais por categoria com selo ● AO VIVO + deduplicação de variantes,
 * seguindo a mesma lógica do app de referência.
 */
@Composable
internal fun EveryCineLiveShowcase(
    state: AppUiState,
    recent: List<RecentPlayback>,
    onAction: (AppAction) -> Unit,
    search: String,
    selectedCategory: String,
    isActivePage: Boolean,
    onSelectCategory: (String) -> Unit,
) {
    val watchedIds = remember(recent) { recent.map { it.entry.id }.toSet() }
    val watchedGroupNames = remember(recent) {
        recent.map { it.entry }.filter { it.kind == MediaKind.LIVE }.map { it.group.trim() }.filter { it.isNotBlank() }.toSet()
    }
    val remoteLiveGroups = remember(state.xtreamGroups, watchedGroupNames) {
        EveryCineCatalogRanking.rankXtreamGroups(
            groups = state.xtreamGroups.filter {
                it.kind == MediaKind.LIVE &&
                    it.name.isNotBlank() &&
                    !SportsMatcher.isSportsCategoryName(it.name)
            },
            kind = MediaKind.LIVE,
            watchedGroupNames = watchedGroupNames,
        )
    }
    var liveShowcaseDepth by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(4) }
    val categories = remember(remoteLiveGroups, state.entries, watchedGroupNames) {
        if (remoteLiveGroups.isNotEmpty()) {
            remoteLiveGroups.map { it.name.trim() }.filter { it.isNotEmpty() }.distinct()
        } else {
            val rawNames = state.entries.filter { it.kind == MediaKind.LIVE && !SportsMatcher.isSportsChannel(it) }
                .map { it.group.trim() }.filter { it.isNotEmpty() }.distinct()
            EveryCineCatalogRanking.rankXtreamGroups(
                groups = rawNames.mapIndexed { idx, n -> play.ott.nativeapp.core.XtreamGroup(idx.toString(), n, MediaKind.LIVE) },
                kind = MediaKind.LIVE,
                watchedGroupNames = watchedGroupNames,
            ).map { it.name }
        }
    }

    val requestedLiveGroupIds = remember(state.selectedSourceId) { mutableSetOf<String>() }
    LaunchedEffect(isActivePage, selectedCategory, liveShowcaseDepth, state.selectedSourceId, remoteLiveGroups) {
        if (!isActivePage || remoteLiveGroups.isEmpty()) return@LaunchedEffect
        val toFetch = if (selectedCategory.isBlank()) {
            everyCineShowcaseGroupIdsToLoad(
                remoteGroups = remoteLiveGroups,
                loadedEntries = state.entries,
                kind = MediaKind.LIVE,
                desiredCategoryCount = liveShowcaseDepth,
            )
        } else {
            remoteLiveGroups.filter { it.name.equals(selectedCategory, ignoreCase = true) }.map { it.id }
        }.filter { requestedLiveGroupIds.add(it) }
        if (toFetch.isNotEmpty()) {
            onAction(AppAction.OpenXtreamGroups(MediaKind.LIVE, toFetch))
        }
    }

    val computedLive by androidx.compose.runtime.produceState(
        initialValue = Triple(
            emptyList<MediaEntry>(),
            emptyList<MediaEntry>(),
            emptyList<Pair<String, List<MediaEntry>>>(),
        ),
        isActivePage, state.entries, state.favoriteIds, search, categories, watchedIds,
    ) {
        if (!isActivePage && value.third.isNotEmpty()) return@produceState
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val raw = state.entries.filter { entry ->
                entry.kind == MediaKind.LIVE &&
                    !SportsMatcher.isSportsChannel(entry) &&
                    (search.isBlank() || entry.name.contains(search, ignoreCase = true) || entry.group.contains(search, ignoreCase = true))
            }
            val deduped = deduplicateLiveEntries(raw)
            val bannerCandidates = deduped.filter { it.logo.isNotBlank() && !EveryCineCatalogRanking.isAdultText(it.group) }
            val banners = EveryCineCatalogRanking.rankTopEntries(bannerCandidates, MediaKind.LIVE, 6, watchedIds, state.favoriteIds)

            val grouped = LinkedHashMap<String, MutableList<MediaEntry>>()
            deduped.forEach { ch ->
                val g = ch.group.trim().ifBlank { "Canais ao Vivo" }
                grouped.getOrPut(g) { mutableListOf() }.add(ch)
            }
            val ordered = mutableListOf<Pair<String, List<MediaEntry>>>()
            val seen = HashSet<String>()
            categories.forEach { cat ->
                val match = grouped.entries.firstOrNull { it.key.equals(cat, ignoreCase = true) }
                if (match != null && seen.add(match.key.lowercase())) {
                    ordered.add(match.key to EveryCineCatalogRanking.rankTopEntries(match.value, MediaKind.LIVE, 30, watchedIds, state.favoriteIds))
                }
            }
            grouped.forEach { (k, v) ->
                if (seen.add(k.lowercase())) {
                    ordered.add(k to EveryCineCatalogRanking.rankTopEntries(v, MediaKind.LIVE, 30, watchedIds, state.favoriteIds))
                }
            }
            Triple(deduped, banners, ordered)
        }
    }
    val allLive = computedLive.first
    var lockedLiveBanners by remember(state.selectedSourceId) { mutableStateOf<List<MediaEntry>>(emptyList()) }
    LaunchedEffect(computedLive.second) {
        if (lockedLiveBanners.size < 5 && computedLive.second.size > lockedLiveBanners.size) {
            lockedLiveBanners = computedLive.second
        }
    }
    val liveBanners = lockedLiveBanners.ifEmpty { computedLive.second }
    val groupedSections = computedLive.third

    val liveRecent = remember(recent) {
        recent.map { it.entry }
            .filter { it.kind == MediaKind.LIVE && !SportsMatcher.isSportsChannel(it) }
            .distinctBy { it.id }
            .take(12)
    }

    if (selectedCategory.isNotBlank()) {
        val categoryChannels by androidx.compose.runtime.produceState(
            initialValue = emptyList<MediaEntry>(),
            allLive, selectedCategory, watchedIds, state.favoriteIds,
        ) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                EveryCineCatalogRanking.rankEntries(
                    allLive.filter { it.group.trim().equals(selectedCategory.trim(), ignoreCase = true) },
                    MediaKind.LIVE,
                    watchedIds,
                    state.favoriteIds,
                )
            }
        }
        Column(Modifier.fillMaxSize().testTag("everycine-live-category-grid")) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(floatingPillSurface)
                        .clickable { onSelectCategory("") },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("←", color = floatingWhite, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                Text(
                    text = selectedCategory,
                    color = floatingWhite,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.3).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            if (state.isBusy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = floatingCyan)
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 148.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 112.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f),
            ) {
                gridItems(categoryChannels, key = { it.id }) { channel ->
                    LiveChannelSquareCard(
                        channel = channel,
                        onClick = { onAction(AppAction.OpenEpg(channel)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        return
    }

    val canLoadMoreLive = remoteLiveGroups.size > liveShowcaseDepth
    val liveListState = androidx.compose.foundation.lazy.rememberLazyListState()

    // Carrega automaticamente o próximo lote (+4) SOMENTE quando o usuário realmente rolar até o fim
    LaunchedEffect(liveListState, canLoadMoreLive, state.isBusy, liveShowcaseDepth, groupedSections.size) {
        androidx.compose.runtime.snapshotFlow {
            val firstVisible = liveListState.firstVisibleItemIndex
            val lastVisible = liveListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val total = liveListState.layoutInfo.totalItemsCount
            Triple(firstVisible, lastVisible, total)
        }.collect { (firstVisible, lastVisible, total) ->
            if (canLoadMoreLive && !state.isBusy && groupedSections.size >= 2 && firstVisible > 0 && total > 3 && lastVisible >= total - 2) {
                delay(350L)
                liveShowcaseDepth += 4
            }
        }
    }

    LazyColumn(
        state = liveListState,
        modifier = Modifier
            .fillMaxSize()
            .testTag("everycine-live-screen"),
        contentPadding = PaddingValues(bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item(key = "live_hero_banner") {
            EveryCineFeatureBanner(
                entries = liveBanners,
                eyebrow = "STARLINK  •  TV AO VIVO",
                emptyHeadline = "Os melhores canais ao vivo",
                loading = state.isBusy && liveBanners.isEmpty(),
                loadingLabel = "Carregando canais...",
                onClick = { selected ->
                    if (selected != null) onAction(AppAction.OpenEpg(selected))
                    else categories.firstOrNull()?.let(onSelectCategory)
                },
            )
        }

        if (state.isBusy) {
            item(key = "live_loading") {
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp), color = floatingCyan)
            }
        }

        if (liveRecent.isNotEmpty()) {
            item(key = "live_continue_watching") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        Text("Continuar a", color = floatingGrey, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text("ASSISTIR", color = floatingCyan, fontSize = 24.sp, fontWeight = FontWeight.Black, letterSpacing = 0.5.sp)
                    }
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(liveRecent, key = { "cw_${it.id}" }) { ch ->
                            LiveChannelSquareCard(
                                channel = ch,
                                onClick = { onAction(AppAction.OpenEpg(ch)) },
                                modifier = Modifier.width(160.dp),
                            )
                        }
                    }
                }
            }
        }

        items(groupedSections, key = { "live_cat_${it.first}" }) { (categoryName, channels) ->
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFE53935)),
                        )
                        Text(
                            text = categoryName,
                            color = floatingWhite,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.2).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = "Ver tudo",
                        color = floatingCyan,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clickable { onSelectCategory(categoryName) }
                            .padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
                    )
                }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(channels.take(24), key = { it.id }) { channel ->
                        LiveChannelSquareCard(
                            channel = channel,
                            onClick = { onAction(AppAction.OpenEpg(channel)) },
                            modifier = Modifier.width(164.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveChannelSquareCard(
    channel: MediaEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = Color(0xFF141B2B),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .aspectRatio(1f)
            .border(1.dp, Color(0xFF232E45), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0xFF1D283E), Color(0xFF121A2B))))
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF8A9BB8).copy(alpha = 0.56f),
                            Color(0xFF435470).copy(alpha = 0.24f),
                            Color.Transparent,
                        ),
                        radius = 240f,
                    ),
                ),
        ) {
            EveryCineArtwork(
                rawUrl = channel.logo,
                title = channel.name,
                kind = channel.kind,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 12.dp, end = 12.dp, top = 28.dp, bottom = 40.dp),
                isBanner = true,
                compactPlaceholder = true,
            )
            // Selo ● AO VIVO no canto superior esquerdo
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFD32F2F))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(Color.White))
                Text("AO VIVO", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
            }
            // Barra de título na base
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color(0xFF0C111C).copy(alpha = 0.92f))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
            ) {
                Text(
                    text = channel.name,
                    color = floatingWhite,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Tela de detalhes e programação do canal ao vivo (no estilo FIFA+ do print de referência):
 * Logo centralizado + Reproduzir (ciano) + Favoritar + Card "Agora na TV" + Programação.
 */
@Composable
internal fun EveryCineChannelDetailDialog(
    entry: MediaEntry,
    programmes: List<Programme>,
    loading: Boolean,
    favorite: Boolean,
    onAction: (AppAction) -> Unit,
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = System.currentTimeMillis()
        }
    }
    val ordered = remember(programmes) { programmes.sortedBy { it.startMillis } }
    val activeProg = remember(ordered, now) {
        ordered.firstOrNull { now in it.startMillis until it.endMillis }
            ?: ordered.firstOrNull { it.endMillis > now }
    }
    val locale = LocalConfiguration.current.locales[0]
    val timeFmt = remember(locale) { SimpleDateFormat("HH:mm", locale) }

    Dialog(
        onDismissRequest = { onAction(AppAction.CloseEpg) },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = floatingBg,
            modifier = Modifier
                .fillMaxSize()
                .testTag("everycine-channel-detail"),
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item(key = "channel_top_back") {
                    Box(Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF141B2B))
                                .clickable { onAction(AppAction.CloseEpg) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("←", color = floatingWhite, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(top = 12.dp)
                                .size(220.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(Brush.verticalGradient(listOf(Color(0xFF1D283E), Color(0xFF121A2B))))
                                .background(
                                    Brush.radialGradient(
                                        colors = listOf(
                                            Color(0xFF8A9BB8).copy(alpha = 0.58f),
                                            Color(0xFF435470).copy(alpha = 0.25f),
                                            Color.Transparent,
                                        ),
                                        radius = 300f,
                                    ),
                                )
                                .border(1.dp, Color(0xFF232E45), RoundedCornerShape(24.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            EveryCineArtwork(
                                rawUrl = entry.logo,
                                title = entry.name,
                                kind = entry.kind,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                isBanner = true,
                                compactPlaceholder = true,
                            )
                        }
                    }
                }

                item(key = "channel_title_and_actions") {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text(
                            text = entry.name,
                            color = floatingWhite,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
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
                                    .background(floatingCyan)
                                    .clickable {
                                        onAction(AppAction.Play(entry))
                                        onAction(AppAction.CloseEpg)
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("▶  Reproduzir", color = Color(0xFF041421), fontSize = 15.sp, fontWeight = FontWeight.Bold)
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
                                    color = if (favorite) floatingCyan else floatingWhite,
                                    fontSize = 22.sp,
                                )
                            }
                        }
                    }
                }

                if (loading) {
                    item(key = "epg_loading") {
                        LinearProgressIndicator(Modifier.fillMaxWidth(), color = floatingCyan)
                    }
                }

                if (activeProg != null) {
                    item(key = "epg_now_on_tv") {
                        val dur = (activeProg.endMillis - activeProg.startMillis).coerceAtLeast(1L)
                        val progress = ((now - activeProg.startMillis).toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                        val pct = (progress * 100).toInt()
                        Surface(
                            color = Color(0xFF131A29),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, Color(0xFF232E45), RoundedCornerShape(18.dp)),
                        ) {
                            Column(
                                Modifier.fillMaxWidth().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text("📺  Agora na TV", color = floatingCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text(activeProg.title, color = floatingWhite, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        "${timeFmt.format(Date(activeProg.startMillis))} – ${timeFmt.format(Date(activeProg.endMillis))}",
                                        color = floatingGrey,
                                        fontSize = 12.sp,
                                    )
                                    Text("$pct%", color = floatingCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                LinearProgressIndicator(
                                    progress = { progress },
                                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                                    color = floatingCyan,
                                    trackColor = Color(0xFF242E44),
                                )
                            }
                        }
                    }
                }

                item(key = "epg_schedule_header") {
                    Text("📅  Programação", color = floatingWhite, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }

                if (ordered.isEmpty() && !loading) {
                    item(key = "epg_empty") {
                        Text(
                            "Programação indisponível no momento para este canal.",
                            color = floatingGrey,
                            fontSize = 13.sp,
                        )
                    }
                } else {
                    items(ordered.take(24), key = { "${it.startMillis}_${it.title}" }) { prog ->
                        Surface(
                            color = Color(0xFF121826),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, Color(0xFF1E273B), RoundedCornerShape(14.dp)),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        timeFmt.format(Date(prog.startMillis)),
                                        color = floatingWhite,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        timeFmt.format(Date(prog.endMillis)),
                                        color = floatingGrey,
                                        fontSize = 11.sp,
                                    )
                                }
                                Box(Modifier.width(2.dp).height(30.dp).background(Color(0xFF283550)))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        prog.title,
                                        color = floatingWhite,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (prog.description.isNotBlank()) {
                                        Text(
                                            prog.description,
                                            color = floatingGrey,
                                            fontSize = 12.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Aba Favoritos dedicada para a barra flutuante inferior.
 */
@Composable
internal fun EveryCineFavoritesScreen(
    state: AppUiState,
    onAction: (AppAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val favorites = remember(state.entries, state.favoriteIds) {
        state.entries.filter { it.id in state.favoriteIds }.distinctBy { it.id }
    }
    if (favorites.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp)
                .testTag("everycine-favorites-screen"),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("♥", fontSize = 36.sp, color = floatingCyan.copy(alpha = 0.7f))
                Text("Sua lista de favoritos está vazia", color = floatingWhite, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(
                    "Toque no coração em qualquer filme, série ou canal ao vivo para salvar aqui.",
                    color = floatingGrey,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                )
            }
        }
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 128.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 108.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier
            .fillMaxSize()
            .testTag("everycine-favorites-screen"),
    ) {
        gridItems(favorites, key = { it.id }) { entry ->
            Surface(
                color = Color(0xFF141824),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        when (entry.kind) {
                            MediaKind.LIVE -> onAction(AppAction.OpenEpg(entry))
                            MediaKind.MOVIE -> onAction(AppAction.OpenMovie(entry))
                            MediaKind.SERIES -> onAction(AppAction.OpenSeries(entry))
                            else -> onAction(AppAction.Play(entry))
                        }
                    },
            ) {
                Column {
                    EveryCineArtwork(
                        rawUrl = entry.logo,
                        title = entry.name,
                        kind = entry.kind,
                        contentScale = if (entry.kind == MediaKind.LIVE) ContentScale.Fit else ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(if (entry.kind == MediaKind.LIVE) 1f else 2f / 3f),
                        compactPlaceholder = true,
                    )
                    Text(
                        text = entry.name,
                        color = floatingWhite,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}
