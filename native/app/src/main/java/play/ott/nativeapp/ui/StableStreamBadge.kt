package play.ott.nativeapp.ui

import play.ott.nativeapp.core.MediaEntry
import play.ott.nativeapp.core.MediaKind
import java.util.Locale

/**
 * Identifies stable direct-HTTPS / open-CDN live channels (such as Pluto TV and TV Aberta & FAST BR)
 * that play smoothly directly on TV/Chromecast without depending on the phone as a relay bridge.
 */
internal object StableStreamBadge {
    private val stableGroupMarkers = listOf(
        "pluto",
        "tv aberta & fast",
        "tv aberta e fast",
        "fast br",
        "fast tv",
        "canais abertos",
    )

    private val stableOpenCdnHosts = listOf(
        "pluto.tv",
        "amagi.tv",
        "samsungtvplus",
        "cloudfront.net",
        "akamaized.net",
        "fastly.net",
        "globo.com",
        "sbt.com.br",
        "band.uol.com.br",
        "r7.com",
        "cdn.jmvstream.com",
        "stmv1.",
        "cazetv",
    )

    fun isStableDirectChannel(entry: MediaEntry): Boolean {
        if (entry.kind != MediaKind.LIVE) return false
        val groupLower = entry.group.trim().lowercase(Locale.ROOT)
        if (stableGroupMarkers.any { marker -> groupLower.contains(marker) }) {
            return true
        }
        val urlLower = entry.url.trim().lowercase(Locale.ROOT)
        if (urlLower.contains("/iptv/pluto/")) return true
        if (!urlLower.startsWith("https://")) return false
        val host = urlLower.removePrefix("https://").substringBefore('/').substringBefore(':')
        return stableOpenCdnHosts.any { cdn -> host == cdn || host.endsWith(".$cdn") || host.contains(cdn) }
    }
}
