package play.ott.nativeapp.ui

import play.ott.nativeapp.core.MediaEntry
import play.ott.nativeapp.core.Programme
import play.ott.nativeapp.core.SourceConfig
import play.ott.nativeapp.data.TrackPreference
import play.ott.nativeapp.data.ForYouProfile
import play.ott.nativeapp.download.OfflineDownloadItem

/** A presentation snapshot. Network, persistence and playback ownership stay outside Compose. */
data class AppUiState(
    val sourceSaveRevision: Int = 0,
    val sources: List<SourceConfig> = emptyList(),
    val selectedSourceId: String? = null,
    val entries: List<MediaEntry> = emptyList(),
    val xtreamGroups: List<play.ott.nativeapp.core.XtreamGroup> = emptyList(),
    val searchQuery: String = "",
    val searchResults: List<MediaEntry> = emptyList(),
    val searchBusy: Boolean = false,
    val updateAvailable: Boolean = false,
    val checkingUpdate: Boolean = false,
    val updateVersionCode: Long? = null,
    val updateVersionName: String = "",
    val updateMessage: String = "",
    val updateUrl: String = "",
    val updateError: String? = null,
    val updateProgress: Float? = null,
    val updateStatusText: String = "",
    val updateMandatory: Boolean = false,
    val dismissedUpdateVersion: Long? = null,
    val welcomeId: Long? = null,
    val welcomeTitle: String = "",
    val welcomeMessage: String = "",
    val dismissedWelcomeId: Long? = null,
    val recent: List<play.ott.nativeapp.data.RecentPlayback> = emptyList(),
    val favoriteIds: Set<String> = emptySet(),
    val forYouProfile: ForYouProfile = ForYouProfile(),
    val activeForYouProfileId: String = "default",
    val forYouRecentlyViewedKeys: Set<String> = emptySet(),
    val epgEntry: MediaEntry? = null,
    val epgLoading: Boolean = false,
    val programmes: List<Programme> = emptyList(),
    val movieEntry: MediaEntry? = null,
    val seriesEntry: MediaEntry? = null,
    val episodes: List<MediaEntry> = emptyList(),
    val playingEntry: MediaEntry? = null,
    val isBusy: Boolean = false,
    val loadingMessage: String = "",
    val error: String? = null,
    val notice: String? = null,
    val backgroundPlayback: Boolean = false,
    val lightModeSetting: String = play.ott.nativeapp.data.LightModePolicy.MODE_AUTO,
    val lightModeActive: Boolean = false,
    val downloads: List<OfflineDownloadItem> = emptyList(),
)

sealed interface AppAction {
    data class SelectSource(val sourceId: String) : AppAction
    data class OpenXtreamGroup(val kind: play.ott.nativeapp.core.MediaKind, val categoryId: String) : AppAction
    data class OpenXtreamGroups(val kind: play.ott.nativeapp.core.MediaKind, val categoryIds: List<String>) : AppAction
    data class SearchCatalog(val query: String) : AppAction
    data class SaveSource(val source: SourceConfig) : AppAction
    data class DeleteSource(val sourceId: String) : AppAction
    data object Logout : AppAction
    data object CheckUpdate : AppAction
    data object InstallUpdate : AppAction
    data object OpenUpdateInBrowser : AppAction
    data object DismissUpdatePrompt : AppAction
    data object DismissWelcome : AppAction
    data object Refresh : AppAction
    data class ToggleFavorite(val entry: MediaEntry) : AppAction
    data class SaveForYou(val interests: Set<String>, val subInterests: Set<String>, val dislikedInterests: Set<String>, val allowViewingSignals: Boolean) : AppAction
    data object SkipForYou : AppAction
    data class VoteForYou(val entry: MediaEntry, val interested: Boolean) : AppAction
    data object ResetForYou : AppAction
    data class SwitchForYouProfile(val id: String) : AppAction
    data class Play(val entry: MediaEntry) : AppAction
    data class PlayDirectUrl(val id: String, val title: String, val url: String) : AppAction
    data class OpenEpg(val entry: MediaEntry) : AppAction
    data class PlayProgramme(val entry: MediaEntry, val programme: Programme) : AppAction
    data class OpenMovie(val entry: MediaEntry) : AppAction
    data class ResolvePoster(val entry: MediaEntry) : AppAction
    data object CloseMovie : AppAction
    data class OpenSeries(val entry: MediaEntry) : AppAction
    data object CloseEpg : AppAction
    data object CloseSeries : AppAction
    data object DismissError : AppAction
    data object DismissNotice : AppAction
    data object StopPlayback : AppAction
    data object ImportPlaylist : AppAction
    data object ExportSettings : AppAction
    data object ImportSettings : AppAction
    data object AddDemo : AppAction
    data class SetBackgroundPlayback(val enabled: Boolean) : AppAction
    data class SetLightMode(val mode: String) : AppAction
    data class SaveCastResumePosition(val entry: MediaEntry, val positionMs: Long, val durationMs: Long) : AppAction
    data class SetTrackPreference(val audio: Boolean, val preference: TrackPreference) : AppAction
    data class StartDownload(val entry: MediaEntry, val seriesName: String = "") : AppAction
    data class PlayOffline(val item: OfflineDownloadItem) : AppAction
    data class CancelDownload(val id: String) : AppAction
    data class DeleteDownload(val id: String) : AppAction
    data class RetryDownload(val item: OfflineDownloadItem) : AppAction
}
