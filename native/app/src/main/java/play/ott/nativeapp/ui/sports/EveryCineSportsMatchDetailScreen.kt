package play.ott.nativeapp.ui.sports

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import play.ott.nativeapp.core.MediaEntry
import play.ott.nativeapp.sports.MatchDetailTab
import play.ott.nativeapp.sports.MatchStandingGroup
import play.ott.nativeapp.sports.MatchStatComparison
import play.ott.nativeapp.sports.MatchTeamLineup
import play.ott.nativeapp.sports.MatchVideoClip
import play.ott.nativeapp.sports.SportsEvent
import play.ott.nativeapp.sports.SportsMatchDetail
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun EveryCineSportsMatchDetailScreen(
    event: SportsEvent,
    detail: SportsMatchDetail?,
    isLoading: Boolean,
    followedTeams: Set<String>,
    isReminded: Boolean,
    fallbackSportsChannels: List<MediaEntry>,
    onBack: () -> Unit,
    onToggleRemind: () -> Unit,
    onToggleFollowTeam: (String) -> Unit,
    onPlayChannel: (MediaEntry) -> Unit,
    onPlayVideoClip: (MatchVideoClip) -> Unit,
) {
    BackHandler { onBack() }

    val safeTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var selectedTab by remember(event.id) { mutableStateOf(MatchDetailTab.OVERVIEW) }

    val accentCyan = Color(0xFF33D4FF)
    val accentGold = Color(0xFFD6B96E)
    val surfaceCard = Color(0xFF131A26)
    val pageBg = Color(0xFF0A0F18)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(pageBg)
            .navigationBarsPadding()
            .testTag("everycine-sports-detail-screen"),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 112.dp),
        ) {
            // 1. HERO IMERSIVO COM FOTO DA ARENA / JOGO
            item {
                MatchHeroHeader(
                    event = event,
                    detail = detail,
                    safeTop = safeTop,
                    accentCyan = accentCyan,
                    accentGold = accentGold,
                    onBack = onBack,
                )
            }

            // 2. BOTÕES DE AÇÃO: ASSISTIR + LEMBRAR-ME + SEGUIR TIMES
            item {
                val primaryChannel = event.matchedChannels.firstOrNull()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        onClick = {
                            if (primaryChannel != null && event.matchedChannels.size == 1) {
                                onPlayChannel(primaryChannel)
                            } else {
                                selectedTab = MatchDetailTab.CHANNELS
                            }
                        },
                        shape = RoundedCornerShape(24.dp),
                        color = accentCyan,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("▶", color = Color(0xFF04101C), fontSize = 15.sp, fontWeight = FontWeight.Black)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = when {
                                    primaryChannel != null && event.matchedChannels.size == 1 ->
                                        "Assistir · ${primaryChannel.name}"
                                    event.matchedChannels.size > 1 ->
                                        "Assistir ao vivo (${event.matchedChannels.size} canais)"
                                    else -> "Assistir · Ver canais esportivos"
                                },
                                color = Color(0xFF04101C),
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    if (!event.isCompleted) {
                        Surface(
                            onClick = onToggleRemind,
                            shape = RoundedCornerShape(24.dp),
                            color = if (isReminded) accentCyan.copy(alpha = 0.25f) else Color(0xFF28222A),
                            border = BorderStroke(
                                1.dp,
                                if (isReminded) accentCyan.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.12f),
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = if (isReminded) "🔔" else "🔕",
                                    fontSize = 15.sp,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isReminded) "Lembrete ativado" else "Lembrar-me",
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        val homeFollowed = followedTeams.contains(event.homeTeam)
                        FollowTeamPill(
                            teamName = event.homeTeam,
                            isFollowed = homeFollowed,
                            accent = accentGold,
                            onClick = { onToggleFollowTeam(event.homeTeam) },
                            modifier = Modifier.weight(1f),
                        )
                        if (event.awayTeam.isNotBlank()) {
                            val awayFollowed = followedTeams.contains(event.awayTeam)
                            FollowTeamPill(
                                teamName = event.awayTeam,
                                isFollowed = awayFollowed,
                                accent = accentCyan,
                                onClick = { onToggleFollowTeam(event.awayTeam) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            // 3. MELHORES MOMENTOS E CLIPES EM VÍDEO
            val videos = detail?.videos.orEmpty()
            if (videos.isNotEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 12.dp),
                    ) {
                        Text(
                            text = "Melhores momentos e clipes em vídeo",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(videos, key = { it.id }) { clip ->
                                HighlightVideoCard(
                                    clip = clip,
                                    onClick = { onPlayVideoClip(clip) },
                                )
                            }
                        }
                    }
                }
            }

            // 4. BARRA DE 4 ABAS (Visão geral | Escalações | Classificação | Canais)
            item {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        MatchDetailTab.entries.forEach { tab ->
                            val isSelected = selectedTab == tab
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { selectedTab = tab }
                                    .padding(top = 10.dp)
                                    .testTag("everycine-sports-tab-${tab.name}"),
                            ) {
                                Text(
                                    text = tab.labelPt,
                                    color = if (isSelected) Color.White else Color.White.copy(alpha = 0.62f),
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(0.75f)
                                        .height(3.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(if (isSelected) accentCyan else Color.Transparent),
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
                }
            }

            // 5. CONTEÚDO DA ABA SELECIONADA
            if (isLoading && detail == null && selectedTab != MatchDetailTab.CHANNELS) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = accentCyan)
                    }
                }
            } else {
                when (selectedTab) {
                    MatchDetailTab.OVERVIEW -> {
                        item {
                            OverviewStatsCard(
                                event = event,
                                detail = detail,
                                surfaceCard = surfaceCard,
                                accentCyan = accentCyan,
                                accentGold = accentGold,
                            )
                        }
                    }

                    MatchDetailTab.LINEUPS -> {
                        val lineups = detail?.lineups.orEmpty()
                        if (lineups.isEmpty()) {
                            item {
                                EmptyTabMessage("Escalações ainda não divulgadas para esta partida.")
                            }
                        } else {
                            items(lineups, key = { it.teamName }) { lineup ->
                                TeamLineupSection(
                                    lineup = lineup,
                                    accentCyan = accentCyan,
                                )
                            }
                        }
                    }

                    MatchDetailTab.STANDINGS -> {
                        val groups = detail?.standings.orEmpty()
                        if (groups.isEmpty()) {
                            item {
                                EmptyTabMessage("Classificação indisponível para este evento.")
                            }
                        } else {
                            items(groups, key = { it.title }) { group ->
                                StandingsGroupCard(
                                    group = group,
                                    surfaceCard = surfaceCard,
                                    accentCyan = accentCyan,
                                )
                            }
                        }
                    }

                    MatchDetailTab.CHANNELS -> {
                        val channelsToShow = event.matchedChannels.ifEmpty {
                            fallbackSportsChannels.take(12)
                        }
                        if (channelsToShow.isEmpty()) {
                            item {
                                EmptyTabMessage("Nenhum canal esportivo disponível no catálogo atual.")
                            }
                        } else {
                            item {
                                Text(
                                    text = if (event.matchedChannels.isNotEmpty()) {
                                        "Canais ao vivo para esta partida"
                                    } else {
                                        "Canais de esportes no Painel M81"
                                    },
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                )
                            }
                            items(channelsToShow, key = { it.id }) { ch ->
                                MatchChannelRow(
                                    channel = ch,
                                    surfaceCard = surfaceCard,
                                    accentCyan = accentCyan,
                                    onClick = { onPlayChannel(ch) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MatchHeroHeader(
    event: SportsEvent,
    detail: SportsMatchDetail?,
    safeTop: Dp,
    accentCyan: Color,
    accentGold: Color,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val hasScore = event.isLive || event.isCompleted
    val heroBgImage = detail?.venueImageUrl?.takeIf { it.isNotBlank() } ?: event.venueFanartUrl
    val homeColor = parseHexColorOrDefault(event.homeColorHex, accentCyan)
    val awayColor = parseHexColorOrDefault(event.awayColorHex, accentGold)
    val statusBadge = when {
        event.isLive -> "AO VIVO · ${event.statusText.ifBlank { "Em andamento" }}"
        event.isCompleted -> "Encerrado"
        else -> formatDetailDateBr(event.startTimeIso)
            ?: event.statusText.takeIf { it.isNotBlank() && !it.equals("Scheduled", ignoreCase = true) }
            ?: "Agendado"
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(290.dp + safeTop),
    ) {
        if (!heroBgImage.isNullOrBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(heroBgImage)
                    .crossfade(true)
                    .build(),
                contentDescription = detail?.venueName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                homeColor.copy(alpha = 0.42f),
                                Color(0xFF0A0F18),
                                awayColor.copy(alpha = 0.42f),
                            ),
                        ),
                    ),
            )
        }

        if (!event.homePlayerImageUrl.isNullOrBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(context).data(event.homePlayerImageUrl).crossfade(true).build(),
                contentDescription = event.homePlayerName,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier
                    .width(136.dp)
                    .height(166.dp)
                    .align(Alignment.BottomStart)
                    .alpha(0.86f),
            )
        }
        if (!event.awayPlayerImageUrl.isNullOrBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(context).data(event.awayPlayerImageUrl).crossfade(true).build(),
                contentDescription = event.awayPlayerName,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier
                    .width(136.dp)
                    .height(166.dp)
                    .align(Alignment.BottomEnd)
                    .alpha(0.86f),
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.55f),
                            Color(0xFF0A0F18).copy(alpha = 0.65f),
                            Color(0xFF0A0F18),
                        ),
                    ),
                ),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = safeTop + 10.dp, start = 16.dp, end = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                onClick = onBack,
                shape = RoundedCornerShape(14.dp),
                color = Color.Black.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                modifier = Modifier.size(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("←", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
            }

            val oddsLabel = detail?.oddsText
            if (!oddsLabel.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = accentGold.copy(alpha = 0.22f),
                    border = BorderStroke(1.dp, accentGold.copy(alpha = 0.5f)),
                ) {
                    Text(
                        text = oddsLabel,
                        color = Color(0xFFFFEEB8),
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = event.leagueName,
                color = accentCyan,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = event.homeTeam,
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 23.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (hasScore && !event.homeScore.isNullOrBlank() && !event.awayScore.isNullOrBlank()) {
                    "${event.homeScore}  -  ${event.awayScore}"
                } else {
                    "vs"
                },
                color = Color.White.copy(alpha = 0.92f),
                fontWeight = FontWeight.Black,
                fontSize = if (hasScore) 26.sp else 18.sp,
            )
            if (event.awayTeam.isNotBlank()) {
                Text(
                    text = event.awayTeam,
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 23.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (event.isLive) Color(0xFFE53935).copy(alpha = 0.85f) else Color.White.copy(alpha = 0.14f),
            ) {
                Text(
                    text = statusBadge,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }
            val venueLabel = detail?.venueName
            if (!venueLabel.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = venueLabel,
                    color = Color.White.copy(alpha = 0.58f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun FollowTeamPill(
    teamName: String,
    isFollowed: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        color = if (isFollowed) accent.copy(alpha = 0.28f) else accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = if (isFollowed) 0.8f else 0.35f)),
        modifier = modifier.height(42.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (isFollowed) "✓" else "+",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (isFollowed) "Seguindo $teamName" else "Seguir $teamName",
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HighlightVideoCard(
    clip: MatchVideoClip,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF161D29),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
        modifier = Modifier.width(225.dp),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(126.dp)
                    .background(Color.Black),
            ) {
                if (!clip.thumbnailUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(clip.thumbnailUrl)
                            .crossfade(true)
                            .build(),
                        contentDescription = clip.headline,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.25f)),
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("▶", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                val dur = clip.formattedDuration()
                if (dur.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color.Black.copy(alpha = 0.78f),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp),
                    ) {
                        Text(
                            text = dur,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            Text(
                text = clip.headline,
                color = Color.White.copy(alpha = 0.92f),
                fontSize = 12.sp,
                lineHeight = 16.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(10.dp),
            )
        }
    }
}

@Composable
private fun OverviewStatsCard(
    event: SportsEvent,
    detail: SportsMatchDetail?,
    surfaceCard: Color,
    accentCyan: Color,
    accentGold: Color,
) {
    val stats = detail?.stats.orEmpty()
    if (stats.isEmpty()) {
        EmptyTabMessage("Estatísticas da partida serão exibidas assim que disponíveis.")
        return
    }

    val context = LocalContext.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = surfaceCard,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Estatísticas da partida",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!event.homeLogo.isNullOrBlank()) {
                        AsyncImage(
                            model = ImageRequest.Builder(context).data(event.homeLogo).crossfade(true).build(),
                            contentDescription = event.homeTeam,
                            modifier = Modifier.size(26.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = detail?.homeAbbr?.ifBlank { event.homeTeam.take(3).uppercase() } ?: "",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                    )
                }
                Text(
                    text = "vs",
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 13.sp,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = detail?.awayAbbr?.ifBlank { event.awayTeam.take(3).uppercase() } ?: "",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                    )
                    if (!event.awayLogo.isNullOrBlank()) {
                        Spacer(modifier = Modifier.width(8.dp))
                        AsyncImage(
                            model = ImageRequest.Builder(context).data(event.awayLogo).crossfade(true).build(),
                            contentDescription = event.awayTeam,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
            }

            stats.forEach { stat ->
                StatComparisonRow(
                    stat = stat,
                    leftColor = accentGold,
                    rightColor = accentCyan,
                )
            }
        }
    }
}

@Composable
private fun StatComparisonRow(
    stat: MatchStatComparison,
    leftColor: Color,
    rightColor: Color,
) {
    val hNum = stat.homeNumeric
    val aNum = stat.awayNumeric
    val homeLeads = hNum != null && aNum != null && hNum > aNum
    val awayLeads = hNum != null && aNum != null && aNum > hNum

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stat.homeValue,
                color = if (homeLeads) Color.White else Color.White.copy(alpha = 0.72f),
                fontWeight = if (homeLeads) FontWeight.Bold else FontWeight.Normal,
                fontSize = 14.sp,
            )
            Text(
                text = stat.label,
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            Text(
                text = stat.awayValue,
                color = if (awayLeads) Color.White else Color.White.copy(alpha = 0.72f),
                fontWeight = if (awayLeads) FontWeight.Bold else FontWeight.Normal,
                fontSize = 14.sp,
            )
        }

        if (hNum != null && aNum != null && (hNum > 0f || aNum > 0f)) {
            val total = (hNum.coerceAtLeast(0f) + aNum.coerceAtLeast(0f)).coerceAtLeast(0.01f)
            val leftFrac = (hNum.coerceAtLeast(0f) / total).coerceIn(0.08f, 0.92f)
            val rightFrac = (aNum.coerceAtLeast(0f) / total).coerceIn(0.08f, 0.92f)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color.White.copy(alpha = 0.08f)),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(leftFrac)
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (homeLeads) leftColor else leftColor.copy(alpha = 0.45f)),
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color.White.copy(alpha = 0.08f)),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(rightFrac)
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (awayLeads) rightColor else rightColor.copy(alpha = 0.45f)),
                    )
                }
            }
        }
    }
}

@Composable
private fun TeamLineupSection(
    lineup: MatchTeamLineup,
    accentCyan: Color,
) {
    val title = if (!lineup.formation.isNullOrBlank()) {
        "${lineup.teamName} Escalações (${lineup.formation})"
    } else {
        "${lineup.teamName} Escalações"
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = title,
            color = accentCyan,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
        )
        lineup.players.forEach { p ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = p.jersey,
                    color = accentCyan.copy(alpha = 0.85f),
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    modifier = Modifier.width(34.dp),
                )
                Text(
                    text = p.name,
                    color = if (p.isStarter) Color.White else Color.White.copy(alpha = 0.65f),
                    fontWeight = if (p.isStarter) FontWeight.SemiBold else FontWeight.Normal,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = p.position,
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                )
            }
        }
    }
}

@Composable
private fun StandingsGroupCard(
    group: MatchStandingGroup,
    surfaceCard: Color,
    accentCyan: Color,
) {
    val context = LocalContext.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = surfaceCard,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = group.title,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                Text("#", color = Color.White.copy(alpha = 0.5f), fontSize = 11.sp, modifier = Modifier.width(24.dp))
                Text("Time", color = Color.White.copy(alpha = 0.5f), fontSize = 11.sp, modifier = Modifier.weight(1f))
                Text("J", color = Color.White.copy(alpha = 0.5f), fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.width(28.dp))
                Text("V", color = Color.White.copy(alpha = 0.5f), fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.width(28.dp))
                Text("D", color = Color.White.copy(alpha = 0.5f), fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.width(28.dp))
                Text("Pts", color = Color.White.copy(alpha = 0.5f), fontSize = 11.sp, textAlign = TextAlign.End, modifier = Modifier.width(36.dp))
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
            group.rows.forEach { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (row.isHighlighted) accentCyan.copy(alpha = 0.16f) else Color.Transparent)
                        .padding(vertical = 6.dp, horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = row.rank.toString(),
                        color = if (row.isHighlighted) accentCyan else Color.White.copy(alpha = 0.7f),
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        modifier = Modifier.width(24.dp),
                    )
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (!row.teamLogo.isNullOrBlank()) {
                            AsyncImage(
                                model = ImageRequest.Builder(context).data(row.teamLogo).crossfade(true).build(),
                                contentDescription = row.teamName,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text(
                            text = row.teamName,
                            color = Color.White,
                            fontWeight = if (row.isHighlighted) FontWeight.Bold else FontWeight.Normal,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(row.gamesPlayed, color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.width(28.dp))
                    Text(row.wins, color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.width(28.dp))
                    Text(row.losses, color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.width(28.dp))
                    Text(row.points, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp, textAlign = TextAlign.End, modifier = Modifier.width(36.dp))
                }
            }
        }
    }
}

@Composable
private fun MatchChannelRow(
    channel: MediaEntry,
    surfaceCard: Color,
    accentCyan: Color,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = surfaceCard,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color(0xFFEDF4FF), Color(0xFF9EB3CE)),
                        ),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (channel.logo.isNotBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(context).data(channel.logo).crossfade(true).build(),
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
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = channel.name,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Transmissão ao vivo · Painel M81",
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 11.sp,
                )
            }
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = accentCyan.copy(alpha = 0.2f),
                border = BorderStroke(1.dp, accentCyan.copy(alpha = 0.6f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("▶", color = accentCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Assistir", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun EmptyTabMessage(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 40.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = message,
            color = Color.White.copy(alpha = 0.6f),
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
    }
}

private fun formatDetailDateBr(iso: String?): String? {
    if (iso.isNullOrBlank()) return null
    return runCatching {
        val zdt = Instant.parse(iso).atZone(ZoneId.of("America/Sao_Paulo"))
        val fmt = DateTimeFormatter.ofPattern("EEE, d MMM 'às' HH:mm 'BRT'", Locale.forLanguageTag("pt-BR"))
        zdt.format(fmt)
    }.getOrNull()
}
