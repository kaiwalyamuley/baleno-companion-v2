package com.baleno.companion.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.baleno.companion.BalenoApp
import com.baleno.companion.BuildConfig
import com.baleno.companion.data.Repository
import com.baleno.companion.media.NowPlaying
import com.baleno.companion.tracking.Live
import com.baleno.companion.tracking.TrackingService
import com.baleno.companion.ui.theme.Accent
import com.baleno.companion.ui.theme.AccentBrush
import com.baleno.companion.ui.theme.DashFonts
import com.baleno.companion.ui.theme.Good
import com.baleno.companion.ui.theme.LocalPalette
import com.baleno.companion.ui.theme.Muted
import com.baleno.companion.ui.theme.OnAccent
import com.baleno.companion.ui.theme.Themes
import com.baleno.companion.ui.theme.Warn
import com.baleno.companion.util.CarPhoto
import com.baleno.companion.util.Fmt
import com.baleno.companion.util.WelcomeAudio
import kotlinx.coroutines.launch

/** Settings categories shown in the left rail. */
private enum class Section(val label: String, val icon: ImageVector) {
    Look("Appearance", Icons.Filled.Palette),
    Car("My car", Icons.Filled.DirectionsCar),
    Home("Home screen", Icons.Filled.Dashboard),
    Drive("Driving", Icons.Filled.Speed),
    Music("Music & sound", Icons.Filled.MusicNote),
    Maps("Maps", Icons.Filled.Map),
    Phone("Phone & voice", Icons.Filled.Smartphone),
    Cloud("Cloud & phone", Icons.Filled.Cloud),
    System("System", Icons.Filled.Tune),
    About("About", Icons.Filled.Info),
}

@Composable
fun SettingsScreen() {
    var section by rememberSaveable { mutableStateOf(Section.Look) }
    val context = LocalContext.current
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) { NowPlaying.start(context) }

    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        // ── Category rail ──
        Panel(Modifier.width(230.dp).fillMaxHeight(), padding = 10.dp, spacing = 4.dp) {
            Text(
                "Settings", style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = 12.dp, top = 6.dp, bottom = 10.dp),
            )
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Section.entries.forEach { sec -> RailItem(sec, sec == section) { section = sec } }
            }
        }
        // ── Selected category ──
        Crossfade(section, animationSpec = tween(220), modifier = Modifier.weight(1f).fillMaxHeight(), label = "settings") { sec ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                when (sec) {
                    Section.Look -> LookSettings()
                    Section.Car -> CarSettings()
                    Section.Home -> HomeSettings()
                    Section.Drive -> DriveSettings()
                    Section.Music -> MusicSettings()
                    Section.Maps -> MapSettings()
                    Section.Phone -> PhoneSettings()
                    Section.Cloud -> CloudSettings()
                    Section.System -> SystemSettings()
                    Section.About -> AboutPanel(Modifier.fillMaxWidth())
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun RailItem(sec: Section, selected: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth()
            .pressable(onClick)
            .clip(RoundedCornerShape(14.dp))
            .then(if (selected) Modifier.background(AccentBrush) else Modifier)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(sec.icon, contentDescription = null, tint = if (selected) OnAccent else Muted, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Text(sec.label, style = MaterialTheme.typography.labelLarge, color = if (selected) OnAccent else p.text, maxLines = 1)
    }
}

// ───────────────────────────── sections ─────────────────────────────

@Composable
private fun LookSettings() {
    val repo = BalenoApp.repo
    val s by repo.settings.collectAsState()
    Group("Colour & style") {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Item("Colour theme")
                ThemePicker(s.colorTheme) { id -> repo.prefs.update { it.copy(colorTheme = id) } }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Item("Font style")
                FontPicker(s.fontStyle) { id -> repo.prefs.update { it.copy(fontStyle = id) } }
            }
        }
        item {
            Choice(
                "Day & night", "Auto follows sunrise and sunset",
                listOf("auto" to "Auto", "day" to "Day", "night" to "Night"), s.themeMode, 3,
            ) { v -> repo.prefs.update { it.copy(themeMode = v) } }
        }
    }
    Group("Display") {
        item {
            Choice(
                "Screen size",
                if (s.uiScale == "compact") "Everything 10% smaller" else "Scaled to your display (9-inch ready)",
                listOf("auto" to "Fit screen", "compact" to "Compact"), s.uiScale, 2,
            ) { v -> repo.prefs.update { it.copy(uiScale = v) } }
        }
        item { Toggle("Night vision", "High contrast after dark", s.nightVision) { v -> repo.prefs.update { it.copy(nightVision = v) } } }
        item { Toggle("Dim after dark", "Lowers brightness at night", s.autoDim) { v -> repo.prefs.update { it.copy(autoDim = v) } } }
        item {
            Choice(
                "Red night mode",
                when (s.redMode) {
                    "highway" -> "Dim red on highways at 70+ km/h after dark"
                    "night" -> "Dim red whenever it's dark"
                    "smart" -> "After dark, in tunnels and when the headlights come on (if your head unit signals them)"
                    else -> "Off"
                },
                listOf("off" to "Off", "highway" to "Highway", "night" to "After dark", "smart" to "Smart"), s.redMode, 4,
            ) { v -> repo.prefs.update { it.copy(redMode = v, redNight = v != "off") } }
        }
        item { Toggle("Night ride wake-up", "Night ride lights up briefly for turns, cameras and calls", s.nightRideWake) { v -> repo.prefs.update { it.copy(nightRideWake = v) } } }
        item { Toggle("Mood theme", "Follows the time of day and weather", s.moodTheme) { v -> repo.prefs.update { it.copy(moodTheme = v) } } }
        item { Toggle("Ambient screensaver", "Low-brightness clock after 2 min parked", s.screensaver) { v -> repo.prefs.update { it.copy(screensaver = v) } } }
    }
    Group("Ambient lighting") {
        item {
            Choice(
                "Glow",
                when (s.ambientMode) {
                    "drive" -> "Blue cruising, amber when sporty, red when speeding"
                    "music" -> "Breathes with the music, red when speeding"
                    else -> "Your theme colour, red when speeding"
                },
                listOf("drive" to "Driving style", "music" to "Music pulse", "theme" to "Theme only"), s.ambientMode, 3,
            ) { v -> repo.prefs.update { it.copy(ambientMode = v) } }
        }
    }
}

@Composable
private fun CarSettings() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = BalenoApp.repo
    val s by repo.settings.collectAsState()
    var name by remember { mutableStateOf(s.driverName) }
    var fuelPrice by remember { mutableStateOf(Fmt.num(s.fuelPricePerL, 2)) }
    var kmpl by remember { mutableStateOf(Fmt.num(s.defaultKmpl, 1)) }
    var tank by remember { mutableStateOf(Fmt.num(s.tankLitres, 0)) }
    val initialOdo = remember { Fmt.num(Repository.odometerKm(s), 0) }
    var odo by remember { mutableStateOf(initialOdo) }
    var newDriver by remember { mutableStateOf("") }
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

    Group("Your Baleno") {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Item("Car colour", BalenoColors.firstOrNull { it.second == s.carColor }?.first ?: "Custom")
                CarIllustration(Color(s.carColor), Modifier.fillMaxWidth().height(110.dp), headlights = { 1f })
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    BalenoColors.forEach { (_, argb) ->
                        val on = s.carColor == argb
                        Box(
                            Modifier.size(38.dp)
                                .pressable { repo.prefs.update { it.copy(carColor = argb) } }
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(if (on) 3.dp else 1.dp, if (on) Accent else LocalPalette.current.tickMinor, CircleShape)
                        )
                    }
                }
            }
        }
        item {
            Item("Car photo", if (s.useCarPhoto) "Using your photo" else "Using the drawing") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (s.useCarPhoto) PillButton("Use drawing") { repo.prefs.update { it.copy(useCarPhoto = false) } }
                    PillButton("Choose photo", primary = !s.useCarPhoto) { pickPhoto.launch("image/*") }
                }
            }
        }
        item {
            Field("Your name", "Used in the greeting", name, width = 220.dp, number = false) { v ->
                name = v.take(24); repo.prefs.update { it.copy(driverName = name.trim()) }
            }
        }
    }
    Group("Welcome") {
        item { Toggle("Welcome animation", "When the app starts", s.welcomeAnimation) { v -> repo.prefs.update { it.copy(welcomeAnimation = v) } } }
        item { Toggle("Welcome chime", "On ignition", s.welcomeSound) { v -> repo.prefs.update { it.copy(welcomeSound = v) } } }
        item { Toggle("Spoken greeting", "On ignition", s.welcomeVoice) { v -> repo.prefs.update { it.copy(welcomeVoice = v) } } }
        item { Toggle("Welcome after a long stop", "Driving off after 30+ min parked (head units that don't sleep)", s.welcomeOnDrive) { v -> repo.prefs.update { it.copy(welcomeOnDrive = v) } } }
        item {
            Item("Preview") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton("Animation") { Welcome.replay.value++ }
                    PillButton("Sound") { WelcomeAudio.play(context, test = true) }
                }
            }
        }
    }
    Group("Drivers") {
        val profiles = com.baleno.companion.util.Profiles.list(s)
        if (profiles.isEmpty()) item { Item("No profiles yet", "A profile saves home & work, music app, volume and theme under a name") }
        profiles.forEach { pr ->
            val active = pr.name == s.activeProfile
            item {
                Item(pr.name, if (active) "Driving now" else null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!active) PillButton("Switch", primary = true) { com.baleno.companion.util.Profiles.switchTo(context, repo.prefs, pr.name) }
                        PillButton("Remove") { com.baleno.companion.util.Profiles.remove(repo.prefs, pr.name) }
                    }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CompactField(newDriver, { newDriver = it.take(24) }, "New driver name", Modifier.weight(1f), number = false)
                Spacer(Modifier.width(10.dp))
                PillButton("Add", primary = newDriver.isNotBlank()) {
                    if (newDriver.isNotBlank()) { com.baleno.companion.util.Profiles.add(context, repo.prefs, newDriver); newDriver = "" }
                }
            }
        }
        item { Toggle("Ask who's driving", "When the app starts", s.askDriver) { v -> repo.prefs.update { it.copy(askDriver = v) } } }
    }
    Group("Fuel & odometer") {
        item {
            Field("Petrol price", "₹ per litre", fuelPrice) { v ->
                fuelPrice = v; v.toDoubleOrNull()?.takeIf { it > 0 }?.let { p -> repo.prefs.update { it.copy(fuelPricePerL = p) } }
            }
        }
        item {
            Field("Mileage", "km/l, until the fuel log has data", kmpl) { v ->
                kmpl = v; v.toDoubleOrNull()?.takeIf { it > 0 }?.let { k -> repo.prefs.update { it.copy(defaultKmpl = k) } }
            }
        }
        item {
            Field("Fuel tank", "Litres", tank) { v ->
                tank = v; v.toDoubleOrNull()?.takeIf { it in 10.0..120.0 }?.let { t -> repo.prefs.update { it.copy(tankLitres = t) } }
            }
        }
        item {
            Item("Odometer", "Current reading in km") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CompactField(odo, { odo = it }, null, Modifier.width(130.dp))
                    Spacer(Modifier.width(8.dp))
                    PillButton("Set", primary = odo != initialOdo) {
                        odo.toDoubleOrNull()?.let { repo.calibrateOdometer(it) }
                        Toast.makeText(context, "Odometer set", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeSettings() {
    val repo = BalenoApp.repo
    val s by repo.settings.collectAsState()
    Group("Widgets") {
        item {
            Choice("Widgets in view", null, listOf("2" to "2 large", "3" to "3 compact"), s.widgetsInView.toString(), 2) { v ->
                repo.prefs.update { it.copy(widgetsInView = v.toInt()) }
            }
        }
        val order = widgetLayout(s.widgetOrder, "")
        val hidden = s.widgetsHidden.split(',').filter { it.isNotBlank() }.toSet()
        order.forEachIndexed { i, id ->
            item {
                val label = HomeWidgets.firstOrNull { it.first == id }?.second ?: id
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, modifier = Modifier.weight(1f), color = if (id in hidden) Muted else LocalPalette.current.text)
                    IconButton(onClick = {
                        val l = order.toMutableList(); l.add(i - 1, l.removeAt(i))
                        repo.prefs.update { it.copy(widgetOrder = l.joinToString(",")) }
                    }, enabled = i > 0) { Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Move up") }
                    IconButton(onClick = {
                        val l = order.toMutableList(); l.add(i + 1, l.removeAt(i))
                        repo.prefs.update { it.copy(widgetOrder = l.joinToString(",")) }
                    }, enabled = i < order.lastIndex) { Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Move down") }
                    Switch(checked = id !in hidden, onCheckedChange = { on ->
                        val next = if (on) hidden - id else hidden + id
                        repo.prefs.update { it.copy(widgetsHidden = next.joinToString(",")) }
                    })
                }
            }
        }
    }
    Group("Dashboard") {
        item { Toggle("Weather", "Open-Meteo · location rounded to about 1 km", s.weather) { v -> repo.prefs.update { it.copy(weather = v) } } }
    }
    Group("Quick settings") {
        item { QuickSettingsBoard(Modifier.fillMaxWidth()) }
    }
}

@Composable
private fun DriveSettings() {
    val repo = BalenoApp.repo
    val s by repo.settings.collectAsState()
    var speedLimit by remember { mutableStateOf(s.speedLimitKmh.toString()) }
    var breakMin by remember { mutableStateOf(s.breakReminderMin.toString()) }
    Group("While driving") {
        item {
            Choice(
                "Driving screen",
                when (s.drivingView) {
                    "off" -> "The normal Home dashboard stays on screen"
                    "buttons" -> "A simplified big-button screen above 20 km/h"
                    else -> "Map, big speed dial, music and next turn above 20 km/h"
                },
                listOf("cockpit" to "Virtual cockpit", "buttons" to "Big buttons", "off" to "Off"), s.drivingView, 3,
            ) { v -> repo.prefs.update { it.copy(drivingView = v, drivingMode = v != "off") } }
        }
        item { Toggle("Eco tips", "Gentle hints for smoother driving", s.ecoTips) { v -> repo.prefs.update { it.copy(ecoTips = v) } } }
        item { Toggle("Arrival assist", "Suggests your usual destinations", s.arrivalAssist) { v -> repo.prefs.update { it.copy(arrivalAssist = v) } } }
        item { Toggle("Goodbye card", "Trip summary when you park", s.goodbyeCard) { v -> repo.prefs.update { it.copy(goodbyeCard = v) } } }
    }
    Group("Speed & safety") {
        item {
            Field("Speed beep", "km/h, where the road's limit isn't known", speedLimit) { v ->
                speedLimit = v; v.toIntOrNull()?.takeIf { it in 20..200 }?.let { n -> repo.prefs.update { it.copy(speedLimitKmh = n) } }
            }
        }
        item { Toggle("100+ chime", "A brighter chime above 100 km/h, repeated every 2 minutes", s.hundredChime) { v -> repo.prefs.update { it.copy(hundredChime = v) } } }
        item { Toggle("Approaching-limit chime", "A gentle heads-up 5 km/h before the limit", s.nearLimitChime) { v -> repo.prefs.update { it.copy(nearLimitChime = v) } } }
        item {
            Choice(
                "Chime style", null,
                com.baleno.companion.util.Chime.Style.entries.map { it.name.lowercase() to it.label },
                s.chimeStyle, 3,
            ) { v ->
                repo.prefs.update { it.copy(chimeStyle = v) }
                com.baleno.companion.util.Chime.play(com.baleno.companion.util.Chime.Kind.Overspeed, com.baleno.companion.util.Chime.styleById(v))
            }
        }
        item {
            val levels = listOf("0.4" to "Quiet", "0.6" to "Medium", "0.8" to "Loud", "1.0" to "Max")
            val sel = levels.minByOrNull { kotlin.math.abs(it.first.toDouble() - s.chimeVolume) }!!.first
            Choice("Chime volume", "Next to your music (chimes dip it briefly)", levels, sel, 4) { v ->
                repo.prefs.update { it.copy(chimeVolume = v.toDouble()) }
                com.baleno.companion.util.Chime.play(com.baleno.companion.util.Chime.Kind.Overspeed, vol = v.toFloat())
            }
        }
        item {
            Item("Hear the chimes") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton("Near") { com.baleno.companion.util.Chime.play(com.baleno.companion.util.Chime.Kind.Near) }
                    PillButton("Limit") { com.baleno.companion.util.Chime.play(com.baleno.companion.util.Chime.Kind.Overspeed) }
                    PillButton("100+") { com.baleno.companion.util.Chime.play(com.baleno.companion.util.Chime.Kind.Hundred) }
                    PillButton("Camera") { com.baleno.companion.util.Chime.play(com.baleno.companion.util.Chime.Kind.Camera) }
                }
            }
        }
        item { Toggle("Road speed limits","Shows the sign and beeps against it (OpenStreetMap)", s.roadLimits) { v -> repo.prefs.update { it.copy(roadLimits = v) } } }
        item { Toggle("Speed camera & breaker alerts", "OpenStreetMap data, coverage varies by city", s.roadAlerts) { v -> repo.prefs.update { it.copy(roadAlerts = v) } } }
        item { Toggle("Harsh driving tone", "On hard braking or acceleration", s.harshAlerts) { v -> repo.prefs.update { it.copy(harshAlerts = v) } } }
        item {
            Field("Break reminder", "Minutes of driving, 0 = off", breakMin) { v ->
                breakMin = v; v.toIntOrNull()?.takeIf { it in 0..600 }?.let { n -> repo.prefs.update { it.copy(breakReminderMin = n) } }
            }
        }
    }
    if (!s.parkLat.isNaN() && !s.parkLon.isNaN()) {
        Group("Last parked") {
            item { ParkingCard(s.parkLat, s.parkLon, Fmt.dateTime(s.parkTime), Modifier.fillMaxWidth(), qr = 96.dp) }
        }
    }
}

@Composable
private fun MusicSettings() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = BalenoApp.repo
    val s by repo.settings.collectAsState()
    var advanced by remember { mutableStateOf(false) }
    var showHelp by remember { mutableStateOf(false) }
    Group("Playback") {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Toggle("Auto-start music", "Above 20 km/h, in your default music app", s.autoMusic) { v -> repo.prefs.update { it.copy(autoMusic = v) } }
                if (s.autoMusic) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Start volume", color = Muted, style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(110.dp))
                        Slider(
                            value = s.autoMusicVolume.toFloat(), valueRange = 0.1f..0.7f,
                            onValueChange = { v -> repo.prefs.update { it.copy(autoMusicVolume = v.toDouble()) } },
                            modifier = Modifier.weight(1f),
                        )
                        Text("${(s.autoMusicVolume * 100).toInt()}%", style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(48.dp))
                    }
                }
            }
        }
        item { Toggle("Return to dashboard", "Comes back after a song starts", s.musicReturn) { v -> repo.prefs.update { it.copy(musicReturn = v) } } }
        item { Toggle("Smart suggestions", "Music idea when a drive starts", s.smartMusic) { v -> repo.prefs.update { it.copy(smartMusic = v) } } }
        item { Toggle("Lyrics", "On the Media tab", s.lyrics) { v -> repo.prefs.update { it.copy(lyrics = v) } } }
        item { Toggle("Album art online", "Finds missing covers", s.onlineArt) { v -> repo.prefs.update { it.copy(onlineArt = v) } } }
    }
    Group("Sound") {
        item {
            val tick by rememberNow(2_000)
            Choice(
                "Sound profile",
                remember(tick, s.soundProfile) {
                    when (com.baleno.companion.util.SoundProfile.supported) {
                        false -> "This head unit blocks app equalizers. Use its own EQ app."
                        true -> "Applied to all music"
                        null -> "Applied to all music"
                    }
                },
                com.baleno.companion.util.SoundProfile.profiles, s.soundProfile, 3,
            ) { v -> repo.prefs.update { it.copy(soundProfile = v) } }
        }
        item {
            Choice(
                "Speed-adaptive volume", "Louder as you speed up; your own volume change becomes the new base",
                listOf("off" to "Off", "low" to "Low", "medium" to "Medium", "high" to "High"), s.speedVolume, 4,
            ) { v -> repo.prefs.update { it.copy(speedVolume = v) } }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Item("Advanced", "How speed volume raises loudness") {
                    PillButton(if (advanced) "Hide" else "Show") { advanced = !advanced }
                }
                if (advanced) {
                    ChoiceGrid(
                        listOf("auto" to "Auto", "system" to "Android volume", "boost" to "Digital boost"),
                        s.speedVolumeMethod, columns = 3,
                    ) { v -> repo.prefs.update { it.copy(speedVolumeMethod = v) } }
                    Hint("Digital boost adds up to +15 dB for head units whose knob controls the amplifier. Auto picks the one that works.")
                    val testStatus by com.baleno.companion.tracking.SpeedVolume.testStatus.collectAsState()
                    PillButton(if (testStatus == null) "Test speed volume" else "Testing…") {
                        if (testStatus == null) com.baleno.companion.tracking.SpeedVolume.runTest(context.applicationContext, scope, s.speedVolume)
                    }
                    testStatus?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = Accent) }
                }
            }
        }
    }
    Group("Song info") {
        item { Info("Edition", if (BuildConfig.MEDIA_ACCESS) "Full" else "Standard", ok = true) }
        item {
            val tick by rememberNow(2_000)
            Info("Song info source", remember(tick) { NowPlaying.sourceName() })
        }
        if (!BuildConfig.MEDIA_ACCESS) item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Item("Song names missing?", "Standard edition only sees players that share openly") {
                    PillButton(if (showHelp) "Hide" else "How to fix") { showHelp = !showHelp }
                }
                if (showHelp) Hint(
                    "• Spotify: Settings → turn on \"Device broadcast status\".\n" +
                        "• Head-unit music and Bluetooth usually work automatically.\n" +
                        "• YouTube Music, JioSaavn and others need the Full edition: Play Store → Play Protect → ⚙ → " +
                        "turn off scanning, install Full from the download page, allow notification access, turn scanning back on."
                )
            }
        }
    }
}

@Composable
private fun MapSettings() {
    val repo = BalenoApp.repo
    val s by repo.settings.collectAsState()
    var homeAddr by remember { mutableStateOf(s.homeAddress) }
    var workAddr by remember { mutableStateOf(s.workAddress) }
    var showGuide by remember { mutableStateOf(false) }
    Group("Map") {
        item {
            Choice(
                "Map tab",
                when {
                    s.mapEngine == "web" -> "Google Maps website: search, routes, traffic"
                    s.mapEngine == "osm" -> "Free OpenStreetMap with offline cache"
                    BuildConfig.HAS_MAPS_KEY -> "Native Google Maps (key built in)"
                    else -> "No Google key yet, so Auto uses OpenStreetMap"
                },
                listOf("auto" to if (BuildConfig.HAS_MAPS_KEY) "Google (in-app)" else "Auto", "web" to "Google (web)", "osm" to "OpenStreetMap"),
                s.mapEngine, 3,
            ) { id -> repo.prefs.update { it.copy(mapEngine = id) } }
        }
        item { Item("Google Maps key", "Step-by-step setup guide") { PillButton("Open guide") { showGuide = true } } }
    }
    Group("Saved places") {
        item {
            WideField("Home", "For the Home button and \"navigate home\"", homeAddr) { v ->
                homeAddr = v; repo.prefs.update { it.copy(homeAddress = v.trim()) }
            }
        }
        item {
            WideField("Work", "For the Work button", workAddr) { v ->
                workAddr = v; repo.prefs.update { it.copy(workAddress = v.trim()) }
            }
        }
    }
    if (showGuide) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showGuide = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                Modifier.fillMaxSize().padding(24.dp).clip(RoundedCornerShape(24.dp))
                    .background(LocalPalette.current.bg).padding(16.dp)
            ) {
                MapSetup()
                PillButton("Close", primary = true, modifier = Modifier.align(Alignment.BottomEnd)) { showGuide = false }
            }
        }
    }
}

@Composable
private fun PhoneSettings() {
    val context = LocalContext.current
    val repo = BalenoApp.repo
    val s by repo.settings.collectAsState()
    val linkState by com.baleno.companion.phone.PhoneLink.state.collectAsState()
    val ancsState by com.baleno.companion.phone.Ancs.state.collectAsState()
    var reply by remember { mutableStateOf(s.quickReply) }
    val askCall = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    Group("Phone Link") {
        item {
            Toggle("Android phone", "Baleno Phone Link app · ${linkState.label}", s.phoneLink) { v ->
                repo.prefs.update { it.copy(phoneLink = v) }
                if (v) com.baleno.companion.phone.PhoneLink.start(context) else com.baleno.companion.phone.PhoneLink.stop()
            }
        }
        item {
            Toggle("iPhone", "Bluetooth LE notifications · ${ancsState.label}", s.iphoneLink) { v ->
                repo.prefs.update { it.copy(iphoneLink = v) }
                if (v) com.baleno.companion.phone.Ancs.start(context) else com.baleno.companion.phone.Ancs.stop()
            }
        }
        item { Toggle("Message summary", "When a drive starts", s.driveSummary) { v -> repo.prefs.update { it.copy(driveSummary = v) } } }
        item {
            WideField("Quick reply", "Sent with one tap from a message", reply) { v ->
                reply = v.take(120); if (reply.isNotBlank()) repo.prefs.update { it.copy(quickReply = reply.trim()) }
            }
        }
    }
    Group("Voice assistant") {
        item {
            Item("Say \"navigate home\", \"play Arijit Singh\", \"read my messages\" or \"call Mom\"",
                "Hold Home in the dock or tap the mic · needs the Google app")
        }
        item {
            Item("Try it") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton("Allow calling") { askCall.launch(android.Manifest.permission.CALL_PHONE) }
                    PillButton("Try voice", primary = true) { Voice.start() }
                }
            }
        }
    }
    Group("Gestures") {
        item { Info("Two-finger swipe up / down", "Louder / mute") }
        item { Info("Two-finger swipe left / right", "Next / previous song") }
        item { Info("Two-finger tap", "Play / pause") }
        item { Info("Three-finger tap · hold Home", "Voice assistant") }
        item { Info("Long-press the speedometer", "Navigate home") }
    }
}

@Composable
private fun SystemSettings() {
    val context = LocalContext.current
    val repo = BalenoApp.repo
    val s by repo.settings.collectAsState()
    val live by Live.status.collectAsState()
    var showLog by remember { mutableStateOf(false) }

    AccessPanel(Modifier.fillMaxWidth())
    Group("Trip logging") {
        item { Toggle("Start automatically", "Logs every drive in the background", s.autoStart) { v -> repo.prefs.update { it.copy(autoStart = v) } } }
        item {
            Item("Logging", if (live.tracking) "Running" else "Stopped") {
                if (live.tracking) PillButton("Stop") { TrackingService.stop(context) }
                else PillButton("Start", primary = true) { TrackingService.start(context) }
            }
        }
    }
    Group("Head unit") {
        item { Item("App permissions", "Android's app info page") { PillButton("Open") { openAppSettings(context) } } }
        item { Item("Battery optimisation", "Stop Android from killing logging") { PillButton("Fix") { requestNoBatteryOptimisation(context) } } }
        item { Item("Home screen", "Make Baleno the launcher") { PillButton("Set") { open(context, Intent(Settings.ACTION_HOME_SETTINGS)) } } }
        item { Hint("Tip: connect the head unit's Wi-Fi to your JioMotive hotspot so it's online whenever the car is on.") }
    }
    val tick by rememberNow(3_000)
    val gpsH by com.baleno.companion.tracking.Gps.health.collectAsState()
    val linkS by com.baleno.companion.phone.PhoneLink.state.collectAsState()
    val crashText = remember(tick) { com.baleno.companion.util.CrashGuard.summary(context) }
    val zScope = rememberCoroutineScope()
    var zReport by remember { mutableStateOf<String?>(null) }
    var zStatus by remember { mutableStateOf<String?>(null) }
    var zBusy by remember { mutableStateOf(false) }
    Group("CarPlay / ZLink check") {
        item {
            Item("Check what CarPlay shares", "Start CarPlay music and navigation on the iPhone, then tap Run") {
                PillButton(if (zBusy) "Checking…" else "Run", primary = true) {
                    if (zBusy) return@PillButton
                    zBusy = true; zStatus = null
                    zScope.launch {
                        val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            com.baleno.companion.media.ZLinkProbe.run(context)
                        }
                        zReport = r
                        zStatus = "Uploading…"
                        zStatus = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            com.baleno.companion.cloud.Cloud.uploadDiagnostic("zlink", r)
                        }
                        zBusy = false
                    }
                }
            }
        }
        zStatus?.let { st -> item { Hint(st) } }
        zReport?.let { rep ->
            item {
                Box(Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    Text(rep, style = MaterialTheme.typography.labelMedium, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, color = Muted)
                }
            }
        }
        item { Hint("Reads only what the CarPlay app shares with Android: its song info and its notifications. Nothing is changed.") }
    }
    Group("Health") {
        item { HealthRow("Trip logging", if (live.tracking) "Running" else "Stopped", live.tracking) }
        item { HealthRow("GPS", if (live.gpsFix) "Locked · ${gpsH.satellitesUsed} satellites" else "No fix yet", live.gpsFix) }
        item { HealthRow("Phone Link", linkS.label, linkS == com.baleno.companion.phone.LinkState.CONNECTED) }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { HealthRow("Crashes", crashText, crashText.startsWith("No")) }
                    Spacer(Modifier.width(12.dp))
                    PillButton(if (showLog) "Hide log" else "Log") { showLog = !showLog }
                    Spacer(Modifier.width(8.dp))
                    PillButton("Clear") { com.baleno.companion.util.CrashGuard.clear(context) }
                }
                if (showLog) Hint(remember(tick) { com.baleno.companion.util.CrashGuard.log(context) })
            }
        }
        item { Hint("The app restarts itself after a crash, and a watchdog restarts trip logging every 15 minutes if Android stopped it.") }
    }
    Group("GPS") {
        item { GpsDiagnostics() }
    }
}

// ───────────────────────────── building blocks ─────────────────────────────

private class GroupScope {
    val items = mutableListOf<@Composable () -> Unit>()
    fun item(content: @Composable () -> Unit) { items += content }
}

/** A titled card of rows separated by hairlines. */
@Composable
private fun Group(title: String, build: GroupScope.() -> Unit) {
    val items = GroupScope().apply(build).items
    Column(Modifier.fillMaxWidth()) {
        BoardLabel(title.uppercase(), Modifier.padding(start = 8.dp, bottom = 8.dp))
        Panel(Modifier.fillMaxWidth(), padding = 0.dp) {
            items.forEachIndexed { i, content ->
                if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 18.dp), thickness = 1.dp, color = LocalPalette.current.tickMinor.copy(alpha = 0.35f))
                key(i) {
                    Box(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp)) { content() }
                }
            }
        }
    }
}

/** Title with an optional one-line hint, and an optional control on the right. */
@Composable
private fun Item(title: String, sub: String? = null, trailing: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (sub != null) Text(sub, style = MaterialTheme.typography.labelMedium, color = Muted)
        }
        if (trailing != null) { Spacer(Modifier.width(14.dp)); trailing() }
    }
}

@Composable
private fun Toggle(title: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit) =
    Item(title, sub) { Switch(checked = checked, onCheckedChange = onChange) }

@Composable
private fun Choice(title: String, sub: String?, options: List<Pair<String, String>>, selected: String, columns: Int, onSelect: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Item(title, sub)
        ChoiceGrid(options, selected, columns, onSelect)
    }
}

@Composable
private fun Info(title: String, value: String, ok: Boolean? = null) {
    Item(title) {
        Text(value, style = MaterialTheme.typography.labelLarge, color = when (ok) { true -> Good; false -> Warn; null -> Muted }, maxLines = 1)
    }
}

@Composable
private fun Hint(text: String) = Text(text, style = MaterialTheme.typography.labelMedium, color = Muted)

/** A short field on the right of the row; saves as you type. */
@Composable
private fun Field(title: String, sub: String?, value: String, width: Dp = 130.dp, number: Boolean = true, onChange: (String) -> Unit) =
    Item(title, sub) { CompactField(value, onChange, null, Modifier.width(width), number) }

/** A full-width field under its title (addresses, messages); saves as you type. */
@Composable
private fun WideField(title: String, sub: String?, value: String, onChange: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Item(title, sub)
        CompactField(value, onChange, null, Modifier.fillMaxWidth(), number = false)
    }
}

@Composable
private fun CompactField(value: String, onChange: (String) -> Unit, placeholder: String?, modifier: Modifier, number: Boolean = true) {
    OutlinedTextField(
        value = value, onValueChange = onChange, singleLine = true, modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        placeholder = placeholder?.let { { Text(it, color = Muted) } },
        keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Decimal) else KeyboardOptions.Default,
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp),
    )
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

// ── Cloud & phone ──
@Composable
private fun CloudSettings() {
    val cloud by com.baleno.companion.cloud.Cloud.state.collectAsState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val fmt = remember { java.text.SimpleDateFormat("d MMM, HH:mm", java.util.Locale.getDefault()) }

    Group("Baleno Cloud") {
        item {
            Item(
                if (cloud.email != null) "Signed in as ${cloud.email}" else "See your car on your phone",
                if (cloud.email != null) "Trips, fuel, service and live location sync to your private account"
                else "Sign in (or create an account) to see trips, fuel, service and where the car is from your phone or any browser",
            )
        }
        if (cloud.email == null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CompactField(email, { email = it }, "Email", Modifier.fillMaxWidth(), number = false)
                    OutlinedTextField(
                        value = password, onValueChange = { password = it }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
                        placeholder = { Text("Password (6+ characters)", color = Muted) },
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillButton("Sign in", primary = true) {
                            scope.launch { if (com.baleno.companion.cloud.Cloud.signIn(email, password)) password = "" }
                        }
                        PillButton("Create account", primary = false) {
                            scope.launch { com.baleno.companion.cloud.Cloud.signUp(email, password) }
                        }
                    }
                }
            }
        } else {
            item {
                Toggle("Share live location", "Map and speed while driving; off keeps only trips and parking", cloud.live) { v ->
                    com.baleno.companion.cloud.Cloud.setLive(v)
                }
            }
            item {
                Item("Last sync", if (cloud.lastSync > 0) fmt.format(java.util.Date(cloud.lastSync)) else "Not yet") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillButton("Sync now", primary = true) { com.baleno.companion.cloud.Cloud.syncSoon() }
                        PillButton("Sign out", primary = false) { com.baleno.companion.cloud.Cloud.signOut() }
                    }
                }
            }
        }
        cloud.message?.let { msg -> item { Hint(msg) } }
    }
    Group("On your phone") {
        item { Info("Web app", com.baleno.companion.cloud.Cloud.WEB_APP) }
        item { Hint("Open the web app on any phone or laptop and sign in with the same email. On Android, \"Add to Home screen\" makes it an app. The Phone Link app also has a Car tab with the same view.") }
    }
}
