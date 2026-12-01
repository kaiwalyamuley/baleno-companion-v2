package com.baleno.companion.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.baleno.companion.tracking.Gps
import com.baleno.companion.tracking.GpsHealth
import com.baleno.companion.tracking.Live
import com.baleno.companion.tracking.LiveStatus
import com.baleno.companion.tracking.TrackingService
import com.baleno.companion.ui.theme.Bad
import com.baleno.companion.ui.theme.Good
import com.baleno.companion.ui.theme.Muted
import com.baleno.companion.ui.theme.Warn
import com.baleno.companion.util.Fmt
import com.baleno.companion.util.Perms
import java.util.Locale

enum class GpsLevel { OK, SEARCHING, PROBLEM }

data class GpsUi(val level: GpsLevel, val text: String)

fun gpsStatus(h: GpsHealth, live: LiveStatus, hasPermission: Boolean): GpsUi = when {
    !hasPermission -> GpsUi(GpsLevel.PROBLEM, "Location permission needed")
    !h.serviceRunning -> GpsUi(GpsLevel.PROBLEM, "GPS not running. Tap to fix")
    !h.gpsPresent -> GpsUi(GpsLevel.PROBLEM, "No GPS reported by head unit")
    !h.gpsEnabled -> GpsUi(GpsLevel.PROBLEM, "Location is off. Tap to turn on")
    live.gpsFix -> GpsUi(
        GpsLevel.OK,
        if (h.satellitesUsed > 0) "GPS locked · ${h.satellitesUsed} satellites" else "GPS locked",
    )
    h.satellitesUsed > 0 -> GpsUi(GpsLevel.SEARCHING, "Locking on · ${h.satellitesUsed} satellites used")
    h.satellitesInView > 0 && h.satellitesHeard == 0 ->
        GpsUi(GpsLevel.PROBLEM, "No GPS signal · 0 of ${h.satellitesInView} heard")
    h.satellitesInView > 0 -> GpsUi(GpsLevel.SEARCHING, "Searching · ${h.satellitesHeard} of ${h.satellitesInView} heard")
    else -> GpsUi(GpsLevel.SEARCHING, "Searching for satellites…")
}

fun GpsLevel.color(): Color = when (this) {
    GpsLevel.OK -> Good
    GpsLevel.SEARCHING -> Warn
    GpsLevel.PROBLEM -> Bad
}

/** Location permission, re-checked every time the app comes back to the foreground. */
@Composable
fun rememberLocationPermission(): Boolean {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    return remember(tick) { Perms.hasLocation(context) }
}

@Composable
fun GpsDiagnostics(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val h by Gps.health.collectAsState()
    val live by Live.status.collectAsState()
    val now by rememberNow()
    val hasPermission = rememberLocationPermission()
    val status = gpsStatus(h, live, hasPermission)

    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(status.text, color = status.level.color(), style = MaterialTheme.typography.titleMedium)
        DiagRow("Location permission", if (hasPermission) "Granted" else "Missing", hasPermission)
        DiagRow("Location setting", if (h.gpsEnabled) "On" else "Off", h.gpsEnabled)
        DiagRow("GPS service", if (h.serviceRunning) "Running" else "Stopped", h.serviceRunning)
        DiagRow("Providers", h.providers.joinToString().ifEmpty { "none" }, h.gpsPresent)
        DiagRow("Satellites listed / heard / used", "${h.satellitesInView} / ${h.satellitesHeard} / ${h.satellitesUsed}", h.satellitesUsed > 0)
        DiagRow(
            "Best signal",
            if (h.bestSignalDb > 0f) "${h.bestSignalDb.toInt()} dB-Hz " + when {
                h.bestSignalDb >= 30f -> "(good)"
                h.bestSignalDb >= 20f -> "(weak)"
                else -> "(very weak)"
            } else "none",
            h.bestSignalDb >= 25f,
        )
        DiagRow(
            "Last position",
            if (h.lastFixTime == 0L) "never" else "${Fmt.duration(now - h.lastFixTime).ifBlank { "0 min" }} ago · ${h.lastProvider ?: "?"}",
            h.lastFixTime != 0L && now - h.lastFixTime < 10_000,
        )
        DiagRow("Accuracy", h.lastAccuracyM?.let { "±${it.toInt()} m" } ?: "unknown", null)
        val lat = h.lat
        val lon = h.lon
        DiagRow(
            "Coordinates",
            if (lat != null && lon != null) String.format(Locale.US, "%.5f, %.5f", lat, lon) else "–",
            null,
        )
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { openSettings(context, Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }) { Text("Location settings") }
            OutlinedButton(onClick = {
                openSettings(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
            }) { Text("Permissions") }
            OutlinedButton(onClick = {
                TrackingService.restart(context)
                Toast.makeText(context, "Restarting GPS…", Toast.LENGTH_SHORT).show()
            }) { Text("Restart GPS") }
        }
    }
}

@Composable
private fun DiagRow(label: String, value: String, ok: Boolean?) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, color = Muted, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = when (ok) {
                true -> Good
                false -> Warn
                null -> MaterialTheme.colorScheme.onSurface
            },
        )
    }
}

@Composable
fun GpsHelpDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("GPS status") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                GpsDiagnostics()
                Text(
                    "• \"Listed\" includes satellites the chip only expects overhead. What matters is \"heard\" and \"used\".\n" +
                        "• The first lock can take 1–5 minutes (up to 15 the very first time). Park under open sky, not in a basement or garage.\n" +
                        "• \"Heard\" stuck at 0 outdoors means no signal is reaching the GPS chip: the GPS antenna isn't connected or is faulty. " +
                        "It's the small cable (often with a magnetic puck, usually a blue FAKRA plug) at the back of the head unit. " +
                        "Make sure it's plugged into the GPS socket, not the radio one, and that the puck isn't under metal.\n" +
                        "• Some head units also need GPS enabled in their factory/car settings.",
                    color = Muted,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

private fun openSettings(context: Context, intent: Intent) {
    try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        Toast.makeText(context, "This head unit doesn't have that settings screen", Toast.LENGTH_LONG).show()
    }
}
