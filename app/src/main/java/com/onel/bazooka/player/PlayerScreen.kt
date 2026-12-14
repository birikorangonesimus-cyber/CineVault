package com.onel.bazooka.player

import android.app.Activity
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.video.videoFrameMillis
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.onel.bazooka.bazooka
import com.onel.bazooka.library.formatDuration
import com.onel.bazooka.session.Role
import com.onel.bazooka.session.SyncEvent
import com.onel.bazooka.settings.HapticEvent
import com.onel.bazooka.settings.TrackPrefs
import com.onel.bazooka.ui.EdgeGlow
import com.onel.bazooka.ui.SeekFlash
import com.onel.bazooka.ui.SeekRipple
import com.onel.bazooka.ui.SlashLoader
import kotlinx.coroutines.delay
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.libvlc.util.VLCVideoLayout
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

private const val SEEK_STEP_MS = 10_000L
private const val MIN_BRIGHTNESS = 0.02f

private data class OrientationMode(val label: String, val flag: Int)

private val orientationModes = listOf(
    OrientationMode("Rotate with phone", android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR),
    OrientationMode("Landscape", android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE),
    OrientationMode("Portrait", android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT),
)

private enum class DragMode { NONE, BRIGHTNESS, VOLUME, SEEK }

private data class AspectMode(val label: String, val type: MediaPlayer.ScaleType)

private val aspectModes = listOf(
    AspectMode("Fit (whole picture)", MediaPlayer.ScaleType.SURFACE_BEST_FIT),
    AspectMode("Fill (crop the edges)", MediaPlayer.ScaleType.SURFACE_FIT_SCREEN),
    AspectMode("Stretch", MediaPlayer.ScaleType.SURFACE_FILL),
    AspectMode("16:9", MediaPlayer.ScaleType.SURFACE_16_9),
    AspectMode("4:3", MediaPlayer.ScaleType.SURFACE_4_3),
    AspectMode("Original size", MediaPlayer.ScaleType.SURFACE_ORIGINAL),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(uri: Uri, title: String, room: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    val activity = context as Activity
    val app = context.bazooka
    val view = LocalView.current
    val audio = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxVolume = remember { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }

    val session = app.session
    val role by session.role.collectAsState()
    val isPresenter by session.isPresenter.collectAsState()
    // Only a movie that was started from the room list is synced; anything else is just local playback
    val inRoom = room && role != Role.NONE
    val participants by session.participants.collectAsState()
    val showInfo by app.playerPrefs.showInfo.collectAsState()

    // A stream from another phone (http://ip:port/v?m=id&k=key), as opposed to a file or share
    val isStream = uri.scheme == "http"

    val player = remember { MediaPlayer(app.libVLC) }
    var isPlaying by remember { mutableStateOf(true) }
    var buffering by remember { mutableStateOf(true) }
    var timeMs by remember { mutableLongStateOf(0L) }
    var lengthMs by remember { mutableLongStateOf(0L) }
    var scrubbing by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var tapStamp by remember { mutableLongStateOf(0L) }

    var hud by remember { mutableStateOf<String?>(null) }
    var hudStamp by remember { mutableLongStateOf(0L) }
    var brightness by remember { mutableFloatStateOf(currentBrightness(activity)) }
    var volume by remember { mutableFloatStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC) / maxVolume.toFloat()) }

    var showTracks by remember { mutableStateOf(false) }
    var tracksVersion by remember { mutableIntStateOf(0) }

    // In a Together room the host's position wins; streams have nothing of ours to resume.
    var resumeAt by remember {
        mutableLongStateOf(if (!isStream && !(room && session.role.value != Role.NONE)) app.resume.position(uri) else 0L)
    }

    // What the person picked, so we can put it back after the app was in the background
    var audioChoice by remember { mutableStateOf<Int?>(null) }
    var spuChoice by remember { mutableStateOf<Int?>(null) }
    var aspectIndex by remember { mutableIntStateOf(app.playerPrefs.aspectIndex.coerceIn(0, aspectModes.lastIndex)) }
    var inBackground by remember { mutableStateOf(false) }
    var orientationIndex by remember { mutableIntStateOf(app.playerPrefs.orientationIndex.coerceIn(0, orientationModes.lastIndex)) }
    var startTick by remember { mutableIntStateOf(0) }
    var pausedByFocus by remember { mutableStateOf(false) }

    // Which movie this is, for remembering track choices (streams change address, so use the title)
    val mediaKey = remember(uri) { if (isStream) "stream:$title" else com.onel.bazooka.network.SmbAuth.stripped(uri.toString()) }
    val trackPrefs = app.trackPrefs
    var audioApplied by remember(uri) { mutableStateOf(false) }
    var spuApplied by remember(uri) { mutableStateOf(false) }
    var videoLayout by remember { mutableStateOf<VLCVideoLayout?>(null) }

    var startupMs by remember { mutableLongStateOf(0L) }
    var infoText by remember { mutableStateOf("") }
    val loadStart = remember { System.currentTimeMillis() }

    fun showHud(text: String) { hud = text; hudStamp = System.nanoTime() }
    fun pickOrientation(index: Int) {
        orientationIndex = index
        app.playerPrefs.orientationIndex = index
        activity.requestedOrientation = orientationModes[index].flag
        showHud(orientationModes[index].label)
    }
    fun applyAspect() { runCatching { player.setVideoScale(aspectModes[aspectIndex].type) } }

    // ---- Audio focus: this is what makes Spotify etc. pause when a movie starts ----
    val focusRequest = remember {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build()
            )
            .setOnAudioFocusChangeListener { change ->
                when (change) {
                    AudioManager.AUDIOFOCUS_LOSS -> {            // someone took over for good
                        pausedByFocus = false
                        if (player.isPlaying) player.pause()
                    }
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {  // a call, an alarm: come back after
                        if (player.isPlaying) { pausedByFocus = true; player.pause() }
                    }
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> player.setVolume(30)
                    AudioManager.AUDIOFOCUS_GAIN -> {
                        player.setVolume(100)
                        if (pausedByFocus) { pausedByFocus = false; player.play() }
                    }
                }
            }
            .build()
    }

    // Immersive mode, screen awake, no screenshots of a host's stream, and brightness restored on exit
    DisposableEffect(Unit) {
        val window = activity.window
        val controller = WindowCompat.getInsetsController(window, view)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        view.keepScreenOn = true
        // movies are wide, so rotate with the phone here even if system auto-rotate is off
        activity.requestedOrientation = orientationModes[orientationIndex].flag
        if (isStream) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            controller.show(WindowInsetsCompat.Type.systemBars())
            // the rest of the app goes back to following the system setting
            activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            view.keepScreenOn = false
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            window.attributes = window.attributes.apply {
                screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
        }
    }

    // Load + play. content:// goes through a file descriptor; smb://, http:// and friends straight to VLC.
    DisposableEffect(uri) {
        val pfd = if (uri.scheme == "content") context.contentResolver.openFileDescriptor(uri, "r") else null
        val media = if (pfd != null) Media(app.libVLC, pfd.fileDescriptor) else Media(app.libVLC, uri)
        if (isStream) media.addOption(":http-user-agent=Bazooka/1.0")
        player.media = media
        media.release()

        audio.requestAudioFocus(focusRequest)

        var lastSave = 0L
        player.setEventListener { e ->
            when (e.type) {
                MediaPlayer.Event.Playing -> {
                    isPlaying = true
                    if (startupMs == 0L) startupMs = System.currentTimeMillis() - loadStart
                    applyAspect()
                    if (!isStream) trackPrefs.subtitleFile(mediaKey)?.let { path ->
                        val f = File(path)
                        if (f.exists()) runCatching { player.addSlave(IMedia.Slave.Type.Subtitle, f.toUri(), true) }
                    }
                    if (resumeAt > 0) {
                        player.time = resumeAt
                        showHud("Resumed at ${formatDuration(resumeAt)}")
                        resumeAt = 0
                    }
                }
                MediaPlayer.Event.Vout -> applyAspect()
                MediaPlayer.Event.Paused -> isPlaying = false
                MediaPlayer.Event.EndReached -> isPlaying = false
                MediaPlayer.Event.Buffering -> buffering = e.buffering < 100f
                MediaPlayer.Event.LengthChanged -> lengthMs = e.lengthChanged
                MediaPlayer.Event.ESAdded -> tracksVersion++
                MediaPlayer.Event.TimeChanged -> {
                    if (!scrubbing) timeMs = e.timeChanged
                    val now = System.currentTimeMillis()
                    if (!isStream && now - lastSave > 5_000 && resumeAt == 0L) {
                        lastSave = now
                        app.resume.save(uri, e.timeChanged, lengthMs)
                    }
                }
            }
        }
        player.play()

        onDispose {
            // Silence first, whatever else goes wrong below
            val t = runCatching { player.time }.getOrDefault(-1L)
            val l = runCatching { player.length }.getOrDefault(0L)
            runCatching { player.setEventListener(null) }
            if (room) runCatching { session.playerClosed() }
            runCatching { player.stop() }
            runCatching { audio.abandonAudioFocusRequest(focusRequest) }
            if (!isStream && t > 0 && resumeAt == 0L) app.resume.save(uri, t, l)
            runCatching { player.detachViews() }
            runCatching { player.release() }
            runCatching { pfd?.close() }
        }
    }

    // ---- Going to the background and coming back ----
    DisposableEffect(Unit) {
        val lifecycle = (context as LifecycleOwner).lifecycle
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    inBackground = true
                    if (!isStream && !(room && session.role.value != Role.NONE)) {
                        val t = player.time
                        if (t > 0) app.resume.save(uri, t, player.length)
                    }
                    if (room && session.role.value != Role.NONE && session.isPresenter.value) {
                        // The room follows this phone, so keep running as its clock, just silently
                        player.setVolume(0)
                    } else if (player.isPlaying) {
                        player.pause()
                    }
                    // The picture's surface is destroyed in the background; let go of it cleanly
                    runCatching { player.detachViews() }
                }
                Lifecycle.Event.ON_START -> if (inBackground) {
                    inBackground = false
                    // ...and give VLC a fresh one, otherwise the screen stays black
                    videoLayout?.let { layout -> runCatching { player.attachViews(layout, null, false, false) } }
                    // a nudge to the same spot makes VLC draw a frame straight away, instead of waiting for the next keyframe
                    view.postDelayed({
                        runCatching { val t = player.time; if (t > 0) player.time = t }
                    }, 250)
                    player.setVolume(100)
                    startTick++
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    // VLC falls back to its default audio/subtitle track when the picture is rebuilt, so put ours back
    LaunchedEffect(startTick) {
        if (startTick > 0) {
            repeat(2) {
                delay(if (it == 0) 500L else 1_500L)
                audioChoice?.let { id -> player.setAudioTrack(id) }
                spuChoice?.let { id -> player.setSpuTrack(id) }
                applyAspect()
            }
        }
    }

    // Put back the audio and subtitle you chose last time, as soon as the file reports its tracks
    LaunchedEffect(tracksVersion) {
        if (!audioApplied) {
            val saved = trackPrefs.audio(mediaKey)
            val tracks = runCatching { player.audioTracks?.toList().orEmpty() }.getOrDefault(emptyList())
            if (saved != null && tracks.isNotEmpty()) {
                val match = tracks.firstOrNull { it.name == saved }
                    ?: tracks.firstOrNull { it.id != -1 && trackPrefs.language(it.name) == trackPrefs.language(saved) }
                if (match != null) { audioChoice = match.id; runCatching { player.setAudioTrack(match.id) } }
                audioApplied = true
            }
        }
        if (!spuApplied) {
            val saved = trackPrefs.subtitle(mediaKey)
            val tracks = runCatching { player.spuTracks?.toList().orEmpty() }.getOrDefault(emptyList())
            if (saved != null && tracks.isNotEmpty()) {
                val match = if (saved == TrackPrefs.OFF) tracks.firstOrNull { it.id == -1 }
                else tracks.firstOrNull { it.name == saved }
                    ?: tracks.firstOrNull { it.id != -1 && trackPrefs.language(it.name) == trackPrefs.language(saved) }
                if (match != null) { spuChoice = match.id; runCatching { player.setSpuTrack(match.id) } }
                // Embedded subtitle tracks can show up a moment after the audio; give up only when there is a real list
                if (match != null || tracks.size > 1) spuApplied = true
            }
        }
    }

    LaunchedEffect(controlsVisible, isPlaying, tapStamp) {
        if (controlsVisible && isPlaying) { delay(3000); controlsVisible = false }
    }
    LaunchedEffect(hudStamp) {
        if (hud != null) { delay(900); hud = null }
    }

    // Optional readout of what the network is actually doing
    LaunchedEffect(showInfo) {
        if (showInfo) {
            while (true) {
                val stats = runCatching { player.media?.stats }.getOrNull()
                val mb = (stats?.readBytes?.toLong() ?: 0L) / 1_048_576f
                infoText = "Read %.1f MB  ·  started in %.1f s".format(mb, startupMs / 1000f)
                delay(1000)
            }
        }
    }

    // ---- Watch Together ----
    // Every phone can be the presenter (the one whose player is the clock) or a viewer.
    val inRoomNow by rememberUpdatedState(inRoom)
    LaunchedEffect(Unit) {
        session.events.collect { e ->
            when (e) {
                // a viewer pressed something: the presenter does it, then tells everyone the result
                is SyncEvent.Command -> if (inRoomNow && session.isPresenter.value) {
                    val playingAfter = when (e.action) {
                        "play" -> { player.time = e.posMs; player.play(); true }
                        "pause" -> { player.pause(); player.time = e.posMs; false }
                        else -> { player.time = e.posMs; player.isPlaying }
                    }
                    timeMs = e.posMs
                    session.publishState(e.posMs, playingAfter)
                }
                // the presenter says where it is: follow it, nudging speed for small drift
                is SyncEvent.Apply -> if (inRoomNow && !session.isPresenter.value && !inBackground) {
                    if (e.playing && !player.isPlaying) player.play()
                    if (!e.playing && player.isPlaying) player.pause()
                    val drift = player.time - e.posMs
                    when {
                        abs(drift) > 1500 || (!e.playing && abs(drift) > 300) -> { player.time = e.posMs; player.setRate(1f) }
                        e.playing && abs(drift) > 120 -> player.setRate(if (drift < 0) 1.05f else 0.95f)
                        else -> player.setRate(1f)
                    }
                }
            }
        }
    }
    LaunchedEffect(inRoom, isPresenter) {
        if (inRoom && isPresenter) {
            while (true) {
                delay(1000)
                if (player.time >= 0) session.publishState(player.time, player.isPlaying)
            }
        }
    }

    // Tell the room about a press, but only for a synced movie
    fun sync(action: String, posMs: Long, playingAfter: Boolean) {
        if (inRoomNow) session.localAction(action, posMs, playingAfter)
    }

    // ---- Animation state ----
    var ripple by remember { mutableStateOf<SeekRipple?>(null) }
    // where the finger first touched: swipes that begin at a screen edge belong to the phone, not to us
    val downPos = remember { FloatArray(2) }

    fun seekBy(deltaMs: Long) {
        val target = (player.time + deltaMs).coerceIn(0L, if (lengthMs > 0) lengthMs else Long.MAX_VALUE)
        player.time = target
        timeMs = target
        sync("seek", target, player.isPlaying)
        showHud(if (deltaMs > 0) "+${deltaMs / 1000}s" else "${deltaMs / 1000}s")
        ripple = SeekRipple(forward = deltaMs > 0, stamp = System.nanoTime())
        app.haptics.perform(view, HapticEvent.SEEK)
    }

    fun togglePlay() {
        val willPlay = !player.isPlaying
        if (willPlay) player.play() else player.pause()
        sync(if (willPlay) "play" else "pause", player.time, willPlay)
        app.haptics.perform(view, HapticEvent.PLAY_PAUSE)
        tapStamp = System.nanoTime()
    }

    fun applyBrightness(value: Float) {
        brightness = value.coerceIn(MIN_BRIGHTNESS, 1f)
        activity.window.attributes = activity.window.attributes.apply { screenBrightness = brightness }
    }

    fun applyVolume(value: Float) {
        volume = value.coerceIn(0f, 1f)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (volume * maxVolume).roundToInt(), 0)
    }

    fun pickAspect(index: Int) {
        aspectIndex = index
        app.playerPrefs.aspectIndex = index
        applyAspect()
        showHud(aspectModes[index].label)
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            // taps
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { controlsVisible = !controlsVisible },
                    // double-tap: left third -10s, right third +10s, middle play/pause
                    onDoubleTap = { offset ->
                        when {
                            offset.x < size.width / 3f -> seekBy(-SEEK_STEP_MS)
                            offset.x > size.width * 2f / 3f -> seekBy(SEEK_STEP_MS)
                            else -> togglePlay()
                        }
                    }
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    downPos[0] = down.position.x; downPos[1] = down.position.y
                }
            }
            // swipes: left side up/down = brightness, right side up/down = volume, anywhere sideways = seek
            .pointerInput(Unit) {
                var ignoreEdge = false
                var mode = DragMode.NONE
                var startX = 0f
                var totalX = 0f
                var totalY = 0f
                var startTime = 0L
                var seekTarget = 0L
                var atLimit = false

                detectDragGestures(
                    onDragStart = { o ->
                        // back swipe (sides), notification/quick panel (top) and home swipe (bottom) start at the edges
                        val edge = 36.dp.toPx(); val edgeY = 48.dp.toPx()
                        ignoreEdge = downPos[0] < edge || downPos[0] > size.width - edge ||
                            downPos[1] < edgeY || downPos[1] > size.height - edgeY
                        mode = DragMode.NONE; startX = o.x; totalX = 0f; totalY = 0f
                        startTime = player.time; seekTarget = startTime; atLimit = false
                    },
                    onDragEnd = {
                        if (mode == DragMode.SEEK) {
                            player.time = seekTarget
                            timeMs = seekTarget
                            sync("seek", seekTarget, player.isPlaying)
                            app.haptics.perform(view, HapticEvent.SEEK)
                        }
                        mode = DragMode.NONE
                    },
                    onDragCancel = { mode = DragMode.NONE },
                ) { change, drag ->
                    if (ignoreEdge) return@detectDragGestures
                    change.consume()
                    totalX += drag.x; totalY += drag.y
                    if (mode == DragMode.NONE && max(abs(totalX), abs(totalY)) > viewConfiguration.touchSlop * 2) {
                        mode = when {
                            abs(totalX) > abs(totalY) -> DragMode.SEEK
                            startX < size.width / 2f -> DragMode.BRIGHTNESS
                            else -> DragMode.VOLUME
                        }
                    }
                    val vertical = drag.y / size.height * 1.4f
                    when (mode) {
                        DragMode.BRIGHTNESS -> {
                            applyBrightness(brightness - vertical)
                            showHud("Brightness ${(brightness * 100).roundToInt()}%")
                            val hit = brightness <= MIN_BRIGHTNESS || brightness >= 1f
                            if (hit && !atLimit) app.haptics.perform(view, HapticEvent.TICK)
                            atLimit = hit
                        }
                        DragMode.VOLUME -> {
                            applyVolume(volume - vertical)
                            showHud("Volume ${(volume * 100).roundToInt()}%")
                            val hit = volume <= 0f || volume >= 1f
                            if (hit && !atLimit) app.haptics.perform(view, HapticEvent.TICK)
                            atLimit = hit
                        }
                        DragMode.SEEK -> {
                            // a full-width swipe is two minutes
                            val upper = if (lengthMs > 0) lengthMs else Long.MAX_VALUE
                            seekTarget = (startTime + (totalX / size.width * 120_000f).toLong()).coerceIn(0L, upper)
                            val delta = (seekTarget - startTime) / 1000
                            showHud("${if (delta >= 0) "+" else ""}${delta}s   ${formatDuration(seekTarget)}")
                        }
                        DragMode.NONE -> Unit
                    }
                }
            }
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                VLCVideoLayout(ctx).also {
                    videoLayout = it
                    player.attachViews(it, null, false, false)
                }
            }
        )

        if (buffering) SlashLoader(Modifier.align(Alignment.Center), fontSize = 26.sp)

        if (showInfo && infoText.isNotEmpty()) {
            Text(
                infoText, color = Color.White, style = MaterialTheme.typography.labelMedium,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(start = 16.dp, top = 64.dp)
                    .background(Color(0x99000000), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }

        hud?.let {
            Text(
                it, color = Color.White, style = MaterialTheme.typography.titleMedium,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 56.dp)
                    .background(Color(0xCC000000), RoundedCornerShape(24.dp))
                    .padding(horizontal = 18.dp, vertical = 8.dp)
            )
        }

        EdgeGlow(visible = !isPlaying && !buffering)
        SeekFlash(ripple)

        AnimatedVisibility(controlsVisible, enter = fadeIn(), exit = fadeOut()) {
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color(0xAA000000), Color.Transparent, Color(0xCC000000)))
                )
            ) {
                Row(
                    Modifier.statusBarsPadding().fillMaxWidth().padding(8.dp).align(Alignment.TopStart),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
                    Text(
                        title, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                    if (inRoom) {
                        Text(
                            "Together · ${participants.size}",
                            color = Color.White, style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier
                                .background(Color(0x66000000), RoundedCornerShape(16.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    IconButton(onClick = { pickOrientation((orientationIndex + 1) % orientationModes.size); tapStamp = System.nanoTime() }) {
                        Icon(Icons.Filled.ScreenRotation, "Rotation: ${orientationModes[orientationIndex].label}", tint = Color.White)
                    }
                    // tap to cycle Fit -> Fill -> Stretch -> ...; the full list is in the sheet next to it
                    IconButton(onClick = { pickAspect((aspectIndex + 1) % aspectModes.size); tapStamp = System.nanoTime() }) {
                        Icon(Icons.Filled.AspectRatio, "Video size", tint = Color.White)
                    }
                    IconButton(onClick = { showTracks = true; tapStamp = System.nanoTime() }) {
                        Icon(Icons.Filled.Subtitles, "Audio, subtitles and video size", tint = Color.White)
                    }
                }

                Box(
                    Modifier
                        .align(Alignment.Center)
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(Color(0x66000000))
                        .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.8f), CircleShape)
                        .clickable(onClick = ::togglePlay),
                    contentAlignment = Alignment.Center
                ) {
                    Crossfade(targetState = isPlaying, animationSpec = tween(220), label = "playpause") { playing ->
                        Icon(
                            if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (playing) "Pause" else "Play",
                            tint = Color.White, modifier = Modifier.size(40.dp)
                        )
                    }
                }

                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    // While dragging: a time bubble, with a frame from the movie when it's a file on this phone
                    if (scrubbing) {
                        BoxWithConstraints(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                            val bubbleWidth = 148.dp
                            val fraction = (timeMs.toFloat() / lengthMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
                            Column(
                                Modifier
                                    .offset(x = (maxWidth - bubbleWidth) * fraction)
                                    .width(bubbleWidth)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xCC000000)),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                if (uri.scheme == "content") {
                                    val bucket = (timeMs / 2_000L) * 2_000L   // nearby positions share one frame
                                    AsyncImage(
                                        model = ImageRequest.Builder(context).data(uri).videoFrameMillis(bucket).build(),
                                        contentDescription = null, contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxWidth().height(84.dp).background(Color.Black)
                                    )
                                }
                                Text(
                                    formatDuration(timeMs), color = Color.White,
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.padding(vertical = 4.dp)
                                )
                            }
                        }
                    }
                    Slider(
                        value = timeMs.toFloat(),
                        onValueChange = { scrubbing = true; timeMs = it.toLong(); tapStamp = System.nanoTime() },
                        onValueChangeFinished = {
                            player.time = timeMs; scrubbing = false
                            sync("seek", timeMs, player.isPlaying)
                            app.haptics.perform(view, HapticEvent.SEEK)
                        },
                        valueRange = 0f..lengthMs.coerceAtLeast(1L).toFloat(),
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(formatDuration(timeMs), color = Color.White, style = MaterialTheme.typography.labelMedium)
                        Text(formatDuration(lengthMs), color = Color.White, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }

    if (showTracks) {
        TracksSheet(
            player = player,
            version = tracksVersion,
            audioChoice = audioChoice,
            spuChoice = spuChoice,
            aspectIndex = aspectIndex,
            onPickAudio = { id ->
                audioChoice = id
                runCatching { player.audioTracks?.firstOrNull { it.id == id }?.name }.getOrNull()
                    ?.let { trackPrefs.saveAudio(mediaKey, it) }
            },
            onPickSpu = { id ->
                spuChoice = id
                val name = runCatching { player.spuTracks?.firstOrNull { it.id == id }?.name }.getOrNull()
                trackPrefs.saveSubtitle(mediaKey, if (id == -1 || name == null) TrackPrefs.OFF else name)
            },
            onPickAspect = ::pickAspect,
            onDismiss = { showTracks = false },
            onSubtitleAdded = { file ->
                spuChoice = null
                trackPrefs.saveSubtitleFile(mediaKey, file.absolutePath)
                showHud("Subtitle added")
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TracksSheet(
    player: MediaPlayer,
    version: Int,
    audioChoice: Int?,
    spuChoice: Int?,
    aspectIndex: Int,
    onPickAudio: (Int) -> Unit,
    onPickSpu: (Int) -> Unit,
    onPickAspect: (Int) -> Unit,
    onDismiss: () -> Unit,
    onSubtitleAdded: (File) -> Unit,
) {
    val context = LocalContext.current
    val audioTracks = remember(version) { player.audioTracks?.toList().orEmpty() }
    val subTracks = remember(version) { player.spuTracks?.toList().orEmpty() }
    var audioSel by remember { mutableIntStateOf(audioChoice ?: player.audioTrack) }
    var subSel by remember { mutableIntStateOf(spuChoice ?: player.spuTrack) }

    val pickSubtitle = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
        if (picked != null) {
            copyToCache(context, picked)?.let { file ->
                player.addSlave(IMedia.Slave.Type.Subtitle, file.toUri(), true)
                onSubtitleAdded(file)
                onDismiss()
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp)) {
            SectionTitle("Video size")
            aspectModes.forEachIndexed { i, mode ->
                TrackRow(mode.label, selected = i == aspectIndex) { onPickAspect(i) }
            }

            SectionTitle("Audio")
            if (audioTracks.isEmpty()) Hint("No audio tracks reported yet.")
            audioTracks.forEach { t ->
                TrackRow(t.name, selected = t.id == audioSel) { audioSel = t.id; onPickAudio(t.id); player.setAudioTrack(t.id) }
            }

            SectionTitle("Subtitles")
            if (subTracks.isEmpty()) Hint("No subtitles found in this video.")
            subTracks.forEach { t ->
                // VLC reports its "Disable" entry as id -1
                TrackRow(if (t.id == -1) "Off" else t.name, selected = t.id == subSel) {
                    subSel = t.id; onPickSpu(t.id); player.setSpuTrack(t.id)
                }
            }
            TextButton(
                onClick = { pickSubtitle.launch(arrayOf("*/*")) },
                modifier = Modifier.padding(horizontal = 8.dp)
            ) { Text("Add subtitle file (.srt, .ass, .vtt)…") }
        }
    }
}

@Composable
private fun SectionTitle(text: String) = Text(
    text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
    modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 4.dp)
)

@Composable
private fun Hint(text: String) = Text(
    text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
)

@Composable
private fun TrackRow(name: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(name, modifier = Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge)
    }
}

/** VLC wants a real file path for sidecar subtitles, so copy the picked one into the cache. */
private fun copyToCache(context: Context, uri: Uri): File? = runCatching {
    val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null }
    val ext = name?.substringAfterLast('.', "")?.ifBlank { null } ?: "srt"
    val out = File(context.cacheDir, "sub_${System.currentTimeMillis()}.$ext")
    context.contentResolver.openInputStream(uri)!!.use { input -> out.outputStream().use { input.copyTo(it) } }
    out
}.getOrNull()

private fun currentBrightness(activity: Activity): Float {
    val window = activity.window.attributes.screenBrightness
    if (window >= 0f) return window
    return try {
        Settings.System.getInt(activity.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f
    } catch (_: Exception) {
        0.5f
    }
}
