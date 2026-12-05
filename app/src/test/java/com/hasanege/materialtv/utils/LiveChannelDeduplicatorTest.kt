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
    fun deduplicate_preservesNumberedChannelsLikePremiereAndEspn() {
        val raw = listOf(
            ch(1, "PREMIERE CLUBES FHD", "sports"),
            ch(2, "PREMIERE 2 FHD", "sports"),
            ch(3, "PREMIERE 2 HD", "sports"),
            ch(4, "PREMIERE 3 FHD", "sports"),
            ch(5, "PREMIERE 4 FHD", "sports"),
            ch(6, "PREMIERE 5 FHD", "sports"),
            ch(7, "PREMIERE 6 FHD", "sports"),
            ch(8, "PREMIERE 7 FHD", "sports"),
            ch(9, "PREMIERE 8 FHD", "sports"),
            ch(10, "ESPN 2 FHD", "sports"),
            ch(11, "ESPN 3 FHD", "sports"),
            ch(12, "ESPN 4 FHD", "sports")
        )

        val result = LiveChannelDeduplicator.deduplicate(raw)

        // Premiere 2 FHD + Premiere 2 HD collapse to 1; all other numbered channels MUST remain!
        assertEquals(11, result.size)
        assertEquals(listOf(1, 2, 4, 5, 6, 7, 8, 9, 10, 11, 12), result.map { it.streamId })
    }

    @Test
    fun deduplicateWithVariants_ordersFhdToHdToSdFallbackCleanly() {
        val raw = listOf(
            ch(101, "SPORTV FHD", "sports", icon = "https://img/sportv.png"),
            ch(102, "SPORTV HD", "sports", icon = "https://img/sportv.png"),
            ch(103, "SPORTV SD", "sports"),
            ch(104, "SPORTV FHD H.265", "sports")
        )

        val result = LiveChannelDeduplicator.deduplicateWithVariants(raw)
        assertEquals(1, result.primaryStreams.size)
        assertEquals(101, result.primaryStreams.first().streamId)

        LiveChannelVariantRegistry.updateAll(result.variantsByPrimaryId)
        val firstFallback = LiveChannelVariantRegistry.nextFallbackVariant(101, 101)
        val secondFallback = LiveChannelVariantRegistry.nextFallbackVariant(101, firstFallback!!.streamId)
        assertEquals(102, firstFallback.streamId) // FHD -> HD
        assertEquals(103, secondFallback!!.streamId) // HD -> SD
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

    @Test
    fun deduplicate_inheritsLogoFromVariantAndCollapsesAEGroup() {
        val raw = listOf(
            ch(1, "A&E", "movies"),
            ch(2, "A&E FHD", "movies"),
            ch(3, "A&E FHD H.265", "movies", icon = "https://img/ae.png", epg = "ae.br"),
            ch(4, "A&E HD", "movies"),
            ch(5, "A&E HD ¹", "movies"),
            ch(6, "A&E HD ²", "movies")
        )

        val result = LiveChannelDeduplicator.deduplicateWithVariants(raw)

        assertEquals(1, result.primaryStreams.size)
        assertEquals("https://img/ae.png", result.primaryStreams.first().streamIcon)
        assertEquals("ae.br", result.primaryStreams.first().epgChannelId)
        assertEquals(6, result.variantsByPrimaryId[result.primaryStreams.first().streamId]?.size)
    }
}
