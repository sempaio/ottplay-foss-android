package play.ott.nativeapp

import android.app.PictureInPictureParams
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.util.Rational
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import play.ott.nativeapp.playback.PlaybackService
import play.ott.nativeapp.i18n.AppLanguages
import play.ott.nativeapp.ui.AppAction
import play.ott.nativeapp.ui.OttNativeApp

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
open class MainActivity : AppCompatActivity() {
    private val model: PlayerViewModel by viewModels()
    private var controller by mutableStateOf<MediaController?>(null)
    private var pip by mutableStateOf(false)
    private var future: ListenableFuture<MediaController>? = null
    private var fullScreen = false
    private val reconnectHandler = Handler(Looper.getMainLooper())
    private var reconnectAttempts = 0
    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            updatePip()
        }
        override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) { updatePip() }
    }
    private val importPlaylist = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: SecurityException) { }
            val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            } ?: getString(R.string.local_playlist)
            model.importPlaylist(uri, name)
        }
    }
    private val importSettings = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(model::importSettings) }
    private val exportSettings = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> uri?.let(model::exportSettings) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppLanguages.onActivityCreated()
        model.onLocaleChanged()
        setFullscreen(false)
        setContent {
            val state by model.state.collectAsStateWithLifecycle()
            LaunchedEffect(state.backgroundPlayback) { updatePip() }
            OttNativeApp(
                state = state,
                onAction = { action ->
                    if (requiresPlaybackController(action)) {
                        ensureControllerConnected()
                    }
                    if (BuildConfig.CUSTOMER_MODE && action in setOf(AppAction.ImportPlaylist, AppAction.ImportSettings, AppAction.ExportSettings)) {
                        model.dispatch(action)
                    } else when (action) {
                        AppAction.ImportPlaylist -> importPlaylist.launch(arrayOf("*/*"))
                        AppAction.ImportSettings -> importSettings.launch(arrayOf("application/json", "text/plain"))
                        AppAction.ExportSettings -> exportSettings.launch("ottplay-native-settings.json")
                        else -> model.dispatch(action)
                    }
                },
                controller = controller,
                onPictureInPicture = { enterPip() },
                onFullscreenChanged = { enabled -> setFullscreen(enabled) },
                inPictureInPicture = pip
            )
        }
        // Only bind PlaybackService eagerly if a background media session is already running;
        // otherwise defer ExoPlayer/MediaSession initialization until the user actually starts playback.
        if (PlaybackService.isSessionActive) {
            ensureControllerConnected()
        }
    }

    override fun onStart() {
        super.onStart()
        if (PlaybackService.isSessionActive) {
            ensureControllerConnected()
        }
    }

    private fun requiresPlaybackController(action: AppAction): Boolean = when (action) {
        is AppAction.Play -> action.entry.kind != play.ott.nativeapp.core.MediaKind.SERIES
        is AppAction.PlayDirectUrl,
        is AppAction.PlayOffline,
        is AppAction.PlayProgramme -> true
        else -> false
    }

    private fun ensureControllerConnected() {
        if (isDestroyed || controller != null || future != null) return
        connectController()
    }

    private fun connectController() {
        if (isDestroyed) return
        val result = MediaController.Builder(this, SessionToken(this, ComponentName(this, PlaybackService::class.java)))
            .setListener(object : MediaController.Listener {
                override fun onDisconnected(value: MediaController) {
                    if (isDestroyed || controller !== value) return
                    model.detachController(value)
                    controller = null
                    future = null
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    if (reconnectAttempts < 3) {
                        val delayMillis = 500L shl reconnectAttempts++
                        reconnectHandler.postDelayed({ if (!isDestroyed && controller == null) connectController() }, delayMillis)
                    } else model.onControllerFailure()
                }
                override fun onError(controller: MediaController, sessionError: androidx.media3.session.SessionError) {
                    model.onPlaybackSessionError()
                }
            }).buildAsync()
        future = result
        result.addListener({
            if (isDestroyed || future !== result) return@addListener
            try {
                val value = result.get()
                controller = value
                reconnectAttempts = 0
                value.addListener(playerListener)
                model.attachController(value)
                playerListener.onIsPlayingChanged(value.isPlaying)
            } catch (_: Exception) { model.onControllerFailure() }
        }, ContextCompat.getMainExecutor(this))
    }

    internal fun setFullscreen(enabled: Boolean) {
        fullScreen = enabled
        // Phones open immersive local video in sensor landscape and explicitly lock back to
        // portrait when leaving fullscreen so the screen never stays stuck sideways.
        val target = ScreenOrientationPolicy.targetOrientation(
            fullscreenVideo = enabled,
            isTelevision = isTelevision,
            inPictureInPicture = isInPictureInPictureMode,
            smallestScreenWidthDp = resources.configuration.smallestScreenWidthDp,
        )
        if (target != null) {
            if (requestedOrientation != target) {
                requestedOrientation = target
            } else if (!enabled && resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
                // Force WindowManager to re-evaluate if an OEM dropped a prior portrait request during transition.
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                requestedOrientation = target
            }
        }
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (enabled) hide(WindowInsetsCompat.Type.systemBars()) else show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private val isTelevision: Boolean
        get() = resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK == Configuration.UI_MODE_TYPE_TELEVISION

    private fun supportsPip(): Boolean = !isTelevision &&
        packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    private fun pipParameters(): PictureInPictureParams {
        val size = controller?.videoSize
        val ratio = if (size != null && size.width > 0 && size.height > 0) {
            val aspect = (size.width.toFloat() * size.pixelWidthHeightRatio / size.height).coerceIn(0.42f, 2.38f)
            Rational((aspect * 1000).toInt(), 1000)
        } else Rational(16, 9)
        return PictureInPictureParams.Builder().setAspectRatio(ratio).apply {
            val video = window.decorView.findViewWithTag<android.view.View>("ott-native-video")
            val rectangle = android.graphics.Rect()
            if (video != null && video.getGlobalVisibleRect(rectangle)) setSourceRectHint(rectangle)
            if (Build.VERSION.SDK_INT >= 31) {
                setAutoEnterEnabled(controller?.isPlaying == true && model.state.value.backgroundPlayback)
                setSeamlessResizeEnabled(true)
            }
        }.build()
    }
    private fun updatePip() { if (supportsPip()) setPictureInPictureParams(pipParameters()) }
    private fun enterPip() {
        if (supportsPip() && model.state.value.backgroundPlayback && controller?.currentMediaItem != null)
            enterPictureInPictureMode(pipParameters())
    }
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT < 31 && controller?.isPlaying == true) enterPip()
    }
    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pip = isInPictureInPictureMode
        if (!pip) setFullscreen(fullScreen)
    }
    override fun onResume() {
        super.onResume()
        if (!fullScreen) setFullscreen(false)
        model.checkUpdateOnResume()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !fullScreen) setFullscreen(false)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!fullScreen && !isTelevision && !isInPictureInPictureMode &&
            newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE
        ) {
            setFullscreen(false)
        }
    }

    override fun onStop() {
        // The service owns TV visibility, including after this Activity is destroyed.
        // Also keep playback/relay intact while actively casting so the user can freely use other apps or lock the screen.
        if (!isTelevision && !isChangingConfigurations && !isInPictureInPictureMode &&
            !model.state.value.backgroundPlayback && !play.ott.nativeapp.cast.CastSessionHost.isCastingActive) {
            // Pause is insufficient: the MediaSessionService can keep a playing item alive
            // when the activity disappears. Stop also cancels pending stream resolution.
            model.dispatch(AppAction.StopPlayback)
        }
        super.onStop()
    }
    override fun onDestroy() {
        reconnectHandler.removeCallbacksAndMessages(null)
        val value = controller
        value?.removeListener(playerListener)
        model.detachController(value)
        future?.let(MediaController::releaseFuture)
        controller = null
        super.onDestroy()
    }
}
