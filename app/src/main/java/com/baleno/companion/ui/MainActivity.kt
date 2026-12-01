package com.baleno.companion.ui

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.baleno.companion.BalenoApp
import com.baleno.companion.phone.PhoneLink
import com.baleno.companion.tracking.Live
import com.baleno.companion.tracking.TrackingService
import com.baleno.companion.ui.theme.Accent
import com.baleno.companion.ui.theme.BalenoTheme
import com.baleno.companion.ui.theme.Bad
import com.baleno.companion.ui.theme.LocalPalette
import com.baleno.companion.util.Perms
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { startTrackingIfAllowed() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent { AppRoot() }

        val needed = buildList {
            if (!Perms.hasLocation(this@MainActivity)) {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
            }
            if (Build.VERSION.SDK_INT >= 33 && !Perms.hasNotifications(this@MainActivity)) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
            // Android 12+: Bluetooth permissions for Phone Link (head units on Android 10 need none).
            if (Build.VERSION.SDK_INT >= 31) {
                add(Manifest.permission.BLUETOOTH_CONNECT)
                add(Manifest.permission.BLUETOOTH_ADVERTISE)
            }
        }
        if (needed.isNotEmpty()) permissionLauncher.launch(needed.toTypedArray())
    }

    /** Home key while this app is the home screen (singleTask): jump back to the Home dashboard. */
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.hasCategory(android.content.Intent.CATEGORY_HOME) || intent.action == android.content.Intent.ACTION_MAIN) {
            HomeNav.requests.value++
        }
    }

    override fun onResume() {
        super.onResume()
        // Starting from the foreground is the most reliable path on every Android version.
        startTrackingIfAllowed()
    }

    private fun startTrackingIfAllowed() {
        if (BalenoApp.repo.prefs.current.autoStart) TrackingService.start(this)
    }
}

/** Lets Settings replay the welcome animation; also remembers it already ran this boot. */
object Welcome {
    var shownThisProcess = false
    val replay = MutableStateFlow(0)
}

/** Each Home-key press bumps this; the UI switches to the Home tab. */
object HomeNav {
    val requests = MutableStateFlow(0)
}

/** v2: six destinations in a floating dock (Apps opens from Home's header). */
enum class Tab(val label: String, val icon: ImageVector, val inDock: Boolean = true) {
    Home("Home", Icons.Filled.Home),
    Map("Map", Icons.Filled.Map),
    Media("Media", Icons.Filled.MusicNote),
    Phone("Phone", Icons.Filled.Smartphone),
    Car("Car", Icons.Filled.DirectionsCar),
    Settings("Settings", Icons.Filled.Settings),
    Apps("Apps", Icons.Filled.Home, inDock = false),
}

@Composable
fun AppRoot() {
    val settings by BalenoApp.repo.settings.collectAsState()
    val now by rememberNow(30_000)
    val gps by com.baleno.companion.tracking.Gps.health.collectAsState()
    // Re-evaluated every 30 s and when the location becomes known (for real sunrise/sunset).
    val dark = when (settings.themeMode) {
        "day" -> false
        "night" -> true
        else -> remember(now, gps.lat != null) { !com.baleno.companion.util.DayNight.isDay(now) }
    }
    BalenoTheme(dark = dark) { AppContent(settings) }
}

@Composable
private fun AppContent(settings: com.baleno.companion.data.Settings) {
    val live by Live.status.collectAsState()
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    var showWelcome by remember {
        val show = !Welcome.shownThisProcess && settings.welcomeAnimation
        Welcome.shownThisProcess = true
        mutableStateOf(show)
    }
    val replay by Welcome.replay.collectAsState()
    LaunchedEffect(replay) { if (replay > 0) showWelcome = true }
    BackHandler(enabled = tab != Tab.Home) { tab = Tab.Home }
    val driving = rememberDrivingMode(live, settings.drivingMode)

    // Goodbye card: a minute parked at the end of a real drive (> 1 km); hides when you move off.
    var showGoodbye by remember { mutableStateOf(false) }
    var dismissedTrip by remember { mutableStateOf<Long?>(null) }
    val parked = live.tripId != null && live.gpsFix && live.speedKmh < 2 && live.tripDistanceM > 1_000 &&
        settings.goodbyeCard && dismissedTrip != live.tripId
    LaunchedEffect(parked) {
        showGoodbye = false
        if (parked) { kotlinx.coroutines.delay(60_000); showGoodbye = true }
    }
    val homeRequests by HomeNav.requests.collectAsState()
    LaunchedEffect(homeRequests) { if (homeRequests > 0) tab = Tab.Home }

    Box(Modifier.fillMaxSize()) {
        // Ambient light: red when speeding; amber after brisk driving; calm blue when cruising.
        var sporty by remember { mutableStateOf(false) }
        val sportyNow = kotlin.math.abs(live.accelMs2) > 1.6 || live.speedKmh > 95
        LaunchedEffect(sportyNow) {
            if (sportyNow) sporty = true else { kotlinx.coroutines.delay(8_000); sporty = false }
        }
        val target = when {
            live.overspeed -> Bad
            settings.ambientMode != "drive" -> Accent
            sporty -> Color(0xFFFFA43A)
            live.gpsFix && live.speedKmh > 15 -> Color(0xFF3B82F6)
            else -> Accent
        }
        val ambient by animateColorAsState(target, tween(1200), label = "ambient")
        val musicActive = settings.ambientMode == "music" && rememberMusicActive()
        AmbientBackground(ambient, pulse = musicActive)

        Column(Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = tab,
                transitionSpec = {
                    (fadeIn(tween(280)) + scaleIn(tween(320), initialScale = 0.985f)) togetherWith fadeOut(tween(150))
                },
                label = "tab",
                modifier = Modifier.weight(1f).fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 16.dp),
            ) { t ->
                when (t) {
                    Tab.Home -> if (driving) {
                        if (settings.drivingView == "buttons") DrivingHome() else CockpitHome()
                    } else {
                        HomeV2(onOpen = { tab = it })
                    }
                    Tab.Map -> MapScreen()
                    Tab.Media -> MusicScreen()
                    Tab.Phone -> PhoneScreen()
                    Tab.Car -> CarHub()
                    Tab.Settings -> SettingsScreen()
                    Tab.Apps -> AppsScreen()
                }
            }
            Dock(tab) { tab = it }
        }

        // Phone notifications slide in from the top on every screen.
        NotificationToast(Modifier.align(Alignment.TopCenter).padding(top = 12.dp), driving = driving) { tab = Tab.Phone }

        if (showGoodbye && !showWelcome) GoodbyeOverlay { dismissedTrip = live.tripId; showGoodbye = false }

        if (showWelcome) {
            WelcomeOverlay(Color(settings.carColor), greeting(System.currentTimeMillis(), settings.driverName)) {
                showWelcome = false
            }
        }
    }
}

/** Floating glass dock with a springy highlight on the current destination. */
@Composable
private fun Dock(current: Tab, onSelect: (Tab) -> Unit) {
    val p = LocalPalette.current
    val unread = PhoneLink.notifications.collectAsState().value.size
    Box(Modifier.fillMaxWidth().height(78.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier.clip(RoundedCornerShape(24.dp))
                .background(if (p.dark) Color(0xE6141820) else Color(0xE6FFFFFF))
                .border(1.dp, p.borderTop, RoundedCornerShape(24.dp))
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Tab.entries.filter { it.inDock }.forEach { t ->
                val selected = t == current
                val bg by animateColorAsState(if (selected) Accent.copy(alpha = 0.18f) else Color.Transparent, tween(250), label = "dockBg")
                val tint by animateColorAsState(if (selected) Accent else p.muted, tween(250), label = "dockTint")
                val width by animateDpAsState(if (selected) 96.dp else 76.dp, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow), label = "dockW")
                Box(
                    Modifier.width(width).height(52.dp).clip(RoundedCornerShape(17.dp)).background(bg).pressable { onSelect(t) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(t.icon, contentDescription = t.label, tint = tint, modifier = Modifier.size(26.dp))
                    if (t == Tab.Phone && unread > 0) {
                        Box(Modifier.align(Alignment.TopEnd).padding(top = 9.dp, end = 18.dp).size(9.dp).clip(CircleShape).background(Accent))
                    }
                }
            }
        }
    }
}
