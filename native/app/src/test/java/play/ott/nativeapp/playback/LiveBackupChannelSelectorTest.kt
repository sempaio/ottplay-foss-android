package play.ott.nativeapp.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import play.ott.nativeapp.core.MediaEntry
import play.ott.nativeapp.core.MediaKind

class LiveBackupChannelSelectorTest {
    private fun live(
        id: String,
        name: String,
        url: String,
        group: String = "Canais",
        sourceId: String = "starlink",
    ) = MediaEntry(
        id = id,
        sourceId = sourceId,
        kind = MediaKind.LIVE,
        name = name,
        group = group,
        url = url,
    )

    @Test
    fun normalizesQualityCodecAndBackupMarkersWhilePreservingChannelIdentity() {
        assertEquals("globo rj", LiveBackupChannelSelector.normalizeChannelKey("Globo RJ FHD [H.265]"))
        assertEquals("globo rj", LiveBackupChannelSelector.normalizeChannelKey("TV Globo Rio de Janeiro (1080p)"))
        assertEquals("globo sp", LiveBackupChannelSelector.normalizeChannelKey("Globo São Paulo HD"))
        assertNotEquals(
            LiveBackupChannelSelector.normalizeChannelKey("SporTV 2 HD"),
            LiveBackupChannelSelector.normalizeChannelKey("SporTV 3 HD"),
        )
        assertEquals(
            LiveBackupChannelSelector.normalizeChannelKey("SBT FHD"),
            LiveBackupChannelSelector.normalizeChannelKey("SBT HD Backup 2"),
        )
    }

    @Test
    fun prioritizesStableDirectChannelAndAlternateHost() {
        val failed = live("1", "Record News FHD", "http://panel.a/live/1.m3u8", group = "Noticias")
        val sameHostHd = live("2", "Record News HD", "http://panel.a/live/2.m3u8", group = "Noticias")
        val directFast = live(
            "3",
            "Record News",
            "https://cdn.fast.example/recordnews/index.m3u8",
            group = "TV Aberta & FAST BR",
        )
        val otherChannel = live("4", "Band News HD", "https://cdn.fast.example/bandnews.m3u8", group = "TV Aberta & FAST BR")

        val chosen = LiveBackupChannelSelector.selectNextBackup(
            failed = failed,
            candidates = listOf(failed, sameHostHd, directFast, otherChannel),
            triedIds = emptySet(),
        )
        assertNotNull(chosen)
        assertEquals("3", chosen!!.id)
    }

    @Test
    fun failoverSessionNeverLoopsAndCapsAttempts() {
        val ch1 = live("1", "Premiere 1 FHD", "http://host1/1.m3u8")
        val ch2 = live("2", "Premiere 1 HD", "http://host2/2.m3u8")
        val ch3 = live("3", "Premiere 1 SD", "http://host3/3.m3u8")
        val ch4 = live("4", "Premiere 1 [H.265]", "http://host4/4.m3u8")
        val ch5 = live("5", "Premiere 1 Reserva", "http://host5/5.m3u8")
        val pool = listOf(ch1, ch2, ch3, ch4, ch5)

        val session = LiveFailoverSession(maxAttempts = 3)
        session.onManualPlay(ch1)

        val b1 = session.nextBackupForFailure(ch1, pool)
        assertNotNull(b1)
        val b2 = session.nextBackupForFailure(b1!!, pool)
        assertNotNull(b2)
        val b3 = session.nextBackupForFailure(b2!!, pool)
        assertNotNull(b3)
        // 4th attempt must be blocked by maxAttempts = 3
        val b4 = session.nextBackupForFailure(b3!!, pool)
        assertNull(b4)

        // Manual zap resets attempt budget
        session.onManualPlay(ch1)
        assertNotNull(session.nextBackupForFailure(ch1, pool))
    }

    @Test
    fun qualityVariantsOrdersFrom4kToSdAndKeepsDistinctChannelsSeparate() {
        val sd = live("1", "SporTV 2 SD", "http://host1/sd.m3u8")
        val fhd = live("2", "SporTV 2 FHD", "http://host1/fhd.m3u8")
        val hd = live("3", "SporTV 2 HD", "http://host1/hd.m3u8")
        val uhd = live("4", "SporTV 2 4K", "http://host1/4k.m3u8")
        val other = live("5", "SporTV 3 FHD", "http://host1/sp3.m3u8")

        val variants = LiveBackupChannelSelector.qualityVariants(
            current = hd,
            candidates = listOf(sd, fhd, hd, uhd, other),
        )
        assertEquals(listOf("4", "2", "3", "1"), variants.map { it.id })
    }
}
