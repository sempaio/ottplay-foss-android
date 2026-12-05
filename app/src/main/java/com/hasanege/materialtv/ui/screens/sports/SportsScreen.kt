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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.hasanege.materialtv.sports.SportsEvent
import com.hasanege.materialtv.sports.SportsViewModel
import java.time.Instant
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
            val base = SessionManager.serverUrl?.trimEnd('/') ?: return
            "$base/live/${SessionManager.username}/${SessionManager.password}/$channelId.ts"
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
                bottom = 112.dp
            ),
            verticalArrangement = Arrangement.spacedBy(20.dp)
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
                                    color = starlinkMagenta.copy(alpha = 0.2f),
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
                            text = "Jogos em andamento, agenda e canais esportivos do seu plano",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    IconButton(onClick = { sportsViewModel.loadSports(forceRefresh = true) }) {
                        if (uiState.isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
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
                                selectedContainerColor = starlinkCyan.copy(alpha = 0.2f),
                                selectedLabelColor = starlinkCyan,
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                selectedBorderColor = starlinkCyan
                            )
                        )
                    }
                }
            }

            // Live Matches Section
            if (uiState.liveEvents.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "Ao Vivo Agora",
                        accent = starlinkMagenta
                    )
                }
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(uiState.liveEvents, key = { it.id }) { event ->
                            SportsMatchCard(
                                event = event,
                                onClick = {
                                    when {
                                        event.matchedChannels.size == 1 -> openChannel(event.matchedChannels.first())
                                        event.matchedChannels.isNotEmpty() -> selectedEventForChannels = event
                                        uiState.sportsChannels.isNotEmpty() -> selectedEventForChannels = event
                                    }
                                }
                            )
                        }
                    }
                }
            }

            // Upcoming Matches Section
            if (uiState.upcomingEvents.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "Próximos Jogos",
                        accent = starlinkCyan
                    )
                }
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(uiState.upcomingEvents.take(40), key = { it.id }) { event ->
                            SportsMatchCard(
                                event = event,
                                onClick = {
                                    if (event.matchedChannels.isNotEmpty() || uiState.sportsChannels.isNotEmpty()) {
                                        selectedEventForChannels = event
                                    }
                                }
                            )
                        }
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

    // Channel selector bottom sheet when tapping a match
    val activeEvent = selectedEventForChannels
    if (activeEvent != null) {
        val candidates = activeEvent.matchedChannels.ifEmpty { uiState.sportsChannels.take(12) }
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
                    text = activeEvent.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (activeEvent.matchedChannels.isNotEmpty()) {
                        "Escolha o canal autorizado no seu catálogo M81:"
                    } else {
                        "Selecione um canal esportivo do seu catálogo:"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(14.dp))
                candidates.forEach { ch ->
                    SportsChannelRow(
                        channel = ch,
                        onClick = {
                            selectedEventForChannels = null
                            openChannel(ch)
                        },
                        horizontalPadding = 0.dp
                    )
                    Spacer(Modifier.height(8.dp))
                }
                Spacer(Modifier.height(24.dp))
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
private fun SportsMatchCard(
    event: SportsEvent,
    onClick: () -> Unit
) {
    val cyan = MaterialTheme.colorScheme.primary
    val magenta = MaterialTheme.colorScheme.tertiary
    val borderBrush = if (event.isLive) {
        Brush.linearGradient(listOf(magenta, cyan))
    } else {
        Brush.linearGradient(listOf(cyan.copy(alpha = 0.45f), Color(0xFF1B304B)))
    }

    Card(
        modifier = Modifier
            .width(276.dp)
            .clip(RoundedCornerShape(18.dp))
            .border(1.2.dp, borderBrush, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = event.leagueName,
                    style = MaterialTheme.typography.labelMedium,
                    color = cyan,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (event.isLive) magenta.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = if (event.isLive) {
                            translateSportsStatus(event.statusText).ifBlank { "AO VIVO" }
                        } else {
                            formatStartTimeBr(event.startTimeIso) ?: translateSportsStatus(event.statusText)
                        },
                        color = if (event.isLive) magenta else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            if (event.awayTeam.isNotBlank()) {
                TeamScoreRow(event.homeTeam, event.homeLogo, event.homeScore, event.isLive)
                Spacer(Modifier.height(8.dp))
                TeamScoreRow(event.awayTeam, event.awayLogo, event.awayScore, event.isLive)
            } else {
                Text(
                    text = event.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val channelHint = event.matchedChannels.firstOrNull()?.name
                    ?: event.broadcasts.firstOrNull()
                    ?: "Ver canais esportivos"
                Text(
                    text = channelHint,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (event.matchedChannels.isNotEmpty()) {
                    Spacer(Modifier.width(6.dp))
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
                }
            }
        }
    }
}

@Composable
private fun TeamScoreRow(
    teamName: String,
    logoUrl: String?,
    score: String?,
    isLive: Boolean
) {
    val context = LocalContext.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            if (!logoUrl.isNullOrBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(logoUrl)
                        .crossfade(true)
                        .build(),
                    contentDescription = teamName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = teamName,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (!score.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = score,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = if (isLive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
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

private fun formatStartTimeBr(iso: String?): String? {
    if (iso.isNullOrBlank()) return null
    return runCatching {
        val instant = Instant.parse(iso)
        val brt = instant.atZone(ZoneId.of("America/Sao_Paulo"))
        DateTimeFormatter.ofPattern("dd/MM HH:mm").format(brt)
    }.getOrNull()
}
