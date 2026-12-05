package com.hasanege.materialtv.network

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class SessionManagerStreamUrlTest {

    @After
    fun tearDown() {
        SessionManager.clear()
    }

    @Test
    fun `live stream without bearer token uses renewable live-hls m3u8 endpoint`() {
        SessionManager.clear()
        SessionManager.serverUrl = "https://panel.example.test/"
        SessionManager.username = "cliente"
        SessionManager.password = "segredo"

        val url = SessionManager.buildStreamUrl("live", 2001842931, "ts")
        assertEquals("https://panel.example.test/live-hls/cliente/segredo/2001842931.m3u8", url)
    }

    @Test
    fun `live stream with M81 bearer token uses live m3u8 for M81PlaybackResolver`() {
        SessionManager.initializeM81(
            baseUrl = "https://panel.example.test",
            user = "cliente",
            pass = "",
            token = "tok-123",
            deviceId = "dev-123"
        )

        val url = SessionManager.buildStreamUrl("live", 2001842931, "ts")
        assertEquals("https://panel.example.test/live/cliente//2001842931.m3u8", url)
    }

    @Test
    fun `vod and series streams preserve kind and container extension without double slash`() {
        SessionManager.clear()
        SessionManager.serverUrl = "https://panel.example.test/"
        SessionManager.username = "cliente"
        SessionManager.password = "segredo"

        assertEquals(
            "https://panel.example.test/movie/cliente/segredo/555.mp4",
            SessionManager.buildStreamUrl("movie", 555, "mp4")
        )
        assertEquals(
            "https://panel.example.test/series/cliente/segredo/777.mkv",
            SessionManager.buildStreamUrl("series", 777, ".mkv")
        )
    }
}
