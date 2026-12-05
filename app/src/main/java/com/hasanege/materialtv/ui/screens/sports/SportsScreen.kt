package com.hasanege.materialtv.ui.screens.sports

import android.content.Intent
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.hasanege.materialtv.HomeViewModel
import com.hasanege.materialtv.PlayerActivity
import com.hasanege.materialtv.UiState
import com.hasanege.materialtv.data.M3uRepository
import com.hasanege.materialtv.model.LiveStream
import com.hasanege.materialtv.network.SessionManager
import com.hasanege.materialtv.sports.SportCategory
import com.hasanege.materialtv.sports.SportsDayFilter
import com.hasanege.materialtv.sports.SportsEvent
import com.hasanege.materialtv.sports.SportsViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SportsScreen(
    homeViewModel: HomeViewModel,
    sportsViewModel: SportsViewModel
) {
    val context = LocalContext.current
    val uiState by sportsViewModel.uiState.collectAsState()
    val liveState = homeViewModel.liveState
    val liveCategories = homeViewModel.liveCategories
    val safeTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    var selectedEventForChannels by remember { mutableStateOf<SportsEvent?>(null) }

    LaunchedEffect(liveState, liveCategories) {
        val streams = (liveState as? UiState.Success)?.data.orEmpty()
        sportsViewModel.updateCatalogChannels(streams, liveCategories)
    }

    LaunchedEffect(Unit) {
        sportsViewModel.loadSports(forceRefresh = false)
    }

    fun openChannel(channel: LiveStream) {
        val channelId = channel.streamId ?: return
        val streamUrl = if (SessionManager.loginType == SessionManager.LoginType.M3U) {
            M3uRepository.getStreamUrl(channelId)
        } else {
            SessionManager.buildStreamUrl("live", channelId, "ts")
        }
        if (!streamUrl.isNullOrBlank()) {
            val intent = Intent(context, PlayerActivity::class.java).apply {
                putExtra("url", streamUrl)
                putExtra("TITLE", channel.name ?: "Esportes ao Vivo")
                putExtra("LIVE_STREAM_ID", channelId)
                putExtra("STREAM_ICON", channel.streamIcon)
            }
            context.startActivity(intent)
        }
    }

    val starlinkCyan = MaterialTheme.colorScheme.primary
    val starlinkMagenta = MaterialTheme.colorScheme.tertiary
    val bgBrush = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF0A1428),
            MaterialTheme.colorScheme.background,
            Color(0xFF050913)
        )
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgBrush)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = safeTopPadding + 16.dp,
                bottom = 128.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header STARLINK Esportes
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.SportsSoccer,
                                contentDescription = null,
                                tint = starlinkCyan,
                                modifier = Modifier.size(26.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "Esportes",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            if (uiState.liveEvents.isNotEmpty()) {
                                Spacer(Modifier.width(10.dp))
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = starlinkMagenta.copy(alpha = 0.22f),
                                    border = BorderStroke(1.dp, starlinkMagenta)
                                ) {
                                    Text(
                                        text = "${uiState.liveEvents.size} AO VIVO",
                                        color = starlinkMagenta,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Placares, seus times e onde os jogos passam nos seus canais",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        IconButton(onClick = { sportsViewModel.loadSports(forceRefresh = true) }) {
                            if (uiState.isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = starlinkCyan
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Atualizar",
                                    tint = starlinkCyan
                                )
                            }
                        }
                    }
                }
            }

            // Day Filter Pills: Ontem | Hoje | Amanhã | Próximos
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(SportsDayFilter.entries) { day ->
                        val selected = uiState.selectedDay == day
                        FilterChip(
                            selected = selected,
                            onClick = { sportsViewModel.selectDay(day) },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (day == SportsDayFilter.YESTERDAY) {
                                        Icons.Rounded.History
                                    } else {
                                        Icons.Rounded.CalendarToday
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = day.labelPt,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = starlinkCyan,
                                selectedLabelColor = Color(0xFF002430),
                                selectedLeadingIconColor = Color(0xFF002430),
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                iconColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                                selectedBorderColor = starlinkCyan
                            )
                        )
                    }
                }
            }

            // Sport category filter chips
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(SportCategory.entries) { category ->
                        val selected = uiState.selectedCategory == category
                        FilterChip(
                            selected = selected,
                            onClick = { sportsViewModel.selectCategory(category) },
                            label = {
                                Text(
                                    text = category.labelPt,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = starlinkMagenta.copy(alpha = 0.22f),
                                selectedLabelColor = starlinkMagenta,
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                                selectedBorderColor = starlinkMagenta
                            )
                        )
                    }
                }
            }

            // Stadium Hero Match Cards Carousel / List for selected day
            if (uiState.filteredEvents.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = when (uiState.selectedDay) {
                            SportsDayFilter.YESTERDAY -> "Resultados de Ontem (${uiState.filteredEvents.size})"
                            SportsDayFilter.TODAY -> "Jogos de Hoje (${uiState.filteredEvents.size})"
                            SportsDayFilter.TOMORROW -> "Jogos de Amanhã (${uiState.filteredEvents.size})"
                            SportsDayFilter.UPCOMING -> "Próximos Jogos (${uiState.filteredEvents.size})"
                        },
                        accent = if (uiState.liveEvents.isNotEmpty()) starlinkMagenta else starlinkCyan
                    )
                }
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(uiState.filteredEvents.take(40), key = { it.id }) { event ->
                            StadiumMatchCard(
                                event = event,
                                onWatch = {
                                    when {
                                        event.matchedChannels.size == 1 -> openChannel(event.matchedChannels.first())
                                        else -> selectedEventForChannels = event
                                    }
                                },
                                onDetails = { selectedEventForChannels = event }
                            )
                        }
                    }
                }
            } else if (!uiState.isLoading) {
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Text(
                            text = "Nenhuma partida encontrada para este filtro. Tente outro dia ou modalidade.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(18.dp)
                        )
                    }
                }
            }

            // Real M81 Sports Channels Section
            item {
                SectionHeader(
                    title = "Canais de Esportes (${uiState.sportsChannels.size})",
                    accent = starlinkCyan
                )
            }

            if (uiState.sportsChannels.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tv,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(36.dp)
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Nenhum canal esportivo carregado no catálogo atual.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                items(uiState.sportsChannels, key = { it.streamId ?: (it.name ?: "ch").hashCode() }) { channel ->
                    SportsChannelRow(
                        channel = channel,
                        onClick = { openChannel(channel) }
                    )
                }
            }
        }
    }

    // Match Details + Channel Selector Bottom Sheet
    val activeEvent = selectedEventForChannels
    if (activeEvent != null) {
        val candidates = activeEvent.matchedChannels.ifEmpty { uiState.sportsChannels.take(15) }
        ModalBottomSheet(
            onDismissRequest = { selectedEventForChannels = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text(
                    text = activeEvent.leagueName,
                    style = MaterialTheme.typography.labelLarge,
                    color = starlinkCyan,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = activeEvent.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (activeEvent.broadcasts.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Transmissão oficial: ${activeEvent.broadcasts.joinToString(", ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = starlinkMagenta
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (activeEvent.matchedChannels.isNotEmpty()) {
                        "Canais disponíveis no seu plano M81:"
                    } else {
                        "Não identificado automaticamente; escolha um canal esportivo do seu plano:"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(14.dp))
                LazyColumn(
                    modifier = Modifier.height(280.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(candidates, key = { it.streamId ?: (it.name ?: "c").hashCode() }) { ch ->
                        SportsChannelRow(
                            channel = ch,
                            onClick = {
                                selectedEventForChannels = null
                                openChannel(ch)
                            },
                            horizontalPadding = 0.dp
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, accent: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(18.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(accent)
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}

@Composable
private fun StadiumMatchCard(
    event: SportsEvent,
    onWatch: () -> Unit,
    onDetails: () -> Unit
) {
    val context = LocalContext.current
    val cyan = MaterialTheme.colorScheme.primary
    val magenta = MaterialTheme.colorScheme.tertiary
    val cardGradient = if (event.isLive) {
        Brush.linearGradient(listOf(Color(0xFF1A1030), Color(0xFF0E1D38), Color(0xFF091426)))
    } else {
        Brush.linearGradient(listOf(Color(0xFF10203B), Color(0xFF0B162B), Color(0xFF091120)))
    }
    val borderBrush = if (event.isLive) {
        Brush.linearGradient(listOf(magenta, cyan))
    } else {
        Brush.linearGradient(listOf(cyan.copy(alpha = 0.45f), magenta.copy(alpha = 0.3f)))
    }

    Card(
        modifier = Modifier
            .width(328.dp)
            .clip(RoundedCornerShape(24.dp))
            .border(1.2.dp, borderBrush, RoundedCornerShape(24.dp))
            .clickable(onClick = onWatch),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        shape = RoundedCornerShape(24.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(cardGradient)
        ) {
            // Giant watermarked crests in background (left & right)
            if (!event.homeLogo.isNullOrBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(context).data(event.homeLogo).crossfade(true).build(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(160.dp)
                        .align(Alignment.CenterStart)
                        .alpha(0.11f)
                )
            }
            if (!event.awayLogo.isNullOrBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(context).data(event.awayLogo).crossfade(true).build(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(160.dp)
                        .align(Alignment.CenterEnd)
                        .alpha(0.11f)
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                // Top bar: League + Time/Live Pill
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = event.leagueName,
                        style = MaterialTheme.typography.labelLarge,
                        color = cyan,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (event.isLive) magenta.copy(alpha = 0.25f) else Color(0xFF1A2D4A)
                    ) {
                        Text(
                            text = if (event.isLive) {
                                translateSportsStatus(event.statusText).ifBlank { "AO VIVO" }
                            } else {
                                formatDayAndTimeBr(event.startTimeIso) ?: translateSportsStatus(event.statusText)
                            },
                            color = if (event.isLive) magenta else Color(0xFFE7F0FC),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))

                // Center: Home Crest/Name  VS / Score  Away Crest/Name
                if (event.awayTeam.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        TeamBadgeColumn(
                            name = event.homeTeam,
                            logoUrl = event.homeLogo,
                            record = event.homeRecord,
                            accent = cyan,
                            modifier = Modifier.weight(1f)
                        )

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        ) {
                            if (event.isLive || event.isCompleted) {
                                Text(
                                    text = "${event.homeScore ?: "0"} × ${event.awayScore ?: "0"}",
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (event.isLive) cyan else Color.White
                                )
                            } else {
                                Text(
                                    text = "VS",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        TeamBadgeColumn(
                            name = event.awayTeam,
                            logoUrl = event.awayLogo,
                            record = event.awayRecord,
                            accent = magenta,
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    Text(
                        text = event.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                }

                Spacer(Modifier.height(18.dp))

                // Bottom bar: Matched M81 channel + Detalhes button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val matched = event.matchedChannels.firstOrNull()
                    if (matched != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(cyan.copy(alpha = 0.2f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Assistir",
                                    tint = cyan,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = matched.name ?: "Canal disponível",
                                style = MaterialTheme.typography.labelMedium,
                                color = cyan,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        Text(
                            text = "Não encontrado nos seus canais",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    TextButton(
                        onClick = onDetails,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "Detalhes",
                            color = magenta,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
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
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(Color(0xFFEAF2FF))
                .border(2.dp, accent.copy(alpha = 0.7f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (!logoUrl.isNullOrBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(context).data(logoUrl).crossfade(true).build(),
                    contentDescription = name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(40.dp)
                        .padding(2.dp)
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.SportsSoccer,
                    contentDescription = null,
                    tint = Color(0xFF0A1428),
                    modifier = Modifier.size(28.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        if (!record.isNullOrBlank()) {
            Text(
                text = record,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SportsChannelRow(
    channel: LiveStream,
    onClick: () -> Unit,
    horizontalPadding: androidx.compose.ui.unit.Dp = 20.dp
) {
    val context = LocalContext.current
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                if (!channel.streamIcon.isNullOrBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(channel.streamIcon)
                            .crossfade(true)
                            .build(),
                        contentDescription = channel.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(4.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Tv,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = channel.name ?: "Canal Esportivo",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Transmissão autorizada STARLINK",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = "Assistir",
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}

private fun translateSportsStatus(raw: String): String {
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

private fun formatDayAndTimeBr(iso: String?): String? {
    if (iso.isNullOrBlank()) return null
    return runCatching {
        val zone = ZoneId.of("America/Sao_Paulo")
        val dt = Instant.parse(iso).atZone(zone)
        val today = LocalDate.now(zone)
        val time = DateTimeFormatter.ofPattern("HH:mm").format(dt)
        when (dt.toLocalDate()) {
            today -> "Hoje $time"
            today.plusDays(1) -> "Amanhã $time"
            today.minusDays(1) -> "Ontem $time"
            else -> DateTimeFormatter.ofPattern("dd/MM HH:mm").format(dt)
        }
    }.getOrNull()
}
