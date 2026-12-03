package com.baleno.companion.ui

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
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
        // Steering-wheel voice button (VOICE_COMMAND) opens the assistant.
        if (isVoiceIntent(intent)) Voice.start()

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
        if (isVoiceIntent(intent)) { Voice.start(); return }
        if (intent.hasCategory(android.content.Intent.CATEGORY_HOME) || intent.action == android.content.Intent.ACTION_MAIN) {
            HomeNav.requests.value++
        }
    }

    override fun onResume() {
        super.onResume()
        // Starting from the foreground is the most reliable path on every Android version.
        startTrackingIfAllowed()
    }

    private fun isVoiceIntent(i: android.content.Intent?) =
        i?.action == android.content.Intent.ACTION_VOICE_COMMAND || i?.action == "android.intent.action.SEARCH_LONG_PRESS"

    private fun startTrackingIfAllowed() {
        if (BalenoApp.repo.prefs.current.autoStart) TrackingService.start(this)
    }
}

/** Lets Settings replay the welcome animation; also remembers it already ran this boot. */
object Welcome {
    var shownThisProcess = false
    val replay = MutableStateFlow(0)
}

/** The "Who's driving?" picker shows once per app start. */
object ProfilePickerShown { var done = false }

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
    val afterSunset = remember(now, gps.lat != null) { !com.baleno.companion.util.DayNight.isDay(now) }
    // Smart red mode also goes dark for headlights and tunnels (only when the theme follows the time of day).
    val smartDark by rememberSmartDark(settings.redMode == "smart" && settings.themeMode == "auto")
    val dark = when (settings.themeMode) {
        "day" -> false
        "night" -> true
        else -> afterSunset || smartDark
    }
    // Night comfort: dim the screen after dark (only this app's window; the head unit's own setting is untouched).
    val activity = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
    LaunchedEffect(dark, settings.autoDim) {
        activity?.window?.let { w ->
            w.attributes = w.attributes.apply {
                screenBrightness = if (dark && settings.autoDim) 0.35f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
        }
    }
    // Red night mode: "night"/"smart" whenever it's dark; "highway" above 70 km/h after dark, off below 50.
    val live by Live.status.collectAsState()
    var red by remember { mutableStateOf(false) }
    LaunchedEffect(live.speedKmh > 70, live.speedKmh < 50, dark, settings.redMode) {
        red = when {
            !dark || settings.redMode == "off" -> false
            settings.redMode == "night" || settings.redMode == "smart" -> true
            live.gpsFix && live.speedKmh > 70 -> true
            live.speedKmh < 50 -> false
            else -> red
        }
    }
    // Fit the design (made for 1024×600) to the exact screen: any 9-inch or 10-inch head unit, at
    // any pixel density, gets a full-screen layout with everything in proportion.
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        val base = androidx.compose.ui.platform.LocalDensity.current
        val fit = kotlin.math.min(maxWidth.value / 1024f, maxHeight.value / 600f).coerceIn(0.6f, 2.5f)
        val factor = fit * (if (settings.uiScale == "compact") 0.9f else 1f)
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(base.density * factor, base.fontScale),
        ) {
            BalenoTheme(dark = dark, red = red) { AppContent(settings) }
        }
    }
}

@Composable
private fun AppContent(settings: com.baleno.companion.data.Settings) {
    val live by Live.status.collectAsState()
    // Dock destinations are pages: swipe left/right between them (except on the Map, which pans).
    val dockTabs = remember { Tab.entries.filter { it.inDock } }
    val pager = rememberPagerState { dockTabs.size }
    val scope = rememberCoroutineScope()
    var showApps by rememberSaveable { mutableStateOf(false) }
    val tab = if (showApps) Tab.Apps else dockTabs[pager.currentPage]
    fun go(t: Tab) {
        if (t == Tab.Apps) { showApps = true; return }
        showApps = false
        val i = dockTabs.indexOf(t)
        if (i >= 0 && i != pager.currentPage) scope.launch { pager.animateScrollToPage(i) }
    }
    var showWelcome by remember {
        val show = !Welcome.shownThisProcess && settings.welcomeAnimation
        Welcome.shownThisProcess = true
        mutableStateOf(show)
    }
    val replay by Welcome.replay.collectAsState()
    LaunchedEffect(replay) { if (replay > 0) showWelcome = true }
    BackHandler(enabled = tab != Tab.Home) { go(Tab.Home) }
    val driving = rememberDrivingMode(live, enabled = true)   // the screen itself is chosen by drivingView (Off = keep Home)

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
    LaunchedEffect(homeRequests) { if (homeRequests > 0) go(Tab.Home) }

    // Screensaver: 2 minutes parked without a touch.
    var lastTouch by remember { mutableStateOf(System.currentTimeMillis()) }
    var showSaver by remember { mutableStateOf(false) }
    val stillParked = !driving && !(live.gpsFix && live.speedKmh > 3)
    LaunchedEffect(lastTouch, stillParked, settings.screensaver, showWelcome) {
        showSaver = false
        if (settings.screensaver && stillParked && !showWelcome) { kotlinx.coroutines.delay(120_000); showSaver = true }
    }

    // "Who's driving?" once per start, after the welcome, when there are 2+ profiles.
    var showPicker by remember { mutableStateOf(false) }
    LaunchedEffect(showWelcome) {
        if (!showWelcome && !ProfilePickerShown.done && settings.askDriver &&
            com.baleno.companion.util.Profiles.list(settings).size >= 2) {
            ProfilePickerShown.done = true
            showPicker = true
        }
    }

    // Theme by time and weather (sunset amber, rain blue, deep black after midnight).
    val weather by com.baleno.companion.util.Weather.now.collectAsState()
    val gpsNow by com.baleno.companion.tracking.Gps.health.collectAsState()
    val moodTick by rememberNow(60_000)
    val mood = remember(moodTick, weather?.code, gpsNow.lat != null, settings.moodTheme) {
        if (settings.moodTheme) com.baleno.companion.util.Mood.of(moodTick, weather?.code, gpsNow.lat, gpsNow.lon) else (null to 1f)
    }

    Box(
        Modifier.fillMaxSize().pointerInput(Unit) {
            // Any touch (without consuming it) counts as activity for the screensaver.
            awaitPointerEventScope {
                while (true) {
                    awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    val t = System.currentTimeMillis()
                    if (t - lastTouch > 2_000) lastTouch = t
                }
            }
        }
    ) {
        // Ambient light: red when speeding; amber after brisk driving; calm blue when cruising.
        var sporty by remember { mutableStateOf(false) }
        val sportyNow = kotlin.math.abs(live.accelMs2) > 1.6 || live.speedKmh > 95
        LaunchedEffect(sportyNow) {
            if (sportyNow) sporty = true else { kotlinx.coroutines.delay(8_000); sporty = false }
        }
        val target = when {
            live.overspeed -> Bad
            com.baleno.companion.ui.theme.Look.red -> Color(0xFF6E1A13)   // red night mode: dim red glow, never blue
            settings.ambientMode != "drive" -> Accent
            sporty -> Color(0xFFFFA43A)
            live.gpsFix && live.speedKmh > 15 -> Color(0xFF3B82F6)
            else -> mood.first ?: Accent
        }
        val ambient by animateColorAsState(target, tween(2500), label = "ambient")
        val glow by androidx.compose.animation.core.animateFloatAsState(mood.second, tween(3000), label = "glow")
        val musicActive = settings.ambientMode == "music" && rememberMusicActive()
        AmbientBackground(ambient, pulse = musicActive, intensity = glow)

        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                HorizontalPager(
                    state = pager,
                    modifier = Modifier.fillMaxSize(),
                    userScrollEnabled = !showApps && dockTabs[pager.currentPage] != Tab.Map,
                    key = { dockTabs[it].name },
                ) { page ->
                    // Neighbouring pages fade and shrink slightly while you swipe.
                    val offset = ((pager.currentPage - page) + pager.currentPageOffsetFraction).let { kotlin.math.abs(it) }.coerceIn(0f, 1f)
                    val gestureContext = androidx.compose.ui.platform.LocalContext.current
                    Box(
                        Modifier.fillMaxSize()
                            .then(
                                // Multi-finger shortcuts on every screen except the map (two fingers zoom there).
                                if (dockTabs[page] == Tab.Map) Modifier else Modifier.multiFingerGestures(
                                    onUp = { GestureActions.volumeUp(gestureContext) },
                                    onDown = { GestureActions.toggleMute(gestureContext) },
                                    onLeft = { next(gestureContext); android.widget.Toast.makeText(gestureContext, "Next song", android.widget.Toast.LENGTH_SHORT).show() },
                                    onRight = { previous(gestureContext); android.widget.Toast.makeText(gestureContext, "Previous song", android.widget.Toast.LENGTH_SHORT).show() },
                                    onTwoFingerTap = { playPause(gestureContext) },
                                    onThreeFingerTap = { Voice.start() },
                                )
                            )
                            .graphicsLayer {
                                alpha = 1f - 0.45f * offset
                                val s = 1f - 0.05f * offset
                                scaleX = s; scaleY = s
                            }
                            .padding(start = 18.dp, end = 18.dp, top = 16.dp),
                    ) {
                        when (dockTabs[page]) {
                            Tab.Home -> if (driving && settings.drivingView != "off") {
                                if (settings.drivingView == "buttons") DrivingHome() else CockpitHome()
                            } else {
                                HomeV2(onOpen = { go(it) })
                            }
                            Tab.Map -> MapScreen()
                            Tab.Media -> MusicScreen()
                            Tab.Phone -> PhoneScreen()
                            Tab.Car -> CarHub()
                            Tab.Settings -> SettingsScreen()
                            Tab.Apps -> AppsScreen()
                        }
                    }
                }
                val appsShown by androidx.compose.animation.core.animateFloatAsState(if (showApps) 1f else 0f, tween(260), label = "apps")
                if (appsShown > 0.01f) {
                    Box(
                        Modifier.fillMaxSize()
                            .graphicsLayer { alpha = appsShown; val s = 0.96f + 0.04f * appsShown; scaleX = s; scaleY = s }
                            .background(LocalPalette.current.bg)
                            .padding(start = 18.dp, end = 18.dp, top = 16.dp),
                    ) { AppsScreen() }
                }
            }
            Dock(tab) { go(it) }
        }

        // Phone notifications slide in from the top on every screen.
        NotificationToast(Modifier.align(Alignment.TopCenter).padding(top = 12.dp), driving = driving) { go(Tab.Phone) }
        // Night ride (screen almost off) sits under alerts, calls and notifications so those still show.
        NightRideOverlay()
        val nightOn by NightRide.on.collectAsState()

        // Clock on every screen (Home already shows the time in its header).
        if (tab != Tab.Home && !nightOn) {
            val clockNow by rememberNow(15_000)
            androidx.compose.material3.Text(
                com.baleno.companion.util.Fmt.clock(clockNow),
                fontFamily = com.baleno.companion.ui.theme.Orbitron,
                fontSize = androidx.compose.ui.unit.TextUnit(18f, androidx.compose.ui.unit.TextUnitType.Sp),
                color = LocalPalette.current.text,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 14.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (LocalPalette.current.dark) Color(0xCC101419) else Color(0xCCFFFFFF))
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
        // Head-up speed strip on every screen except Home while driving.
        if (live.gpsFix && live.speedKmh > 5 && tab != Tab.Home && !nightOn) {
            HudStrip(Modifier.align(Alignment.TopStart).padding(start = 14.dp, top = 8.dp))
        }
        // Drive-start cards above the dock, stacked so they never cover each other:
        // message summary, smart music suggestion, low fuel range warning.
        Column(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            SummaryCard(Modifier)
            MusicSuggestionCard(Modifier)
            FuelRangeAlert(Modifier) { go(Tab.Car) }
        }
        // Incoming calls from the phone: Answer / Decline (the notification toast steps aside below it).
        CallCard(Modifier.align(Alignment.TopCenter).padding(top = 12.dp))

        if (showGoodbye && !showWelcome) GoodbyeOverlay { dismissedTrip = live.tripId; showGoodbye = false }

        VoiceOverlay(onOpenTab = { go(it) })

        SmartMusicWatcher()
        AutoMusicWatcher()
        MonthlyReportOverlay()

        if (showPicker && !showWelcome) ProfilePicker { showPicker = false }

        if (showSaver && !showWelcome) Screensaver { showSaver = false; lastTouch = System.currentTimeMillis() }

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
        // Dashboard footer (Home only), on either side of the dock.
        if (current == Tab.Home) {
            androidx.compose.material3.Text(
                "Built & Designed by Kaiwalya",
                style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                color = p.muted.copy(alpha = 0.8f),
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 22.dp),
            )
            androidx.compose.material3.Text(
                "v" + com.baleno.companion.BuildConfig.VERSION_NAME,
                style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                color = p.muted.copy(alpha = 0.8f),
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 22.dp),
            )
        }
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
                    Modifier.width(width).height(52.dp).clip(RoundedCornerShape(17.dp)).background(bg)
                        .then(
                            // Hold Home for the voice assistant.
                            if (t == Tab.Home) Modifier.pointerInput(Unit) {
                                detectTapGestures(onTap = { onSelect(Tab.Home) }, onLongPress = { Voice.start() })
                            } else Modifier.pressable { onSelect(t) }
                        ),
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
