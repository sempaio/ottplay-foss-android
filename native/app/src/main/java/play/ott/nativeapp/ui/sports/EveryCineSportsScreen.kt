package play.ott.nativeapp.ui.sports

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import play.ott.nativeapp.core.MediaEntry
import play.ott.nativeapp.core.MediaKind
import play.ott.nativeapp.sports.SportCategory
import play.ott.nativeapp.sports.SportsDayFilter
import play.ott.nativeapp.sports.SportsEvent
import play.ott.nativeapp.sports.SportsMatcher
import play.ott.nativeapp.sports.SportsViewModel
import play.ott.nativeapp.ui.AppAction
import play.ott.nativeapp.ui.AppUiState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val sportsBgTop = Color(0xFF0A1428)
private val sportsBgMid = Color(0xFF070C17)
private val sportsBgBottom = Color(0xFF050506)
private val sportsCardBg = Color(0xFF131A29)
private val sportsCyan = Color(0xFF33D4FF)
private val sportsAccentPink = Color(0xFFFF4D8D)
private val sportsWhite = Color(0xFFF7F7F8)
private val sportsMuted = Color(0xFFA6B0C3)

private val sportsBgBrush = Brush.verticalGradient(listOf(sportsBgTop, sportsBgMid, sportsBgBottom))
private val stadiumScrimBrush = Brush.verticalGradient(
    colors = listOf(
        Color(0xA6070C17),
        Color(0x45070C17),
        Color(0xEE070C17),
    ),
)
private val stadiumLiveBorderBrush = Brush.linearGradient(listOf(sportsAccentPink, sportsCyan))
private val sportsChannelLogoGlow = Brush.radialGradient(
    colors = listOf(Color(0xFFEDF4FF), Color(0xFF9EB3CE)),
)
private val stadiumCardShape = RoundedCornerShape(24.dp)
private val sportsChannelCardShape = RoundedCornerShape(14.dp)
private val sportsChannelLogoShape = RoundedCornerShape(10.dp)
private val saoPauloZone: ZoneId = ZoneId.of("America/Sao_Paulo")
private val sportsTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val sportsDateTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM HH:mm")

@Composable
internal fun EveryCineSportsScreen(
    state: AppUiState,
    sportsViewModel: SportsViewModel,
    isActivePage: Boolean,
    onAction: (AppAction) -> Unit,
    onPlayChannel: (MediaEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val uiState by sportsViewModel.uiState.collectAsState()
    val requestedGroupIds = remember(state.selectedSourceId) { mutableStateListOf<String>() }

    // Garante carregamento lazy das categorias esportivas ao vivo quando o usuário abre a aba Futebol
    LaunchedEffect(isActivePage, state.xtreamGroups, state.selectedSourceId) {
        if (!isActivePage || state.xtreamGroups.isEmpty()) return@LaunchedEffect
        val missingIds = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val liveGroups = state.xtreamGroups.filter { it.kind == MediaKind.LIVE && it.name.isNotBlank() }
            val sportsGroups = liveGroups.filter { SportsMatcher.isSportsCategoryName(it.name) }
            val targetGroups = if (sportsGroups.isNotEmpty()) sportsGroups else liveGroups.take(4)
            val loadedLiveGroups = HashSet<String>(64)
            for (entry in state.entries) {
                if (entry.kind == MediaKind.LIVE) {
                    val g = entry.group.trim().lowercase()
                    if (g.isNotEmpty()) loadedLiveGroups.add(g)
                }
            }
            targetGroups
                .filter { g -> g.id !in requestedGroupIds && g.name.trim().lowercase() !in loadedLiveGroups }
                .map { it.id }
                .distinct()
        }
        if (missingIds.isNotEmpty()) {
            requestedGroupIds.addAll(missingIds)
            onAction(AppAction.OpenXtreamGroups(MediaKind.LIVE, missingIds))
        }
    }

    LaunchedEffect(isActivePage, state.entries) {
        if (!isActivePage) return@LaunchedEffect
        sportsViewModel.updateCatalogChannels(state.entries)
    }

    LaunchedEffect(isActivePage) {
        if (isActivePage && uiState.events.isEmpty()) {
            sportsViewModel.loadSports(forceRefresh = false)
        }
    }

    val filteredEvents = remember(uiState.events, uiState.selectedCategory, uiState.selectedDay) {
        uiState.filteredEvents
    }
    val liveCount = remember(filteredEvents) { filteredEvents.count { it.isLive } }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(sportsBgBrush)
            .testTag("everycine-sports-screen"),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 12.dp, bottom = 124.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Cabeçalho
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        val showingOtherSports = uiState.selectedCategory == SportCategory.OTHER
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(if (showingOtherSports) "🏆" else "⚽", fontSize = 22.sp)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (showingOtherSports) "Outros Esportes" else "Futebol",
                                color = sportsWhite,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                            if (liveCount > 0) {
                                Spacer(Modifier.width(10.dp))
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = sportsAccentPink.copy(alpha = 0.22f),
                                    border = BorderStroke(1.dp, sportsAccentPink),
                                ) {
                                    Text(
                                        text = "$liveCount AO VIVO",
                                        color = sportsAccentPink,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Placares, classificação, escalações e transmissão nos seus canais",
                            fontSize = 12.sp,
                            color = sportsMuted,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(sportsCardBg)
                            .border(1.dp, Color(0xFF232E45), CircleShape)
                            .clickable {
                                sportsViewModel.loadSports(forceRefresh = true)
                                Toast.makeText(context, "Atualizando jogos...", Toast.LENGTH_SHORT).show()
                            }
                            .testTag("everycine-sports-refresh"),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (uiState.isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = sportsCyan,
                            )
                        } else {
                            Text("↻", color = sportsCyan, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Filtros de dia: Ontem | Hoje | Amanhã | Próximos
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(SportsDayFilter.entries) { day ->
                        val selected = uiState.selectedDay == day
                        FilterChip(
                            selected = selected,
                            onClick = { sportsViewModel.selectDay(day) },
                            leadingIcon = {
                                Text(
                                    text = if (day == SportsDayFilter.YESTERDAY) "↺" else "📅",
                                    fontSize = 13.sp,
                                    color = if (selected) Color(0xFF002430) else sportsMuted,
                                )
                            },
                            label = {
                                Text(
                                    text = day.labelPt,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                )
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = sportsCyan,
                                selectedLabelColor = Color(0xFF002430),
                                containerColor = sportsCardBg,
                                labelColor = sportsMuted,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = Color(0xFF232E45),
                                selectedBorderColor = sportsCyan,
                            ),
                        )
                    }
                }
            }

            // Filtros de modalidade: Futebol (padrão) | Outros (demais esportes)
            item {
                val modalityTabs = remember { listOf(SportCategory.SOCCER, SportCategory.OTHER) }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(modalityTabs) { category ->
                        val selected = uiState.selectedCategory == category
                        FilterChip(
                            selected = selected,
                            onClick = { sportsViewModel.selectCategory(category) },
                            leadingIcon = {
                                Text(
                                    text = if (category == SportCategory.SOCCER) "⚽" else "🏆",
                                    fontSize = 13.sp,
                                )
                            },
                            label = {
                                Text(
                                    text = category.labelPt,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = sportsAccentPink.copy(alpha = 0.22f),
                                selectedLabelColor = sportsAccentPink,
                                containerColor = sportsCardBg,
                                labelColor = sportsMuted,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = Color(0xFF232E45),
                                selectedBorderColor = sportsAccentPink,
                            ),
                        )
                    }
                }
            }

            // Lista / Carrossel de partidas do dia selecionado
            if (filteredEvents.isNotEmpty()) {
                item {
                    SportsSectionHeader(
                        title = when (uiState.selectedDay) {
                            SportsDayFilter.YESTERDAY -> "Resultados de Ontem (${filteredEvents.size})"
                            SportsDayFilter.TODAY -> "Jogos de Hoje (${filteredEvents.size})"
                            SportsDayFilter.TOMORROW -> "Jogos de Amanhã (${filteredEvents.size})"
                            SportsDayFilter.UPCOMING -> "Próximos Jogos (${filteredEvents.size})"
                        },
                        accent = if (liveCount > 0) sportsAccentPink else sportsCyan,
                    )
                }
                item {
                    val orderedEvents = remember(filteredEvents, uiState.followedTeams) {
                        if (uiState.followedTeams.isEmpty()) {
                            filteredEvents.take(40)
                        } else {
                            filteredEvents.sortedByDescending { ev ->
                                uiState.followedTeams.contains(ev.homeTeam) || uiState.followedTeams.contains(ev.awayTeam)
                            }.take(40)
                        }
                    }
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        items(orderedEvents, key = { it.id }, contentType = { "match_card" }) { event ->
                            StadiumMatchCard(
                                event = event,
                                onWatch = {
                                    when {
                                        event.matchedChannels.size == 1 -> onPlayChannel(event.matchedChannels.first())
                                        else -> sportsViewModel.openMatchDetail(event)
                                    }
                                },
                                onDetails = { sportsViewModel.openMatchDetail(event) },
                            )
                        }
                    }
                }
            } else if (!uiState.isLoading) {
                item {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp),
                        color = sportsCardBg,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, Color(0xFF232E45)),
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = uiState.errorMessage
                                    ?: "Nenhuma partida encontrada para este filtro. Tente outro dia ou modalidade.",
                                fontSize = 14.sp,
                                color = sportsMuted,
                            )
                            if (uiState.errorMessage != null) {
                                TextButton(
                                    onClick = { sportsViewModel.loadSports(forceRefresh = true) },
                                    contentPadding = PaddingValues(0.dp),
                                ) {
                                    Text("Tentar novamente", color = sportsCyan, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            // Canais de Esportes reais do catálogo
            item {
                SportsSectionHeader(
                    title = "Canais de Futebol e Esportes (${uiState.sportsChannels.size})",
                    accent = sportsCyan,
                )
            }

            if (uiState.sportsChannels.isEmpty()) {
                item {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp),
                        color = sportsCardBg,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, Color(0xFF232E45)),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text("📺", fontSize = 28.sp)
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = if (state.isBusy) {
                                    "Carregando canais esportivos do seu catálogo..."
                                } else {
                                    "Nenhum canal esportivo carregado no catálogo atual."
                                },
                                fontSize = 14.sp,
                                color = sportsMuted,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            } else {
                items(uiState.sportsChannels, key = { it.id }, contentType = { "channel_row" }) { channel ->
                    SportsChannelRow(
                        channel = channel,
                        onClick = { onPlayChannel(channel) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SportsSectionHeader(title: String, accent: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(18.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(accent),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = title,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = sportsWhite,
        )
    }
}

@Composable
private fun StadiumMatchCard(
    event: SportsEvent,
    onWatch: () -> Unit,
    onDetails: () -> Unit,
) {
    val context = LocalContext.current
    val homeColor = remember(event.homeColorHex) { parseHexColorOrDefault(event.homeColorHex, sportsCyan) }
    val awayColor = remember(event.awayColorHex) { parseHexColorOrDefault(event.awayColorHex, sportsAccentPink) }
    val cardGradient = remember(homeColor, awayColor) {
        Brush.horizontalGradient(
            listOf(
                homeColor.copy(alpha = 0.42f),
                Color(0xFF0A1222),
                awayColor.copy(alpha = 0.42f),
            ),
        )
    }
    val borderBrush = remember(event.isLive, homeColor, awayColor) {
        if (event.isLive) stadiumLiveBorderBrush
        else Brush.linearGradient(listOf(homeColor.copy(alpha = 0.65f), awayColor.copy(alpha = 0.65f)))
    }
    val hasPlayerPhotos = !event.homePlayerImageUrl.isNullOrBlank() || !event.awayPlayerImageUrl.isNullOrBlank()
    val fanartRequest = remember(context, event.venueFanartUrl) {
        event.venueFanartUrl?.takeIf { it.isNotBlank() }?.let {
            ImageRequest.Builder(context).data(it).size(384, 240).precision(Precision.INEXACT).crossfade(false).build()
        }
    }
    val homeVisualUrl = event.homePlayerImageUrl?.takeIf { it.isNotBlank() } ?: event.homeLogo?.takeIf { it.isNotBlank() }
    val homeVisualIsPlayer = !event.homePlayerImageUrl.isNullOrBlank()
    val homeVisualRequest = remember(context, homeVisualUrl, homeVisualIsPlayer) {
        homeVisualUrl?.let {
            val w = if (homeVisualIsPlayer) 220 else 192
            val h = if (homeVisualIsPlayer) 260 else 192
            ImageRequest.Builder(context).data(it).size(w, h).precision(Precision.INEXACT).crossfade(false).build()
        }
    }
    val awayVisualUrl = event.awayPlayerImageUrl?.takeIf { it.isNotBlank() } ?: event.awayLogo?.takeIf { it.isNotBlank() }
    val awayVisualIsPlayer = !event.awayPlayerImageUrl.isNullOrBlank()
    val awayVisualRequest = remember(context, awayVisualUrl, awayVisualIsPlayer) {
        awayVisualUrl?.let {
            val w = if (awayVisualIsPlayer) 220 else 192
            val h = if (awayVisualIsPlayer) 260 else 192
            ImageRequest.Builder(context).data(it).size(w, h).precision(Precision.INEXACT).crossfade(false).build()
        }
    }

    Surface(
        modifier = Modifier
            .width(332.dp)
            .clip(stadiumCardShape)
            .border(1.3.dp, borderBrush, stadiumCardShape)
            .clickable(onClick = onWatch),
        color = Color(0xFF091120),
        shape = stadiumCardShape,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 216.dp)
                .background(cardGradient),
        ) {
            if (fanartRequest != null) {
                AsyncImage(
                    model = fanartRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .matchParentSize()
                        .alpha(0.22f),
                )
            }

            if (homeVisualRequest != null) {
                if (homeVisualIsPlayer) {
                    AsyncImage(
                        model = homeVisualRequest,
                        contentDescription = event.homePlayerName,
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                        modifier = Modifier
                            .width(126.dp)
                            .height(148.dp)
                            .align(Alignment.BottomStart)
                            .alpha(0.92f),
                    )
                } else {
                    AsyncImage(
                        model = homeVisualRequest,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(136.dp)
                            .align(Alignment.CenterStart)
                            .alpha(0.15f),
                    )
                }
            }

            if (awayVisualRequest != null) {
                if (awayVisualIsPlayer) {
                    AsyncImage(
                        model = awayVisualRequest,
                        contentDescription = event.awayPlayerName,
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                        modifier = Modifier
                            .width(126.dp)
                            .height(148.dp)
                            .align(Alignment.BottomEnd)
                            .alpha(0.92f),
                    )
                } else {
                    AsyncImage(
                        model = awayVisualRequest,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(136.dp)
                            .align(Alignment.CenterEnd)
                            .alpha(0.15f),
                    )
                }
            }

            // Scrim para manter placar, nomes e rodapé legíveis sobre as fotos dos atletas
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(stadiumScrimBrush),
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = event.leagueName,
                        fontSize = 12.sp,
                        color = sportsCyan,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (event.isLive) sportsAccentPink.copy(alpha = 0.25f) else Color(0xFF1A2D4A),
                    ) {
                        Text(
                            text = if (event.isLive) {
                                translateSportsStatus(event.statusText).ifBlank { "AO VIVO" }
                            } else {
                                formatDayAndTimeBr(event.startTimeIso) ?: translateSportsStatus(event.statusText)
                            },
                            color = if (event.isLive) sportsAccentPink else Color(0xFFE7F0FC),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }

                Spacer(Modifier.height(if (hasPlayerPhotos) 22.dp else 16.dp))

                if (event.awayTeam.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        TeamBadgeColumn(
                            name = event.homeTeam,
                            logoUrl = event.homeLogo,
                            record = event.homeRecord,
                            accent = homeColor,
                            compact = hasPlayerPhotos,
                            modifier = Modifier.weight(1f),
                        )

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(horizontal = 8.dp),
                        ) {
                            if (event.isLive || event.isCompleted) {
                                Text(
                                    text = "${event.homeScore ?: "0"} × ${event.awayScore ?: "0"}",
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (event.isLive) sportsCyan else Color.White,
                                )
                            } else {
                                Surface(
                                    shape = CircleShape,
                                    color = Color(0xCC0C1628),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                                ) {
                                    Text(
                                        text = "VS",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = sportsWhite,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }

                        TeamBadgeColumn(
                            name = event.awayTeam,
                            logoUrl = event.awayLogo,
                            record = event.awayRecord,
                            accent = awayColor,
                            compact = hasPlayerPhotos,
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else {
                    Text(
                        text = event.title,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                }

                val featuredPlayers = listOfNotNull(
                    event.homePlayerName?.takeIf { it.isNotBlank() },
                    event.awayPlayerName?.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
                if (featuredPlayers.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = featuredPlayers,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White.copy(alpha = 0.78f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    val matched = event.matchedChannels.firstOrNull()
                    if (matched != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(sportsCyan.copy(alpha = 0.2f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("▶", color = sportsCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (event.matchedChannels.size > 1) {
                                    "${matched.name} (+${event.matchedChannels.size - 1})"
                                } else {
                                    matched.name
                                },
                                fontSize = 12.sp,
                                color = sportsCyan,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    } else {
                        Text(
                            text = "Não encontrado nos seus canais",
                            fontSize = 11.sp,
                            color = sportsMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    TextButton(
                        onClick = onDetails,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = "Detalhes",
                            color = sportsAccentPink,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TeamBadgeColumn(
    name: String,
    logoUrl: String?,
    record: String?,
    accent: Color,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val context = LocalContext.current
    val badgeSize = if (compact) 42.dp else 56.dp
    val logoSize = if (compact) 28.dp else 40.dp
    val logoRequest = remember(context, logoUrl) {
        logoUrl?.takeIf { it.isNotBlank() }?.let {
            ImageRequest.Builder(context).data(it).size(128, 128).precision(Precision.INEXACT).crossfade(false).build()
        }
    }
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(badgeSize)
                .clip(CircleShape)
                .background(Color(0xFFEAF2FF))
                .border(2.dp, accent.copy(alpha = 0.85f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (logoRequest != null) {
                AsyncImage(
                    model = logoRequest,
                    contentDescription = name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(logoSize)
                        .padding(2.dp),
                )
            } else {
                Text("⚽", fontSize = if (compact) 18.sp else 24.sp)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = name,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        if (!record.isNullOrBlank()) {
            Text(
                text = record,
                fontSize = 11.sp,
                color = sportsMuted,
                maxLines = 1,
            )
        }
    }
}

internal fun parseHexColorOrDefault(hex: String?, fallback: Color): Color {
    val clean = hex?.trim()?.removePrefix("#").orEmpty()
    if (clean.length != 6) return fallback
    return runCatching { Color(("FF$clean").toLong(16)) }.getOrElse { fallback }
}

@Composable
private fun SportsChannelRow(
    channel: MediaEntry,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val logoRequest = remember(context, channel.logo) {
        channel.logo.takeIf { it.isNotBlank() }?.let {
            ImageRequest.Builder(context).data(it).size(128, 128).precision(Precision.INEXACT).crossfade(false).build()
        }
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .clip(sportsChannelCardShape)
            .clickable(onClick = onClick),
        color = sportsCardBg,
        shape = sportsChannelCardShape,
        border = BorderStroke(1.dp, Color(0xFF232E45)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(sportsChannelLogoShape)
                    .background(sportsChannelLogoGlow),
                contentAlignment = Alignment.Center,
            ) {
                if (logoRequest != null) {
                    AsyncImage(
                        model = logoRequest,
                        contentDescription = channel.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(4.dp),
                    )
                } else {
                    Text("📺", fontSize = 18.sp)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = channel.name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = sportsWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = channel.group.ifBlank { "Transmissão autorizada STARLINK" },
                    fontSize = 11.sp,
                    color = sportsCyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text("▶", color = sportsCyan, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}

internal fun translateSportsStatus(raw: String): String {
    val trimmed = raw.trim()
    return when (trimmed.lowercase()) {
        "scheduled" -> "Agendado"
        "in progress" -> "Em andamento"
        "halftime", "ht" -> "Intervalo"
        "ft", "final", "full time" -> "Encerrado"
        "postponed" -> "Adiado"
        else -> trimmed
    }
}

internal fun formatDayAndTimeBr(iso: String?): String? {
    if (iso.isNullOrBlank()) return null
    return runCatching {
        val dt = Instant.parse(iso).atZone(saoPauloZone)
        val today = LocalDate.now(saoPauloZone)
        val time = sportsTimeFormatter.format(dt)
        when (dt.toLocalDate()) {
            today -> "Hoje $time"
            today.plusDays(1) -> "Amanhã $time"
            today.minusDays(1) -> "Ontem $time"
            else -> sportsDateTimeFormatter.format(dt)
        }
    }.getOrNull()
}
