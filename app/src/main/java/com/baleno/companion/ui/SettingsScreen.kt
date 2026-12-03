package com.baleno.companion.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.baleno.companion.BalenoApp
import com.baleno.companion.BuildConfig
import com.baleno.companion.util.WelcomeAudio
import com.baleno.companion.data.Repository
import com.baleno.companion.media.NowPlaying
import com.baleno.companion.tracking.Live
import com.baleno.companion.tracking.TrackingService
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.ui.unit.sp
import com.baleno.companion.ui.theme.Accent
import com.baleno.companion.ui.theme.AccentBrush
import com.baleno.companion.ui.theme.DashFonts
import com.baleno.companion.ui.theme.LocalPalette
import com.baleno.companion.ui.theme.OnAccent
import com.baleno.companion.ui.theme.Themes
import com.baleno.companion.ui.theme.Good
import com.baleno.companion.ui.theme.Muted
import com.baleno.companion.ui.theme.Warn
import com.baleno.companion.util.CarPhoto
import com.baleno.companion.util.Fmt
import com.baleno.companion.util.Perms
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = BalenoApp.repo
    val s by repo.settings.collectAsState()
    val live by Live.status.collectAsState()

    var speedLimit by remember { mutableStateOf(s.speedLimitKmh.toString()) }
    var breakMin by remember { mutableStateOf(s.breakReminderMin.toString()) }
    var fuelPrice by remember { mutableStateOf(Fmt.num(s.fuelPricePerL, 2)) }
    var kmpl by remember { mutableStateOf(Fmt.num(s.defaultKmpl, 1)) }
    var name by remember { mutableStateOf(s.driverName) }
    var homeAddr by remember { mutableStateOf(s.homeAddress) }
    var workAddr by remember { mutableStateOf(s.workAddress) }
    var showMapGuide by remember { mutableStateOf(false) }
    val initialOdo = remember { Fmt.num(Repository.odometerKm(s), 0) }
    var odo by remember { mutableStateOf(initialOdo) }

    val hasLocation = rememberLocationPermission()
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) { NowPlaying.start(context) }
    val hasBackground = remember(hasLocation) { Perms.hasBackgroundLocation(context) }

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            if (CarPhoto.save(context, uri)) {
                repo.prefs.update { it.copy(useCarPhoto = true) }
                Toast.makeText(context, "Photo set", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Couldn't read that image", Toast.LENGTH_LONG).show()
            }
        }
    }

    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(
            Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            AccessPanel(Modifier.fillMaxWidth())
            Panel(Modifier.fillMaxWidth(), spacing = 10.dp) {
                SectionTitle("Appearance")
                Text("Colour theme", color = Muted, style = MaterialTheme.typography.labelLarge)
                ThemePicker(s.colorTheme) { id -> repo.prefs.update { it.copy(colorTheme = id) } }
                Text("Font style", color = Muted, style = MaterialTheme.typography.labelLarge)
                FontPicker(s.fontStyle) { id -> repo.prefs.update { it.copy(fontStyle = id) } }
                Text("Screen size", color = Muted, style = MaterialTheme.typography.labelLarge)
                ChoiceGrid(listOf("auto" to "Fit screen (9-inch)", "compact" to "Compact"), s.uiScale, columns = 2) { v ->
                    repo.prefs.update { it.copy(uiScale = v) }
                }
                Text(
                    "Fit screen scales the whole design to your display (1024×600, 1280×720 or others). Compact shows everything 10% smaller.",
                    style = MaterialTheme.typography.labelMedium, color = Muted,
                )
                SwitchRow("Night vision (high contrast after dark)", s.nightVision) { v -> repo.prefs.update { it.copy(nightVision = v) } }
                Text("Ambient lighting", color = Muted, style = MaterialTheme.typography.labelLarge)
                ChoiceGrid(
                    listOf("drive" to "Driving style", "music" to "Music pulse", "theme" to "Theme only"),
                    s.ambientMode, columns = 3,
                ) { v -> repo.prefs.update { it.copy(ambientMode = v) } }
                Text(
                    when (s.ambientMode) {
                        "drive" -> "Calm blue when cruising, amber when driving sportily, red when speeding."
                        "music" -> "The glow breathes gently while music plays (red when speeding)."
                        else -> "Glow in your theme colour (red when speeding)."
                    },
                    style = MaterialTheme.typography.labelMedium, color = Muted,
                )
                Text("Theme", color = Muted, style = MaterialTheme.typography.labelLarge)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("auto" to "Auto (sunrise/sunset)", "day" to "Day", "night" to "Night").forEach { (mode, label) ->
                        val selected = s.themeMode == mode
                        Box(
                            Modifier
                                .weight(if (mode == "auto") 1.8f else 1f)
                                .pressable { repo.prefs.update { it.copy(themeMode = mode) } }
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                                .then(
                                    if (selected) Modifier.background(com.baleno.companion.ui.theme.AccentBrush)
                                    else Modifier.background(com.baleno.companion.ui.theme.LocalPalette.current.chip)
                                )
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(label, style = MaterialTheme.typography.labelLarge, color = if (selected) OnAccent else com.baleno.companion.ui.theme.LocalPalette.current.text)
                        }
                    }
                }
                CarIllustration(Color(s.carColor), Modifier.fillMaxWidth().height(110.dp), headlights = { 1f })
                Text(BalenoColors.firstOrNull { it.second == s.carColor }?.first ?: "Custom", color = Muted)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    BalenoColors.forEach { (_, argb) ->
                        val selected = s.carColor == argb
                        Box(
                            Modifier
                                .size(40.dp)
                                .pressable { repo.prefs.update { it.copy(carColor = argb) } }
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(if (selected) 3.dp else 1.dp, if (selected) Accent else com.baleno.companion.ui.theme.LocalPalette.current.tickMinor, CircleShape)
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { pickPhoto.launch("image/*") }) { Text("Use my car photo") }
                    if (s.useCarPhoto) {
                        OutlinedButton(onClick = { repo.prefs.update { it.copy(useCarPhoto = false) } }) { Text("Use drawing") }
                    }
                }
                OutlinedTextField(
                    name, { name = it },
                    label = { Text("Your name (for the greeting)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                SwitchRow("Welcome animation on start", s.welcomeAnimation) { v -> repo.prefs.update { it.copy(welcomeAnimation = v) } }
                SwitchRow("Welcome chime on ignition", s.welcomeSound) { v -> repo.prefs.update { it.copy(welcomeSound = v) } }
                SwitchRow("Spoken greeting on ignition", s.welcomeVoice) { v -> repo.prefs.update { it.copy(welcomeVoice = v) } }
                SwitchRow("Welcome when driving off after 30+ min parked", s.welcomeOnDrive) { v -> repo.prefs.update { it.copy(welcomeOnDrive = v) } }
                Text(
                    "For head units that stay on when the ignition is off (no sleep). The welcome plays as you start the first drive after a long stop.",
                    style = MaterialTheme.typography.labelMedium, color = Muted,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { Welcome.replay.value++ }) { Text("Play animation") }
                    OutlinedButton(onClick = { WelcomeAudio.play(context, test = true) }) { Text("Test sound") }
                }
            }

            Panel(Modifier.fillMaxWidth(), spacing = 10.dp) {
                SectionTitle("Drivers & voice")
                val profiles = com.baleno.companion.util.Profiles.list(s)
                Text("Driver profiles", color = Muted, style = MaterialTheme.typography.labelLarge)
                if (profiles.isEmpty()) {
                    Text("Add a profile to save this setup (home and work, music app, volume, theme) under a name.", style = MaterialTheme.typography.labelMedium, color = Muted)
                }
                profiles.forEach { pr ->
                    val active = pr.name == s.activeProfile
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(pr.name + if (active) "  ·  driving now" else "", modifier = Modifier.weight(1f), color = if (active) Accent else LocalPalette.current.text)
                        if (!active) OutlinedButton(onClick = { com.baleno.companion.util.Profiles.switchTo(context, repo.prefs, pr.name) }) { Text("Switch") }
                        androidx.compose.foundation.layout.Spacer(Modifier.size(6.dp))
                        OutlinedButton(onClick = { com.baleno.companion.util.Profiles.remove(repo.prefs, pr.name) }) { Text("Remove") }
                    }
                }
                var newDriver by remember { mutableStateOf("") }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(newDriver, { newDriver = it.take(24) }, label = { Text("New driver name") }, singleLine = true, modifier = Modifier.weight(1f))
                    androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
                    Button(onClick = {
                        com.baleno.companion.util.Profiles.add(context, repo.prefs, newDriver)
                        newDriver = ""
                    }, enabled = newDriver.isNotBlank()) { Text("Add") }
                }
                SwitchRow("Ask \"Who's driving?\" on start", s.askDriver) { v -> repo.prefs.update { it.copy(askDriver = v) } }

                Text("Voice assistant", color = Muted, style = MaterialTheme.typography.labelLarge)
                Text(
                    "Hold Home in the dock (or tap the mic on Home) and say \"navigate home\", \"play Arijit Singh\", \"read my messages\" or \"call Mom\". " +
                        "Needs the Google app (speech recognition) on the head unit. Calling by name uses Phone Link's contacts.",
                    style = MaterialTheme.typography.labelMedium, color = Muted,
                )
                val askCall = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { Voice.start() }) { Text("Try voice") }
                    OutlinedButton(onClick = { askCall.launch(android.Manifest.permission.CALL_PHONE) }) { Text("Allow calling by voice") }
                }

                Text("Ambience", color = Muted, style = MaterialTheme.typography.labelLarge)
                SwitchRow("Theme follows time & weather", s.moodTheme) { v -> repo.prefs.update { it.copy(moodTheme = v) } }
                SwitchRow("Screensaver after 2 min parked", s.screensaver) { v -> repo.prefs.update { it.copy(screensaver = v) } }
                SwitchRow("Message summary when a drive starts", s.driveSummary) { v -> repo.prefs.update { it.copy(driveSummary = v) } }
            }

            Panel(Modifier.fillMaxWidth(), spacing = 10.dp) {
                SectionTitle("Home widgets")
                Text("Widgets in view", color = Muted, style = MaterialTheme.typography.labelLarge)
                ChoiceGrid(listOf("2" to "2 large", "3" to "3 compact"), s.widgetsInView.toString(), columns = 2) { v ->
                    repo.prefs.update { it.copy(widgetsInView = v.toInt()) }
                }
                Text("Order and visibility", color = Muted, style = MaterialTheme.typography.labelLarge)
                val order = widgetLayout(s.widgetOrder, "")
                val hidden = s.widgetsHidden.split(',').filter { it.isNotBlank() }.toSet()
                order.forEachIndexed { i, id ->
                    val name = HomeWidgets.firstOrNull { it.first == id }?.second ?: id
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(name, modifier = Modifier.weight(1f), color = if (id in hidden) Muted else LocalPalette.current.text)
                        androidx.compose.material3.IconButton(onClick = {
                            if (i > 0) {
                                val l = order.toMutableList(); l.add(i - 1, l.removeAt(i))
                                repo.prefs.update { it.copy(widgetOrder = l.joinToString(",")) }
                            }
                        }, enabled = i > 0) { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.KeyboardArrowUp, contentDescription = "Move up") }
                        androidx.compose.material3.IconButton(onClick = {
                            if (i < order.lastIndex) {
                                val l = order.toMutableList(); l.add(i + 1, l.removeAt(i))
                                repo.prefs.update { it.copy(widgetOrder = l.joinToString(",")) }
                            }
                        }, enabled = i < order.lastIndex) { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.KeyboardArrowDown, contentDescription = "Move down") }
                        Switch(checked = id !in hidden, onCheckedChange = { on ->
                            val next = if (on) hidden - id else hidden + id
                            repo.prefs.update { it.copy(widgetsHidden = next.joinToString(",")) }
                        })
                    }
                }
            }

            Panel(Modifier.fillMaxWidth(), spacing = 10.dp) {
                SectionTitle("Driving comfort")
                SwitchRow("Road speed limits (OpenStreetMap)", s.roadLimits) { v -> repo.prefs.update { it.copy(roadLimits = v) } }
                Text("Shows the road's limit as a sign and beeps against it; your own limit is used where the road's isn't mapped.", style = MaterialTheme.typography.labelMedium, color = Muted)
                SwitchRow("Dim the screen after dark", s.autoDim) { v -> repo.prefs.update { it.copy(autoDim = v) } }
                SwitchRow("Red night mode on highways (70+ km/h)", s.redNight) { v -> repo.prefs.update { it.copy(redNight = v) } }
                SwitchRow("Lyrics on the Media tab", s.lyrics) { v -> repo.prefs.update { it.copy(lyrics = v) } }
                SwitchRow("Music suggestion when a drive starts", s.smartMusic) { v -> repo.prefs.update { it.copy(smartMusic = v) } }
                SwitchRow("Auto-start music above 20 km/h", s.autoMusic) { v -> repo.prefs.update { it.copy(autoMusic = v) } }
                if (s.autoMusic) {
                    Text("Start volume: ${(s.autoMusicVolume * 100).toInt()}% · plays your default music app (YouTube Music unless you pick another on the Media tab)", style = MaterialTheme.typography.labelMedium, color = Muted)
                    androidx.compose.material3.Slider(
                        value = s.autoMusicVolume.toFloat(), valueRange = 0.1f..0.7f,
                        onValueChange = { v -> repo.prefs.update { it.copy(autoMusicVolume = v.toDouble()) } },
                    )
                }
                Text("Gestures", color = Muted, style = MaterialTheme.typography.labelLarge)
                Text(
                    "Two fingers: swipe up = louder · down = mute · left = next song · right = previous · tap = play/pause\n" +
                        "Three-finger tap = voice assistant · hold Home in the dock = voice · long-press the speedometer = navigate home\n" +
                        "Steering voice button: choose Baleno Companion when asked, if your head unit sends it to apps",
                    style = MaterialTheme.typography.labelMedium, color = Muted,
                )
                var tank by remember { mutableStateOf(Fmt.num(s.tankLitres, 0)) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NumberField(tank, { tank = it }, "Fuel tank size (litres)", Modifier.weight(1f))
                    androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
                    OutlinedButton(onClick = {
                        tank.toDoubleOrNull()?.takeIf { it in 10.0..120.0 }?.let { v -> repo.prefs.update { it.copy(tankLitres = v) } }
                        Toast.makeText(context, "Saved", Toast.LENGTH_SHORT).show()
                    }) { Text("Save") }
                }
            }

            Panel(Modifier.fillMaxWidth(), spacing = 10.dp) {
                SectionTitle("Phone Link")
                val linkState by com.baleno.companion.phone.PhoneLink.state.collectAsState()
                val ancsState by com.baleno.companion.phone.Ancs.state.collectAsState()
                SwitchRow("Android phone (Baleno Phone Link app)", s.phoneLink) { v ->
                    repo.prefs.update { it.copy(phoneLink = v) }
                    if (v) com.baleno.companion.phone.PhoneLink.start(context) else com.baleno.companion.phone.PhoneLink.stop()
                }
                Text(linkState.label, style = MaterialTheme.typography.labelMedium, color = Muted)
                SwitchRow("iPhone (Bluetooth LE notifications)", s.iphoneLink) { v ->
                    repo.prefs.update { it.copy(iphoneLink = v) }
                    if (v) com.baleno.companion.phone.Ancs.start(context) else com.baleno.companion.phone.Ancs.stop()
                }
                Text(ancsState.label, style = MaterialTheme.typography.labelMedium, color = Muted)
                var reply by remember { mutableStateOf(s.quickReply) }
                OutlinedTextField(
                    reply, { reply = it.take(120) },
                    label = { Text("Quick reply") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(onClick = {
                    repo.prefs.update { it.copy(quickReply = reply.trim().ifBlank { it.quickReply }) }
                    Toast.makeText(context, "Quick reply saved", Toast.LENGTH_SHORT).show()
                }) { Text("Save quick reply") }
            }

            Panel(Modifier.fillMaxWidth(), spacing = 10.dp) {
                SectionTitle("Health")
                val tick by rememberNow(3_000)
                val gpsH by com.baleno.companion.tracking.Gps.health.collectAsState()
                val linkS by com.baleno.companion.phone.PhoneLink.state.collectAsState()
                HealthRow("Trip logging", if (live.tracking) "Running" else "Stopped", live.tracking)
                HealthRow("GPS", if (live.gpsFix) "Locked · ${gpsH.satellitesUsed} satellites" else "No fix yet", live.gpsFix)
                HealthRow("Phone Link", linkS.label, linkS == com.baleno.companion.phone.LinkState.CONNECTED)
                HealthRow("App version", BuildConfig.VERSION_NAME + if (BuildConfig.MEDIA_ACCESS) " · Full" else " · Standard", true)
                val crashText = remember(tick) { com.baleno.companion.util.CrashGuard.summary(context) }
                HealthRow("Crashes", crashText, crashText.startsWith("No"))
                var showLog by remember { mutableStateOf(false) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { showLog = !showLog }) { Text(if (showLog) "Hide crash log" else "Show crash log") }
                    OutlinedButton(onClick = { com.baleno.companion.util.CrashGuard.clear(context) }) { Text("Clear") }
                }
                if (showLog) {
                    Text(
                        remember(tick) { com.baleno.companion.util.CrashGuard.log(context) },
                        style = MaterialTheme.typography.labelMedium, color = Muted, maxLines = 30,
                    )
                }
                Text(
                    "If the app ever crashes it restarts itself within seconds, and a watchdog restarts trip logging every 15 minutes if Android stopped it.",
                    style = MaterialTheme.typography.labelMedium, color = Muted,
                )
            }

            Panel(Modifier.fillMaxWidth(), spacing = 10.dp) {
                SectionTitle("Quick settings")
                QuickSettingsBoard(Modifier.fillMaxWidth())
            }

            Panel(Modifier.fillMaxWidth(), spacing = 10.dp) {
                SectionTitle("Driving assist")
                Text("While driving show", color = Muted, style = MaterialTheme.typography.labelLarge)
                ChoiceGrid(
                    listOf("cockpit" to "Virtual cockpit", "buttons" to "Big buttons", "off" to "Off"),
                    s.drivingView, columns = 3,
                ) { v -> repo.prefs.update { it.copy(drivingView = v) } }
                Text(
                    when (s.drivingView) {
                        "off" -> "Off: the normal Home dashboard stays on screen while you drive."
                        "buttons" -> "Big buttons: a simplified screen above 20 km/h."
                        else -> "Virtual cockpit: map, big speed dial, music and next turn above 20 km/h."
                    },
                    style = MaterialTheme.typography.labelMedium, color = Muted,
                )
                SwitchRow("Eco trainer tips", s.ecoTips) { v -> repo.prefs.update { it.copy(ecoTips = v) } }
                SwitchRow("Arrival assist (suggest usual destinations)", s.arrivalAssist) { v -> repo.prefs.update { it.copy(arrivalAssist = v) } }
                SwitchRow("Goodbye card with trip summary", s.goodbyeCard) { v -> repo.prefs.update { it.copy(goodbyeCard = v) } }
                Text("Sound profile", color = Muted, style = MaterialTheme.typography.labelLarge)
                ChoiceGrid(com.baleno.companion.util.SoundProfile.profiles, s.soundProfile, columns = 3) { v ->
                    repo.prefs.update { it.copy(soundProfile = v) }
                }
                val tickEq by rememberNow(2_000)
                Text(
                    remember(tickEq, s.soundProfile) {
                        when (com.baleno.companion.util.SoundProfile.supported) {
                            false -> "This head unit blocks app equalizers. Use its own EQ / DSP app instead."
                            true -> "Applied to all music through the system equalizer."
                            null -> "Pick a profile to apply it to all music."
                        }
                    },
                    style = MaterialTheme.typography.labelMedium, color = Muted,
                )
                Text("Speed-adaptive volume", color = Muted, style = MaterialTheme.typography.labelLarge)
                ChoiceGrid(
                    listOf("off" to "Off", "low" to "Low", "medium" to "Medium", "high" to "High"),
                    s.speedVolume, columns = 4,
                    // (the test below uses Medium when this is Off)
                ) { v -> repo.prefs.update { it.copy(speedVolume = v) } }
                Text(
                    "Music gets louder step by step as you speed up and drops back as you slow down. " +
                        "Change the volume yourself any time: that becomes your new base level.",
                    style = MaterialTheme.typography.labelMedium, color = Muted,
                )
                Text("How to make it louder", color = Muted, style = MaterialTheme.typography.labelLarge)
                ChoiceGrid(
                    listOf("auto" to "Auto", "system" to "Android volume", "boost" to "Digital boost"),
                    s.speedVolumeMethod, columns = 3,
                ) { v -> repo.prefs.update { it.copy(speedVolumeMethod = v) } }
                Text(
                    "Many head units keep Android's volume at maximum and set loudness in their own amplifier (the knob). " +
                        "Digital boost then adds up to +15 dB to the music instead. Auto picks the one that works. " +
                        "If neither works, look for \"Speed volume\" / \"Speed compensation\" in the head unit's own sound or car settings.",
                    style = MaterialTheme.typography.labelMedium, color = Muted,
                )
                // In-car test while parked: simulated 0 → 100 → 0 km/h drive.
                val testStatus by com.baleno.companion.tracking.SpeedVolume.testStatus.collectAsState()
                OutlinedButton(
                    onClick = {
                        com.baleno.companion.tracking.SpeedVolume.runTest(context.applicationContext, scope, s.speedVolume)
                    },
                    enabled = testStatus == null,
                ) { Text(if (testStatus == null) "Test speed volume (play music first)" else "Testing…") }
                testStatus?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = Accent) }
                SwitchRow("Speed camera & speed breaker alerts", s.roadAlerts) { v -> repo.prefs.update { it.copy(roadAlerts = v) } }
                SwitchRow("Tone on harsh braking / acceleration", s.harshAlerts) { v -> repo.prefs.update { it.copy(harshAlerts = v) } }
                SwitchRow("Driving mode (big buttons above 20 km/h)", s.drivingMode) { v -> repo.prefs.update { it.copy(drivingMode = v) } }
                SwitchRow("Weather on Home", s.weather) { v -> repo.prefs.update { it.copy(weather = v) } }
                Text(
                    "Alerts use OpenStreetMap data (coverage varies by city). Weather comes from Open-Meteo; " +
                        "only your location rounded to about 1 km is sent.",
                    style = MaterialTheme.typography.labelMedium, color = Muted,
                )
                if (!s.parkLat.isNaN() && !s.parkLon.isNaN()) {
                    ParkingCard(s.parkLat, s.parkLon, "Last parked " + Fmt.dateTime(s.parkTime), Modifier.fillMaxWidth(), qr = 96.dp)
                }
            }

            Panel(Modifier.fillMaxWidth(), spacing = 10.dp) {
                SectionTitle("Driving & fuel")
                NumberField(speedLimit, { speedLimit = it }, "Beep above (km/h)", Modifier.fillMaxWidth())
                NumberField(breakMin, { breakMin = it }, "Break reminder after (minutes, 0 = off)", Modifier.fillMaxWidth())
                NumberField(fuelPrice, { fuelPrice = it }, "Petrol price (₹ per litre)", Modifier.fillMaxWidth())
                NumberField(kmpl, { kmpl = it }, "Mileage until the fuel log has data (km/l)", Modifier.fillMaxWidth())
                NumberField(odo, { odo = it }, "Current odometer reading (km)", Modifier.fillMaxWidth())
                Button(onClick = {
                    repo.prefs.update { cur ->
                        cur.copy(
                            speedLimitKmh = speedLimit.toIntOrNull()?.coerceIn(20, 200) ?: cur.speedLimitKmh,
                            breakReminderMin = breakMin.toIntOrNull()?.coerceIn(0, 600) ?: cur.breakReminderMin,
                            fuelPricePerL = fuelPrice.toDoubleOrNull()?.takeIf { it > 0 } ?: cur.fuelPricePerL,
                            defaultKmpl = kmpl.toDoubleOrNull()?.takeIf { it > 0 } ?: cur.defaultKmpl,
                            driverName = name.trim(),
                        )
                    }
                    if (odo != initialOdo) odo.toDoubleOrNull()?.let { repo.calibrateOdometer(it) }
                    Toast.makeText(context, "Saved", Toast.LENGTH_SHORT).show()
                }) { Text("Save settings") }
            }
        }

        Column(
            Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            AboutPanel(Modifier.fillMaxWidth())

            Panel(Modifier.fillMaxWidth(), spacing = 10.dp) {
                SectionTitle("GPS")
                GpsDiagnostics()
            }

            Panel(Modifier.fillMaxWidth(), spacing = 10.dp) {
                SectionTitle("Music & navigation")
                SwitchRow("Return to dashboard after starting music", s.musicReturn) { v -> repo.prefs.update { it.copy(musicReturn = v) } }
                Row(Modifier.fillMaxWidth()) {
                    Text("Edition", modifier = Modifier.weight(1f))
                    Text(if (BuildConfig.MEDIA_ACCESS) "Full" else "Standard", color = Good)
                }
                val tick by rememberNow(2_000)
                Row(Modifier.fillMaxWidth()) {
                    Text("Song info source", modifier = Modifier.weight(1f))
                    Text(remember(tick) { NowPlaying.sourceName() }, color = Muted)
                }
                SwitchRow("Find missing album art online", s.onlineArt) { v -> repo.prefs.update { it.copy(onlineArt = v) } }
                Text("Map tab", color = Muted, style = MaterialTheme.typography.labelLarge)
                ChoiceGrid(
                    listOf(
                        "auto" to if (BuildConfig.HAS_MAPS_KEY) "Google (in-app)" else "Auto",
                        "web" to "Google (web)",
                        "osm" to "OpenStreetMap",
                    ),
                    s.mapEngine, columns = 3,
                ) { id -> repo.prefs.update { it.copy(mapEngine = id) } }
                Text(
                    when {
                        s.mapEngine == "web" -> "Google Maps website inside the app: search, routes, traffic. No key needed."
                        s.mapEngine == "osm" -> "Free OpenStreetMap with offline tile cache."
                        BuildConfig.HAS_MAPS_KEY -> "Native Google Maps (your API key is built in)."
                        else -> "No Google key built in yet, so Auto uses OpenStreetMap. Tap the guide to add one."
                    },
                    style = MaterialTheme.typography.labelMedium, color = Muted,
                )
                OutlinedButton(onClick = { showMapGuide = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Google Maps key: step-by-step guide")
                }
                if (BuildConfig.MEDIA_ACCESS) {
                    val access by NowPlaying.hasAccess.collectAsState()
                    Row(Modifier.fillMaxWidth()) {
                        Text("Notification access", modifier = Modifier.weight(1f))
                        Text(if (access) "Allowed" else "Not allowed", color = if (access) Good else Warn)
                    }
                    Text(
                        "Needed for track names and for Google Maps turn-by-turn on the Home screen. " +
                            "Only the music details and navigation instructions are read. Nothing is stored or sent anywhere.",
                        style = MaterialTheme.typography.labelMedium, color = Muted,
                    )
                    OutlinedButton(onClick = { openNotificationAccess(context) }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (access) "Notification access settings" else "Allow notification access")
                    }
                    if (!access) {
                        val lowRam = remember {
                            (context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager).isLowRamDevice
                        }
                        Text(
                            buildString {
                                append("Switch greyed out? ")
                                if (lowRam) {
                                    append("This head unit reports itself as a low-memory device, and Android then disables " +
                                        "the notification access switch for every app. It can still be granted once from a computer with ADB (see the download page). ")
                                } else {
                                    append("Open App info below, tap ⋮ (top right) → \"Allow restricted settings\", then try the switch again. ")
                                }
                                append("Android ${Build.VERSION.RELEASE} · low-memory mode: ${if (lowRam) "yes" else "no"}")
                            },
                            style = MaterialTheme.typography.labelMedium, color = Warn,
                        )
                        OutlinedButton(onClick = { openAppSettings(context) }, modifier = Modifier.fillMaxWidth()) {
                            Text("Open App info")
                        }
                    }
                } else {
                    Text(
                        "Standard edition: Android only lets apps with notification access read other players' songs, " +
                            "so Standard uses what players share openly:\n" +
                            "• Spotify: open Spotify → Settings → turn ON \"Device broadcast status\". Song names then appear here, " +
                            "and album art is found online.\n" +
                            "• Head-unit music / Bluetooth apps usually work automatically.\n" +
                            "• YouTube Music, JioSaavn and most others only share with the Full edition. To install Full: " +
                            "Play Store → profile → Play Protect → ⚙ → turn off \"Scan apps with Play Protect\", install Full " +
                            "from the download page, allow notification access, then turn scanning back on.",
                        style = MaterialTheme.typography.labelMedium, color = Muted,
                    )
                }
                OutlinedTextField(
                    homeAddr, { homeAddr = it },
                    label = { Text("Home address (for the Home button)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    workAddr, { workAddr = it },
                    label = { Text("Work address (for the Work button)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = {
                    repo.prefs.update { it.copy(homeAddress = homeAddr.trim(), workAddress = workAddr.trim()) }
                    Toast.makeText(context, "Addresses saved", Toast.LENGTH_SHORT).show()
                }) { Text("Save addresses") }
            }

            Panel(Modifier.fillMaxWidth(), spacing = 10.dp) {
                SectionTitle("Trip logging")
                SwitchRow("Start automatically", s.autoStart) { v -> repo.prefs.update { it.copy(autoStart = v) } }
                Text(
                    if (live.tracking) "Logging is running" else "Logging is stopped",
                    color = if (live.tracking) Good else Warn,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = { TrackingService.start(context) }) { Text("Start") }
                    OutlinedButton(onClick = { TrackingService.stop(context) }) { Text("Stop") }
                }
            }

            Panel(Modifier.fillMaxWidth(), spacing = 10.dp) {
                SectionTitle("Head unit setup")
                if (Build.VERSION.SDK_INT >= 29) {
                    Row(Modifier.fillMaxWidth()) {
                        Text("Location \"Allow all the time\"", modifier = Modifier.weight(1f))
                        Text(if (hasBackground) "Granted" else "Missing", color = if (hasBackground) Good else Warn)
                    }
                }
                OutlinedButton(onClick = { openAppSettings(context) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Open app permissions")
                }
                OutlinedButton(onClick = { requestNoBatteryOptimisation(context) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Stop Android from killing logging")
                }
                OutlinedButton(onClick = { open(context, Intent(Settings.ACTION_HOME_SETTINGS)) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Make this the home screen")
                }
                Text(
                    "Tip: connect the head unit's Wi-Fi to your JioMotive hotspot so it's online whenever the car is on.",
                    style = MaterialTheme.typography.labelMedium,
                    color = Muted,
                )
            }
        }
    }

    if (showMapGuide) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showMapGuide = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                Modifier.fillMaxSize().padding(24.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                    .background(LocalPalette.current.bg).padding(16.dp)
            ) {
                MapSetup()
                OutlinedButton(onClick = { showMapGuide = false }, modifier = Modifier.align(Alignment.BottomEnd)) { Text("Close") }
            }
        }
    }
}

/** Equal-width option chips laid out in rows of [columns]. */
@Composable
private fun ChoiceGrid(options: List<Pair<String, String>>, selected: String, columns: Int, onSelect: (String) -> Unit) {
    val p = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (id, label) ->
                    val on = selected == id
                    Box(
                        Modifier.weight(1f)
                            .pressable { onSelect(id) }
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                            .then(if (on) Modifier.background(AccentBrush) else Modifier.background(p.chip))
                            .padding(vertical = 10.dp, horizontal = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(label, style = MaterialTheme.typography.labelLarge, color = if (on) OnAccent else p.text, maxLines = 1)
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Gradient swatches for the premium colour themes. */
@Composable
private fun ThemePicker(selected: String, onSelect: (String) -> Unit) {
    val p = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Themes.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { t ->
                    val on = t.id == selected
                    Row(
                        Modifier.weight(1f)
                            .pressable { onSelect(t.id) }
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                            .background(if (on) p.chip.copy(alpha = p.chip.alpha * 2f) else p.chip)
                            .border(if (on) 2.dp else 0.dp, if (on) t.accent else Color.Transparent, androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(30.dp).clip(CircleShape)
                                .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(t.accent, t.accent2, t.glow3)))
                        )
                        androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
                        Text(t.name, style = MaterialTheme.typography.labelMedium, maxLines = 2)
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Font styles, each previewed in its own typeface. */
@Composable
private fun FontPicker(selected: String, onSelect: (String) -> Unit) {
    val p = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DashFonts.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { f ->
                    val on = f.id == selected
                    Column(
                        Modifier.weight(1f)
                            .pressable { onSelect(f.id) }
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                            .then(if (on) Modifier.background(AccentBrush) else Modifier.background(p.chip))
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val c = if (on) OnAccent else p.text
                        Text("12:45", fontFamily = f.display, fontSize = 22.sp, color = c, maxLines = 1)
                        Text(f.name, fontFamily = f.label, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, fontSize = 13.sp, color = c, maxLines = 1)
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun HealthRow(label: String, value: String, ok: Boolean) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(if (ok) Good else Warn))
        androidx.compose.foundation.layout.Spacer(Modifier.size(10.dp))
        Text(label, modifier = Modifier.weight(1f))
        Text(value, color = Muted, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge)
    androidx.compose.foundation.layout.Spacer(Modifier.height(6.dp))
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

private fun openAppSettings(context: Context) =
    open(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))

@SuppressLint("BatteryLife")
private fun requestNoBatteryOptimisation(context: Context) =
    open(context, Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")))

private fun open(context: Context, intent: Intent) {
    try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        Toast.makeText(context, "This head unit doesn't have that settings screen", Toast.LENGTH_LONG).show()
    }
}
