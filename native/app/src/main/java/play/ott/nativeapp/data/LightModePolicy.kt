package play.ott.nativeapp.data

import java.util.Locale

/**
 * Memory & UI budget policy for low-RAM devices and Android TV Boxes.
 * Keeps older devices responsive without sacrificing full catalog navigation on modern phones.
 */
internal object LightModePolicy {
    const val MODE_AUTO = "auto"
    const val MODE_ON = "on"
    const val MODE_OFF = "off"

    const val NORMAL_MAX_VISITED_GROUPS = 40
    const val NORMAL_MAX_VISITED_ENTRIES = 45_000
    const val NORMAL_MAX_SEARCH_PER_KIND = 60

    const val LIGHT_MAX_VISITED_GROUPS = 10
    const val LIGHT_MAX_VISITED_ENTRIES = 4_500
    const val LIGHT_MAX_SHELF_ITEMS = 16
    const val LIGHT_MAX_SEARCH_PER_KIND = 25

    private const val LOW_RAM_THRESHOLD_BYTES = 2_600_000_000L // ~2.5 GB
    private const val TV_BOX_LOW_RAM_THRESHOLD_BYTES = 3_300_000_000L // ~3.1 GB

    fun sanitizeMode(raw: String?): String = when (raw?.trim()?.lowercase(Locale.ROOT)) {
        MODE_ON -> MODE_ON
        MODE_OFF -> MODE_OFF
        else -> MODE_AUTO
    }

    fun detectLowMemoryOrTvBox(
        isLowRamDevice: Boolean,
        totalMemoryBytes: Long,
        isTvDevice: Boolean,
    ): Boolean {
        if (isLowRamDevice) return true
        if (totalMemoryBytes in 1L..LOW_RAM_THRESHOLD_BYTES) return true
        if (isTvDevice && totalMemoryBytes in 1L..TV_BOX_LOW_RAM_THRESHOLD_BYTES) return true
        return false
    }

    fun isLightModeActive(setting: String?, isLowMemoryOrTvBox: Boolean): Boolean = when (sanitizeMode(setting)) {
        MODE_ON -> true
        MODE_OFF -> false
        else -> isLowMemoryOrTvBox
    }

    fun maxVisitedGroups(lightModeActive: Boolean): Int =
        if (lightModeActive) LIGHT_MAX_VISITED_GROUPS else NORMAL_MAX_VISITED_GROUPS

    fun maxVisitedEntries(lightModeActive: Boolean): Int =
        if (lightModeActive) LIGHT_MAX_VISITED_ENTRIES else NORMAL_MAX_VISITED_ENTRIES

    fun maxSearchPerKind(lightModeActive: Boolean): Int =
        if (lightModeActive) LIGHT_MAX_SEARCH_PER_KIND else NORMAL_MAX_SEARCH_PER_KIND
}
