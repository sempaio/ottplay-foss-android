package play.ott.nativeapp.cast

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.core.content.ContextCompat
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import play.ott.nativeapp.ui.CinemaPlayerLogic

private val CastCyan = Color(0xFF00E5FF)
private val CastGreen = Color(0xFF2FE68E)
private val CastLiveRed = Color(0xFFFF3B5C)
private val CastSurface = Color(0xFF0E1320)
private val CastCard = Color(0xFF161D2E)
private val CastBorder = Color(0x33FFFFFF)

/**
 * Unified direct-casting dialog (DLNA Smart TVs + Chromecast / Google TV).
 * Streams ONLY the video to the TV in background so the user can freely use their phone or lock the screen.
 */
@Composable
internal fun UniversalCastDialog(
    castState: CastSessionState,
    mediaTitle: String,
    onRescan: () -> Unit,
    onSelectDevice: (CastDevice) -> Unit,
    onDisconnect: () -> Unit,
    onExternalCastApp: () -> Unit,
    onDismiss: () -> Unit,
    onDetachKeepPlaying: (() -> Unit)? = null,
    onRetryInBridgeMode: (() -> Unit)? = null,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.65f))
                .clickable(onClick = onDismiss)
                .padding(horizontal = 20.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(CastSurface)
                    .border(1.dp, CastBorder, RoundedCornerShape(20.dp))
                    .clickable(enabled = false, onClick = {})
                    .padding(18.dp)
                    .testTag("universal-cast-dialog"),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "📡 Transmitir para TV",
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            mediaTitle.ifBlank { "Samsung • LG • Chromecast • Google TV • Roku • Kodi" },
                            color = Color(0xFF9FB0C7),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CastPillButton(
                            label = if (castState.scanning) "Buscando..." else "🔄 Buscar",
                            highlighted = false,
                            enabled = !castState.scanning,
                            onClick = onRescan,
                        )
                        CastPillButton(label = "✕", highlighted = false, onClick = onDismiss)
                    }
                }

                // Background-usage / Battery optimization banner (prevents Android 30s freeze on minimize!)
                BatteryBackgroundBanner()

                // Busy / error feedback
                castState.busyAction?.let { busy ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(CastCyan.copy(alpha = 0.14f))
                            .border(1.dp, CastCyan.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(color = CastCyan, strokeWidth = 2.5.dp, modifier = Modifier.size(18.dp))
                        Text(busy, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                castState.errorMessage?.let { err ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x33FF3B5C))
                            .border(1.dp, CastLiveRed.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(err, color = Color(0xFFFFD6DD), fontSize = 12.sp)
                        if (castState.canRetryInBridgeMode && onRetryInBridgeMode != null) {
                            CastPillButton(
                                label = "📱 Tentar em Modo Ponte",
                                highlighted = true,
                                accentColor = CastCyan,
                                enabled = castState.busyAction == null,
                                onClick = onRetryInBridgeMode,
                            )
                        }
                    }
                }

                // Discovered TVs & Chromecasts on Wi-Fi
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "TVs E CHROMECASTS NO WI-FI",
                        color = CastCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    if (castState.scanning) {
                        CircularProgressIndicator(color = CastCyan, strokeWidth = 2.dp, modifier = Modifier.size(13.dp))
                    }
                }

                if (castState.devices.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(CastCard)
                            .border(1.dp, Color(0x1EFFFFFF), RoundedCornerShape(12.dp))
                            .padding(14.dp),
                    ) {
                        Text(
                            if (castState.scanning) {
                                "Procurando TVs Samsung, LG, Chromecast, Google TV, Android TV, Roku, TV Box e Kodi no mesmo Wi-Fi..."
                            } else {
                                castState.scanStatus ?: "Nenhuma TV ou Chromecast encontrado agora. Verifique se celular e TV estão no mesmo Wi-Fi e toque em Buscar."
                            },
                            color = Color(0xFFB7C3D4),
                            fontSize = 12.sp,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp),
                        contentPadding = PaddingValues(vertical = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(castState.devices, key = { it.avTransportControlUrl }) { device ->
                            val isConnected = castState.connectedDevice?.avTransportControlUrl == device.avTransportControlUrl
                            val badge = when {
                                device.protocol == CastProtocol.CHROMECAST -> "Chromecast"
                                DlnaProtocol.detectVendorProfile(device) == DlnaVendorProfile.LG -> "LG webOS"
                                DlnaProtocol.detectVendorProfile(device) == DlnaVendorProfile.SAMSUNG -> "Samsung TV"
                                else -> "Smart TV"
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isConnected) CastCyan.copy(alpha = 0.18f) else CastCard)
                                    .border(
                                        1.dp,
                                        if (isConnected) CastCyan else Color(0x22FFFFFF),
                                        RoundedCornerShape(12.dp),
                                    )
                                    .clickable(enabled = castState.busyAction == null) {
                                        onSelectDevice(device)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(if (device.protocol == CastProtocol.CHROMECAST) "📡" else "📺", fontSize = 20.sp)
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        device.friendlyName,
                                        color = if (isConnected) CastCyan else Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val meta = listOf(badge, device.modelName.ifBlank { device.manufacturer }, device.host)
                                        .filter { it.isNotBlank() }
                                        .distinct()
                                        .joinToString(" • ")
                                    Text(
                                        meta,
                                        color = Color(0xFF9AA8BC),
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (isConnected) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (castState.castingDirectMode && onDetachKeepPlaying != null) {
                                            CastPillButton(
                                                label = "☁️ Soltar",
                                                highlighted = true,
                                                accentColor = CastGreen,
                                                onClick = onDetachKeepPlaying,
                                            )
                                        }
                                        CastPillButton(
                                            label = if (castState.castingDirectMode) "Parar TV" else "Desconectar",
                                            highlighted = !castState.castingDirectMode,
                                            onClick = onDisconnect,
                                        )
                                    }
                                } else {
                                    Text(
                                        "Transmitir →",
                                        color = CastCyan,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                }

                if (castState.diagnosticLog.isNotEmpty()) {
                    CastDiagnosticCard(
                        logs = castState.diagnosticLog,
                        initiallyExpanded = !castState.errorMessage.isNullOrBlank(),
                    )
                }

                // Secondary option: external cast app (Web Video Caster / VLC)
                CastFallbackOptionRow(
                    icon = "🎬",
                    title = "Enviar por App Externo (Web Video Caster / VLC)",
                    subtitle = "Opcional: abre o link direto no seu app de transmissão favorito",
                    onClick = onExternalCastApp,
                )
            }
        }
    }
}

/**
 * Full-screen TV Remote Control Overlay shown while actively casting to a Smart TV or Chromecast.
 */
@Composable
internal fun CastingActiveOverlay(
    castState: CastSessionState,
    onTogglePlayPause: () -> Unit,
    onSeekRelative: (Long) -> Unit,
    onSeekTo: (Long) -> Unit,
    onAdjustVolume: (Int) -> Unit,
    onSwitchTv: () -> Unit,
    onReconnect: () -> Unit,
    onDisconnect: () -> Unit,
    onBack: () -> Unit,
    onPollPosition: suspend () -> Unit,
    onDetachKeepPlaying: () -> Unit = {},
    onPrevious: (() -> Unit)? = null,
    onNext: (() -> Unit)? = null,
    onSelectVariant: ((CastQualityVariant) -> Unit)? = null,
    onSelectAudioTrack: ((Int) -> Unit)? = null,
    onSelectSubtitleTrack: ((Int?) -> Unit)? = null,
    onRetryInBridgeMode: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val device = castState.connectedDevice ?: return
    val overlayContext = LocalContext.current
    var scrubbing by remember { mutableStateOf(false) }
    var scrubMs by remember { mutableFloatStateOf(castState.tvPositionMs.toFloat()) }
    var showTracksPanel by remember { mutableStateOf(false) }
    var autoNextCancelled by remember(castState.castingMediaId, castState.episodeFinishedOnTv) { mutableStateOf(false) }
    var autoNextCountdown by remember(castState.castingMediaId, castState.episodeFinishedOnTv) { mutableStateOf(5) }

    LaunchedEffect(castState.episodeFinishedOnTv, castState.nextEpisodeTitle, autoNextCancelled) {
        if (castState.episodeFinishedOnTv && !castState.nextEpisodeTitle.isNullOrBlank() && onNext != null && !autoNextCancelled) {
            for (sec in 5 downTo 1) {
                autoNextCountdown = sec
                delay(1_000L)
            }
            if (!autoNextCancelled) {
                onNext()
            }
        }
    }

    // On Android 13+, request POST_NOTIFICATIONS once so the active MediaSession foreground
    // control stays pinned on the lockscreen and prevents OEM background throttling.
    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }
    LaunchedEffect(device.avTransportControlUrl) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                overlayContext,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                runCatching { notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
            }
        }
    }

    LaunchedEffect(device.avTransportControlUrl, castState.isPlayingOnTv) {
        // Only poll from UI if CastRelayService background poller is not already running,
        // OR gently on VOD (every 5s) so the seek bar stays up to date while the user views this screen.
        while (true) {
            if (!CastRelayService.isServiceActive || !castState.castingIsLive) {
                onPollPosition()
            }
            delay(5_000L)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF070B14), Color(0xFF0E1829), Color(0xFF070B14)),
                ),
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .displayCutoutPadding()
            .padding(horizontal = 18.dp, vertical = 12.dp)
            .testTag("casting-active-overlay"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Top Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CastPillButton("← Navegar", highlighted = false, onClick = onBack)
            Column(Modifier.weight(1f)) {
                Text(
                    if (device.protocol == CastProtocol.CHROMECAST) "📡 Transmitindo via Chromecast" else "📡 Transmitindo na Smart TV",
                    color = CastCyan,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    device.friendlyName,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            CastPillButton("📺 Trocar TV", highlighted = false, onClick = onSwitchTv)
            CastPillButton(
                label = if (castState.castingDirectMode) "✕ Parar TV" else "✕ Desconectar",
                highlighted = true,
                onClick = onDisconnect,
            )
        }

        // Center Remote Card (scrollable so expanded logs or smaller screens never overlap Top Bar)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.Center,
        ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xCC111827))
                .border(1.dp, CastCyan.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (castState.castingIsLive) {
                    Box(
                        Modifier
                            .background(CastLiveRed, RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text("● AO VIVO", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
                Text(
                    castState.castingTitle.ifBlank { "Reproduzindo na TV" },
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }

            if (castState.castingDirectMode) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(CastGreen.copy(alpha = 0.14f))
                        .border(1.dp, CastGreen.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        "☁️ Direto na TV — pode desconectar o celular",
                        color = Color(0xFFD2FDE8),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "A TV busca o vídeo direto na origem (sem passar pelo celular nem pelo painel). Toque em Soltar celular ou desligue o Wi-Fi.",
                        color = Color(0xFFB3EED2),
                        fontSize = 10.sp,
                    )
                }
            } else {
                BatteryBackgroundBanner()
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(CastCyan.copy(alpha = 0.10f))
                        .border(1.dp, CastCyan.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 11.dp, vertical = 6.dp),
                ) {
                    Text(
                        "📱 Ponte Wi-Fi ativa — mantenha o celular no mesmo Wi-Fi (seu painel apenas autentica e não retransmite vídeo).",
                        color = Color(0xFFC5E9F7),
                        fontSize = 10.sp,
                    )
                }
            }

            // Live DLNA/Cast telemetry pill so connection health is always transparent
            val stats = castState.proxyStats
            val mbSent = stats.bytesSent / (1024.0 * 1024.0)
            val tvStateText = castState.tvTransportState.ifBlank { if (castState.isPlayingOnTv) "PLAYING" else "PAUSED" }
            val telemetry = buildString {
                append(if (device.protocol == CastProtocol.CHROMECAST) "Cast" else "DLNA")
                if (castState.castingDirectMode) {
                    append(" Direto (CDN)")
                }
                append(" • TV: ")
                append(tvStateText)
                if (!castState.castingDirectMode) {
                    append(" • ")
                    append(stats.totalRequests)
                    append(" reqs")
                    if (stats.prefetchHits > 0) {
                        append(" • ")
                        append(stats.prefetchHits)
                        append(" cache")
                    }
                    if (stats.bytesSent > 0L) {
                        append(" • ")
                        append("%.1f MB".format(mbSent))
                    }
                }
                if (castState.autoReconnectCount > 0) {
                    append(" • ")
                    append(castState.autoReconnectCount)
                    append(" rec.")
                }
            }
            val subDiag = if (castState.castingDirectMode) {
                "Sem uso do celular — pode desconectar do Wi-Fi ou fechar o app"
            } else {
                buildString {
                    if (stats.bindAddress.isNotBlank()) append(stats.bindAddress)
                    if (stats.lastHttpSummary.isNotBlank()) {
                        if (isNotEmpty()) append(" • ")
                        append(stats.lastHttpSummary)
                    }
                }
            }
            Text(
                castState.busyAction ?: telemetry,
                color = Color(0xFF98B0CC),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subDiag.isNotBlank()) {
                Text(
                    subDiag,
                    color = Color(0xFF6F849E),
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // VOD Seek Bar on TV
            if (!castState.castingIsLive && castState.tvDurationMs > 0L) {
                val shownPos = if (scrubbing) scrubMs.toLong() else castState.tvPositionMs
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        CinemaPlayerLogic.formatTimeMs(shownPos),
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Slider(
                        value = shownPos.toFloat().coerceIn(0f, castState.tvDurationMs.toFloat()),
                        onValueChange = {
                            scrubbing = true
                            scrubMs = it
                        },
                        onValueChangeFinished = {
                            scrubbing = false
                            onSeekTo(scrubMs.toLong())
                        },
                        valueRange = 0f..castState.tvDurationMs.toFloat().coerceAtLeast(1f),
                        colors = SliderDefaults.colors(
                            thumbColor = CastCyan,
                            activeTrackColor = CastCyan,
                            inactiveTrackColor = Color.White.copy(alpha = 0.25f),
                        ),
                        modifier = Modifier.weight(1f).height(26.dp),
                    )
                    Text(
                        CinemaPlayerLogic.formatTimeMs(castState.tvDurationMs),
                        color = Color(0xFFB8C6D9),
                        fontSize = 12.sp,
                    )
                }
            }

            // Main Transport Buttons
            Row(
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (castState.castingIsLive && onPrevious != null) {
                    CastRoundControl("⏮", onClick = onPrevious)
                } else if (!castState.castingIsLive) {
                    CastRoundControl("-15s") { onSeekRelative(-15_000L) }
                }

                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(CastCyan.copy(alpha = 0.18f))
                        .border(2.dp, CastCyan, CircleShape)
                        .clickable(onClick = onTogglePlayPause),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (castState.isPlayingOnTv) "⏸" else "▶",
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }

                if (castState.castingIsLive && onNext != null) {
                    CastRoundControl("⏭", onClick = onNext)
                } else if (!castState.castingIsLive) {
                    CastRoundControl("+15s") { onSeekRelative(15_000L) }
                }
            }

            // TV Volume Controls
            if (device.renderingControlUrl != null || device.protocol == CastProtocol.CHROMECAST) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CastPillButton("🔉 Vol -", highlighted = false) { onAdjustVolume(-8) }
                    Text(
                        "Volume TV: ${castState.tvVolume}%",
                        color = Color(0xFFD3DFEE),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    CastPillButton("🔊 Vol +", highlighted = false) { onAdjustVolume(8) }
                }
            }

            // Friendly error banner inside remote (e.g., variant switch or codec rejection)
            castState.errorMessage?.let { err ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0x33FF3B5C))
                        .border(1.dp, CastLiveRed.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 11.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(err, color = Color(0xFFFFD6DD), fontSize = 11.sp)
                    if (castState.canRetryInBridgeMode && onRetryInBridgeMode != null) {
                        CastPillButton(
                            label = "📱 Tentar em Modo Ponte",
                            highlighted = true,
                            accentColor = CastCyan,
                            enabled = castState.busyAction == null,
                            onClick = onRetryInBridgeMode,
                        )
                    }
                }
            }

            // Quality / Variant selector without disconnecting TV
            if (castState.availableVariants.size > 1 && onSelectVariant != null) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        "🎞️ Qualidade / Fonte (sem desconectar)",
                        color = Color(0xFF9FB0C7),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        castState.availableVariants.forEach { variant ->
                            val isActive = castState.activeVariantId == variant.id ||
                                castState.rawSourceUrl == variant.streamUrl
                            CastPillButton(
                                label = variant.label,
                                highlighted = isActive,
                                enabled = castState.busyAction == null && !isActive,
                                onClick = { onSelectVariant(variant) },
                            )
                        }
                    }
                }
            }

            // Audio & Subtitle track selector for VOD on Chromecast / HLS
            val audioTracks = castState.availableTracks.filter { it.type == CastTrackType.AUDIO }
            val subtitleTracks = castState.availableTracks.filter { it.type == CastTrackType.TEXT }
            if (!castState.castingIsLive &&
                (audioTracks.isNotEmpty() || subtitleTracks.isNotEmpty()) &&
                (onSelectAudioTrack != null || onSelectSubtitleTrack != null)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CastPillButton(
                        label = if (showTracksPanel) "🔊 Áudio / Legendas ▴" else "🔊 Áudio / Legendas ▾",
                        highlighted = showTracksPanel,
                        onClick = { showTracksPanel = !showTracksPanel },
                    )
                    if (showTracksPanel) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF0A0F1A))
                                .border(1.dp, Color(0x28FFFFFF), RoundedCornerShape(12.dp))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (audioTracks.isNotEmpty() && onSelectAudioTrack != null) {
                                Text("Áudio", color = CastCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    audioTracks.forEach { track ->
                                        val selected = track.trackId in castState.activeTrackIds
                                        CastPillButton(
                                            label = track.name,
                                            highlighted = selected,
                                            onClick = { onSelectAudioTrack(track.trackId) },
                                        )
                                    }
                                }
                            }
                            if (subtitleTracks.isNotEmpty() && onSelectSubtitleTrack != null) {
                                Text("Legendas", color = CastCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    val noneSelected = subtitleTracks.none { it.trackId in castState.activeTrackIds }
                                    CastPillButton(
                                        label = "Desativada",
                                        highlighted = noneSelected,
                                        onClick = { onSelectSubtitleTrack(null) },
                                    )
                                    subtitleTracks.forEach { track ->
                                        val selected = track.trackId in castState.activeTrackIds
                                        CastPillButton(
                                            label = track.name,
                                            highlighted = selected,
                                            onClick = { onSelectSubtitleTrack(track.trackId) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Series continuity: Next Episode banner & auto-next on natural end
            val nextEp = castState.nextEpisodeTitle
            if (!castState.castingIsLive && !nextEp.isNullOrBlank() && onNext != null) {
                if (castState.episodeFinishedOnTv && !autoNextCancelled) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(CastGreen.copy(alpha = 0.16f))
                            .border(1.dp, CastGreen.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            "⏭ Próximo episódio em ${autoNextCountdown}s: $nextEp",
                            color = Color(0xFFD2FDE8),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CastPillButton(
                                label = "▶ Reproduzir agora",
                                highlighted = true,
                                accentColor = CastGreen,
                                onClick = onNext,
                            )
                            CastPillButton(
                                label = "Cancelar",
                                highlighted = false,
                                onClick = { autoNextCancelled = true },
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        CastPillButton(
                            label = "⏭ Próximo: ${nextEp.take(28)}",
                            highlighted = false,
                            onClick = onNext,
                        )
                    }
                }
            }

            if (castState.diagnosticLog.isNotEmpty()) {
                CastDiagnosticCard(logs = castState.diagnosticLog, initiallyExpanded = false)
            }

            // Quick Bottom Actions
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (castState.castingDirectMode) {
                    CastPillButton(
                        label = "☁️ Soltar celular",
                        highlighted = true,
                        accentColor = CastGreen,
                        onClick = onDetachKeepPlaying,
                    )
                    CastPillButton("🧭 Navegar", highlighted = false, onClick = onBack)
                    CastPillButton("✕ Parar TV", highlighted = false, onClick = onDisconnect)
                } else {
                    CastPillButton("🔄 Reconectar", highlighted = false, onClick = onReconnect)
                    CastPillButton("🧭 Navegar", highlighted = false, onClick = onBack)
                    CastPillButton("📲 Celular", highlighted = true, onClick = onDisconnect)
                }
            }
        }
        }
    }
}

@Composable
private fun BatteryBackgroundBanner() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var unrestricted by remember { mutableStateOf(CastPowerPolicy.isBatteryUnrestricted(context)) }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                unrestricted = CastPowerPolicy.isBatteryUnrestricted(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (unrestricted) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(CastGreen.copy(alpha = 0.12f))
                .border(1.dp, CastGreen.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                .padding(horizontal = 11.dp, vertical = 7.dp),
        ) {
            Text(
                "✓ 2º plano liberado — pode minimizar o app ou bloquear a tela sem travar a TV.",
                color = Color(0xFFCFFCE5),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0x33FFB300))
                .border(1.dp, Color(0xAAFFB300), RoundedCornerShape(10.dp))
                .clickable { CastPowerPolicy.requestUnrestrictedBattery(context) }
                .padding(horizontal = 11.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("⚡", fontSize = 15.sp)
            Column(Modifier.weight(1f)) {
                Text(
                    "Liberar 2º plano (toque aqui)",
                    color = Color(0xFFFFE599),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "Evita que o Android trave a TV ~30s depois de minimizar o app.",
                    color = Color(0xFFFFF0C2),
                    fontSize = 10.sp,
                )
            }
            Text("Liberar ›", color = Color(0xFFFFD54F), fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun CastFallbackOptionRow(
    icon: String,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CastCard)
            .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(icon, fontSize = 19.sp)
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = Color(0xFF97A7BD), fontSize = 11.sp, maxLines = 2)
        }
        Text("›", color = CastCyan, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun CastPillButton(
    label: String,
    highlighted: Boolean,
    enabled: Boolean = true,
    accentColor: Color = CastCyan,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (highlighted) accentColor.copy(alpha = 0.22f) else Color(0xFF1A2234))
            .border(
                1.dp,
                if (highlighted) accentColor else CastBorder,
                RoundedCornerShape(16.dp),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (!enabled) Color(0xFF6B778C) else if (highlighted) accentColor else Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun CastDiagnosticCard(
    logs: List<String>,
    initiallyExpanded: Boolean,
) {
    val context = LocalContext.current
    var expanded by remember(initiallyExpanded) { mutableStateOf(initiallyExpanded) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF0A0F1A))
            .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = if (expanded) "📋 Diagnóstico Cast (${logs.size}) ▴" else "📋 Diagnóstico Cast (${logs.size}) ▾",
                color = Color(0xFF9FB0C7),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .weight(1f)
                    .clickable { expanded = !expanded },
            )
            Text(
                text = "Copiar",
                color = CastCyan,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clickable {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("Starlink Cast Diag", logs.joinToString("\n")))
                        Toast.makeText(context, "Diagnóstico copiado!", Toast.LENGTH_SHORT).show()
                    }
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        if (expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                logs.takeLast(8).forEach { line ->
                    Text(
                        text = "• $line",
                        color = Color(0xFFB8C7DC),
                        fontSize = 10.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun CastRoundControl(
    label: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(Color(0xFF1A2234))
            .border(1.dp, CastBorder, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}
