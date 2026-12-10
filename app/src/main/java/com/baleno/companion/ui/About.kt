package com.baleno.companion.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.baleno.companion.BuildConfig
import com.baleno.companion.ui.theme.Accent
import com.baleno.companion.ui.theme.AccentBrush
import com.baleno.companion.ui.theme.LocalPalette
import com.baleno.companion.ui.theme.Muted
import com.baleno.companion.ui.theme.OnAccent
import com.baleno.companion.ui.theme.Orbitron
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** What's new in this version, shown under About. */
private val WhatsNew = listOf(
    "CarPlay / ZLink check (Settings → System): shows what CarPlay shares with the head unit, so song info and directions can be connected",
    "Fuel gauge on your phone: estimated litres and % left (Baleno Cloud)",
    "Fill-ups added on your phone or the web app appear in the car's fuel log",
    "Phone Link: car moved, parked and low-fuel alerts (Alerts tab)",
    "Baleno Cloud: see live location, trips, fuel and service on your phone (Settings → Cloud & phone)",
    "Phone Link app: new Car tab with the cloud view",
    "Night ride wakes up briefly for turns, speed cameras and calls, then goes dark again",
    "Red night mode: Off, Highway, After dark or Smart (tunnels and headlights)",
    "Chime style (Soft, Classic, Sport) and chime volume in Settings → Driving",
    "Gentle approaching-limit chime 5 km/h before the speed limit",
    "Buttons readable on Arctic White, Carbon Lime and Monochrome themes",
    "Drive-start cards stack instead of covering each other; no duplicate call pop-up",
    "Virtual cockpit always follows the Driving screen choice",
    "Service, Trips and GPS help match the app's style (and red night mode)",
    "Premium bell-like chimes for speed, cameras, breakers and breaks",
    "New 100+ km/h chime (Settings → Driving), with a preview",
    "Red night mode: every button and glow turns dim red, no bright blue",
    "Cleaner Home header and speed card; calmer virtual cockpit",
    "Settings redesigned: categories on the left, clean cards on the right, changes save as you type",
    "Speed volume works on head units with a fixed volume (digital boost)",
    "Speed volume test explains exactly what your head unit allows",
    "Comes back to the dashboard as soon as the song starts",
    "Song lookup is much faster (YouTube Music song search, 8 s limit)",
    "Welcome also plays when driving off after 30+ min parked",
    "Disconnect / Connect phone buttons (car and Phone Link app)",
    "YouTube Music now plays the exact song (quick picks and voice)",
    "Music pauses on a call and resumes after hang-up",
    "Night ride: screen almost off with a faint speed and clock",
    "Navigate widget opens Google Maps while navigating",
    "While-driving view can be turned off",
    "Interface fits your screen size (9-inch ready)",
    "Quick picks now actually play (background play where possible)",
    "Music auto-starts above 20 km/h at low volume (YouTube Music)",
    "Search suggestions in Media and on the Map",
    "Next turn shown in the Home Navigate widget",
    "Clock on every screen; ambient low-brightness screensaver",
    "More gestures (next/previous, play/pause, voice) and steering voice button",
    "Fuel log works out litres from amount and price",
    "Lyrics with album and year on the Media tab",
    "Head-up speed strip while driving on every screen",
    "Road speed limits (sign under the gauge, smarter beep)",
    "Fuel range estimate with a low-fuel warning",
    "Trip journal: names, weather, songs, notes, stars",
    "Smart music suggestions for commute, rain, night and highway",
    "Two-finger volume/mute, long-press speedometer to go home",
    "Reorder and hide Home widgets; 2 or 3 in view",
    "Auto-dim after dark and red highway night mode",
    "Monthly car report with a QR summary",
)

/** Version info and credits (Settings). */
@Composable
fun AboutPanel(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val installed = remember {
        runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            info.firstInstallTime to info.lastUpdateTime
        }.getOrNull()
    }
    val fmt = SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault())
    var showNew by remember { mutableStateOf(false) }

    Panel(modifier, padding = 18.dp, spacing = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(AccentBrush), contentAlignment = Alignment.Center) {
                Text("B", color = OnAccent, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Baleno Companion", style = MaterialTheme.typography.titleLarge)
                Text("Built & Designed by Kaiwalya", color = Accent, style = MaterialTheme.typography.labelLarge)
            }
            Text("v" + BuildConfig.VERSION_NAME, fontFamily = Orbitron, fontSize = 22.sp)
        }
        InfoRow("Version", BuildConfig.VERSION_NAME + " (build ${BuildConfig.VERSION_CODE})")
        InfoRow("Edition", if (BuildConfig.MEDIA_ACCESS) "Full" else "Standard")
        installed?.let { (first, updated) ->
            InfoRow("Updated", fmt.format(Date(updated)))
            InfoRow("Installed", fmt.format(Date(first)))
        }
        InfoRow("Head unit", "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}")
        InfoRow("Maps", if (BuildConfig.HAS_MAPS_KEY) "Google Maps key built in" else "OpenStreetMap / Google web")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(if (showNew) "Hide what's new" else "What's new", primary = !showNew) { showNew = !showNew }
        }
        if (showNew) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(LocalPalette.current.chip).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                WhatsNew.forEach { Text("•  $it", style = MaterialTheme.typography.labelLarge) }
            }
        }
        Text(
            "Updates: open kaiwalyamuley.github.io/baleno-companion on the head unit and install over this version. Your data is kept.",
            style = MaterialTheme.typography.labelMedium, color = Muted,
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, color = Muted, modifier = Modifier.width(110.dp))
        Text(value, modifier = Modifier.weight(1f), maxLines = 1)
    }
}
