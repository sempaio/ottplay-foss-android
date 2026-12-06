package com.hasanege.materialtv.network

import kotlinx.coroutines.runBlocking
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.io.IOException

class M81PlaybackResolverTest {

    private val panelUrl = "https://panel.taila5c5c2.ts.net/"

    @Test
    fun buildStreamUrl_neverProducesDoubleSlash() {
        SessionManager.serverUrl = "https://panel.taila5c5c2.ts.net/"
        SessionManager.username = "u1"
        SessionManager.password = "p1"
        val url = SessionManager.buildStreamUrl("live", 2002150103, "ts")
        assertEquals("https://panel.taila5c5c2.ts.net/live-hls/u1/p1/2002150103.m3u8", url)
        SessionManager.clear()
    }

    @Test
    fun parsePlaybackTarget_handlesLiveMovieSeriesAndDoubleSlash() {
        val live = M81PlaybackResolver.parsePlaybackTarget(
            "https://panel.taila5c5c2.ts.net//live/user1/pass1/101.ts",
            panelUrl
        )
        assertEquals(M81PlaybackTarget("live", 101, "ts"), live)

        val movie = M81PlaybackResolver.parsePlaybackTarget(
            "https://panel.taila5c5c2.ts.net/movie/user1/pass1/202.mp4",
            panelUrl
        )
        assertEquals(M81PlaybackTarget("movie", 202, "mp4"), movie)

        val series = M81PlaybackResolver.parsePlaybackTarget(
            "https://panel.taila5c5c2.ts.net/series/user1/pass1/303.mkv",
            panelUrl
        )
        assertEquals(M81PlaybackTarget("series", 303, "mkv"), series)
    }

    @Test
    fun parsePlaybackTarget_ignoresExternalHosts() {
        val external = M81PlaybackResolver.parsePlaybackTarget(
            "https://other.server.test/live/user/pass/101.ts",
            panelUrl
        )
        assertNull(external)
    }

    @Test
    fun resolve_returnsRedirectLocationOn307() = runBlocking {
        val fakeApi = FakeM81AuthApi(
            playbackResponse = rawRedirect(307, "https://cdn.stream.test/authorized/101.m3u8")
        )

        val resolved = M81PlaybackResolver.resolve(
            url = "https://panel.taila5c5c2.ts.net/live/user/pass/101.m3u8",
            token = "valid-session-token-1234567890",
            deviceId = "device-001",
            panelUrl = panelUrl,
            apiProvider = { fakeApi }
        )

        assertEquals("https://cdn.stream.test/authorized/101.m3u8", resolved)
        assertEquals("live", fakeApi.lastKind)
        assertEquals(101, fakeApi.lastStreamId)
        assertEquals("m3u8", fakeApi.lastExtension)
    }

    @Test
    fun resolve_throwsClearErrorOn401AndNeverFallsBack() = runBlocking {
        val fakeApi = FakeM81AuthApi(
            playbackResponse = Response.error(
                401,
                """{"detail":"unauthorized"}""".toResponseBody("application/json".toMediaType())
            )
        )

        val failure = runCatching {
            M81PlaybackResolver.resolve(
                url = "https://panel.taila5c5c2.ts.net/live/user/pass/101.ts",
                token = "expired-token-12345678901234",
                deviceId = "device-001",
                panelUrl = panelUrl,
                apiProvider = { fakeApi }
            )
        }.exceptionOrNull()

        assertTrue(failure is IOException)
        assertTrue(failure!!.message!!.contains("sessão", ignoreCase = true))
    }

    @Test
    fun resolve_fallsBackToDirectUrlWhenPlaybackRouteNotDeployed404() = runBlocking {
        val fakeApi = FakeM81AuthApi(
            playbackResponse = Response.error(
                404,
                """{"detail":"Rota Xtream inexistente"}""".toResponseBody("application/json".toMediaType())
            )
        )

        val directMovie = "https://panel.taila5c5c2.ts.net/movie/user/pass/202.mp4"
        assertEquals(
            directMovie,
            M81PlaybackResolver.resolve(
                url = directMovie,
                token = "valid-token-1234567890123456",
                deviceId = "device-001",
                panelUrl = panelUrl,
                apiProvider = { fakeApi }
            )
        )

        val directLive = "https://panel.taila5c5c2.ts.net/live/user/pass/101.m3u8"
        assertEquals(
            "https://panel.taila5c5c2.ts.net/live-hls/user/pass/101.m3u8",
            M81PlaybackResolver.resolve(
                url = directLive,
                token = "valid-token-1234567890123456",
                deviceId = "device-001",
                panelUrl = panelUrl,
                apiProvider = { fakeApi }
            )
        )
    }

    @Test
    fun resolve_throwsOnMissingLocationHeader() = runBlocking {
        val fakeApi = FakeM81AuthApi(
            playbackResponse = rawRedirect(307, null)
        )

        val failure = runCatching {
            M81PlaybackResolver.resolve(
                url = "https://panel.taila5c5c2.ts.net/movie/user/pass/202.mp4",
                token = "valid-token-1234567890123456",
                deviceId = "device-001",
                panelUrl = panelUrl,
                apiProvider = { fakeApi }
            )
        }.exceptionOrNull()

        assertTrue(failure is IOException)
    }

    private fun rawRedirect(code: Int, location: String?): Response<Unit> {
        val headersBuilder = Headers.Builder()
        if (location != null) {
            headersBuilder.add("Location", location)
        }
        val raw = okhttp3.Response.Builder()
            .code(code)
            .message("Temporary Redirect")
            .protocol(Protocol.HTTP_1_1)
            .headers(headersBuilder.build())
            .request(Request.Builder().url("https://panel.taila5c5c2.ts.net/app/playback/live/101.m3u8").build())
            .build()
        return Response.error("".toResponseBody(null), raw)
    }

    private class FakeM81AuthApi(
        private val playbackResponse: Response<Unit>
    ) : M81AuthApi {
        var lastKind: String? = null
        var lastStreamId: Int? = null
        var lastExtension: String? = null

        override suspend fun login(request: M81LoginRequest) = M81LoginResponse(authorized = true)
        override suspend fun validate(request: M81SessionRequest) = M81ValidateResponse(authorized = true)
        override suspend fun logout(request: M81SessionRequest) = mapOf("ok" to true)
        override suspend fun resolvePlayback(kind: String, streamId: Int, extension: String): Response<Unit> {
            lastKind = kind
            lastStreamId = streamId
            lastExtension = extension
            return playbackResponse
        }
    }
}
