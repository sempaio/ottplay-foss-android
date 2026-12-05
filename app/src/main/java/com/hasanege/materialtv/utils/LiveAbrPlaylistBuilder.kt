package com.hasanege.materialtv.utils

import java.io.File

object LiveAbrPlaylistBuilder {

    private data class TierSpec(
        val tierKey: String,
        val bandwidth: Int,
        val resolution: String,
        val label: String
    )

    private fun specFor(qualityLabel: String): TierSpec {
        val q = qualityLabel.uppercase()
        return when {
            q.contains("4K") -> TierSpec("4K", 12_000_000, "3840x2160", "4K")
            q.contains("FHD") -> TierSpec("FHD", 6_000_000, "1920x1080", "FHD 1080p")
            q.contains("HD") -> TierSpec("HD", 3_000_000, "1280x720", "HD 720p")
            q.contains("SD") -> TierSpec("SD", 1_200_000, "854x480", "SD 480p")
            else -> TierSpec("STD", 1_800_000, "960x540", "Padrão")
        }
    }

    /**
     * Gera uma Master Playlist HLS (#EXT-X-STREAM-INF) estilo YouTube ABR
     * combinando as variantes FHD/HD/SD do canal ao vivo.
     * Retorna null se houver menos de 2 níveis de qualidade distintos ou se não forem HLS (.m3u8).
     */
    fun buildMasterPlaylist(
        variants: List<LiveChannelVariant>,
        urlForVariant: (Int) -> String
    ): String? {
        if (variants.size < 2) return null

        // Seleciona no máximo 1 variante por faixa de qualidade (preferindo H.264 sobre H.265)
        val pickedByTier = LinkedHashMap<String, Pair<TierSpec, String>>()
        val ordered = variants
            .distinctBy { it.streamId }
            .sortedWith(
                compareBy<LiveChannelVariant>(
                    { it.qualityLabel.contains("H.265", ignoreCase = true) },
                    { -specFor(it.qualityLabel).bandwidth }
                )
            )

        for (variant in ordered) {
            val url = urlForVariant(variant.streamId)
            if (!url.substringBefore("?").lowercase().endsWith(".m3u8")) continue
            val spec = specFor(variant.qualityLabel)
            if (!pickedByTier.containsKey(spec.tierKey)) {
                pickedByTier[spec.tierKey] = spec to url
            }
        }

        if (pickedByTier.size < 2) return null

        val sb = StringBuilder()
        sb.appendLine("#EXTM3U")
        sb.appendLine("#EXT-X-VERSION:3")
        for ((spec, url) in pickedByTier.values.sortedByDescending { it.first.bandwidth }) {
            sb.appendLine("#EXT-X-STREAM-INF:BANDWIDTH=${spec.bandwidth},RESOLUTION=${spec.resolution},NAME=\"${spec.label}\"")
            sb.appendLine(url)
        }
        return sb.toString()
    }

    /**
     * Grava a Master Playlist ABR em cacheDir e retorna o caminho local do arquivo .m3u8.
     */
    fun writeAbrPlaylistFile(
        cacheDir: File,
        primaryStreamId: Int,
        variants: List<LiveChannelVariant>,
        urlForVariant: (Int) -> String
    ): File? {
        val content = buildMasterPlaylist(variants, urlForVariant) ?: return null
        val dir = File(cacheDir, "live_abr").apply { mkdirs() }
        val file = File(dir, "abr_$primaryStreamId.m3u8")
        file.writeText(content)
        return file
    }
}
