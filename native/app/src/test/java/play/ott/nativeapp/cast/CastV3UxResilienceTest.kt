package play.ott.nativeapp.cast

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CastV3UxResilienceTest {

    private val chromecastDevice = CastDevice(
        id = "cast-living-room",
        friendlyName = "Chromecast Sala",
        manufacturer = "Google Inc.",
        modelName = "Chromecast",
        host = "192.168.1.55",
        locationUrl = "cast://192.168.1.55:8009",
        avTransportControlUrl = "cast://192.168.1.55:8009",
        renderingControlUrl = null,
        protocol = CastProtocol.CHROMECAST,
        port = 8009,
    )

    private val samsungTv = CastDevice(
        id = "uuid:samsung-living-room",
        friendlyName = "Samsung QLED Sala",
        manufacturer = "Samsung Electronics",
        modelName = "QN55Q60",
        host = "192.168.1.60",
        locationUrl = "http://192.168.1.60:9197/dmr",
        avTransportControlUrl = "http://192.168.1.60:9197/upnp/control/AVTransport1",
        renderingControlUrl = "http://192.168.1.60:9197/upnp/control/RenderingControl1",
        protocol = CastProtocol.DLNA,
    )

    @Test
    fun switchVariantKeepsSessionGenerationAndConnectedReceiver() = runBlocking {
        var disconnectCalls = 0
        val receivedUrls = mutableListOf<String>()
        val controller = UniversalCastController(
            chromecastDisconnectHook = { disconnectCalls++ },
            castAttemptExecutor = { _, url, _, _, _ ->
                receivedUrls += url
                CastAttemptResult(success = true, effectiveUrl = url, initialVolume = 60, isDirectMode = true)
            },
        )

        val variants = listOf(
            CastQualityVariant("ch-4k", "4K", "Globo RJ 4K", "https://cdn.example.com/live/4k.m3u8"),
            CastQualityVariant("ch-fhd", "FHD", "Globo RJ FHD", "https://cdn.example.com/live/fhd.m3u8"),
            CastQualityVariant("ch-hd", "HD", "Globo RJ HD", "https://cdn.example.com/live/hd.m3u8"),
        )

        val connected = controller.castMedia(
            context = null,
            device = chromecastDevice,
            rawUrl = variants[0].streamUrl,
            title = variants[0].title,
            isLive = true,
            mediaId = variants[0].id,
            variants = variants,
            activeVariantId = variants[0].id,
        )
        assertTrue(connected)
        val genBefore = controller.currentGenerationForTest()
        assertTrue(genBefore > 0L)

        val switched = controller.switchVariant(context = null, variant = variants[2])
        assertTrue(switched)
        assertEquals(genBefore, controller.currentGenerationForTest())
        assertEquals(0, disconnectCalls)
        assertEquals(chromecastDevice, controller.state.value.connectedDevice)
        assertEquals("ch-hd", controller.state.value.activeVariantId)
        assertEquals("Globo RJ HD", controller.state.value.castingTitle)
        assertEquals(variants[2].streamUrl, controller.state.value.rawSourceUrl)
        assertEquals(listOf(variants[0].streamUrl, variants[2].streamUrl), receivedUrls)
    }

    @Test
    fun parseMediaStatusAndSwitchAudioAndSubtitleTracks() = runBlocking {
        val statusPayload = """
            {
              "type": "MEDIA_STATUS",
              "status": [{
                "mediaSessionId": 42,
                "playerState": "PLAYING",
                "currentTime": 125.5,
                "activeTrackIds": [1, 10],
                "media": {
                  "duration": 3600.0,
                  "tracks": [
                    {"trackId": 1, "type": "AUDIO", "name": "Português", "language": "pt-BR"},
                    {"trackId": 2, "type": "AUDIO", "name": "English", "language": "en-US"},
                    {"trackId": 10, "type": "TEXT", "name": "PT-BR", "language": "pt-BR"},
                    {"trackId": 11, "type": "TEXT", "name": "EN", "language": "en"}
                  ]
                }
              }]
            }
        """.trimIndent()

        val parsed = GoogleCastProtocol.parseMediaStatus(statusPayload)
        assertNotNull(parsed)
        assertEquals(4, parsed!!.tracks.size)
        assertEquals(listOf(1, 10), parsed.activeTrackIds)

        val editJson = GoogleCastProtocol.buildEditTracksInfoJson(requestId = 7, mediaSessionId = 42, activeTrackIds = listOf(2, 10))
        assertTrue(editJson.contains("\"type\":\"EDIT_TRACKS_INFO\""))
        assertTrue(editJson.contains("\"mediaSessionId\":42"))
        assertTrue(editJson.contains("\"activeTrackIds\":[2,10]"))

        val sentTrackSets = mutableListOf<List<Int>>()
        val controller = UniversalCastController(
            chromecastStatusHook = { parsed },
            chromecastEditTracksHook = { ids ->
                sentTrackSets += ids
                true
            },
        )
        controller.setSessionStateForTest(
            CastSessionState(
                connectedDevice = chromecastDevice,
                castingMediaId = "movie-100",
                castingTitle = "Filme Teste",
                castingIsLive = false,
                isPlayingOnTv = true,
                tvTransportState = "PLAYING",
            ),
        )

        controller.pollPosition()
        assertEquals(4, controller.state.value.availableTracks.size)
        assertEquals(listOf(1, 10), controller.state.value.activeTrackIds)

        assertTrue(controller.selectAudioTrack(2))
        assertEquals(listOf(2, 10), controller.state.value.activeTrackIds)

        assertTrue(controller.selectSubtitleTrack(null))
        assertEquals(listOf(2), controller.state.value.activeTrackIds)

        assertTrue(controller.selectSubtitleTrack(11))
        assertEquals(listOf(2, 11), controller.state.value.activeTrackIds)
        assertEquals(listOf(listOf(2, 10), listOf(2), listOf(2, 11)), sentTrackSets)
    }

    @Test
    fun persistsResumePositionOnWatchdogDetachAndDisconnectAndTriggersNextEpisode() = runBlocking {
        val persisted = mutableListOf<Triple<String, Long, Long>>()
        val endedMediaIds = mutableListOf<String>()
        var currentStatus = CastMediaStatus(
            mediaSessionId = 9,
            playerState = "PLAYING",
            currentTimeSec = 600.0,
            durationSec = 2400.0,
            idleReason = null,
        )

        val controller = UniversalCastController(
            chromecastStatusHook = { currentStatus },
            chromecastDisconnectHook = { },
            onResumePositionPersist = { id, pos, dur -> persisted += Triple(id, pos, dur) },
            onNaturalMediaEnd = { id -> endedMediaIds += id },
        )

        controller.setSessionStateForTest(
            CastSessionState(
                connectedDevice = chromecastDevice,
                castingMediaId = "ep-s01e01",
                castingTitle = "Série X - S01E01",
                castingDirectMode = true,
                castingIsLive = false,
                isPlayingOnTv = true,
                tvTransportState = "PLAYING",
                tvPositionMs = 590_000L,
                tvDurationMs = 2_400_000L,
                nextEpisodeTitle = "Série X - S01E02",
            ),
        )

        // 1. Watchdog persists updated TV position
        controller.watchdogTick(context = null)
        assertTrue(persisted.any { it.first == "ep-s01e01" && it.second == 600_000L })

        // 2. Natural episode end triggers episodeFinishedOnTv + callback
        currentStatus = CastMediaStatus(
            mediaSessionId = 9,
            playerState = "IDLE",
            currentTimeSec = 2398.0,
            durationSec = 2400.0,
            idleReason = "FINISHED",
        )
        controller.watchdogTick(context = null)
        assertTrue(controller.state.value.episodeFinishedOnTv)
        assertEquals(listOf("ep-s01e01"), endedMediaIds)

        // 3. Detach ("Soltar celular") also forces resume persistence
        controller.setSessionStateForTest(
            CastSessionState(
                connectedDevice = chromecastDevice,
                castingMediaId = "ep-s01e02",
                castingTitle = "Série X - S01E02",
                castingDirectMode = true,
                castingIsLive = false,
                isPlayingOnTv = true,
                tvTransportState = "PLAYING",
                tvPositionMs = 420_000L,
                tvDurationMs = 2_500_000L,
            ),
        )
        assertTrue(controller.detachKeepPlaying(context = null))
        assertTrue(persisted.any { it.first == "ep-s01e02" && it.second == 420_000L })

        // 4. Disconnect also forces resume persistence
        controller.setSessionStateForTest(
            CastSessionState(
                connectedDevice = samsungTv,
                castingMediaId = "ep-s01e03",
                castingTitle = "Série X - S01E03",
                castingDirectMode = false,
                castingIsLive = false,
                isPlayingOnTv = true,
                tvTransportState = "PLAYING",
                tvPositionMs = 915_000L,
                tvDurationMs = 2_600_000L,
            ),
        )
        controller.disconnect(context = null)
        assertTrue(persisted.any { it.first == "ep-s01e03" && it.second == 915_000L })
    }

    @Test
    fun mapsDlnaAndCodecErrorsToFriendlyBridgeSuggestionWithoutLeakingUrl() = runBlocking {
        val leakedSecretUrl = "https://secret-panel.example.com/movie/user123/pass999/4421.ts?token=SUPERSECRET"
        val rawErrors = listOf(
            "UPnP 701 Transition not available for $leakedSecretUrl",
            "UPnP 714 Illegal MIME-Type video/mp2t for $leakedSecretUrl",
            "LOAD_FAILED • MEDIA_SRC_NOT_SUPPORTED (HEVC/AC3) at $leakedSecretUrl",
        )

        for (raw in rawErrors) {
            val (msg, suggestBridge) = CastFailureClassifier.buildFriendlyUiMessage(raw)
            assertEquals(CastFailureClassifier.FRIENDLY_FORMAT_OR_CODEC_HINT, msg)
            assertTrue(suggestBridge)
            assertFalse("Must never leak URL", msg.contains("secret-panel"))
            assertFalse("Must never leak token", msg.contains("SUPERSECRET"))
            assertFalse("Must never leak raw credentials", msg.contains("pass999"))
        }

        // End-to-end controller retry in Bridge mode
        val bridgeFlags = mutableListOf<Boolean>()
        val controller = UniversalCastController(
            castAttemptModeExecutor = { _, _, _, _, _, forceBridge ->
                bridgeFlags += forceBridge
                if (!forceBridge) {
                    CastAttemptResult(
                        success = false,
                        effectiveUrl = leakedSecretUrl,
                        error = "DLNA UPnP 714 Illegal MIME-Type HEVC for $leakedSecretUrl",
                    )
                } else {
                    CastAttemptResult(
                        success = true,
                        effectiveUrl = "http://192.168.1.10:49152/stream",
                        initialVolume = 50,
                        isDirectMode = false,
                    )
                }
            },
        )

        val firstTry = controller.castMedia(
            context = null,
            device = samsungTv,
            rawUrl = leakedSecretUrl,
            title = "Filme 4K HEVC",
            isLive = false,
            startPositionMs = 12_000L,
            mediaId = "vod-4k",
        )
        assertFalse(firstTry)
        assertEquals(CastFailureClassifier.FRIENDLY_FORMAT_OR_CODEC_HINT, controller.state.value.errorMessage)
        assertTrue(controller.state.value.canRetryInBridgeMode)
        assertFalse(controller.state.value.errorMessage.orEmpty().contains("SUPERSECRET"))

        val retryOk = controller.retryLastInBridgeMode(context = null)
        assertTrue(retryOk)
        assertEquals(listOf(false, true), bridgeFlags)
        assertFalse(controller.state.value.castingDirectMode)
        assertFalse(controller.state.value.canRetryInBridgeMode)
        assertEquals(samsungTv, controller.state.value.connectedDevice)
    }
}
