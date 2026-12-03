package com.baleno.companion.ui

import android.content.Context
import android.content.Intent
import android.location.Geocoder
import android.media.AudioManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Navigation
import com.baleno.companion.ui.theme.OnAccent
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.baleno.companion.BalenoApp
import com.baleno.companion.BuildConfig
import com.baleno.companion.media.ArtLookup
import com.baleno.companion.media.BrowserMeta
import com.baleno.companion.media.NavWatcher
import com.baleno.companion.media.NowPlaying
import com.baleno.companion.media.Track
import com.baleno.companion.tracking.Gps
import com.baleno.companion.tracking.Live
import com.baleno.companion.ui.theme.Accent
import com.baleno.companion.ui.theme.Accent2
import com.baleno.companion.ui.theme.AccentBrush
import com.baleno.companion.ui.theme.Cyan
import com.baleno.companion.ui.theme.LocalPalette
import com.baleno.companion.ui.theme.Muted
import com.baleno.companion.ui.theme.Orbitron
import com.baleno.companion.ui.theme.Rajdhani
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

// ───────────────────────────── Music ─────────────────────────────

/** Everything the music UIs need, from the best available source. */
data class MusicUi(val track: Track?, val playing: Boolean, val access: Boolean, val now: Long, val am: AudioManager)

@Composable
fun rememberMusicUi(): MusicUi {
    val context = LocalContext.current
    val sessionTrack by NowPlaying.track.collectAsState()
    val notificationTrack by NowPlaying.notificationTrack.collectAsState()
    val browserTrack by NowPlaying.browserTrack.collectAsState()
    val broadcastTrack by NowPlaying.broadcastTrack.collectAsState()
    val access by NowPlaying.hasAccess.collectAsState()
    val am = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val now by rememberNow(1_000)
    val musicActive = remember(now) { am.isMusicActive }
    val raw: Track? = sessionTrack ?: notificationTrack ?: browserTrack ?: broadcastTrack
    // Music playing but nobody told us the song: try linking to the player directly.
    LaunchedEffect(now / 5_000) {
        if (musicActive && (raw == null || raw.art == null && browserTrack == null)) BrowserMeta.maybeProbe(context)
    }
    // Song known but no picture (common in Standard): look the album art up online.
    val onlineArtOn = BalenoApp.repo.settings.collectAsState().value.onlineArt
    val online by produceState<ImageBitmap?>(null, raw?.title, raw?.artist, raw?.art == null, onlineArtOn) {
        value = if (raw != null && raw.art == null && onlineArtOn) ArtLookup.find(raw.title, raw.artist) else null
    }
    val track = if (raw != null && raw.art == null && online != null) raw.copy(art = online) else raw
    return MusicUi(track, (track?.playing ?: false) || musicActive, access, now, am)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NowPlayingBoard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val ui = rememberMusicUi()
    val track = ui.track
    val playing = ui.playing
    val access = ui.access
    val am = ui.am
    val now = ui.now

    Panel(modifier, padding = 14.dp) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            ArtBox(track?.art, playing, Modifier.size(118.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BoardLabel((track?.appName ?: "Music").uppercase(), Modifier.weight(1f))
                    Equalizer(playing)
                }
                AnimatedContent(
                    targetState = (track?.title ?: "") to (track?.artist ?: ""),
                    transitionSpec = { (fadeIn(tween(300)) + slideInHorizontally(tween(350)) { it / 6 }) togetherWith fadeOut(tween(150)) },
                    label = "track",
                ) { (title, artist) ->
                    Column {
                        Text(
                            title.ifBlank { if (playing) "Playing" else "Nothing playing" },
                            fontFamily = Rajdhani, fontWeight = FontWeight.Bold, fontSize = 22.sp, maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        )
                        when {
                            artist.isNotBlank() -> Text(artist, color = Muted, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            BuildConfig.MEDIA_ACCESS && !access -> Text(
                                "Tap to show song names & album art",
                                style = MaterialTheme.typography.labelMedium, color = Accent2,
                                modifier = Modifier.pressable { openNotificationAccess(context) },
                            )
                            title.isBlank() && playing && !BuildConfig.MEDIA_ACCESS -> Text(
                                "This player doesn't share song names with Standard. See Settings.",
                                style = MaterialTheme.typography.labelMedium, color = Muted, maxLines = 2,
                            )
                            title.isBlank() -> Text("Start music or Bluetooth audio", style = MaterialTheme.typography.labelMedium, color = Muted)
                        }
                    }
                }
                if (track != null) TrackProgress(track)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    ControlButton(Icons.Filled.SkipPrevious) { previous(context) }
                    ControlButton(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, big = true) { playPause(context) }
                    ControlButton(Icons.Filled.SkipNext) { next(context) }
                    ControlButton(Icons.Filled.MusicNote) { openMusicApp(context) }
                }
                VolumeRow(am, now)
            }
        }
    }
}

internal fun playPause(context: Context) =
    if (NowPlaying.hasController) NowPlaying.playPause() else mediaKey(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)

internal fun next(context: Context) =
    if (NowPlaying.hasController) NowPlaying.next() else mediaKey(context, KeyEvent.KEYCODE_MEDIA_NEXT)

internal fun previous(context: Context) =
    if (NowPlaying.hasController) NowPlaying.previous() else mediaKey(context, KeyEvent.KEYCODE_MEDIA_PREVIOUS)

private fun mediaKey(context: Context, code: Int) {
    val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
    am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
}

@Composable
internal fun VolumeRow(am: AudioManager, tick: Long) {
    val max = remember { am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var vol by remember { mutableIntStateOf(am.getStreamVolume(AudioManager.STREAM_MUSIC)) }
    // Follow changes from steering-wheel buttons too.
    LaunchedEffect(tick) { vol = am.getStreamVolume(AudioManager.STREAM_MUSIC) }
    fun change(direction: Int) {
        runCatching { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, 0) }
        vol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        ControlButton(Icons.AutoMirrored.Filled.VolumeDown, small = true) { change(AudioManager.ADJUST_LOWER) }
        Spacer(Modifier.width(8.dp))
        VolumeSlider(vol, max, Modifier.weight(1f)) { v ->
            runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0) }
            vol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        }
        Spacer(Modifier.width(8.dp))
        Text(
            vol.toString().padStart(2, '0'),
            fontFamily = Orbitron, fontSize = 14.sp, color = Muted,
            modifier = Modifier.width(26.dp),
        )
        ControlButton(Icons.AutoMirrored.Filled.VolumeUp, small = true) { change(AudioManager.ADJUST_RAISE) }
    }
}

/** Drag or tap anywhere on the bar to set the volume. Big touch target for driving. */
@Composable
internal fun VolumeSlider(value: Int, max: Int, modifier: Modifier = Modifier, onChange: (Int) -> Unit) {
    val p = LocalPalette.current
    var width by remember { mutableStateOf(1f) }
    var dragging by remember { mutableStateOf<Float?>(null) }
    val frac = (dragging ?: (value.toFloat() / max)).coerceIn(0f, 1f)
    fun set(x: Float) {
        val f = (x / width).coerceIn(0f, 1f)
        dragging = f
        onChange((f * max).roundToInt())
    }
    Canvas(
        modifier
            .height(40.dp)
            .onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(max) { detectTapGestures { set(it.x); dragging = null } }
            .pointerInput(max) {
                detectHorizontalDragGestures(
                    onDragStart = { set(it.x) },
                    onDragEnd = { dragging = null },
                    onDragCancel = { dragging = null },
                ) { change, _ -> set(change.position.x) }
            }
    ) {
        val h = 8.dp.toPx()
        val y = size.height / 2
        val r = androidx.compose.ui.geometry.CornerRadius(h / 2)
        drawRoundRect(p.track, Offset(0f, y - h / 2), Size(size.width, h), r)
        val fillW = (size.width * frac).coerceAtLeast(h)
        drawRoundRect(Brush.horizontalGradient(listOf(Accent, Accent2), endX = size.width), Offset(0f, y - h / 2), Size(fillW, h), r)
        val thumb = Offset((size.width * frac).coerceIn(11.dp.toPx(), size.width - 11.dp.toPx()), y)
        drawCircle(Accent.copy(alpha = 0.25f), 16.dp.toPx(), thumb)
        drawCircle(if (com.baleno.companion.ui.theme.Look.red) com.baleno.companion.ui.theme.Accent2 else Color.White, 10.dp.toPx(), thumb)
        drawCircle(Accent, 10.dp.toPx(), thumb, style = Stroke(2.dp.toPx()))
    }
}

/** Album art, or a spinning vinyl record when there's no art. */
@Composable
internal fun ArtBox(art: ImageBitmap?, playing: Boolean, modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "art")
    val breathe by t.animateFloat(1f, 1.04f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "artScale")
    val spin by t.animateFloat(0f, 360f, infiniteRepeatable(tween(4000, easing = LinearEasing)), label = "spin")
    AnimatedContent(art, transitionSpec = { (fadeIn(tween(400)) + scaleIn(initialScale = 0.9f)) togetherWith fadeOut(tween(200)) }, label = "artSwap", modifier = modifier) { a ->
        if (a != null) {
            val s = if (playing) breathe else 1f
            Image(
                a, contentDescription = "Album art", contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = s; scaleY = s }.clip(RoundedCornerShape(16.dp)),
            )
        } else {
            Canvas(Modifier.fillMaxSize().graphicsLayer { rotationZ = if (playing) spin else 0f }) {
                val r = size.minDimension / 2f
                drawCircle(Color(0xFF111418), r)
                for (i in 1..5) drawCircle(Color(0xFF262B33), r * (0.45f + i * 0.1f), style = Stroke(1.2f))
                drawCircle(Brush.linearGradient(listOf(Accent, Accent2)), r * 0.34f)
                drawCircle(Color(0xFF111418), r * 0.06f)
                drawArc(Color.White.copy(alpha = 0.10f), -60f, 50f, false, style = Stroke(r * 0.5f), topLeft = Offset(r * 0.5f, r * 0.5f), size = Size(r, r))
            }
        }
    }
}

@Composable
internal fun TrackProgress(t: Track) {
    val now by rememberNow(1_000)
    val pos = remember(now, t) { t.currentPositionMs(SystemClock.elapsedRealtime()) }
    if (t.durationMs > 0 && t.positionMs >= 0) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(mmss(pos), fontFamily = Orbitron, fontSize = 12.sp, color = Muted)
            Spacer(Modifier.width(8.dp))
            GradientProgress(pos.toFloat() / t.durationMs, AccentBrush, Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Text(mmss(t.durationMs), fontFamily = Orbitron, fontSize = 12.sp, color = Muted)
        }
    }
}

private fun mmss(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

@Composable
internal fun Equalizer(playing: Boolean) {
    val t = rememberInfiniteTransition(label = "eq")
    val bars = listOf(420, 300, 520, 360, 460).map { d ->
        t.animateFloat(0.25f, 1f, infiniteRepeatable(tween(d), RepeatMode.Reverse), label = "bar$d")
    }
    Row(Modifier.height(16.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        bars.forEach { b ->
            val h = if (playing) b.value else 0.2f
            Box(Modifier.width(3.dp).fillMaxHeight(h).clip(RoundedCornerShape(1.dp)).background(AccentBrush))
        }
    }
}

@Composable
internal fun ControlButton(icon: ImageVector, big: Boolean = false, small: Boolean = false, onClick: () -> Unit) {
    val size = when {
        big -> 50.dp
        small -> 34.dp
        else -> 40.dp
    }
    val chip = LocalPalette.current.chip
    Box(
        Modifier
            .pressable(onClick)
            .size(size)
            .clip(CircleShape)
            .then(if (big) Modifier.background(AccentBrush) else Modifier.background(chip)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon, contentDescription = null,
            tint = if (big) com.baleno.companion.ui.theme.OnAccent else LocalPalette.current.text,
            modifier = Modifier.size(if (big) 28.dp else if (small) 18.dp else 22.dp),
        )
    }
}

// ───────────────────────────── Navigation ─────────────────────────────

@Composable
fun NavigationBoard(onOpenMap: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val nav by NavWatcher.instruction.collectAsState()
    val live by Live.status.collectAsState()
    val settings by BalenoApp.repo.settings.collectAsState()
    val online by rememberOnline()
    // Live map behind the board: Google (with key) or OpenStreetMap; compass when offline.
    val showMap = BuildConfig.HAS_MAPS_KEY || online

    Panel(modifier, padding = 0.dp) {
        Box(Modifier.fillMaxSize()) {
            if (BuildConfig.HAS_MAPS_KEY) {
                LiveMiniMap(Modifier.fillMaxSize())
            } else if (online) {
                OsmMiniMap(Modifier.fillMaxSize())
            }
            Column(Modifier.fillMaxSize().padding(14.dp)) {
                val n = nav
                if (n != null) {
                    TurnCard(n.distance, n.instruction, n.eta, n.appName, n.arrow) {
                        openNavigation(context, n)
                    }
                    Spacer(Modifier.weight(1f))
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BoardLabel("NAVIGATION", Modifier.weight(1f))
                        MapButton(onOpenMap)
                    }
                    if (!showMap) {
                        Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            Compass(live.bearing, Modifier.fillMaxHeight(0.9f).aspectRatio(1f))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                val b = live.bearing
                                Text(
                                    if (b != null) "Heading ${compassPoint(b)}" else "Not moving",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                PlaceName()
                            }
                        }
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DestinationChip("Home", Icons.Filled.Home, Modifier.weight(1f)) { navigateTo(context, settings.homeAddress, "Home") }
                    DestinationChip("Work", Icons.Filled.Work, Modifier.weight(1f)) { navigateTo(context, settings.workAddress, "Work") }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DestinationChip("Petrol", Icons.Filled.LocalGasStation, Modifier.weight(1f)) { searchNearby(context, "petrol pump") }
                    DestinationChip("Search", Icons.Filled.Search, Modifier.weight(1f)) { onOpenMap() }
                }
                Spacer(Modifier.height(8.dp))
                GoogleMapsButton(Modifier.fillMaxWidth()) { openMapsApp(context) }
            }
        }
    }
}

/** One tap to the Google Maps app (falls back to any maps app if it isn't installed). */
@Composable
private fun GoogleMapsButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.pressable(onClick).clip(RoundedCornerShape(14.dp)).background(AccentBrush)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Filled.Navigation, contentDescription = null, tint = OnAccent, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(8.dp))
        Text("Open Google Maps", style = MaterialTheme.typography.labelLarge, color = OnAccent)
    }
}

@Composable
private fun MapButton(onClick: () -> Unit) {
    Row(
        Modifier.pressable(onClick).clip(RoundedCornerShape(12.dp)).background(AccentBrush)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Map, contentDescription = null, tint = com.baleno.companion.ui.theme.OnAccent, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text("MAP", style = MaterialTheme.typography.labelMedium, color = com.baleno.companion.ui.theme.OnAccent)
    }
}

/** Next manoeuvre card, shared by the Home board and the Map screen. */
@Composable
fun TurnCard(distance: String, instruction: String, eta: String, appName: String, arrow: ImageBitmap?, onClick: () -> Unit) {
    val pulse = rememberInfiniteTransition(label = "turn")
    val glow by pulse.animateFloat(0.35f, 0.9f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "turnGlow")
    Column(
        Modifier.fillMaxWidth().pressable(onClick).clip(RoundedCornerShape(18.dp))
            .background(GlassFill).border(1.dp, GlassBorder, RoundedCornerShape(18.dp)).padding(12.dp),
    ) {
        BoardLabel("NAVIGATING · ${appName.uppercase()}")
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(64.dp).clip(CircleShape)
                    .background(Brush.radialGradient(listOf(Accent.copy(alpha = glow), Accent2.copy(alpha = 0.3f)))),
                contentAlignment = Alignment.Center,
            ) {
                if (arrow != null) {
                    Image(arrow, contentDescription = "Next turn", colorFilter = ColorFilter.tint(com.baleno.companion.ui.theme.OnAccent), modifier = Modifier.size(44.dp))
                } else {
                    Text("↑", fontSize = 34.sp, color = com.baleno.companion.ui.theme.OnAccent)
                }
            }
            Spacer(Modifier.width(12.dp))
            AnimatedContent(distance, label = "dist") { d ->
                Text(d, fontFamily = Orbitron, fontSize = 26.sp, fontWeight = FontWeight.Medium, maxLines = 2)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(instruction, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (eta.isNotBlank()) {
            Text(eta, style = MaterialTheme.typography.labelLarge, color = LocalPalette.current.info, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Compass(bearing: Float?, modifier: Modifier) {
    val rotation = remember { Animatable(0f) }
    LaunchedEffect(bearing) {
        if (bearing == null) return@LaunchedEffect
        var delta = (-bearing - rotation.value) % 360f
        if (delta > 180f) delta -= 360f
        if (delta < -180f) delta += 360f
        rotation.animateTo(rotation.value + delta, tween(700, easing = FastOutSlowInEasing))
    }
    val idle = rememberInfiniteTransition(label = "compassIdle")
    val sweep by idle.animateFloat(0f, 360f, infiniteRepeatable(tween(6000, easing = LinearEasing)), label = "radar")
    val active = bearing != null
    val p = LocalPalette.current
    Canvas(modifier) {
        val r = size.minDimension / 2f
        val c = center
        drawCircle(p.chip, r, c)
        drawCircle(p.tickMinor, r - 1f, c, style = Stroke(1.5f))
        if (!active) {
            rotate(sweep, c) {
                drawArc(
                    Brush.sweepGradient(listOf(Color.Transparent, Cyan.copy(alpha = 0.35f)), c),
                    0f, 90f, true, topLeft = Offset(c.x - r, c.y - r), size = Size(r * 2, r * 2),
                )
            }
        }
        rotate(rotation.value, c) {
            for (i in 0 until 12) {
                rotate(i * 30f, c) {
                    drawLine(
                        if (i % 3 == 0) p.tick else p.tickMinor,
                        Offset(c.x, c.y - r + 4f), Offset(c.x, c.y - r + if (i % 3 == 0) 14f else 9f),
                        strokeWidth = 2f,
                    )
                }
            }
            val north = Path().apply {
                moveTo(c.x, c.y - r + 16f); lineTo(c.x - 6f, c.y - r + 28f); lineTo(c.x + 6f, c.y - r + 28f); close()
            }
            drawPath(north, Accent)
        }
        val arrow = Path().apply {
            moveTo(c.x, c.y - r * 0.38f)
            lineTo(c.x + r * 0.22f, c.y + r * 0.28f)
            lineTo(c.x, c.y + r * 0.14f)
            lineTo(c.x - r * 0.22f, c.y + r * 0.28f)
            close()
        }
        drawPath(arrow, if (active) p.text else p.tickMinor)
    }
}

@Composable
private fun PlaceName() {
    val context = LocalContext.current
    val health by Gps.health.collectAsState()
    var place by remember { mutableStateOf<String?>(null) }
    var lastLat by remember { mutableStateOf(0.0) }
    var lastLon by remember { mutableStateOf(0.0) }
    val lat = health.lat
    val lon = health.lon
    LaunchedEffect(lat?.let { (it * 300).roundToInt() }, lon?.let { (it * 300).roundToInt() }) {
        if (lat == null || lon == null || !Geocoder.isPresent()) return@LaunchedEffect
        if (place != null && abs(lat - lastLat) < 0.003 && abs(lon - lastLon) < 0.003) return@LaunchedEffect
        val name = withContext(Dispatchers.IO) {
            runCatching {
                @Suppress("DEPRECATION")
                Geocoder(context).getFromLocation(lat, lon, 1)?.firstOrNull()?.let { a ->
                    listOfNotNull(a.subLocality ?: a.thoroughfare, a.locality).distinct().joinToString(", ")
                }
            }.getOrNull()
        }
        if (!name.isNullOrBlank()) {
            place = name
            lastLat = lat
            lastLon = lon
        }
    }
    Text(
        place ?: if (lat != null) "Location found" else "Waiting for location…",
        color = Muted, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun DestinationChip(label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .pressable(onClick)
            .clip(RoundedCornerShape(14.dp))
            .background(GlassFill)
            .border(1.dp, GlassBorder, RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = Accent2, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

// ───────────────────────────── shared ─────────────────────────────

@Composable
fun BoardLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = Muted, letterSpacing = 2.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
}

fun openNotificationAccess(context: Context) {
    val intents = listOf(
        Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"),
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
    )
    for (i in intents) {
        try {
            context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            Toast.makeText(context, "Turn on Baleno Companion", Toast.LENGTH_LONG).show()
            return
        } catch (e: Exception) {
            // try the next screen
        }
    }
}

private fun compassPoint(deg: Float): String {
    val points = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
    return points[(((deg % 360f + 360f) % 360f + 22.5f) / 45f).toInt() % 8]
}

fun mapsIntent(context: Context, uri: Uri): Intent {
    val i = Intent(Intent.ACTION_VIEW, uri)
    if (context.packageManager.getLaunchIntentForPackage("com.google.android.apps.maps") != null) {
        i.setPackage("com.google.android.apps.maps")
    }
    return i
}

fun startSafely(context: Context, intent: Intent) {
    try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        Toast.makeText(context, "No maps app found", Toast.LENGTH_SHORT).show()
    }
}

fun navigateTo(context: Context, address: String, label: String) {
    if (address.isBlank()) {
        Toast.makeText(context, "Set your $label address in Settings → Music & navigation", Toast.LENGTH_LONG).show()
        return
    }
    startSafely(context, mapsIntent(context, Uri.parse("google.navigation:q=" + Uri.encode(address))))
}

fun searchNearby(context: Context, what: String) =
    startSafely(context, mapsIntent(context, Uri.parse("geo:0,0?q=" + Uri.encode(what))))

fun openMapsApp(context: Context) {
    val launch = context.packageManager.getLaunchIntentForPackage("com.google.android.apps.maps")
    startSafely(context, launch ?: Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=")))
}

/**
 * Tapping a turn card while navigating: back to the navigation app on its live route (the
 * notification's own action), or simply open Google Maps, which resumes the active route.
 */
fun openNavigation(context: Context, n: com.baleno.companion.media.NavInstruction) {
    val pi = n.open
    if (pi == null || runCatching { pi.send() }.isFailure) openMapsApp(context)
}

internal fun openMusicApp(context: Context) =
    startSafely(context, Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC))
