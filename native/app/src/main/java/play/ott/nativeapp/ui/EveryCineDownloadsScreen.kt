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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import play.ott.nativeapp.core.MediaKind
import play.ott.nativeapp.download.OfflineDownloadItem
import play.ott.nativeapp.download.OfflineDownloadManager
import play.ott.nativeapp.download.OfflineDownloadStatus

private enum class DownloadFilter(val label: String) {
    ALL("Todos"),
    MOVIES("Filmes"),
    SERIES("Séries"),
    ACTIVE("Em andamento"),
}

@Composable
internal fun EveryCineDownloadsScreen(
    downloads: List<OfflineDownloadItem>,
    onPlayOffline: (OfflineDownloadItem) -> Unit,
    onCancelDownload: (String) -> Unit,
    onDeleteDownload: (String) -> Unit,
    onRetryDownload: (OfflineDownloadItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    var filterName by rememberSaveable { mutableStateOf(DownloadFilter.ALL.name) }
    val activeFilter = DownloadFilter.entries.firstOrNull { it.name == filterName } ?: DownloadFilter.ALL

    val completedItems = remember(downloads) {
        downloads.filter { it.status == OfflineDownloadStatus.COMPLETED }
    }
    val totalBytes = remember(completedItems) {
        completedItems.sumOf { it.totalBytes.coerceAtLeast(it.bytesDownloaded) }
    }

    val filtered = remember(downloads, activeFilter) {
        when (activeFilter) {
            DownloadFilter.ALL -> downloads
            DownloadFilter.MOVIES -> downloads.filter { it.kind == MediaKind.MOVIE }
            DownloadFilter.SERIES -> downloads.filter { it.kind == MediaKind.EPISODE || it.kind == MediaKind.SERIES }
            DownloadFilter.ACTIVE -> downloads.filter {
                it.status == OfflineDownloadStatus.QUEUED || it.status == OfflineDownloadStatus.DOWNLOADING
            }
        }
    }

    val activeList = remember(filtered) {
        filtered.filter { it.status != OfflineDownloadStatus.COMPLETED }
    }
    val completedList = remember(filtered) {
        filtered.filter { it.status == OfflineDownloadStatus.COMPLETED }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("everycine-downloads-screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "downloads_header") {
            Surface(
                color = Color(0xFF121826),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Color(0xFF29D8EB).copy(alpha = 0.25f), RoundedCornerShape(20.dp)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF29D8EB).copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("⬇", fontSize = 22.sp, color = Color(0xFF29D8EB), fontWeight = FontWeight.Bold)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Downloads offline",
                            color = Color(0xFFF7F7F8),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = if (completedItems.isEmpty()) {
                                "Salve filmes e episódios para assistir sem internet"
                            } else {
                                "${completedItems.size} ${if (completedItems.size == 1) "item salvo" else "itens salvos"} · ${OfflineDownloadManager.formatBytes(totalBytes)}"
                            },
                            color = Color(0xFFA6A6AD),
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        }

        item(key = "downloads_filters") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(DownloadFilter.entries, key = { it.name }) { chip ->
                    val selected = chip == activeFilter
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (selected) Color(0xFF184A70) else Color(0xFF151924))
                            .border(
                                1.dp,
                                if (selected) Color(0xFF29D8EB).copy(alpha = 0.65f) else Color(0xFF252B3B),
                                CircleShape,
                            )
                            .clickable { filterName = chip.name }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = chip.label,
                            color = if (selected) Color(0xFFF7F7F8) else Color(0xFFA6A6AD),
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        )
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item(key = "downloads_empty") {
                Surface(
                    color = Color(0xFF10131C),
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 18.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 36.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("⬇", fontSize = 36.sp, color = Color(0xFF29D8EB).copy(alpha = 0.7f))
                        Text(
                            text = "Nenhum download encontrado",
                            color = Color(0xFFF7F7F8),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = "Abra qualquer filme ou série e toque em Baixar offline para assistir mesmo sem conexão.",
                            color = Color(0xFFA6A6AD),
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }

        if (activeList.isNotEmpty()) {
            item(key = "downloads_active_title") {
                Text(
                    text = "Em andamento",
                    color = Color(0xFFF7F7F8),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            items(activeList, key = { "active_${it.id}" }) { item ->
                DownloadItemCard(
                    item = item,
                    onPlay = { onPlayOffline(item) },
                    onCancelOrDelete = { onCancelDownload(item.id) },
                    onRetry = { onRetryDownload(item) },
                )
            }
        }

        if (completedList.isNotEmpty()) {
            item(key = "downloads_completed_title") {
                Text(
                    text = "Prontos para assistir offline",
                    color = Color(0xFFF7F7F8),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            items(completedList, key = { "done_${it.id}" }) { item ->
                DownloadItemCard(
                    item = item,
                    onPlay = { onPlayOffline(item) },
                    onCancelOrDelete = { onDeleteDownload(item.id) },
                    onRetry = { onRetryDownload(item) },
                )
            }
        }
    }
}

@Composable
private fun DownloadItemCard(
    item: OfflineDownloadItem,
    onPlay: () -> Unit,
    onCancelOrDelete: () -> Unit,
    onRetry: () -> Unit,
) {
    val isCompleted = item.status == OfflineDownloadStatus.COMPLETED
    val isFailed = item.status == OfflineDownloadStatus.FAILED
    val isRunning = item.status == OfflineDownloadStatus.DOWNLOADING || item.status == OfflineDownloadStatus.QUEUED

    Surface(
        color = Color(0xFF141824),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color(0xFF232A3B), RoundedCornerShape(18.dp))
            .tvClickable(enabled = isCompleted, onClick = onPlay),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(width = 74.dp, height = 104.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF1E2436)),
            ) {
                EveryCineArtwork(
                    rawUrl = item.posterUrl,
                    title = item.title,
                    kind = item.kind,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    compactPlaceholder = true,
                )
                if (isCompleted) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(5.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF0E6A45).copy(alpha = 0.92f))
                            .padding(horizontal = 5.dp, vertical = 2.dp),
                    ) {
                        Text("OFFLINE", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (item.seriesName.isNotBlank()) {
                    val epTag = buildString {
                        item.season?.let { append("T$it ") }
                        item.episode?.let { append("E$it · ") }
                        append(item.seriesName)
                    }
                    Text(
                        text = epTag,
                        color = Color(0xFF29D8EB),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = item.title,
                    color = Color(0xFFF7F7F8),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                when {
                    isRunning -> {
                        val pct = (item.progress * 100f).toInt().coerceIn(0, 100)
                        val sizeText = if (item.totalBytes > 0L) {
                            "${OfflineDownloadManager.formatBytes(item.bytesDownloaded)} / ${OfflineDownloadManager.formatBytes(item.totalBytes)} ($pct%)"
                        } else if (item.bytesDownloaded > 0L) {
                            "${OfflineDownloadManager.formatBytes(item.bytesDownloaded)} baixados..."
                        } else {
                            "Iniciando download..."
                        }
                        Text(sizeText, color = Color(0xFFA6A6AD), fontSize = 11.sp)
                        if (item.totalBytes > 0L) {
                            LinearProgressIndicator(
                                progress = { item.progress.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(CircleShape),
                                color = Color(0xFF29D8EB),
                                trackColor = Color(0xFF252D40),
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(CircleShape),
                                color = Color(0xFF29D8EB),
                                trackColor = Color(0xFF252D40),
                            )
                        }
                    }
                    isFailed -> {
                        Text(
                            text = item.errorMessage ?: "Falha no download",
                            color = Color(0xFFFF8A9B),
                            fontSize = 11.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    else -> {
                        val kindLabel = if (item.kind == MediaKind.MOVIE) "Filme" else "Episódio"
                        Text(
                            text = "$kindLabel · ${OfflineDownloadManager.formatBytes(item.totalBytes.coerceAtLeast(item.bytesDownloaded))}",
                            color = Color(0xFFA6A6AD),
                            fontSize = 12.sp,
                        )
                    }
                }

                Spacer(Modifier.height(2.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isCompleted) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color(0xFF184A70))
                                .tvClickable(onClick = onPlay)
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                        ) {
                            Text("▶ Assistir", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    } else if (isFailed) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color(0xFF184A70))
                                .tvClickable(onClick = onRetry)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text("Tentar novamente", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0xFF2B1822))
                            .tvClickable(onClick = onCancelOrDelete)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = if (isRunning) "Cancelar" else "Excluir",
                            color = Color(0xFFFF8A9B),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}
