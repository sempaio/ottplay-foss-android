package play.ott.nativeapp.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import play.ott.nativeapp.core.MediaEntry
import play.ott.nativeapp.core.MediaKind

class LiveQualityGroupsTest {
    @Test fun globoRio720pJoinsOtherRioQualitiesNotSaoPaulo() {
        val items = listOf(
            entry("TV Globo Rio de Janeiro (720p)", "Canais abertos"),
            entry("Globo RJ HD", "TV Brasileira"),
            entry("Globo RJ FHD", "TV Brasileira"),
            entry("Globo SP HD", "TV Brasileira"),
        )
        val cards = liveQualityCards(items) {
            play.ott.nativeapp.data.SmartLiveCatalog.category(
                it, setOf("Abertos", "TV Brasileira"))
        }
        assertEquals(2, cards.size)
        val rio = cards.first { it.displayName == "Globo RJ" }
        assertEquals(3, rio.options.size)
        assertEquals(items.take(3).map { it.id }.toSet(), rio.options.map { it.id }.toSet())
        assertTrue(rio.options.any { qualityName(it.name) == "720p" })
        assertTrue(cards.any { it.entry.name == "Globo SP HD" })
    }

    @Test fun equivalentXtreamCategoriesJoinOnlyQualityVariantsOfSameChannel() {
        val input = listOf(
            entry("Globo RJ SD", "Canais abertos"),
            entry("Globo RJ FHD", "CANAIS: ABERTOS ✨"),
            entry("Globo SP HD", "TV Brasileira"),
        )
        val cards = liveQualityCards(input) { media ->
            play.ott.nativeapp.data.XtreamDisplayGroups.label(media.group, media.kind)
        }
        assertEquals(2, cards.size)
        val rj = cards.first { it.displayName == "Globo RJ" }
        assertEquals(2, rj.options.size)
        assertEquals(input.take(2).map { it.id }.toSet(), rj.options.map { it.id }.toSet())
    }


    @Test fun telecineBaseAndAllQualityCodecsBecomeOneSelectableCardAcrossProviderGroups() {
        val source = listOf(
            entry("TELECINE ACTION FHD H.265", "CANAIS: TELECINE ✨"),
            entry("TELECINE ACTION", "CANAIS: TELECINE ✨"),
            entry("TELECINE ACTION FHD", "Telecine"),
            entry("TELECINE ACTION HD", "Canais: Telecine"),
            entry("TELECINE CULT FHD H.265", "CANAIS: TELECINE ✨"),
            entry("TELECINE CULT HD", "Telecine"),
        )
        val cards = liveQualityCards(source) { it.group }
        assertEquals(2, cards.size)
        val action = cards.first { it.displayName == "TELECINE ACTION" }
        assertEquals(4, action.options.size)
        assertEquals(source.take(4).map { it.id }.toSet(), action.options.map { it.id }.toSet())
        assertEquals("FHD H.265", qualityName(action.options.first { it.name.endsWith("H.265") } .name))
        assertTrue(action.options.any { it.name == "TELECINE ACTION" })
        val cult = cards.first { it.displayName == "TELECINE CULT" }
        assertEquals(2, cult.options.size)
    }

    private fun entry(name: String, group: String = "Esportes", kind: MediaKind = MediaKind.LIVE, source: String = "starlink") =
        MediaEntry(id = "${source}:${group}:${name}", sourceId = source, name = name, group = group, kind = kind)

    @Test fun sportvQualitiesBecomeOneDisplayCardWithoutLosingAnyLinks() {
        val source = listOf(entry("SporTV SD"), entry("SporTV HD"), entry("SporTV FHD"),
            entry("SporTV FHD [H265]"), entry("SporTV 4K"))
        val cards = liveQualityCards(source)
        assertEquals(1, cards.size)
        assertEquals("SporTV", cards.single().displayName)
        assertEquals(5, cards.single().options.size)
        assertEquals(source.map { it.id }.toSet(), cards.single().options.map { it.id }.toSet())
        assertEquals("4K", qualityName(cards.single().options.first().name))
    }

    @Test fun numberedSportvChannelsStayDifferent() {
        val cards = liveQualityCards(listOf(entry("SporTV HD"), entry("SporTV 2 HD"),
            entry("SporTV 3 SD"), entry("SporTV 4 FHD")))
        assertEquals(4, cards.size)
    }

    @Test fun globoRegionalFeedsStayDifferent() {
        val cards = liveQualityCards(listOf(entry("Globo RJ HD"), entry("Globo RJ FHD"),
            entry("Globo SP HD"), entry("Globo SP SD")))
        assertEquals(2, cards.size)
        assertEquals(setOf("Globo RJ", "Globo SP"), cards.map { it.displayName }.toSet())
    }

    @Test fun codecDoesNotRemoveAlternateLink() {
        val cards = liveQualityCards(listOf(entry("Globo News FHD"), entry("Globo News FHD [H265]")))
        assertEquals(1, cards.size)
        assertEquals(2, cards.single().options.size)
        assertEquals(setOf("FHD", "FHD H.265"), cards.single().options.map { qualityName(it.name) }.toSet())
    }

    @Test fun neverMergeDifferentKindsCategoriesOrSources() {
        val cards = liveQualityCards(listOf(entry("SporTV HD"), entry("SporTV FHD", "Variedades"),
            entry("SporTV 4K", source = "other"), entry("SporTV SD", kind = MediaKind.MOVIE)))
        assertEquals(4, cards.size)
    }

    @Test fun unknownQualityOrRepeatedNameIsNotSilentlyMerged() {
        val cards = liveQualityCards(listOf(entry("Canal Local"), entry("Canal Local"),
            entry("HD TV Brasil"), entry("TV Brasil HD")))
        assertEquals(4, cards.size)
    }

    @Test fun originalEntriesAreUnchangedForPlaybackAndFavorite() {
        val original = listOf(entry("Globo RJ SD"), entry("Globo RJ HD"))
        val cards = liveQualityCards(original)
        assertEquals(original.toSet(), cards.single().options.toSet())
        assertTrue(original.all { it.name.endsWith("SD") || it.name.endsWith("HD") })
    }
}
