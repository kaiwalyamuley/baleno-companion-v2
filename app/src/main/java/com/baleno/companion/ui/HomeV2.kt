package com.baleno.companion.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.baleno.companion.BalenoApp
import com.baleno.companion.data.Repository
import com.baleno.companion.data.distanceKm
import com.baleno.companion.media.NowPlaying
import com.baleno.companion.phone.LinkState
import com.baleno.companion.phone.PhoneLink
import com.baleno.companion.tracking.Gps
import com.baleno.companion.tracking.Live
import com.baleno.companion.tracking.limitOr
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import com.baleno.companion.ui.theme.Accent
import com.baleno.companion.ui.theme.LocalPalette
import com.baleno.companion.ui.theme.Muted
import com.baleno.companion.ui.theme.OnAccent
import com.baleno.companion.ui.theme.Orbitron
import com.baleno.companion.util.ArrivalAssist
import com.baleno.companion.util.ArrivalSuggestion
import com.baleno.companion.util.Fmt
import java.util.Calendar

/** v2 Home (parked): speed ring, big now playing, navigate and phone cards. */
@Composable
fun HomeV2(onOpen: (Tab) -> Unit) {
    val context = LocalContext.current
    val repo = BalenoApp.repo
    val live by Live.status.collectAsState()
    val gps by Gps.health.collectAsState()
    val settings by repo.settings.collectAsState()
    val trips by repo.trips.collectAsState(initial = emptyList())
    val now by rememberNow()
    val hasPermission = rememberLocationPermission()
    val gpsUi = gpsStatus(gps, live, hasPermission)
    val phone by PhoneLink.status.collectAsState()
    var showGpsHelp by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { NowPlaying.start(context) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { NowPlaying.start(context) }

    val dayStart = remember(now / 60_000) {
        Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    val todayKm = trips.filter { it.startTime >= dayStart }.sumOf { it.distanceKm }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // ── Header: time and greeting left; one status chip and one group of actions right ──
        val pal = LocalPalette.current
        Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(Fmt.clock(now), fontFamily = Orbitron, fontSize = 28.sp, fontWeight = FontWeight.Normal)
            Spacer(Modifier.width(16.dp))
            Text(greeting(now, settings.driverName), style = MaterialTheme.typography.bodyMedium, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            val weatherNow by com.baleno.companion.util.Weather.now.collectAsState()
            val showWeather = settings.weather && weatherNow != null
            if (showWeather || phone != null) {
                Row(
                    Modifier.height(40.dp).clip(RoundedCornerShape(20.dp)).background(pal.chip).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WeatherChip(compact = true)
                    phone?.let { ph ->
                        if (showWeather) Box(Modifier.padding(horizontal = 12.dp).size(width = 1.dp, height = 18.dp).background(pal.tickMinor))
                        Icon(Icons.Filled.Smartphone, contentDescription = "Phone connected", tint = Muted, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(ph.name + (ph.battery?.let { " · $it%" } ?: ""), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    }
                }
                Spacer(Modifier.width(12.dp))
            }
            Row(
                Modifier.height(40.dp).clip(RoundedCornerShape(20.dp)).background(pal.chip).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HeaderAction(Icons.Filled.NightsStay, "Night ride (screen off)") { NightRide.start() }
                HeaderAction(Icons.Filled.Mic, "Voice assistant") { Voice.start() }
                HeaderAction(Icons.Filled.Apps, "All apps") { onOpen(Tab.Apps) }
            }
        }

        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            // ── Speed ──
            Panel(Modifier.width(320.dp).fillMaxHeight().entrance(0), padding = 16.dp) {
                Speedometer(
                    speedKmh = live.speedKmh, hasFix = live.gpsFix, limitKmh = live.limitOr(settings.speedLimitKmh),
                    overspeed = live.overspeed, minimal = true,
                    // Long-press the speedometer: navigate home.
                    modifier = Modifier.fillMaxWidth().weight(1f).pointerInput(settings.homeAddress) {
                        detectTapGestures(onLongPress = { navigateTo(context, settings.homeAddress, "Home") })
                    },
                )
                // GPS line only when something needs attention.
                if (gpsUi.level != GpsLevel.OK) Row(
                    Modifier.fillMaxWidth().pressable { showGpsHelp = true }.padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(gpsUi.level.color()))
                    Spacer(Modifier.width(8.dp))
                    Text(gpsUi.text, style = MaterialTheme.typography.labelMedium, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    MiniTile(Fmt.num(Repository.odometerKm(settings), 0), "km odometer", Modifier.weight(1f))
                    Box(Modifier.size(width = 1.dp, height = 34.dp).background(LocalPalette.current.tickMinor))
                    MiniTile(
                        if (live.tripId != null) Fmt.num(live.tripDistanceM / 1000.0) else Fmt.num(todayKm),
                        if (live.tripId != null) "km this trip" else "km today",
                        Modifier.weight(1f),
                    )
                }
            }

            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                NowPlayingCard(Modifier.fillMaxWidth().weight(1.15f).entrance(1)) { onOpen(Tab.Media) }
                // Live widgets: swipe sideways for weather, events, battery, fuel, timer, health, commute.
                WidgetsRow(Modifier.fillMaxWidth().weight(1f).entrance(2), onOpen)
            }
        }
    }
    if (showGpsHelp) GpsHelpDialog(onDismiss = { showGpsHelp = false })
}

@Composable
private fun MiniTile(value: String, label: String, modifier: Modifier) {
    Column(modifier.padding(horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontFamily = Orbitron, fontSize = 20.sp, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelMedium, color = Muted, maxLines = 1)
    }
}

@Composable
private fun HeaderAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(36.dp).clip(CircleShape).pressable(onClick), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = label, tint = LocalPalette.current.text, modifier = Modifier.size(21.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NowPlayingCard(modifier: Modifier, onOpen: () -> Unit) {
    val context = LocalContext.current
    val music = rememberMusicUi()
    val art = music.track?.art
    val p = LocalPalette.current
    Panel(modifier, padding = 0.dp) {
        Box(Modifier.fillMaxSize()) {
            // The album art softly tints the whole card (premium "ambient art" look).
            if (art != null) {
                androidx.compose.foundation.Image(
                    art, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    alpha = if (p.dark) 0.22f else 0.14f, modifier = Modifier.fillMaxSize(),
                )
                Box(
                    Modifier.fillMaxSize().background(
                        androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(p.bg.copy(alpha = 0.35f), p.bg.copy(alpha = 0.85f)))
                    )
                )
            }
            Row(Modifier.fillMaxSize().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                // Art fills the card's full height.
                Box(Modifier.fillMaxHeight().aspectRatio(1f).pressable(onOpen)) {
                    ArtBox(art, music.playing, Modifier.fillMaxSize())
                }
                Spacer(Modifier.width(18.dp))
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.pressable(onOpen), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BoardLabel((music.track?.appName ?: "Music").uppercase())
                            if (music.playing) { Spacer(Modifier.width(10.dp)); Equalizer(true) }
                        }
                        Text(
                            music.track?.title ?: if (music.playing) "Playing" else "Nothing playing",
                            fontSize = 24.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        )
                        Text(
                            music.track?.artist?.takeIf { it.isNotBlank() } ?: "Tap to choose music",
                            color = Muted, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val t = music.track
                    if (t != null && t.durationMs > 0 && t.positionMs >= 0) TrackProgress(t)
                    else Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(p.track))
                    // Controls and volume share the bottom line.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ControlButton(Icons.Filled.SkipPrevious) { previous(context) }
                        Spacer(Modifier.width(8.dp))
                        ControlButton(if (music.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, big = true) { playPause(context) }
                        Spacer(Modifier.width(8.dp))
                        ControlButton(Icons.Filled.SkipNext) { next(context) }
                        Spacer(Modifier.width(14.dp))
                        Box(Modifier.weight(1f)) { VolumeRow(music.am, music.now) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun NavigateCard(modifier: Modifier, onOpenMap: () -> Unit) {
    val context = LocalContext.current
    val repo = BalenoApp.repo
    val settings by repo.settings.collectAsState()
    val gps by Gps.health.collectAsState()
    val tick by rememberNow(10 * 60_000L)
    val lat = gps.lat
    val lon = gps.lon
    val suggestion by produceState<ArrivalSuggestion?>(null, tick, lat != null, settings.arrivalAssist) {
        value = if (settings.arrivalAssist && lat != null && lon != null) {
            runCatching { ArrivalAssist.suggest(context, repo, lat, lon, System.currentTimeMillis()) }.getOrNull()
        } else null
    }
    val nav by com.baleno.companion.media.NavWatcher.instruction.collectAsState()
    val n = nav
    if (n != null) {
        // Navigating: show the next turn right here.
        Panel(modifier.pressable { openNavigation(context, n) }, padding = 16.dp, spacing = 6.dp) {
            BoardLabel("NAVIGATING · ${n.appName.uppercase()}")
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(52.dp).clip(CircleShape).background(Accent.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                    val arrow = n.arrow
                    if (arrow != null) androidx.compose.foundation.Image(arrow, contentDescription = null, modifier = Modifier.size(34.dp))
                    else Icon(androidx.compose.material.icons.Icons.Filled.Navigation, contentDescription = null, tint = Accent, modifier = Modifier.size(30.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(n.distance, fontFamily = Orbitron, fontSize = 24.sp, maxLines = 1)
                    Text(n.instruction, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.weight(1f))
            Text(n.eta, style = MaterialTheme.typography.labelLarge, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        return
    }
    Panel(modifier, padding = 16.dp) {
        BoardLabel("NAVIGATE")
        Spacer(Modifier.weight(1f))
        val s = suggestion
        Text(s?.label?.replaceFirstChar { it.uppercase() } ?: "Where to?", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(if (s != null) "Usual at this time" else "Map, Home or a petrol pump", style = MaterialTheme.typography.labelLarge, color = Muted, maxLines = 1)
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(if (s != null) "Go" else "Map", primary = true, modifier = Modifier.weight(1f)) {
                if (s != null) navigateTo(context, "${s.lat},${s.lon}", s.label) else onOpenMap()
            }
            PillButton("Home", modifier = Modifier.weight(1f)) { navigateTo(context, settings.homeAddress, "Home") }
            PillButton("Petrol", modifier = Modifier.weight(1f)) { searchNearby(context, "petrol pump") }
        }
    }
}

@Composable
internal fun PhoneCard(modifier: Modifier, onOpen: () -> Unit) {
    val notifs by PhoneLink.notifications.collectAsState()
    val state by PhoneLink.state.collectAsState()
    Panel(modifier.pressable(onOpen), padding = 16.dp, spacing = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BoardLabel("PHONE", Modifier.weight(1f))
            if (notifs.isNotEmpty()) {
                Text(
                    "${notifs.size} new", style = MaterialTheme.typography.labelMedium, color = Accent,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Accent.copy(alpha = 0.16f)).padding(horizontal = 9.dp, vertical = 3.dp),
                )
            }
        }
        if (notifs.isEmpty()) {
            Spacer(Modifier.weight(1f))
            Text(if (state == LinkState.CONNECTED) "No new notifications" else "Connect your phone", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(
                if (state == LinkState.CONNECTED) "Messages appear here and can be read aloud" else "Install Baleno Phone Link on your phone",
                style = MaterialTheme.typography.labelLarge, color = Muted, maxLines = 2,
            )
            Spacer(Modifier.weight(1f))
        } else {
            notifs.take(2).forEach { n ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppBadge(n.app, n.icon, 36)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${n.title} · ${n.app}", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(n.text, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** Rounded pill button used across v2. */
@Composable
fun PillButton(text: String, primary: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    Box(
        modifier.height(46.dp).clip(RoundedCornerShape(14.dp))
            .background(if (primary) Accent else p.chip)
            .pressable(onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (primary) OnAccent else p.text, maxLines = 1)
    }
}

/** App icon from the phone, or a coloured letter badge. */
@Composable
fun AppBadge(app: String, icon: androidx.compose.ui.graphics.ImageBitmap?, size: Int) {
    val color = when {
        app.contains("whatsapp", true) -> Color(0xFF1F7A4D)
        app.contains("message", true) || app.contains("sms", true) -> Color(0xFF2B4C8C)
        app.contains("phone", true) || app.contains("call", true) -> Color(0xFFB23A30)
        app.contains("mail", true) -> Color(0xFF8C3B2B)
        else -> Color(0xFF3A4150)
    }
    Box(Modifier.size(size.dp).clip(RoundedCornerShape((size / 3).dp)).background(color), contentAlignment = Alignment.Center) {
        if (icon != null) {
            androidx.compose.foundation.Image(icon, contentDescription = null, modifier = Modifier.size((size * 0.62f).dp))
        } else {
            Text(app.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.SemiBold)
        }
    }
}
