package com.caribbeanpr.player

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.caribbeanpr.core.Core
import com.caribbeanpr.core.ErrorLog
import com.caribbeanpr.core.settings.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Reproductor God Mode basado en ExoPlayer (Media3): HLS, DASH y MP4, pistas de audio,
 * subtítulos, velocidad, relación de aspecto, gestos de brillo/volumen, reanudación,
 * reconexión controlada y control remoto de Android TV.
 */
@OptIn(UnstableApi::class)
class PlayerActivity : ComponentActivity() {

    companion object {
        private const val EXTRA_URL = "url"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_KEY = "history_key"
        private const val EXTRA_LIVE = "live"

        fun intent(context: Context, url: String, title: String, historyKey: String?, live: Boolean): Intent =
            Intent(context, PlayerActivity::class.java)
                .putExtra(EXTRA_URL, url)
                .putExtra(EXTRA_TITLE, title)
                .putExtra(EXTRA_KEY, historyKey)
                .putExtra(EXTRA_LIVE, live)
    }

    private lateinit var player: ExoPlayer
    private lateinit var playerView: PlayerView
    private lateinit var topBar: LinearLayout
    private lateinit var infoView: TextView
    private lateinit var errorView: TextView
    private lateinit var settings: AppSettings
    private lateinit var audioManager: AudioManager
    private lateinit var url: String
    private var title: String = ""
    private var historyKey: String? = null
    private var isLive = false
    private var retries = 0
    private var resizeIndex = 0
    private var gestureActive = false
    private var volumeLevel = 0f
    private val handler = Handler(Looper.getMainLooper())
    private val hideInfo = Runnable { infoView.visibility = View.GONE }

    private val resizeModes = intArrayOf(
        AspectRatioFrameLayout.RESIZE_MODE_FIT,
        AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
        AspectRatioFrameLayout.RESIZE_MODE_FILL,
        AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH,
    )
    private val resizeNames = arrayOf("Ajustar", "Zoom", "Estirar", "Ancho completo")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Core.init(applicationContext)
        url = intent.getStringExtra(EXTRA_URL) ?: run { finish(); return }
        title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        historyKey = intent.getStringExtra(EXTRA_KEY)
        isLive = intent.getBooleanExtra(EXTRA_LIVE, false)
        settings = runBlocking { Core.settings.current() }
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()
        buildUi()
        buildPlayer()
        startPlayback(resume = true)

        lifecycleScope.launch {
            while (isActive) {
                delay(15_000)
                saveProgress()
            }
        }
    }

    // ---------- Interfaz ----------

    private fun buildUi() {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }

        playerView = PlayerView(this).apply {
            useController = true
            controllerShowTimeoutMs = 4000
            setShowSubtitleButton(true)
            keepScreenOn = true
            isFocusable = true
        }
        root.addView(playerView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(14), dp(20), dp(14))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xDD000000.toInt(), 0x00000000),
            )
        }
        topBar.addView(TextView(this).apply {
            text = title
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        topBar.addView(barButton("Audio") { showTrackDialog(C.TRACK_TYPE_AUDIO, "Pista de audio", allowOff = false) })
        topBar.addView(barButton("Subtítulos") { showTrackDialog(C.TRACK_TYPE_TEXT, "Subtítulos", allowOff = true) })
        if (!isLive) topBar.addView(barButton("Velocidad") { showSpeedDialog() })
        topBar.addView(barButton("Aspecto") { cycleAspect() })
        root.addView(topBar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP))

        infoView = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setPadding(dp(20), dp(12), dp(20), dp(12))
            background = rounded(0xCC0D0F17.toInt())
            visibility = View.GONE
        }
        root.addView(infoView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))

        errorView = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(20), dp(28), dp(20))
            background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), rounded(0xEE2979FF.toInt()))
                addState(intArrayOf(), rounded(0xEE161A26.toInt()))
            }
            isFocusable = true
            isClickable = true
            visibility = View.GONE
            setOnClickListener {
                retries = 0
                startPlayback(resume = false)
            }
        }
        root.addView(errorView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))

        setContentView(root)
        playerView.setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { visibility ->
            topBar.visibility = visibility
        })
        setupGestures()
        playerView.requestFocus()
    }

    private fun barButton(label: String, onClick: () -> Unit) = TextView(this).apply {
        text = label
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        setPadding(dp(14), dp(8), dp(14), dp(8))
        isFocusable = true
        isClickable = true
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), rounded(0xFF2979FF.toInt()))
            addState(intArrayOf(android.R.attr.state_pressed), rounded(0xFF9D4EDD.toInt()))
            addState(intArrayOf(), rounded(0x33FFFFFF))
        }
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { marginStart = dp(10) }
    }

    private fun rounded(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(10).toFloat()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    // ---------- Reproductor ----------

    private fun buildPlayer() {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(settings.userAgent)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(30_000)
        val dataSourceFactory = DefaultDataSource.Factory(this, httpFactory)
        val renderers = DefaultRenderersFactory(this).setEnableDecoderFallback(settings.decoderFallback)

        val trackSelector = DefaultTrackSelector(this)
        val params = trackSelector.buildUponParameters()
            .setPreferredAudioLanguage(settings.audioLanguage.ifBlank { null })
            .setPreferredTextLanguage(settings.subtitleLanguage.ifBlank { null })
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !settings.subtitlesEnabled)
        when (settings.maxQuality) {
            "1080" -> params.setMaxVideoSize(1920, 1080)
            "720" -> params.setMaxVideoSize(1280, 720)
            "480" -> params.setMaxVideoSize(854, 480)
        }
        trackSelector.setParameters(params)

        player = ExoPlayer.Builder(this, renderers)
            .setTrackSelector(trackSelector)
            // Arranca con 1,5 s de búfer (antes 2,5 s) para abrir más rápido.
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(15_000, 50_000, 1_500, 3_000).build())
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) = handleError(error)
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    retries = 0
                    errorView.visibility = View.GONE
                }
            }
        })
        playerView.player = player
        volumeLevel = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()
    }

    private fun startPlayback(resume: Boolean) {
        errorView.visibility = View.GONE
        val builder = MediaItem.Builder()
            .setUri(url)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build())
        val lower = url.lowercase(Locale.ROOT)
        when {
            ".m3u8" in lower -> builder.setMimeType(MimeTypes.APPLICATION_M3U8)
            ".mpd" in lower -> builder.setMimeType(MimeTypes.APPLICATION_MPD)
        }
        if (isLive) {
            builder.setLiveConfiguration(MediaItem.LiveConfiguration.Builder().setMaxPlaybackSpeed(1.02f).build())
        }
        val startAt = if (resume && !isLive && settings.resumePlayback) resumePosition() else 0L
        if (startAt > 0) {
            player.setMediaItem(builder.build(), startAt)
            showInfo("Continuando donde lo dejaste")
        } else {
            player.setMediaItem(builder.build())
        }
        player.setPlaybackSpeed(if (isLive) 1f else settings.speed)
        player.prepare()
        player.playWhenReady = true
    }

    private fun resumePosition(): Long {
        val key = historyKey ?: return 0
        val item = runBlocking(Dispatchers.IO) { Core.db.historyDao().get(key) } ?: return 0
        return if (item.position > 10_000 && (item.duration <= 0 || item.position < item.duration - 30_000)) item.position else 0
    }

    private fun handleError(error: PlaybackException) {
        ErrorLog.record("player", error, error.errorCodeName)
        if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
            player.seekToDefaultPosition()
            player.prepare()
            return
        }
        val retryable = error.errorCode in 2000..2999
        if (retryable && retries < settings.reconnectAttempts) {
            retries++
            val wait = minOf(1000L shl retries, 15_000L)
            showInfo("Reconectando ($retries/${settings.reconnectAttempts})…")
            handler.postDelayed({
                player.prepare()
                player.play()
            }, wait)
            return
        }
        showError(describe(error))
    }

    private fun describe(error: PlaybackException): String = when (error.errorCode) {
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "El servidor rechazó la conexión"
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "No hay conexión con el servidor"
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "El contenido no existe"
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED -> "Formato no compatible"
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES -> "Este equipo no puede decodificar el video"
        else -> error.errorCodeName
    }

    private fun showError(message: String) {
        errorView.text = "No se pudo reproducir\n$message\n\nPulsa OK para reintentar"
        errorView.visibility = View.VISIBLE
        errorView.requestFocus()
    }

    private fun showInfo(text: String) {
        infoView.text = text
        infoView.visibility = View.VISIBLE
        handler.removeCallbacks(hideInfo)
        handler.postDelayed(hideInfo, 1500)
    }

    // ---------- Pistas, velocidad y aspecto ----------

    private data class TrackOption(val label: String, val group: Tracks.Group?, val index: Int)

    private fun showTrackDialog(type: Int, dialogTitle: String, allowOff: Boolean) {
        val options = mutableListOf<TrackOption>()
        if (allowOff) options += TrackOption("Desactivados", null, -1)
        player.currentTracks.groups.filter { it.type == type }.forEach { group ->
            for (i in 0 until group.length) {
                if (group.isTrackSupported(i)) options += TrackOption(trackLabel(group.getTrackFormat(i), options.size), group, i)
            }
        }
        if (options.size <= (if (allowOff) 1 else 0)) {
            Toast.makeText(this, "No hay pistas disponibles", Toast.LENGTH_SHORT).show()
            return
        }
        val selected = options.indexOfFirst { o -> o.group?.isTrackSelected(o.index) == true }
            .let { if (it < 0 && allowOff) 0 else it }
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(dialogTitle)
            .setSingleChoiceItems(options.map { it.label }.toTypedArray(), selected) { dialog, which ->
                val option = options[which]
                val builder = player.trackSelectionParameters.buildUpon()
                val group = option.group
                if (group == null) {
                    builder.setTrackTypeDisabled(type, true)
                } else {
                    builder.setTrackTypeDisabled(type, false)
                        .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, option.index))
                }
                player.trackSelectionParameters = builder.build()
                dialog.dismiss()
            }
            .show()
    }

    private fun trackLabel(format: Format, position: Int): String {
        val language = format.language?.takeIf { it != "und" }?.let { code ->
            Locale(code).displayLanguage.replaceFirstChar { it.uppercase() }
        }
        val channels = if (format.channelCount > 0) "${format.channelCount} canales" else null
        val codec = format.sampleMimeType?.substringAfter('/')?.uppercase(Locale.ROOT)
        return listOfNotNull(format.label, language, channels, codec).distinct().joinToString(" · ")
            .ifEmpty { "Pista ${position + 1}" }
    }

    private fun showSpeedDialog() {
        val speeds = floatArrayOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
        val labels = speeds.map { if (it == 1f) "Normal" else "${it}x" }.toTypedArray()
        val current = speeds.indexOfFirst { it == player.playbackParameters.speed }
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Velocidad")
            .setSingleChoiceItems(labels, current) { dialog, which ->
                player.setPlaybackSpeed(speeds[which])
                dialog.dismiss()
            }
            .show()
    }

    private fun cycleAspect() {
        resizeIndex = (resizeIndex + 1) % resizeModes.size
        playerView.resizeMode = resizeModes[resizeIndex]
        showInfo("Aspecto: ${resizeNames[resizeIndex]}")
    }

    // ---------- Gestos (móvil/tablet) ----------

    private fun setupGestures() {
        val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
                val start = e1 ?: return false
                if (!gestureActive && (abs(e2.y - start.y) < dp(24) || abs(distanceY) < abs(distanceX))) return false
                if (!gestureActive) volumeLevel = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()
                gestureActive = true
                val delta = distanceY / playerView.height.coerceAtLeast(1)
                if (start.x < playerView.width / 2f) adjustBrightness(delta) else adjustVolume(delta)
                return true
            }
        })
        playerView.setOnTouchListener { view, event ->
            detector.onTouchEvent(event)
            val consumed = gestureActive
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                if (gestureActive) view.performClick()
                gestureActive = false
            }
            consumed
        }
    }

    private fun adjustBrightness(delta: Float) {
        val attrs = window.attributes
        val current = if (attrs.screenBrightness < 0) 0.5f else attrs.screenBrightness
        attrs.screenBrightness = (current + delta * 1.5f).coerceIn(0.02f, 1f)
        window.attributes = attrs
        showInfo("Brillo ${(attrs.screenBrightness * 100).roundToInt()}%")
    }

    private fun adjustVolume(delta: Float) {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        volumeLevel = (volumeLevel + delta * max * 1.5f).coerceIn(0f, max.toFloat())
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, volumeLevel.roundToInt(), 0)
        showInfo("Volumen ${(volumeLevel / max * 100).roundToInt()}%")
    }

    // ---------- Mando a distancia ----------

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_MENU -> { cycleAspect(); return true }
                KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK -> { showTrackDialog(C.TRACK_TYPE_AUDIO, "Pista de audio", false); return true }
                KeyEvent.KEYCODE_CAPTIONS -> { showTrackDialog(C.TRACK_TYPE_TEXT, "Subtítulos", true); return true }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    // ---------- Ciclo de vida ----------

    private fun saveProgress() {
        val key = historyKey ?: return
        if (!::player.isInitialized) return
        val position = if (isLive) 0L else player.currentPosition
        val duration = if (isLive) 0L else player.duration.takeIf { it > 0 } ?: 0L
        lifecycleScope.launch(Dispatchers.IO) {
            Core.db.historyDao().updateProgress(key, position, duration, System.currentTimeMillis())
        }
    }

    override fun onResume() {
        super.onResume()
        if (::player.isInitialized) player.play()
    }

    override fun onPause() {
        saveProgress()
        if (::player.isInitialized) player.pause()
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (::player.isInitialized) player.release()
        super.onDestroy()
    }
}
