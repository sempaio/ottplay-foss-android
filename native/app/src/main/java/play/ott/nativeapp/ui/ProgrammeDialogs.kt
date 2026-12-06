package play.ott.nativeapp.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import play.ott.nativeapp.core.ArtworkUrls
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import play.ott.nativeapp.R
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.Brush
import play.ott.nativeapp.core.MediaEntry
import play.ott.nativeapp.data.SeriesRecovery
import play.ott.nativeapp.core.Programme
import play.ott.nativeapp.download.OfflineDownloadItem
import play.ott.nativeapp.download.OfflineDownloadStatus
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import androidx.compose.ui.platform.LocalConfiguration

@Composable
internal fun GuideDialog(entry: MediaEntry, programmes: List<Programme>, loading: Boolean, onAction: (AppAction) -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = System.currentTimeMillis() } }
    val ordered = remember(programmes) { programmes.sortedBy { it.startMillis } }
    val locale = LocalConfiguration.current.locales[0]
    val startFormat = stringResource(R.string.dialog_programme_start_format)
    val endFormat = stringResource(R.string.dialog_programme_end_format)
    val formatter = remember(locale, startFormat) { SimpleDateFormat(startFormat, locale) }
    val timeFormatter = remember(locale, endFormat) { SimpleDateFormat(endFormat, locale) }
    val initialIndex = remember(entry.id, ordered) {
        ordered.indexOfFirst { it.endMillis > System.currentTimeMillis() }.coerceAtLeast(0)
    }
    val scroll = androidx.compose.foundation.lazy.rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)
    LaunchedEffect(entry.id, ordered) { if (ordered.isNotEmpty()) scroll.scrollToItem(initialIndex) }
    Dialog(onDismissRequest = { onAction(AppAction.CloseEpg) }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.tvRemoteInput().fillMaxWidth(.94f).widthIn(max = 860.dp).fillMaxHeight(.91f), shape = RoundedCornerShape(24.dp)) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.dialog_guide), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        Text(entry.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    }
                    ActionButton(stringResource(R.string.dialog_close), { onAction(AppAction.CloseEpg) }, compact = true)
                }
                ActionButton(stringResource(R.string.dialog_watch_live), { onAction(AppAction.Play(entry)); onAction(AppAction.CloseEpg) }, selected = true)
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (ordered.isEmpty() && !loading) {
                    Text(stringResource(R.string.dialog_guide_empty), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.dialog_guide_empty_hint), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LazyColumn(state = scroll, modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(ordered) { programme ->
                        val live = now >= programme.startMillis && now < programme.endMillis
                        val past = programme.endMillis <= now
                        val catchup = entry.catchup
                        val inArchiveWindow = catchup != null && catchup.days > 0 && programme.startMillis >= now - (catchup.days * 86_400_000).toLong()
                        val replayable = past && inArchiveWindow
                        ProgrammeCard(
                            title = programme.title,
                            description = programme.description,
                            time = stringResource(R.string.dialog_programme_range, formatter.format(Date(programme.startMillis)), timeFormatter.format(Date(programme.endMillis))),
                            status = when { live -> stringResource(R.string.dialog_programme_live); replayable -> stringResource(R.string.dialog_programme_archive); past -> stringResource(R.string.dialog_programme_ended); else -> stringResource(R.string.dialog_programme_soon) },
                            live = live,
                            actionLabel = when { live -> stringResource(R.string.dialog_watch); replayable -> stringResource(R.string.dialog_watch_archive); else -> null },
                            onClick = {
                                if (live) onAction(AppAction.Play(entry)) else onAction(AppAction.PlayProgramme(entry, programme))
                                onAction(AppAction.CloseEpg)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgrammeCard(title: String, description: String, time: String, status: String, live: Boolean, actionLabel: String?, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier.onFocusChanged { focused = it.isFocused }.border(if (focused) 2.dp else 0.dp, if (focused) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(12.dp)).focusable(),
        colors = CardDefaults.cardColors(containerColor = if (live) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(status, style = MaterialTheme.typography.labelSmall, color = if (live) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary)
            Text(time, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (description.isNotBlank()) Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            actionLabel?.let { ActionButton(it, onClick, selected = live) }
        }
    }
}

@Composable
internal fun SeriesDialog(
    entry: MediaEntry,
    episodes: List<MediaEntry>,
    loading: Boolean,
    onAction: (AppAction) -> Unit,
    downloads: List<OfflineDownloadItem> = emptyList(),
    favorite: Boolean = false,
) {
    var selectedSeason by remember(entry.id) { mutableStateOf<Int?>(null) }
    val ordered = remember(episodes) { episodes.sortedWith(compareBy({ it.season ?: 0 }, { it.episode ?: 0 }, { it.name })) }
    val downloadsById = remember(downloads) { downloads.associateBy { it.id } }
    val seasons = remember(ordered) { ordered.map { it.season ?: 1 }.distinct() }
    val activeSeason = selectedSeason?.takeIf { it in seasons } ?: seasons.firstOrNull()
    val activeSeasonEpisodes = remember(ordered, activeSeason) {
        ordered.filter { (it.season ?: 1) == activeSeason }
    }
    val firstPlayable = activeSeasonEpisodes.firstOrNull() ?: ordered.firstOrNull()
    val playButtonLabel = remember(firstPlayable) {
        if (firstPlayable != null) {
            val s = firstPlayable.season ?: 1
            val e = firstPlayable.episode ?: 1
            "▶  Reproduzir T$s E$e"
        } else {
            "▶  Reproduzir"
        }
    }

    Dialog(onDismissRequest = { onAction(AppAction.CloseSeries) }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            Modifier.tvRemoteInput().fillMaxSize(),
            color = Color(0xFF0A0D14),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "series_hero") {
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
                                .clip(CircleShape)
                                .background(Color(0xFF0E1420).copy(alpha = 0.82f))
                                .clickable { onAction(AppAction.CloseSeries) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("←", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                item(key = "series_header_actions") {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = entry.name,
                            color = Color.White,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 32.sp,
                        )
                        if (entry.group.isNotBlank()) {
                            Text(entry.group, color = Color(0xFFA6A6AD), fontSize = 13.sp)
                        }
                        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Color(0xFF33D4FF))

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
                                    .clickable(enabled = !loading && (firstPlayable != null || SeriesRecovery.directPlayCandidate(entry, episodes) != null)) {
                                        val target = firstPlayable ?: SeriesRecovery.directPlayCandidate(entry, episodes)
                                        if (target != null) {
                                            onAction(AppAction.Play(target))
                                            onAction(AppAction.CloseSeries)
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(playButtonLabel, color = Color(0xFF041421), fontSize = 15.sp, fontWeight = FontWeight.Bold)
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
                                    color = if (favorite) Color(0xFF33D4FF) else Color.White,
                                    fontSize = 22.sp,
                                )
                            }
                        }

                        if (activeSeasonEpisodes.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF1A4373))
                                    .clickable {
                                        activeSeasonEpisodes.forEach { ep ->
                                            onAction(AppAction.StartDownload(ep, seriesName = entry.name))
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("⬇  Baixar temporada completa", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }

                        if (entry.description.isNotBlank()) {
                            Spacer(Modifier.size(4.dp))
                            Text("Descrição", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            Text(entry.description, color = Color(0xFFD0D5E0), fontSize = 15.sp, lineHeight = 22.sp)
                        }

                        if (ordered.isEmpty() && !loading) {
                            val direct = SeriesRecovery.directPlayCandidate(entry, episodes)
                            if (direct != null) {
                                Text(
                                    "Esta série não possui episódios separados. A fonte oferece reprodução direta.",
                                    color = Color(0xFFA6A6AD),
                                    fontSize = 13.sp,
                                )
                            } else {
                                Text(stringResource(R.string.dialog_series_empty), color = Color(0xFFA6A6AD))
                            }
                        }

                        if (seasons.isNotEmpty()) {
                            Spacer(Modifier.size(4.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(seasons) { season ->
                                    val sel = season == activeSeason
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (sel) Color(0xFF1A4373) else Color(0xFF141824))
                                            .border(1.dp, if (sel) Color(0xFF33D4FF) else Color(0xFF232B3D), CircleShape)
                                            .clickable { selectedSeason = season }
                                            .padding(horizontal = 16.dp, vertical = 8.dp),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.dialog_season, season),
                                            color = Color.White,
                                            fontSize = 13.sp,
                                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                items(activeSeasonEpisodes, key = { it.id }) { episode ->
                    var focused by remember { mutableStateOf(false) }
                    val shape = RoundedCornerShape(16.dp)
                    val dl = downloadsById[episode.id]
                    Card(
                        onClick = { onAction(AppAction.Play(episode)); onAction(AppAction.CloseSeries) },
                        shape = shape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .onFocusChanged { focused = it.isFocused }
                            .border(BorderStroke(if (focused) 2.dp else 1.dp, if (focused) Color(0xFF33D4FF) else Color(0xFF232B3D)), shape),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF141824)),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val episodeCover = ArtworkUrls.normalizeUrl(episode.logo)
                            if (episodeCover.isNotBlank()) {
                                EveryCineArtwork(
                                    rawUrl = episodeCover,
                                    title = episode.name,
                                    kind = episode.kind,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(width = 88.dp, height = 60.dp).clip(RoundedCornerShape(8.dp)),
                                    compactPlaceholder = true,
                                )
                            }
                            Column(Modifier.weight(1f)) {
                                episode.episode?.let {
                                    Text(stringResource(R.string.dialog_episode, it), color = Color(0xFF33D4FF), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                                Text(episode.name, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                                if (episode.description.isNotBlank()) {
                                    Text(episode.description, color = Color(0xFFA6A6AD), fontSize = 12.sp, maxLines = 2)
                                }
                            }
                            val dlLabel = when (dl?.status) {
                                OfflineDownloadStatus.COMPLETED -> "✓"
                                OfflineDownloadStatus.DOWNLOADING, OfflineDownloadStatus.QUEUED -> "${(dl.progress * 100).toInt()}%"
                                else -> "⬇"
                            }
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(if (dl?.status == OfflineDownloadStatus.COMPLETED) Color(0xFF0E6A45) else Color(0xFF1A4373))
                                    .clickable {
                                        if (dl?.status == OfflineDownloadStatus.COMPLETED) {
                                            onAction(AppAction.PlayOffline(dl))
                                            onAction(AppAction.CloseSeries)
                                        } else {
                                            onAction(AppAction.StartDownload(episode, seriesName = entry.name))
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(dlLabel, color = Color.White, fontSize = if (dlLabel.length > 1) 11.sp else 15.sp, fontWeight = FontWeight.Bold)
                            }
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF33D4FF))
                                    .clickable { onAction(AppAction.Play(episode)); onAction(AppAction.CloseSeries) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("▶", color = Color(0xFF041421), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                item(key = "series_bottom_spacer") { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}
