package com.hasanege.materialtv.utils

import com.hasanege.materialtv.model.LiveStream
import java.text.Normalizer

object LiveChannelDeduplicator {

    private val QUALITY_SUFFIX_REGEX = Regex(
        """(?i)(?:\s*[\[(]?(?:4k|uhd|fhd|full\s*hd|hd|sd|h\.?265|hevc|h\.?264|alt|backup|bkp|60fps|hdr|\*)[\])]?)+$"""
    )

    internal fun baseChannelKey(name: String?): String {
        if (name.isNullOrBlank()) return ""
        val decomposed = Normalizer.normalize(name, Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .replace("¹", " ")
            .replace("²", " ")
            .replace("³", " ")
            .replace("*", " ")
            .lowercase()
            .replace(Regex("[|\\-–—:_]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val stripped = decomposed.replace(QUALITY_SUFFIX_REGEX, "").trim()
        return stripped.ifBlank { decomposed }
    }

    internal fun qualityScore(stream: LiveStream): Int {
        val name = (stream.name ?: "").lowercase()
        var score = 0
        if (!stream.streamIcon.isNullOrBlank()) score += 50
        if (!stream.epgChannelId.isNullOrBlank()) score += 40
        // Prefer standard H.264 FHD/HD over H.265/HEVC for broader hardware compatibility,
        // while still ranking FHD/HD above bare SD.
        val isHevc = name.contains("h.265") || name.contains("h265") || name.contains("hevc")
        score += when {
            name.contains("fhd") || name.contains("full hd") -> if (isHevc) 25 else 35
            name.contains("4k") || name.contains("uhd") -> if (isHevc) 22 else 30
            Regex("""\bhd\b""").containsMatchIn(name) -> if (isHevc) 20 else 28
            Regex("""\bsd\b""").containsMatchIn(name) -> 10
            else -> 15
        }
        return score
    }

    /**
     * Remove canais duplicados (mesmo nome exato ou variantes de resolução SD/HD/FHD/H.265)
     * dentro da mesma categoria, preservando a melhor entrada (com logo, EPG e melhor compatibilidade)
     * e mantendo a ordem original do catálogo.
     */
    fun deduplicate(streams: List<LiveStream>): List<LiveStream> {
        if (streams.size <= 1) return streams

        val bestByCategoryAndBase = LinkedHashMap<Pair<String, String>, LiveStream>()
        for (stream in streams) {
            val catKey = (stream.categoryId ?: "").trim()
            val baseKey = baseChannelKey(stream.name)
            if (baseKey.isBlank()) {
                bestByCategoryAndBase[catKey to "id:${stream.streamId}"] = stream
                continue
            }
            val key = catKey to baseKey
            val existing = bestByCategoryAndBase[key]
            if (existing == null || qualityScore(stream) > qualityScore(existing)) {
                bestByCategoryAndBase[key] = stream
            }
        }
        return bestByCategoryAndBase.values.toList()
    }
}
