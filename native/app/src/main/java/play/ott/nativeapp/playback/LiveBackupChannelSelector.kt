package play.ott.nativeapp.playback

import play.ott.nativeapp.core.MediaEntry
import play.ott.nativeapp.core.MediaKind
import play.ott.nativeapp.ui.StableStreamBadge
import play.ott.nativeapp.ui.qualityName
import java.text.Normalizer
import java.util.Locale

/**
 * Pure, dependency-free selector for automatic live reserve/backup channel failover.
 * Matches sibling renditions of the same logical channel (e.g. FHD -> HD -> H.265 -> Direct HTTPS)
 * while preserving distinct channel numbers and regional affiliates (e.g. SporTV 2 != SporTV 3,
 * Globo RJ != Globo SP).
 */
internal object LiveBackupChannelSelector {
    private val bracketedTags = Regex("""\s*[\[\(][^\]\)]*[\]\)]\s*""")
    private val backupMarkers = Regex(
        """(?i)\b(backup|reserva|alternativo|alt|opc(?:ao)?|op|link|srv|server|bkp)(?:\s*\d+)?\b"""
    )
    private val qualityAndCodecTokens = Regex(
        """(?i)\b(4k|uhd|full[\s-]*hd|fhd|hd|sd|h\.?265|hevc|h\.?264|avc|2160p|1080p|720p|480p|60fps|30fps)\b"""
    )
    private val superscriptDigits = Regex("""[¹²³⁴⁵⁶⁷⁸⁹⁰]+""")
    private val separators = Regex("""[\|\-/·•:_]+""")
    private val multiSpace = Regex("""\s+""")
    private val leadingTvPrefix = Regex("""(?i)^tv\s+""")

    fun normalizeChannelKey(rawName: String): String {
        val decomposed = Normalizer.normalize(rawName.trim(), Normalizer.Form.NFD)
        val ascii = buildString(decomposed.length) {
            for (ch in decomposed) {
                if (Character.getType(ch) != Character.NON_SPACING_MARK.toInt()) append(ch)
            }
        }
        var cleaned = ascii
            .replace(superscriptDigits, " ")
            .replace(bracketedTags, " ")
            .replace(backupMarkers, " ")
            .replace(qualityAndCodecTokens, " ")
            .replace(separators, " ")
            .replace(multiSpace, " ")
            .trim()
        cleaned = when {
            cleaned.matches(Regex("""(?i)^(tv\s+)?globo\s+rio(\s+de\s+janeiro)?$""")) -> "globo rj"
            cleaned.matches(Regex("""(?i)^(tv\s+)?globo\s+sao\s+paulo$""")) -> "globo sp"
            else -> cleaned.replace(leadingTvPrefix, "")
        }
        return cleaned.lowercase(Locale.ROOT).trim()
    }

    private fun extractHost(url: String): String =
        url.trim()
            .substringAfter("://", "")
            .substringBefore('/')
            .substringBefore(':')
            .lowercase(Locale.ROOT)

    private fun qualityPreferenceScore(entry: MediaEntry): Int {
        val q = qualityName(entry.name).orEmpty().uppercase(Locale.ROOT)
        return when {
            q.startsWith("HD") || q.startsWith("720P") -> 40
            q.startsWith("FHD") || q.startsWith("1080P") -> 35
            q.isBlank() -> 30
            q.startsWith("SD") || q.startsWith("480P") -> 25
            q.startsWith("4K") || q.startsWith("2160P") -> 15
            else -> 20
        }
    }

    fun selectNextBackup(
        failed: MediaEntry,
        candidates: List<MediaEntry>,
        triedIds: Set<String>,
    ): MediaEntry? {
        if (failed.kind != MediaKind.LIVE) return null
        val targetKey = normalizeChannelKey(failed.name)
        if (targetKey.isBlank()) return null
        val failedHost = extractHost(failed.url)

        val eligible = candidates
            .asSequence()
            .filter { candidate ->
                candidate.kind == MediaKind.LIVE &&
                    candidate.sourceId == failed.sourceId &&
                    candidate.id != failed.id &&
                    candidate.id !in triedIds &&
                    candidate.playbackUnsupportedReason == null &&
                    normalizeChannelKey(candidate.name) == targetKey
            }
            .distinctBy { it.id }
            .toList()

        if (eligible.isEmpty()) return null

        return eligible.maxWithOrNull(
            compareBy<MediaEntry>(
                { if (StableStreamBadge.isStableDirectChannel(it)) 1 else 0 },
                {
                    val host = extractHost(it.url)
                    if (host.isNotBlank() && host != failedHost) 1 else 0
                },
                { qualityPreferenceScore(it) },
                { if (it.url.startsWith("https://", ignoreCase = true)) 1 else 0 },
            )
        )
    }

    private fun displayQualityOrder(entry: MediaEntry): Int {
        val q = qualityName(entry.name).orEmpty().uppercase(Locale.ROOT)
        return when {
            q.startsWith("4K") || q.startsWith("UHD") || q.startsWith("2160P") -> 0
            q.startsWith("FHD") || q.startsWith("1080P") -> 1
            q.startsWith("HD") || q.startsWith("720P") -> 2
            q.startsWith("SD") || q.startsWith("480P") -> 3
            else -> 4
        }
    }

    /**
     * Returns all playable live variants (including [current]) for the same logical channel,
     * sorted cleanly from highest to lowest resolution (4K -> FHD -> HD -> SD).
     */
    fun qualityVariants(current: MediaEntry, candidates: List<MediaEntry>): List<MediaEntry> {
        if (current.kind != MediaKind.LIVE) return emptyList()
        val targetKey = normalizeChannelKey(current.name)
        if (targetKey.isBlank()) return listOf(current)
        val pool = buildList {
            add(current)
            candidates.forEach { candidate ->
                if (candidate.kind == MediaKind.LIVE &&
                    candidate.sourceId == current.sourceId &&
                    candidate.playbackUnsupportedReason == null &&
                    normalizeChannelKey(candidate.name) == targetKey
                ) {
                    add(candidate)
                }
            }
        }
        return pool
            .distinctBy { it.id }
            .sortedWith(
                compareBy<MediaEntry>(
                    { if (StableStreamBadge.isStableDirectChannel(it)) 0 else 1 },
                    { displayQualityOrder(it) },
                    { it.name.lowercase(Locale.ROOT) },
                )
            )
    }
}

/**
 * Bounded per-zap failover tracker so automatic channel fallback never enters an infinite loop.
 */
internal class LiveFailoverSession(
    private val maxAttempts: Int = DEFAULT_MAX_ATTEMPTS,
) {
    private var activeKey: String? = null
    private val triedIds = LinkedHashSet<String>()
    private var automaticSwitches = 0

    fun reset() {
        activeKey = null
        triedIds.clear()
        automaticSwitches = 0
    }

    fun onManualPlay(entry: MediaEntry) {
        reset()
        if (entry.kind == MediaKind.LIVE) {
            activeKey = LiveBackupChannelSelector.normalizeChannelKey(entry.name)
            triedIds.add(entry.id)
        }
    }

    fun nextBackupForFailure(failed: MediaEntry, candidates: List<MediaEntry>): MediaEntry? {
        if (failed.kind != MediaKind.LIVE) return null
        val key = LiveBackupChannelSelector.normalizeChannelKey(failed.name)
        if (key.isBlank()) return null
        if (activeKey != key) {
            activeKey = key
            triedIds.clear()
            automaticSwitches = 0
        }
        triedIds.add(failed.id)
        if (automaticSwitches >= maxAttempts) return null
        val next = LiveBackupChannelSelector.selectNextBackup(failed, candidates, triedIds) ?: return null
        triedIds.add(next.id)
        automaticSwitches++
        return next
    }

    companion object {
        const val DEFAULT_MAX_ATTEMPTS = 3
    }
}
