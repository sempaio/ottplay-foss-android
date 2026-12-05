package com.hasanege.materialtv.utils

import android.content.Context
import com.hasanege.materialtv.model.LiveStream
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap

@Serializable
data class LiveChannelVariant(
    val streamId: Int,
    val name: String,
    val qualityLabel: String
)

data class LiveDeduplicationResult(
    val primaryStreams: List<LiveStream>,
    val variantsByPrimaryId: Map<Int, List<LiveChannelVariant>>
)

object LiveChannelVariantRegistry {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val variantsMap = ConcurrentHashMap<Int, List<LiveChannelVariant>>()
    private const val FILE_NAME = "live_variants_v1.json"

    fun updateAll(newMap: Map<Int, List<LiveChannelVariant>>, context: Context? = null) {
        variantsMap.clear()
        variantsMap.putAll(newMap)
        if (context != null) {
            runCatching {
                val stringKeyed = newMap.mapKeys { it.key.toString() }
                File(context.filesDir, FILE_NAME).writeText(json.encodeToString(stringKeyed))
            }
        }
    }

    fun load(context: Context) {
        if (variantsMap.isNotEmpty()) return
        runCatching {
            val file = File(context.filesDir, FILE_NAME)
            if (!file.exists()) return
            val decoded = json.decodeFromString<Map<String, List<LiveChannelVariant>>>(file.readText())
            decoded.forEach { (k, v) ->
                k.toIntOrNull()?.let { variantsMap[it] = v }
            }
        }
    }

    fun getVariants(primaryStreamId: Int): List<LiveChannelVariant> {
        return variantsMap[primaryStreamId].orEmpty()
    }

    fun nextFallbackVariant(primaryStreamId: Int, currentStreamId: Int): LiveChannelVariant? {
        val variants = variantsMap[primaryStreamId] ?: return null
        if (variants.size <= 1) return null
        val currentIdx = variants.indexOfFirst { it.streamId == currentStreamId }
        val nextIdx = if (currentIdx < 0) 1 else currentIdx + 1
        return variants.getOrNull(nextIdx)
    }
}

object LiveChannelDeduplicator {

    private val QUALITY_SUFFIX_REGEX = Regex(
        """(?i)(?:\s*[\[(]?(?:4k|uhd|fhd|full\s*hd|hd|sd|h\.?265|hevc|h\.?264|alt|backup|bkp|60fps|hdr|\*)[\])]?)+$"""
    )

    internal fun baseChannelKey(name: String?): String {
        if (name.isNullOrBlank()) return ""
        val decomposed = Normalizer.normalize(name, Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .replace(Regex("[\\u00A0\\p{Z}]+"), " ")
            .replace("¹", " ")
            .replace("²", " ")
            .replace("³", " ")
            .replace("⁴", " ")
            .replace("*", " ")
            .lowercase()
            .replace(Regex("[|\\-–—:_]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val stripped = decomposed.replace(QUALITY_SUFFIX_REGEX, "").trim()
        return stripped.ifBlank { decomposed }
    }

    internal fun qualityLabel(name: String?): String {
        val n = (name ?: "").lowercase()
        val isHevc = n.contains("h.265") || n.contains("h265") || n.contains("hevc")
        return when {
            n.contains("4k") || n.contains("uhd") -> if (isHevc) "4K H.265" else "4K"
            n.contains("fhd") || n.contains("full hd") -> if (isHevc) "FHD H.265" else "FHD"
            Regex("""\bhd\b""").containsMatchIn(n) -> if (isHevc) "HD H.265" else "HD"
            Regex("""\bsd\b""").containsMatchIn(n) -> "SD"
            else -> "Padrão"
        }
    }

    internal fun qualityScore(stream: LiveStream): Int {
        val name = (stream.name ?: "").lowercase()
        var score = 0
        if (!stream.streamIcon.isNullOrBlank()) score += 50
        if (!stream.epgChannelId.isNullOrBlank()) score += 40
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
     * Ordem de failover automático quando a conexão trava:
     * FHD -> HD -> Padrão -> SD -> H.265 (prioriza reduzir bitrate mantendo estabilidade).
     */
    private fun fallbackRank(stream: LiveStream): Int {
        val name = (stream.name ?: "").lowercase()
        val isHevc = name.contains("h.265") || name.contains("h265") || name.contains("hevc")
        return when {
            (name.contains("fhd") || name.contains("full hd")) && !isHevc -> 1
            Regex("""\bhd\b""").containsMatchIn(name) && !isHevc -> 2
            Regex("""\bsd\b""").containsMatchIn(name) -> 3
            !isHevc && !name.contains("4k") && !name.contains("uhd") -> 4
            name.contains("4k") || name.contains("uhd") -> 5
            else -> 6
        }
    }

    fun deduplicateWithVariants(streams: List<LiveStream>): LiveDeduplicationResult {
        if (streams.isEmpty()) return LiveDeduplicationResult(emptyList(), emptyMap())

        val groups = LinkedHashMap<Pair<String, String>, MutableList<LiveStream>>()
        for (stream in streams) {
            val catKey = (stream.categoryId ?: "").trim()
            val baseKey = baseChannelKey(stream.name)
            val key = if (baseKey.isBlank()) {
                catKey to "id:${stream.streamId}"
            } else {
                catKey to baseKey
            }
            groups.getOrPut(key) { mutableListOf() }.add(stream)
        }

        val primaries = mutableListOf<LiveStream>()
        val variantsMap = LinkedHashMap<Int, List<LiveChannelVariant>>()

        for (group in groups.values) {
            val rawPrimary = group.maxByOrNull { qualityScore(it) } ?: group.first()
            val bestIcon = rawPrimary.streamIcon?.takeIf { it.isNotBlank() }
                ?: group.firstNotNullOfOrNull { it.streamIcon?.takeIf { u -> u.isNotBlank() } }
            val bestEpg = rawPrimary.epgChannelId?.takeIf { it.isNotBlank() }
                ?: group.firstNotNullOfOrNull { it.epgChannelId?.takeIf { e -> e.isNotBlank() } }
            val primary = rawPrimary.copy(
                streamIcon = bestIcon ?: rawPrimary.streamIcon,
                epgChannelId = bestEpg ?: rawPrimary.epgChannelId
            )
            primaries.add(primary)
            val primaryId = primary.streamId ?: continue
            if (group.size > 1) {
                val ordered = buildList {
                    add(primary)
                    addAll(
                        group.filter { it.streamId != primaryId }
                            .distinctBy { it.streamId }
                            .sortedBy { fallbackRank(it) }
                    )
                }.mapNotNull { s ->
                    val sid = s.streamId ?: return@mapNotNull null
                    LiveChannelVariant(
                        streamId = sid,
                        name = s.name ?: "Canal",
                        qualityLabel = qualityLabel(s.name)
                    )
                }
                if (ordered.size > 1) {
                    variantsMap[primaryId] = ordered
                }
            }
        }
        return LiveDeduplicationResult(primaries, variantsMap)
    }

    fun deduplicate(streams: List<LiveStream>): List<LiveStream> {
        return deduplicateWithVariants(streams).primaryStreams
    }
}
