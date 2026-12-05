package com.hasanege.materialtv.utils

import com.hasanege.materialtv.model.LiveStream
import org.junit.Assert.assertEquals
import org.junit.Test

class LiveChannelDeduplicatorTest {

    private fun ch(id: Int, name: String, cat: String = "doc", icon: String? = null, epg: String? = null) =
        LiveStream(streamId = id, name = name, streamIcon = icon, epgChannelId = epg, categoryId = cat)

    @Test
    fun deduplicate_collapsesExactAndResolutionDuplicatesKeepingBestEntry() {
        val raw = listOf(
            ch(1, "ANIMAL PLANET", "doc"),
            ch(2, "ANIMAL PLANET", "doc"),
            ch(3, "ANIMAL PLANET FHD", "doc", icon = "https://img/ap.png", epg = "animal.br"),
            ch(4, "ANIMAL PLANET FHD", "doc"),
            ch(5, "ANIMAL PLANET FHD H.265", "doc"),
            ch(6, "ANIMAL PLANET HD", "doc"),
            ch(7, "HGTV FHD", "doc", icon = "https://img/hgtv.png"),
            ch(8, "HGTV FHD H.265", "doc", icon = "https://img/hgtv.png")
        )

        val result = LiveChannelDeduplicator.deduplicate(raw)

        assertEquals(2, result.size)
        assertEquals(3, result[0].streamId)
        assertEquals(7, result[1].streamId)
    }

    @Test
    fun deduplicate_keepsDistinctChannelsAcrossDifferentCategories() {
        val raw = listOf(
            ch(10, "ESPN FHD", "sports"),
            ch(11, "ESPN FHD", "4k")
        )

        val result = LiveChannelDeduplicator.deduplicate(raw)

        assertEquals(2, result.size)
    }
}
