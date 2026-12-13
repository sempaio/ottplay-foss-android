package play.ott.nativeapp.ui

import play.ott.nativeapp.core.MediaEntry
import play.ott.nativeapp.core.MediaKind
import java.util.Locale

/**
 * Identifies stable direct-HTTPS / open-CDN live channels (Pluto TV, TV Aberta & FAST BR,
 * Canais abertos, and direct HTTPS CDN streams) that play smoothly directly on TV/Chromecast
 * without depending on the phone as a relay bridge.
 */
internal object StableStreamBadge {
    private val stableGroupMarkers = listOf(
        "pluto",
        "tv aberta & fast",
        "tv aberta e fast",
        "fast br",
        "fast tv",
        "canais abertos",
        "xxx japan video",
    )

    private val stableLogoMarkers = listOf(
        "pluto.tv",
        "amagi.tv",
        "samsungtvplus",
        "imgstream2.com",
        "jmvstream.com",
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
        "jmvstream.com",
        "srvif.com",
        "streamlock.net",
        "samcast.com.br",
        "logicahost.com.br",
        "brascast.com",
        "imgstream2.com",
        "cazetv",
    )

    fun isStableDirectChannel(entry: MediaEntry): Boolean {
        if (entry.kind != MediaKind.LIVE) return false

        val groupLower = entry.group.trim().lowercase(Locale.ROOT)
        if (stableGroupMarkers.any { marker -> groupLower.contains(marker) }) {
            return true
        }

        val logoLower = entry.logo.trim().lowercase(Locale.ROOT)
        if (logoLower.isNotEmpty() && stableLogoMarkers.any { marker -> logoLower.contains(marker) }) {
            return true
        }

        val nameLower = entry.name.trim().lowercase(Locale.ROOT)
        if (nameLower.contains("pluto tv")) {
            return true
        }

        val urlLower = entry.url.trim().lowercase(Locale.ROOT)
        if (urlLower.contains("/iptv/pluto/")) return true
        if (!urlLower.startsWith("https://")) return false
        val host = urlLower.removePrefix("https://").substringBefore('/').substringBefore(':')
        return stableOpenCdnHosts.any { cdn -> host == cdn || host.endsWith(".$cdn") || host.contains(cdn) }
    }
}
